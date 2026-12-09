package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment

/** Only members who gain responsibility, not existing assignees or the rest of a rotation's order. */
fun newAssignees(before: Assignment?, after: Assignment?): Set<String> =
    after?.assigneeIds.orEmpty() - before?.assigneeIds.orEmpty()
