package com.orbit.app.core.notification

/** No push on iOS without an APNs key (ADR 0019): reminders catch up when the app opens. */
class IosPushTopics : PushTopics {
    override val canReceive = false

    override fun subscribe(topic: String) = Unit

    override fun unsubscribe(topic: String) = Unit

    override fun forget() = Unit
}
