package com.orbit.app.feature.spacehome.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.asLoad
import com.orbit.app.core.Load
import com.orbit.app.core.decorating
import com.orbit.app.core.firstOfMonth
import com.orbit.app.core.today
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
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.domain.usecase.occurrencesBetween
import com.orbit.app.feature.item.faces
import com.orbit.app.feature.spacehome.filterFaces
import com.orbit.app.feature.spacehome.items.toSpaceItem
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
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

/** The Calendar destination of a space: the month or the list, and the day picked in the month. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceCalendarViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    /** What the user picked: the view, the month, the day and the filters. [uiState] puts the items under it. */
    private val form = MutableStateFlow(SpaceCalendarUiState())
    private val retries = Channel<Unit>(Channel.CONFLATED)

    // Members only decorate the rows: a slow or failed read must not hide the items.
    private val members = flow { emitAll(spaces.observeMembers(spaceId)) }
        .decorating("Loading assignees for the calendar of $spaceId", emptyList())

    // Who "Mine" is in the filters.
    private val userId = auth.session.map { it?.id }

    // One query covers both the agenda's week and the month shown.
    private val loaded = form.map { it.month }.distinctUntilChanged()
        .flatMapLatest { first -> items.observeAgenda(spaceId, maxOf(endOfWeek(today()), first.lastOfMonth())) }
        .asLoad("Loading the calendar of $spaceId", retries)

    // What was completed on a past day decorates the day: a failed read leaves it out rather than hiding the items.
    private val completed: Flow<List<Item>> = combine(
        form.map { it.selected }.distinctUntilChanged().flatMapLatest { day -> completionsOn(day) },
        flow { emitAll(items.observeItems(spaceId)) }
            .decorating("Loading the items completed in $spaceId", emptyList()),
    ) { done, all ->
        val byId = all.associateBy { it.id }
        // Shown checked, even when a recurring item went on to its next date and is open again.
        done.distinctBy { it.itemId }.mapNotNull { completion ->
            byId[completion.itemId]?.copy(status = ItemStatus.Done(completion.completedBy, completion.completedAt))
        }
    }

    val uiState: StateFlow<SpaceCalendarUiState> =
        combine(loaded, form, members, userId, completed) { load, form, members, userId, completed ->
            val faces = members.faces()
            fun row(item: Item) = toSpaceItem(item, faces)
            val open = load.valueOrNull.orEmpty()
                .filter { it.status is ItemStatus.Open && form.filters.selection.matches(it, userId) }
            val today = today()
            val first = form.month
            val last = first.lastOfMonth()
            val day = form.selected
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
            form.copy(
                filters = form.filters.copy(members = members.filterFaces()),
                loading = load == Load.Loading,
                loadFailed = load == Load.Failed,
                today = today,
                marked = monthOccurrences.flatMap { it.modules.schedule?.daysBetween(first, last).orEmpty() }.toSet(),
                selectedItems = selectedItems,
                overdue = overdue,
                days = days,
                completed = completed.filter { form.filters.selection.matches(it, userId) }
                    .map { CalendarOccurrence(row(it), day) },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceCalendarUiState(loading = true))

    fun selectMemberFilter(member: MemberFilter) = form.update { it.copy(filters = it.filters.selectMember(member)) }

    fun selectKind(kind: ItemKindFilter) = form.update { it.copy(filters = it.filters.selectKind(kind)) }

    fun openFilters() = form.update { it.copy(filters = it.filters.copy(open = true)) }

    fun dismissFilters() = form.update { it.copy(filters = it.filters.copy(open = false)) }

    fun selectView(view: CalendarView) = form.update { it.copy(view = view) }

    fun selectDay(day: LocalDate) = form.update { it.copy(selected = day) }

    fun previousMonth() = showMonth(form.value.month.minus(1, DateTimeUnit.MONTH))

    fun nextMonth() = showMonth(form.value.month.plus(1, DateTimeUnit.MONTH))

    /** Back to the current month, with today picked. */
    fun goToToday() = showMonth(today().firstOfMonth())

    /** The completions made on [day], when it is in the past: today and what comes have none to show. */
    private fun completionsOn(day: LocalDate): Flow<List<Completion>> {
        if (day >= today()) return flowOf(emptyList())
        val zone = TimeZone.currentSystemDefault()
        val end = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        return flow { emitAll(items.observeRecentCompletions(spaceId, day.atStartOfDayIn(zone))) }
            .map { all -> all.filter { !it.reopened && it.completedAt < end } }
            .decorating("Loading what was completed on $day in $spaceId", emptyList())
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** Picks today in its own month, the 1st in any other. */
    private fun showMonth(first: LocalDate) {
        val today = today()
        form.update { it.copy(month = first, selected = if (today.firstOfMonth() == first) today else first) }
    }
}

private fun LocalDate.lastOfMonth() = firstOfMonth().plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

/** The days the schedule covers between [first] and [last]. */
private fun Schedule.daysBetween(first: LocalDate, last: LocalDate): List<LocalDate> {
    val from = maxOf(date, first)
    val to = minOf(deadline, last)
    return if (from > to) emptyList() else List(from.daysUntil(to) + 1) { from.plus(it, DateTimeUnit.DAY) }
}
