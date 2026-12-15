package com.orbit.app.feature.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.decorating
import com.orbit.app.core.membersOrYou
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.today
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.PlanReview
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.checkPlan
import com.orbit.app.feature.assistant.dictation.DictatedText
import com.orbit.app.feature.item.faces
import com.orbit.app.feature.planreview.ProposalRow
import com.orbit.app.feature.planreview.asItem
import com.orbit.app.feature.spacehome.items.toSpaceItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The longest message the assistant server takes, and how many of the latest ones a follow-up brings. */
private const val MAX_LENGTH = 300
private const val MAX_LINES = 30

/**
 * What the user's first message in a plan answers: the server's own first question, which the screen already asks in the
 * user's language, so it is not fetched.
 */
private val OPENER = InterviewQuestion("q1", "What do you want to organise?", emptyList(), multiSelect = false, freeText = true)

/**
 * The assistant as one conversation, about [spaceId], or a new space when it is empty. A message is a line to add (#93)
 * or, while planning, the answer to the assistant's question, with chips, words or both. Either ends in a plan inside
 * the chat, and writing on changes it (#88): the assistant gets the plan as it stands and what was said. The user
 * leaves out what they do not want and saves the rest with [plans]; nothing is written before. A removal request ends
 * in a proposal to delete items instead (#89). The words can be dictated: they go after what was already written. The
 * chat is in memory only, and is gone with the screen's navigation entry.
 */
