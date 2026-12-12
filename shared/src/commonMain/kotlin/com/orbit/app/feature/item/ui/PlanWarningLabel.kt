package com.orbit.app.feature.item.ui

import androidx.compose.runtime.Composable
import com.orbit.app.core.dateLabel
import com.orbit.app.domain.usecase.PlanWarning
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.sanity_duplicate
import orbit.shared.generated.resources.sanity_nobody_available
import orbit.shared.generated.resources.sanity_overloaded
import orbit.shared.generated.resources.sanity_reminder_after_date
import org.jetbrains.compose.resources.stringResource

/** Shared advisory wording on the plan board and the manual item form. */
@Composable
internal fun PlanWarning.label(memberNames: Map<String, String>): String = when (this) {
    PlanWarning.Duplicate -> stringResource(Res.string.sanity_duplicate)
    PlanWarning.NobodyAvailable -> stringResource(Res.string.sanity_nobody_available)
    PlanWarning.ReminderAfterDate -> stringResource(Res.string.sanity_reminder_after_date)
    is PlanWarning.Overloaded -> stringResource(
        Res.string.sanity_overloaded, memberNames[memberId] ?: memberId, dateLabel(weekStart),
    )
}
