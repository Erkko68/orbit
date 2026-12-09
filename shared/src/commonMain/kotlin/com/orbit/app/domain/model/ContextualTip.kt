package com.orbit.app.domain.model

/** A one-time hint the app shows where a feature first matters. [key] names it in the stored dismissal. */
enum class ContextualTip(val key: String) {
    ROTATION("rotation"),
    ITEM_COST("item_cost"),
    SETTLEMENT("settlement"),
}
