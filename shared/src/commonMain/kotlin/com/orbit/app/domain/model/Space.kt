package com.orbit.app.domain.model

/** [accent] is an index into `OrbitTheme.colors.spaceAccents`, not a colour value. */
data class Space(
    val id: String,
    val name: String,
    val accent: Int,
    val memberIds: List<String>,
    /** The names of those who left, by uid. Their member documents are gone, but their balances are not (#56). */
    val formerMembers: Map<String, String> = emptyMap(),
    /** ISO 4217 code: every amount in the space is in its minor unit. */
    val currency: String = DEFAULT_CURRENCY,
    /** What the owner and admins let its members do (ADR 0022). */
    val permissions: Permissions = Permissions(),
    val archived: Boolean = false,
)
