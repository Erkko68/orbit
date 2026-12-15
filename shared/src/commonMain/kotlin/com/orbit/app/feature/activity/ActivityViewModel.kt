package com.orbit.app.feature.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.decorating
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.ActivityRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.repository.UndoRepository
import com.orbit.app.domain.usecase.Undo
import com.orbit.app.domain.usecase.planUndoable
import com.orbit.app.domain.usecase.undoOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * The Activity screen of a space (#83): its history of the last 30 days, grouped by day. The history is what the
 * screen is about, so a failed read shows with a retry. Who did each change only decorates it: the members, or the
 * name a former member left in the space, and without them the entry still shows.
 *
 * It also undoes (#84): an entry from the last 24 hours offers "Undo" while nothing changed its target afterwards, and
 * an assistant confirmation offers to undo all of it. Undoing is a write, so a failure is flagged, never thrown.
 */
class ActivityViewModel(
    private val spaceId: String,
    activity: ActivityRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
    private val undoRepository: UndoRepository,
) : ViewModel() {
    private val zone = TimeZone.currentSystemDefault()
    private val retries = Channel<Unit>(Channel.CONFLATED)
    private val undoState = MutableStateFlow(UndoState())

    /**
     * Who is in the space, the names the history can still give to someone who left, and what the space lets its
     * members do, which decides what they may undo (ADR 0022).
     */
    private class Roster(
        val names: Map<String, String>,
        val members: List<Member>,
        val permissions: Permissions,
        val archived: Boolean,
    )

    private val roster: Flow<Roster> = combine(
        spaces.observeMembers(spaceId).decorating("Loading the members of $spaceId", emptyList()),
        spaces.observeSpaces().decorating("Loading the spaces", emptyList()),
    ) { members, all ->
        val space = all.firstOrNull { it.id == spaceId }
        Roster(
            names = space?.formerMembers.orEmpty() + members.associate { it.userId to it.displayName },
            members = members,
            permissions = space?.permissions ?: Permissions(),
            archived = space?.archived == true,
        )
    }

    val uiState: StateFlow<ActivityUiState> = combine(
        activity.observeActivity(spaceId, Clock.System.now() - WINDOW)
            .asLoad("Loading the activity of $spaceId", retries),
        roster,
        auth.session,
        undoState,
    ) { load, roster, user, undoing ->
        val today = Clock.System.todayIn(zone)
        val now = Clock.System.now()
        val history = load.valueOrNull.orEmpty().sortedByDescending { it.at }
        val role = roster.members.roleOf(user?.id)
        fun undo(entry: Activity) =
            if (roster.archived) Undo.NotOffered else undoOf(entry, history, now, user?.id, role, roster.permissions)
        // One row per confirmation offers to undo all of it: its newest entry.
        val plans = history.filter { it.planId != null }.distinctBy { it.planId }
            .filter { !roster.archived && planUndoable(it.planId.orEmpty(), spaceId, history, now, user?.id, role, roster.permissions) }
            .associate { it.id to it.planId }
        ActivityUiState(
            loading = load is Load.Loading,
            loadFailed = load is Load.Failed,
            days = history.groupBy { it.at.toLocalDateTime(zone).date }
                .map { (date, day) ->
                    ActivityDay(
                        date, relativeTo(date, today),
                        day.map { it.toEntry(roster.names, user?.id, undo(it), plans[it.id]) },
                    )
                },
            undoing = undoing.writing,
            undoFailed = undoing.failed,
            confirmingPlan = undoing.confirmingPlan,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState(loading = true))

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** Undoes the entry [entryId], if it still offers it. */
    fun undo(entryId: String) {
        val offered = uiState.value.days.flatMap { it.entries }.firstOrNull { it.id == entryId }?.undo == Undo.Available
        if (offered) write("Undoing the entry $entryId") { undoRepository.undo(spaceId, entryId) }
    }

    /** Opens the question before undoing a whole assistant confirmation, which is [planId]'s entries together. */
    fun askUndoPlan(planId: String) {
        undoState.update { it.copy(confirmingPlan = planId, failed = false) }
    }

    fun dismissUndoPlan() {
        undoState.update { it.copy(confirmingPlan = null) }
    }

    fun confirmUndoPlan() {
        val planId = undoState.value.confirmingPlan ?: return
        // The plan may have stopped being undoable while the question was open: an item of it changed, or a day passed.
        if (uiState.value.days.none { day -> day.entries.any { it.undoesPlan == planId } }) {
            undoState.update { it.copy(confirmingPlan = null) }
            return
        }
        write("Undoing the plan $planId") { undoRepository.undoPlan(spaceId, planId) }
    }

    private fun write(what: String, undo: suspend () -> Unit) {
        if (undoState.value.writing) return
        undoState.update { it.copy(writing = true, failed = false) }
        viewModelScope.launch {
            val result = attempt(what, undo)
            undoState.update { it.copy(writing = false, failed = result.isFailure, confirmingPlan = null) }
        }
    }

    private fun relativeTo(date: LocalDate, today: LocalDate): RelativeDay = when (date) {
        today -> RelativeDay.TODAY
        today.minus(DatePeriod(days = 1)) -> RelativeDay.YESTERDAY
        else -> RelativeDay.EARLIER
    }

    private fun Activity.toEntry(names: Map<String, String>, userId: String?, undo: Undo, undoesPlan: String?): ActivityEntry {
        val moment = at.toLocalDateTime(zone)
        return ActivityEntry(
            id = id,
            action = action,
            title = title,
            actor = names[actorId],
            byYou = actorId == userId,
            time = LocalTime(moment.hour, moment.minute),
            byAssistant = byAssistant,
            undo = undo,
            undoesPlan = undoesPlan,
        )
    }

    /** What the user does on the screen: an undo being written, whether the last one failed, the dialog for a plan. */
    private data class UndoState(
        val writing: Boolean = false,
        val failed: Boolean = false,
        val confirmingPlan: String? = null,
    )

    private companion object {
        val WINDOW = 30.days
    }
}
