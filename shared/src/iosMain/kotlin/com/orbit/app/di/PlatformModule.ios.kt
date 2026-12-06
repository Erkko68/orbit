package com.orbit.app.di

import com.orbit.app.core.network.Connectivity
import com.orbit.app.core.network.IosConnectivity
import com.orbit.app.core.notification.foregroundNotifications
import com.orbit.app.core.notification.IosNotificationAccess
import com.orbit.app.core.notification.IosNotificationScheduler
import com.orbit.app.core.notification.IosPushTopics
import com.orbit.app.core.notification.NotificationAccess
import com.orbit.app.core.notification.NotificationScheduler
import com.orbit.app.core.notification.PushTopics
import com.orbit.app.core.share.IosTextSharer
import com.orbit.app.core.receipt.IosReceiptTextRecognizer
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.core.share.JsonFileSharer
import com.orbit.app.core.share.PlatformJsonFileSharer
import com.orbit.app.core.share.TextSharer
import com.orbit.app.core.speech.Dictation
import com.orbit.app.core.speech.IosDictation
import com.orbit.app.data.auth.GoogleAuthClient
import com.orbit.app.data.auth.GoogleSignInBridge
import com.orbit.app.data.auth.IosGoogleAuthClient
import org.koin.dsl.module
import platform.UserNotifications.UNUserNotificationCenter

actual val platformModule = module {
    single<GoogleAuthClient> { IosGoogleAuthClient(get()) }
    single<TextSharer> { IosTextSharer() }
    single<JsonFileSharer> { PlatformJsonFileSharer() }
    single<NotificationScheduler> { IosNotificationScheduler() }
    single<NotificationAccess> { IosNotificationAccess() }
    single<PushTopics> { IosPushTopics() }
    single<Dictation> { IosDictation() }
    single<ReceiptTextRecognizer> { IosReceiptTextRecognizer() }
    single<Connectivity> { IosConnectivity() }
}

/** Starts Koin from Swift with the parts only Swift can provide. */
fun initKoin(googleSignIn: GoogleSignInBridge) {
    // Set at launch, before any notification can arrive.
    UNUserNotificationCenter.currentNotificationCenter().delegate = foregroundNotifications
    initKoin {
        modules(module { single { googleSignIn } })
    }
}
