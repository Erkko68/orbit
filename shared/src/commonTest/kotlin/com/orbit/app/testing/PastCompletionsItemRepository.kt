package com.orbit.app.testing

import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.repository.ItemRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

/**
 * An [ItemRepository] that works as [base] but whose completions are [done], on the days the test chooses: the
 * in-memory one stamps them with the time they were made.
 */
internal class PastCompletionsItemRepository(
    private val base: ItemRepository,
    private val done: List<Completion>,
) : ItemRepository by base {
    override fun observeRecentCompletions(spaceId: String, since: Instant): Flow<List<Completion>> =
        flowOf(done.filter { it.completedAt >= since })
}
