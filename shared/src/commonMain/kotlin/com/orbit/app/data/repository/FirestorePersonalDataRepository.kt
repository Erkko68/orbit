package com.orbit.app.data.repository

import com.orbit.app.data.mapper.ExportSource
import com.orbit.app.data.mapper.ModulesDocument
import com.orbit.app.data.mapper.personalDataJson
import com.orbit.app.domain.model.User
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExportCategory
import com.orbit.app.domain.repository.PersonalDataRepository
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import dev.gitlive.firebase.firestore.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Instant

/** One-shot server reads: offline caches and ten-entry history queries cannot prove a complete export. */
class FirestorePersonalDataRepository(
    private val auth: AuthRepository,
    private val firestore: FirebaseFirestore,
) : PersonalDataRepository {
    override suspend fun export(categories: Set<ExportCategory>): String = withContext(Dispatchers.Default) {
        require(categories.isNotEmpty())
        val user = auth.requireUser()
        val profile = if (ExportCategory.PROFILE in categories) profile(user) else null
        val selected = categories - ExportCategory.PROFILE
        val records = selected.associateWith { mutableListOf<JsonObject>() }
        if (selected.isNotEmpty()) {
            val spaces = firestore.collection(SPACES).where { "memberIds" contains user.id }.get(Source.SERVER)
            for (space in spaces.documents.sortedBy { it.id }) {
                for (category in selected) records.getValue(category).addAll(readCategory(space, user.id, category))
            }
        }
        check(auth.requireUser().id == user.id) { "Account changed during export" }
        personalDataJson(
            ExportSource(
                user.id, Clock.System.now().toString(), profile,
                records[ExportCategory.MEMBERSHIPS].orEmpty(),
                records[ExportCategory.ITEMS].orEmpty(),
                records[ExportCategory.COMPLETIONS].orEmpty(),
                records[ExportCategory.EXPENSES].orEmpty(),
            ),
            categories,
        )
    }

    private suspend fun profile(user: User): JsonObject {
        val document = firestore.collection(USERS).document(user.id).get(Source.SERVER)
        check(document.exists) { "Profile no longer exists" }
        return buildJsonObject {
            put("id", user.id)
            put("email", user.email?.let { Json.encodeToJsonElement(it) } ?: JsonNull)
            document.text(this, "displayName", "photoUrl", "language", "timeZone")
            document.time(this, "createdAt", "aiConsentAt")
        }
    }

    private suspend fun readCategory(
        space: DocumentSnapshot,
        userId: String,
        category: ExportCategory
    ): List<JsonObject> {
        val reference = firestore.collection(SPACES).document(space.id)
        val documents = when (category) {
            ExportCategory.MEMBERSHIPS -> {
                val member = reference.collection(MEMBERS).document(userId).get(Source.SERVER)
                check(member.exists) { "Membership no longer exists" }
                listOf(member)
            }

            ExportCategory.ITEMS -> reference.collection(ITEMS).where { "createdBy" equalTo userId }
                .get(Source.SERVER).documents

            ExportCategory.COMPLETIONS -> reference.collection(COMPLETIONS).where { COMPLETED_BY equalTo userId }
                .get(Source.SERVER).documents
            // split is a map: read the accessible ledger and select involvement at the JSON boundary.
            ExportCategory.EXPENSES -> reference.collection(EXPENSES).get(Source.SERVER).documents
            ExportCategory.PROFILE -> error("The profile is not a space record")
        }
        return documents.sortedBy { it.id }.map { document ->
            buildJsonObject {
                put("id", document.id)
                put("spaceId", space.id)
                put("spaceName", space.get<String>("name"))
                put("currency", space.get<String?>("currency") ?: "EUR")
                when (category) {
                    ExportCategory.MEMBERSHIPS -> document.membershipFields(this)
                    ExportCategory.ITEMS -> document.itemFields(this)
                    ExportCategory.COMPLETIONS -> document.completionFields(this)
                    ExportCategory.EXPENSES -> document.expenseFields(this)
                    ExportCategory.PROFILE -> error("The profile is not a space record")
                }
            }
        }
    }
}

private fun DocumentSnapshot.membershipFields(builder: JsonObjectBuilder) {
    text(builder, "role", "displayName", "photoUrl", "invitationCode", "awayFrom", "awayUntil")
    time(builder, "joinedAt")
    // The member's own notification choices (#103), when they made any.
    get<Boolean?>("notifyChanges")?.let { builder.put("notifyChanges", it) }
    get<Boolean?>("notifyAssignments")?.let { builder.put("notifyAssignments", it) }
}

private fun DocumentSnapshot.itemFields(builder: JsonObjectBuilder) {
    text(builder, "title", "description", "details", STATUS, "createdBy", COMPLETED_BY, COST_EXPENSE_ID)
    time(builder, "createdAt", "completedAt")
    builder.put(MODULES, Json.encodeToJsonElement(get<ModulesDocument?>(MODULES) ?: ModulesDocument()))
    get<Boolean?>(EFFORT_RECORDED)?.let { builder.put(EFFORT_RECORDED, it) }
}

private fun DocumentSnapshot.completionFields(builder: JsonObjectBuilder) {
    text(builder, "itemId", COMPLETED_BY, "action")
    time(builder, "completedAt")
    get<Int?>("effortMinutes")?.let { builder.put("effortMinutes", it) }
    get<Boolean?>("effortCredited")?.let { builder.put("effortCredited", it) }
}

private fun DocumentSnapshot.expenseFields(builder: JsonObjectBuilder) {
    text(builder, "title", "paidBy", "date", "createdBy", "kind", "itemId")
    time(builder, "createdAt")
    builder.put("split", Json.encodeToJsonElement(get<Map<String, Long>>("split")))
    get<Map<String, Boolean>?>(CUSTOM_ALLOCATION)?.let { builder.put(CUSTOM_ALLOCATION, Json.encodeToJsonElement(it)) }
}

/** Nullable reads preserve absent legacy fields; decoding errors must propagate rather than silently omit data. */
private fun DocumentSnapshot.text(builder: JsonObjectBuilder, vararg names: String) {
    names.forEach { name -> get<String?>(name)?.let { builder.put(name, it) } }
}

private fun DocumentSnapshot.time(builder: JsonObjectBuilder, vararg names: String) {
    names.forEach { name ->
        get<Timestamp?>(name)?.let {
            builder.put(
                name,
                Instant.fromEpochSeconds(it.seconds, it.nanoseconds).toString()
            )
        }
    }
}
