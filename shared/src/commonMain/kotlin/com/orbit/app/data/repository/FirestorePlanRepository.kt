package com.orbit.app.data.repository

import com.orbit.app.core.deviceCurrency
import com.orbit.app.data.mapper.activityDocument
import com.orbit.app.data.mapper.itemDocument
import com.orbit.app.data.mapper.ownerMemberDocument
import com.orbit.app.data.mapper.spaceDocument
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.PlanReview
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.PlanRepository
import dev.gitlive.firebase.firestore.FirebaseFirestore

/**
 * One batch: the new space with the user as owner, as [FirestoreSpaceRepository.createSpace] writes it, every accepted
 * item, and for each its entry in the activity history (#83), marked as the assistant's and sharing one plan id so
 * the whole plan can be undone (#84). The rules check an item against the space as the batch leaves it, so a new
 * space's items pass.
 */
class FirestorePlanRepository(
    private val auth: AuthRepository,
    private val firestore: FirebaseFirestore,
    private val push: ItemChangePush,
) : PlanRepository {
    override suspend fun confirm(spaceId: String, plan: PlanReview): String {
        val user = auth.requireUser()
        val batch = firestore.batch()
        val space = if (spaceId.isNotEmpty()) {
            firestore.collection(SPACES).document(spaceId)
        } else {
            val proposed = checkNotNull(plan.space) { "A plan for a new space proposes one" }
            firestore.collection(SPACES).document.also {
                batch.set(it, spaceDocument(proposed.name, proposed.accent, deviceCurrency(), user.id))
                batch.set(it.collection(MEMBERS).document(user.id), ownerMemberDocument(user.displayName, user.photoUrl))
            }
        }
        // A plan that creates its space takes the space's id, so undo knows not to empty the space (ADR 0021).
        val planId = if (spaceId.isEmpty()) space.id else space.collection(ACTIVITY).document.id
        val changes = plan.accepted.map { proposal ->
            val item = space.collection(ITEMS).document
            batch.set(item, itemDocument(space.id, proposal.item, user.id)) { encodeDefaults = false }
            batch.logActivity(
                firestore, space.id,
                activityDocument(
                    user.id, ActivityAction.CREATE, ActivityTarget.ITEM, item.id, proposal.item.title, planId = planId,
                ),
            )
            assignmentPushChange(item.id, null, proposal.item.modules.assignment)
        }
        push.writePushed("Plan for space ${space.id}", space.id, changes) { batch.commit() }
        return space.id
    }
}
