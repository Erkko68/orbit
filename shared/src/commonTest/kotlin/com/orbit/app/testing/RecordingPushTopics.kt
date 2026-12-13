package com.orbit.app.testing

import com.orbit.app.core.notification.PushTopics

/** Keeps the topics this phone would receive, and counts how often the token was dropped. */
class RecordingPushTopics(override val canReceive: Boolean = true) : PushTopics {
    val subscribed = mutableSetOf<String>()
    var forgotten = 0
        private set

    override fun subscribe(topic: String) {
        subscribed += topic
    }

    override fun unsubscribe(topic: String) {
        subscribed -= topic
    }

    override fun forget() {
        forgotten++
        subscribed.clear()
    }
}
