package com.orbit.app.core.notification

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Receives the item changes other members push (ADR 0019), with the app open or closed. */
class OrbitMessagingService : FirebaseMessagingService(), KoinComponent {
    private val changes: ReceivedChanges by inject()

    /** Called on FCM's own background thread, which keeps the app awake until this returns. */
    override fun onMessageReceived(message: RemoteMessage) = runBlocking { changes.handle(message.data) }

    /** A new token starts with no topics: [SpaceTopicSync] subscribes them again when the app next opens. */
    override fun onNewToken(token: String) = Unit
}
