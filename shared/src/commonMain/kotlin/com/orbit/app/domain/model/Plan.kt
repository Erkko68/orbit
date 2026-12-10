package com.orbit.app.domain.model

/**
 * What the assistant proposes at the end of an interview (#64): the new [space] when the interview was for one, and
 * the [items] to add. Only proposals that pass the same checks as manual input get here (#65), and nothing is saved
 * until the user confirms it (#76).
 */
data class Plan(val space: SpaceProposal?, val items: List<NewItem>)

/** A new space: its [name] and [accent], an index into the space colours as a [Space] stores it. */
data class SpaceProposal(val name: String, val accent: Int)

/** How many accents a space may take: the entries of `OrbitTheme.colors.spaceAccents`. */
const val SPACE_ACCENT_COUNT = 6

/**
 * One item of a [Plan] under review (#75): what it would create, whether the user accepted it yet, and how the last
 * adjustment (#88) changed it, if it did.
 */
data class Proposal(
    val id: String,
    val item: NewItem,
    val accepted: Boolean = false,
    val change: ProposalChange? = null,
)

/**
 * What the user's last request for a change (#88) did to a proposal. A removed one stays on the board, unaccepted,
 * until the next adjustment: accepting it keeps it after all.
 */
enum class ProposalChange { ADDED, CHANGED, REMOVED }

/**
 * A proposal of the adjusted plan (#88): the [item], and the id of the proposal it keeps or changes, or null for a new
 * one. A proposal kept as it was has the same item.
 */
data class AdjustedProposal(val replaces: String?, val item: NewItem)

/**
 * A [Plan] while the user goes through it: each proposal accepted, edited or removed. Nothing here is written: only
 * confirming it saves the accepted ones (#76).
 */
data class PlanReview(
    val space: SpaceProposal?,
    val proposals: List<Proposal>,
    /** How many proposals were ever made, so a new one gets an id no other had. */
    private val made: Int = proposals.size,
) {
    val accepted: List<Proposal> get() = proposals.filter { it.accepted }

    /** What the plan holds now: every proposal but the removed ones the user did not keep. */
    val current: List<Proposal> get() = proposals.filterNot { it.change == ProposalChange.REMOVED && !it.accepted }

    fun accept(id: String, accepted: Boolean) = copy(
        proposals = proposals.map { if (it.id == id) it.copy(accepted = accepted) else it },
    )

    /** Accepts every proposal but the removed ones: keeping those is one at a time. */
    fun acceptAll() = copy(
        proposals = proposals.map { if (it.change == ProposalChange.REMOVED) it else it.copy(accepted = true) },
    )

    /**
     * The plan after the user asked for a change (#88): the [adjusted] proposals in their order, each marked added or
     * changed, and the [current] ones it left out after them, marked removed. A changed one waits for the user to
     * accept it again; one kept as it was keeps its acceptance. An id named twice counts once.
     */
    fun adjust(adjusted: List<AdjustedProposal>): PlanReview {
        val before = current.associateBy { it.id }
        val kept = mutableSetOf<String>()
        var next = made
        val proposals = adjusted.map { proposal ->
            val old = proposal.replaces?.takeIf(kept::add)?.let(before::get)
            when {
                old == null -> Proposal("proposal-${next++}", proposal.item, change = ProposalChange.ADDED)
                old.item == proposal.item -> old.copy(change = null)
                else -> old.copy(item = proposal.item, accepted = false, change = ProposalChange.CHANGED)
            }
        }
        val removed = before.values.filter { it.id !in kept }
            .map { it.copy(accepted = false, change = ProposalChange.REMOVED) }
        return copy(proposals = proposals + removed, made = next)
    }

    /** The user edited it: the edit is what they want, so it counts as accepted. */
    fun edit(id: String, item: NewItem) = copy(
        proposals = proposals.map { if (it.id == id) it.copy(item = item, accepted = true) else it },
    )

    fun remove(id: String) = copy(proposals = proposals.filterNot { it.id == id })

    companion object {
        fun of(plan: Plan) =
            PlanReview(plan.space, plan.items.mapIndexed { index, item -> Proposal("proposal-$index", item) })
    }
}
