package com.orbit.app.testing

import com.orbit.app.domain.model.Member
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** A decorative member read fails while every other operation still uses the supplied repository. */
internal class FailingMembersSpaceRepository(base: SpaceRepository) : SpaceRepository by base {
    override fun observeMembers(spaceId: String): Flow<List<Member>> = flow { error("members unavailable") }
}
