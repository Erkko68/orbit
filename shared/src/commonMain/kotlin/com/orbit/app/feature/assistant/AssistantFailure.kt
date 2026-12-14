package com.orbit.app.feature.assistant

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Why the assistant did not answer, and the day a spent quota gives it back on this phone's calendar, if the server said. */
internal data class AssistantFailure(val error: AssistantError, val resetsOn: LocalDate?)

/** What the user is told about a failed call to the assistant: anything but a refusal of its own is unknown. */
internal fun Throwable.asAssistantFailure(): AssistantFailure {
    val refusal = this as? AssistantException
    return AssistantFailure(
        error = refusal?.error ?: AssistantError.UNKNOWN,
        resetsOn = refusal?.resetsAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date,
    )
}
