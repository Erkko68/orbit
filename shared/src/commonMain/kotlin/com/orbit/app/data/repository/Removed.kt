package com.orbit.app.data.repository

import com.orbit.app.data.mapper.ModulesDocument
import com.orbit.app.data.mapper.moduleKey
import com.orbit.app.domain.model.ModuleType
import dev.gitlive.firebase.firestore.DocumentSnapshot

/*
 * What an entry of the activity history keeps of a document a delete takes away (#83), so undo (#84) can put it back.
 * Shared by the repositories that delete and by the one that undoes a creation, which deletes too.
 */

/** Every field of an item a delete takes away that undo needs to put the item back. Only `createdAt` is the server's. */
internal fun DocumentSnapshot.removedItem(): Map<String, String> = listOf(
    previous<String>("title"),
    previous<String>("description"),
    previous<String>("details"),
    previous<String>(STATUS),
    previous<String>("createdBy"),
    previous<String>(COMPLETED_BY),
    MODULES to activityJson.encodeToString(ModulesDocument.serializer(), modulesDocument()),
    previous<String>(COST_EXPENSE_ID),
    previous<Boolean>(EFFORT_RECORDED),
).filterNot { it.second == "null" }.toMap()

/** Every field of an expense a delete takes away that undo needs to put the expense back. */
internal fun DocumentSnapshot.removedExpense(): Map<String, String> = listOf(
    previous<String>("title"),
    previous<String>("paidBy"),
    previous<Map<String, Long>>("split"),
    previous<String>("date"),
    previous<String>("createdBy"),
    previous<String>("kind"),
    previous<String>("itemId"),
    previous<Map<String, Boolean>>(CUSTOM_ALLOCATION),
).filterNot { it.second == "null" }.toMap()

/** Read module by module, so one this build cannot read is left out instead of losing them all. */
internal fun DocumentSnapshot.modulesDocument() = ModulesDocument(
    schedule = field("$MODULES.${moduleKey(ModuleType.SCHEDULE)}"),
    recurrence = field("$MODULES.${moduleKey(ModuleType.RECURRENCE)}"),
    assignment = field("$MODULES.${moduleKey(ModuleType.ASSIGNMENT)}"),
    checklist = field("$MODULES.${moduleKey(ModuleType.CHECKLIST)}"),
    reminder = field("$MODULES.${moduleKey(ModuleType.REMINDER)}"),
    cost = field("$MODULES.${moduleKey(ModuleType.COST)}"),
    effort = field("$MODULES.${moduleKey(ModuleType.EFFORT)}"),
)
