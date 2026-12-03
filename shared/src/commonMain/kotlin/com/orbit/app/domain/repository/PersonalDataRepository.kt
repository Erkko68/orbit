package com.orbit.app.domain.repository

/** Independently selectable parts of a personal export. */
enum class ExportCategory { PROFILE, MEMBERSHIPS, ITEMS, COMPLETIONS, EXPENSES }

/** Reads the selected personal data from the server. Throws rather than returning an incomplete file. */
fun interface PersonalDataRepository {
    suspend fun export(categories: Set<ExportCategory>): String
}
