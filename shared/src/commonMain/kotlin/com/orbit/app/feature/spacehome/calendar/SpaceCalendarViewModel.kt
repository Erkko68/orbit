package com.orbit.app.feature.spacehome.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.asLoad
import com.orbit.app.core.Load
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.agendaOf
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.endOfWeek
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.domain.usecase.occurrencesBetween
import com.orbit.app.feature.spacehome.filterFaces
import com.orbit.app.feature.spacehome.ItemFiltersUiState
import com.orbit.app.feature.spacehome.items.toSpaceItem
import kotlin.time.Clock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.daysUntil
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/** The Calendar destination of a space: the month or the list, and the day picked in the month. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceCalendarViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    private val filters = MutableStateFlow(ItemFiltersUiState())
    private val start = today()
    private val view = MutableStateFlow(CalendarView.MONTH)
    private val month = MutableStateFlow(start.firstOfMonth())
    private val selected = MutableStateFlow(start)
    private val retries = Channel<Unit>(Channel.CONFLATED)

    // Members only decorate the rows: a slow or failed read must not hide the items.
    private val members = flow { emitAll(spaces.observeMembers(spaceId)) }
        .onStart { emit(emptyList()) }
        .orOnFailure("Loading assignees for the calendar of $spaceId", emptyList())

    // Who "Mine" is in the filters.
    private val userId = auth.session.map { it?.id }

    // One query covers both the agenda's week and the month shown.
    private val loaded = month
        .flatMapLatest { first -> items.observeAgenda(spaceId, maxOf(endOfWeek(start), first.lastOfMonth())) }
        .asLoad("Loading the calendar of $spaceId", retries)

    // What was completed on a past day decorates the day: a failed read leaves it out rather than hiding the items.
    private val completed: Flow<List<Item>> = combine(
        selected.flatMapLatest { day -> completionsOn(day) },
        flow { emitAll(items.observeItems(spaceId)) }
            .onStart { emit(emptyList()) }
            .orOnFailure("Loading the items completed in $spaceId", emptyList()),
    ) { done, all ->
        val byId = all.associateBy { it.id }
        // Shown checked, even when a recurring item went on to its next date and is open again.
        done.distinctBy { it.itemId }.mapNotNull { completion ->
            byId[completion.itemId]?.copy(status = ItemStatus.Done(completion.completedBy, completion.completedAt))
        }
    }

    private val picks = combine(view, month, selected) { view, month, selected ->
        SpaceCalendarUiState(view = view, month = month, selected = selected)
    }

    val uiState: StateFlow<SpaceCalendarUiState> =
        combine(
            loaded,
            picks,
            combine(members, userId, filters) { members, userId, filters -> Triple(members, userId, filters) },
            completed,
        ) { load, picks, (members, userId, filters), completed ->
            fun row(item: Item) = toSpaceItem(item, members)
            val open = load.valueOrNull.orEmpty()
                .filter { it.status is ItemStatus.Open && filters.selection.matches(it, userId) }
            val today = today()
            val first = requireNotNull(picks.month)
            val last = first.lastOfMonth()
            val day = requireNotNull(picks.selected)
            val overdueItems =
                open.filter { it.modules.schedule?.deadline?.let { deadline -> deadline < today } == true }
            val agenda = agendaOf(overdueItems + open.flatMap { it.occurrencesBetween(today, endOfWeek(today)) }, today)
            val monthOccurrences = open.flatMap { it.occurrencesBetween(first, last) }
            fun rows(list: List<Item>) = list.map { occurrence ->
                CalendarOccurrence(row(occurrence), requireNotNull(occurrence.modules.schedule).date)
            }

            val selectedItems = rows(
                open.flatMap { it.occurrencesBetween(day, day) }
                    .sortedWith(compareBy({ it.modules.schedule?.date }, { it.modules.schedule?.time })),
            )
            val overdue = rows(agenda.overdue)
            val days = agenda.days.map { CalendarDay(it.date, rows(it.items)) }
            picks.copy(
                filters = filters.copy(members = members.filterFaces()),
                loading = load == Load.Loading,
                loadFailed = load == Load.Failed,
                today = today,
                marked = monthOccurrences.flatMap { it.modules.schedule?.daysBetween(first, last).orEmpty() }.toSet(),
                selectedItems = selectedItems,
                overdue = overdue,
                days = days,
                completed = completed.filter { filters.selection.matches(it, userId) }
                    .map { CalendarOccurrence(row(it), day) },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceCalendarUiState(loading = true))

    fun selectMemberFilter(member: ItemMemberFilter) = filters.update { it.selectMember(member) }

    fun selectKind(kind: ItemKindFilter) = filters.update { it.selectKind(kind) }

    fun openFilters() {
        filters.value = filters.value.copy(open = true)
    }

    fun dismissFilters() {
        filters.value = filters.value.copy(open = false)
    }

    fun selectView(view: CalendarView) {
        this.view.value = view
    }

    fun selectDay(day: LocalDate) {
        selected.value = day
    }

    fun previousMonth() = showMonth(month.value.minus(1, DateTimeUnit.MONTH))

    fun nextMonth() = showMonth(month.value.plus(1, DateTimeUnit.MONTH))

    /** Back to the current month, with today picked. */
    fun goToToday() = showMonth(today().firstOfMonth())

    /** The completions made on [day], when it is in the past: today and what comes have none to show. */
    private fun completionsOn(day: LocalDate): Flow<List<Completion>> {
        if (day >= today()) return flowOf(emptyList())
        val zone = TimeZone.currentSystemDefault()
        val end = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        return flow { emitAll(items.observeRecentCompletions(spaceId, day.atStartOfDayIn(zone))) }
            .map { all -> all.filter { !it.reopened && it.completedAt < end } }
            .onStart { emit(emptyList()) }
            .orOnFailure("Loading what was completed on $day in $spaceId", emptyList())
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** Picks today in its own month, the 1st in any other. */
    private fun showMonth(first: LocalDate) {
        month.value = first
        val today = today()
        selected.value = if (today.firstOfMonth() == first) today else first
    }
}

private fun today() = Clock.System.todayIn(TimeZone.currentSystemDefault())

private fun LocalDate.firstOfMonth() = LocalDate(year, month, 1)

private fun LocalDate.lastOfMonth() = firstOfMonth().plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

/** The days the schedule covers between [first] and [last]. */
private fun Schedule.daysBetween(first: LocalDate, last: LocalDate): List<LocalDate> {
    val from = maxOf(date, first)
    val to = minOf(deadline, last)
    return if (from > to) emptyList() else List(from.daysUntil(to) + 1) { from.plus(it, DateTimeUnit.DAY) }
}