class AssistantViewModel(
    private val spaceId: String,
    private val assistant: AssistantRepository,
    private val plans: PlanRepository,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    private val auth: AuthRepository,
) : ViewModel() {
    private val state = MutableStateFlow(AssistantUiState(planning = spaceId.isEmpty()))

    // These decorate the plan and check it (#378). Unread, the plan has no checks and can still be saved.
    private val members = flow { emitAll(spaces.membersOrYou(spaceId, auth)) }
        .map<List<Member>, List<Member>?> { it }.decorating("Loading the members of $spaceId", null)
    private val existing = flow { emitAll(if (spaceId.isEmpty()) flowOf(emptyList()) else items.observeItems(spaceId)) }
        .map<List<Item>, List<Item>?> { it }.decorating("Loading the items of $spaceId", null)

    init {
        // Part of the chat's own state, as sending checks it. Unreadable, the profile counts as not accepted: asking
        // again is the safe side.
        viewModelScope.launch {
            auth.session.map { it?.aiConsent == true }.orOnFailure("Reading the AI consent", false)
                .collect { consented -> state.update { it.copy(consented = consented, consentKnown = true) } }
        }
    }

    val uiState: StateFlow<AssistantUiState> = combine(
        state, members, existing, spaces.observeSpaces().decorating("Loading the spaces", emptyList()),
    ) { chat, members, existing, all ->
        val plan = chat.plan?.plan
        val faces = members.orEmpty().faces()
        val warnings = if (plan != null && members != null && existing != null && chat.plan?.saved == false) {
            checkPlan(plan.accepted, existing, members)
        } else {
            emptyMap()
        }
        chat.copy(
            rows = plan?.accepted.orEmpty().map {
                ProposalRow(toSpaceItem(it.asItem(), faces), it.accepted, it.change, warnings[it.id].orEmpty())
            },
            memberNames = members.orEmpty().associate { it.userId to it.displayName },
            checksFailed = members == null || existing == null,
            spaceName = plan?.space?.name ?: all.firstOrNull { it.id == spaceId }?.name,
            today = today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), state.value)

    private var answers: List<InterviewAnswer> = emptyList()

    /** The questions of [answers], in the same order: Back returns to the last one. */
    private var asked: List<InterviewQuestion> = emptyList()

    private val dictated = DictatedText()

    /** What was last asked of the assistant, to ask it again after a failure, and the call under way. */
    private var request: suspend () -> Unit = {}
    private var job: Job? = null

    /** Accepts the notice the page shows until then, which turns the assistant on for the account (#112). */
    fun acceptConsent() {
        if (state.value.accepting) return
        state.update { it.copy(accepting = true, acceptFailed = false) }
        viewModelScope.launch {
            val saved = attempt("Accepting the AI consent") { auth.acceptAiConsent() }.isSuccess
            state.update { it.copy(accepting = false, acceptFailed = !saved) }
        }
    }

    /** The assistant will ask what it needs, then propose a plan. */
    fun startPlanning() = state.update { it.copy(planning = true) }

    /** Forgets the conversation and starts again. */
    fun stop() {
        if (state.value.saving || state.value.deleting) return
        job?.cancel()
        forgetAnswers()
        dictated.typed("")
        state.update {
            AssistantUiState(consented = it.consented, consentKnown = it.consentKnown, planning = spaceId.isEmpty())
        }
    }

    fun select(option: String) = state.update { current ->
        val question = current.question ?: return@update current
        val selected = when {
            option in current.selected -> current.selected - option
            question.multiSelect -> current.selected + option
            else -> setOf(option)
        }
        current.copy(selected = selected)
    }

    /** The user typed or deleted: while dictating, only what is heard after this goes after it. */
    fun onTextChange(text: String) {
        dictated.typed(text)
        state.update { it.copy(text = text.take(MAX_LENGTH)) }
    }

    fun onDictationStart() {
        dictated.start(state.value.text)
    }

    fun onDictation(heard: String) {
        state.update { it.copy(text = dictated.heard(heard).take(MAX_LENGTH)) }
    }

    /** Sends what is written or picked: an answer, a change to the plan shown, or something to add. */
    fun send() {
        val current = state.value
        if (!current.canSend) return
        val text = current.text.trim()
        val question = current.question
        val plan = current.plan?.takeUnless { it.saved }?.plan?.takeIf { it.accepted.isNotEmpty() }
        when {
            question != null -> answer(question, InterviewAnswer(question.id, question.text, current.selected, text))
            // Without a space there is nothing to add to: with no plan left to change, it starts over.
            current.planning || (plan == null && spaceId.isEmpty()) ->
                answer(OPENER, InterviewAnswer(OPENER.id, OPENER.text, emptySet(), text))

            else -> {
                val before = current.messages.map { ChatLine(it.mine, it.text.take(MAX_LENGTH)) }
                    .filter { it.text.isNotBlank() }.takeLast(MAX_LINES)
                say(ChatMessage(text, mine = true))
                ask { if (plan == null) quickAdd(text, before) else adjust(plan, text, before) }
            }
        }
    }

    /** Leaves the question unanswered and moves on (#74). */
    fun skip() {
        val question = state.value.question ?: return
        if (!state.value.canAct) return
        answer(question, InterviewAnswer(question.id, question.text, emptySet(), ""))
    }

    /** Answers with what the assistant suggested, and shows it as the answer (#74). */
    fun decide() {
        val question = state.value.question ?: return
        val suggestion = question.suggestion ?: return
        if (!state.value.canAct) return
        val chosen = suggestion in question.options
        val answer = InterviewAnswer(
            question.id, question.text,
            selected = if (chosen) setOf(suggestion) else emptySet(),
            text = if (chosen) "" else suggestion,
            decided = true,
        )
        answer(question, answer)
    }

    /** Returns to the previous question, with its answer as it was, so it can be changed (#74). */
    fun back() {
        if (!state.value.canGoBack) return
        val previous = asked.last()
        val answer = answers.last()
        asked = asked.dropLast(1)
        answers = answers.dropLast(1)
        dictated.typed("")
        state.update { chat ->
            chat.copy(
                messages = chat.messages.dropLastWhile { !it.mine }.dropLast(1),
                question = previous.takeUnless { it === OPENER },
                selected = answer.selected,
                text = answer.text,
                answered = answers.size,
                error = null,
            )
        }
    }

    private fun answer(question: InterviewQuestion, answer: InterviewAnswer) {
        asked = asked + question
        answers = answers + answer
        val said = (question.options.filter { it in answer.selected } + answer.text).filter(String::isNotEmpty)
        say(ChatMessage(said.joinToString(", "), mine = true, decided = answer.decided))
        state.update { it.copy(planning = true, question = null, selected = emptySet(), answered = answers.size) }
        ask(::nextStep)
    }

    /** The user's [message] goes in the chat and the composer is empty for the next one. */
    private fun say(message: ChatMessage) {
        dictated.typed("")
        state.update { it.copy(messages = it.messages + message, text = "") }
    }

    private fun ask(next: suspend () -> Unit) {
        request = next
        state.update { it.copy(loading = true, error = null, quotaResetsOn = null) }
        job = viewModelScope.launch {
            attempt("Asking the assistant") { next() }.onFailure { failure ->
                val (error, resetsOn) = failure.asAssistantFailure()
                state.update { it.copy(error = error, quotaResetsOn = resetsOn) }
            }
            state.update { it.copy(loading = false) }
        }
    }

    /** Asks again after a failure that asking again can fix. */
    fun retry() {
        if (state.value.canRetry) ask(request)
    }

    private suspend fun nextStep() {
        when (val step = assistant.nextStep(spaceId, answers)) {
            is InterviewStep.Ask -> state.update {
                it.copy(messages = it.messages + ChatMessage(step.question.text, mine = false), question = step.question)
            }

            is InterviewStep.PlanReady -> {
                forgetAnswers()
                propose(PlanReview.of(step.plan).acceptAll(), reply = "")
            }

            is InterviewStep.RemovalReady -> state.update { chat ->
                chat.copy(removal = step.removals.map { RemovalRow(it.itemId, it.title, it.reason) })
            }
        }
    }

    private suspend fun quickAdd(text: String, before: List<ChatLine>) {
        val found = assistant.quickAdd(spaceId, text, before)
        propose(PlanReview.of(Plan(space = null, items = found)).acceptAll(), reply = "")
    }

    private suspend fun adjust(plan: PlanReview, text: String, before: List<ChatLine>) {
        val adjusted = assistant.adjustPlan(spaceId, plan.accepted, text, before)
        propose(plan.adjust(adjusted.proposals), adjusted.reply.orEmpty())
    }

    /** The plan goes in the chat, and is the one to save and talk about from now on. */
    private fun propose(plan: PlanReview, reply: String) = state.update {
        it.copy(
            messages = it.messages + ChatMessage(reply, mine = false, plan = plan),
            planning = false, answered = 0, openRow = null, saveFailed = false,
        )
    }

    private fun forgetAnswers() {
        asked = emptyList()
        answers = emptyList()
    }

    /** Opens the plan's row, closing the one that was open, or closes it. */
    fun toggleRow(id: String) = state.update { chat -> chat.copy(openRow = id.takeIf { it != chat.openRow }) }

    /** Takes a proposal out of what saving writes. */
    fun leaveOut(id: String) = changePlan { it.accept(id, false) }

    /** Puts back everything that was left out. */
    fun restore() = changePlan { it.acceptAll() }

    private fun changePlan(change: (PlanReview) -> PlanReview) {
        if (state.value.saving || state.value.loading) return
        updatePlan { it.copy(plan = it.plan?.let(change)) }
    }

    /** Changes the message of the newest plan, unless it is already saved. */
    private fun updatePlan(change: (ChatMessage) -> ChatMessage) = state.update { chat ->
        val newest = chat.plan?.takeUnless { it.saved } ?: return@update chat
        chat.copy(messages = chat.messages.map { if (it === newest) change(it) else it }, openRow = null)
    }

    /** Writes the newest plan without what was left out, and the new space if it makes one, all at once. */
    fun save() {
        val current = state.value
        val plan = current.plan?.takeUnless { it.saved }?.plan ?: return
        if (plan.accepted.isEmpty() || current.saving || current.loading) return
        state.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            attempt("Saving the assistant's plan") { plans.confirm(spaceId, plan) }
                .onSuccess { id ->
                    updatePlan { it.copy(saved = true) }
                    state.update { it.copy(saving = false, savedSpaceId = id) }
                }
                .onFailure { state.update { it.copy(saving = false, saveFailed = true) } }
        }
    }

    /** Ticks or unticks a proposed removal: an unticked item stays. */
    fun toggleRemoval(itemId: String) = state.update { current ->
        val rows = current.removal ?: return@update current
        current.copy(
            removal = rows.map { if (it.itemId == itemId) it.copy(ticked = !it.ticked) else it },
            deleteFailed = false,
        )
    }

    /** Nothing is deleted: back to the request, as it was written, so it can be put another way. */
    fun dismissRemoval() {
        if (state.value.removal == null || state.value.deleting) return
        state.update { it.copy(removal = null, deleteFailed = false) }
        back()
    }

    /** Deletes the ticked items, all in one batch, and the conversation is over. */
    fun confirmRemoval() {
        val current = state.value
        if (!current.canDelete) return
        val ids = current.removal.orEmpty().filter { it.ticked }.map { it.itemId }
        state.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            val deleted = attempt("Deleting what the assistant proposed") { items.deleteProposed(spaceId, ids) }.isSuccess
            state.update { it.copy(deleting = false, deleteFailed = !deleted) }
            if (deleted) stop()
        }
    }
}
