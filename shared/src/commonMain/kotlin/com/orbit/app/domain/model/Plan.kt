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

/** What the user's last request for a change (#88) did to a proposal. */
enum class ProposalChange { ADDED, CHANGED }

/**
 * A proposal of the adjusted plan (#88): the [item], and the id of the proposal it keeps or changes, or null for a new
 * one. A proposal kept as it was has the same item.
 */
data class AdjustedProposal(val replaces: String?, val item: NewItem)

/** The plan after an adjustment (#88): its [proposals], and the assistant's [reply] to the user, when it wrote one. */
data class AdjustedPlan(val proposals: List<AdjustedProposal>, val reply: String?)

/** One message of the conversation so far, the user's ([mine]) or the assistant's, as a follow-up sends it (#385). */
data class ChatLine(val mine: Boolean, val text: String)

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

    fun accept(id: String, accepted: Boolean) = copy(
        proposals = proposals.map { if (it.id == id) it.copy(accepted = accepted) else it },
    )

    fun acceptAll() = copy(proposals = proposals.map { it.copy(accepted = true) })

    /**
     * The plan after the user asked for a change (#88) to its [accepted] proposals: the [adjusted] ones in their order,
     * each marked added or changed, all accepted. What the user or the assistant left out is gone. An id named twice
     * counts once.
     */
    fun adjust(adjusted: List<AdjustedProposal>): PlanReview {
        val before = accepted.associateBy { it.id }
        val kept = mutableSetOf<String>()
        var next = made
        val proposals = adjusted.map { proposal ->
            val old = proposal.replaces?.takeIf(kept::add)?.let(before::get)
            when {
                old == null -> Proposal("proposal-${next++}", proposal.item, accepted = true, change = ProposalChange.ADDED)
                old.item == proposal.item -> old.copy(change = null)
                else -> old.copy(item = proposal.item, change = ProposalChange.CHANGED)
            }
        }
        return copy(proposals = proposals, made = next)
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
