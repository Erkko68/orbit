package com.orbit.app.core.notification

import com.google.firebase.messaging.FirebaseMessaging

/** FCM's topics. FCM keeps each change in its own queue and sends it when it can, so nothing here waits. */
class FirebasePushTopics : PushTopics {
    private val messaging get() = FirebaseMessaging.getInstance()

    override val canReceive = true

    override fun subscribe(topic: String) {
        messaging.subscribeToTopic(topic)
    }

    override fun unsubscribe(topic: String) {
        messaging.unsubscribeFromTopic(topic)
    }

    override fun forget() {
        messaging.deleteToken()
    }
}
