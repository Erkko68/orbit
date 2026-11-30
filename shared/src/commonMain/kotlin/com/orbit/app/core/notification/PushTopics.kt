package com.orbit.app.core.notification

/**
 * The FCM topics this phone receives pushes on (ADR 0019). Fire and forget: the platform queues each change and
 * retries it, offline too. iOS has no push without an APNs key, so there it does nothing.
 */
interface PushTopics {
    fun subscribe(topic: String)

    fun unsubscribe(topic: String)

    /** Drops this phone's push token, and every topic with it. */
    fun forget()
}
