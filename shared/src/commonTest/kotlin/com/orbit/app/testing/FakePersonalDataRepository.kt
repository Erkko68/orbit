package com.orbit.app.testing

import com.orbit.app.domain.repository.ExportCategory
import com.orbit.app.domain.repository.PersonalDataRepository
import kotlinx.coroutines.CompletableDeferred

internal class FakePersonalDataRepository : PersonalDataRepository {
    val requests = mutableListOf<Set<ExportCategory>>()
    var contents = "{\"schemaVersion\":1}"
    var failure: Exception? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun export(categories: Set<ExportCategory>): String {
        requests += categories
        gate?.await()
        failure?.let { throw it }
        return contents
    }
}
