package com.orbit.app.di

import com.orbit.app.core.PendingInvitation
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.notification.ReceivedChanges
import com.orbit.app.core.notification.ReminderSync
import com.orbit.app.core.notification.SpaceTopicSync
import com.orbit.app.core.notification.permission.NotificationPermissionViewModel
import com.orbit.app.data.repository.FirebaseAuthRepository
import com.orbit.app.data.repository.FirestoreActivityRepository
import com.orbit.app.data.repository.FirestoreExpenseRepository
import com.orbit.app.data.repository.FirestoreInvitationRepository
import com.orbit.app.data.repository.FirestoreItemRepository
import com.orbit.app.data.repository.FirestorePlanRepository
import com.orbit.app.data.repository.FirestoreUndoRepository
import com.orbit.app.data.repository.FirestoreSpaceRepository
import com.orbit.app.data.repository.ItemChangePush
import com.orbit.app.data.repository.ServerAssistantRepository
import com.orbit.app.data.repository.SettingsLastSpaceRepository
import com.orbit.app.data.repository.SettingsContextualTipRepository
import com.orbit.app.domain.repository.ActivityRepository
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ContextualTipRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.InvitationRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.LastSpaceRepository
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.UndoRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.account.AccountViewModel
import com.orbit.app.feature.account.export.ExportDataViewModel
import com.orbit.app.data.repository.FirestorePersonalDataRepository
import com.orbit.app.domain.repository.PersonalDataRepository
import com.orbit.app.feature.activity.ActivityViewModel
import com.orbit.app.feature.assistant.InterviewViewModel
import com.orbit.app.feature.assistant.consent.AiConsentViewModel
import com.orbit.app.feature.assistant.dictation.DictationViewModel
import com.orbit.app.feature.auth.CreateAccountViewModel
import com.orbit.app.feature.auth.SessionViewModel
import com.orbit.app.feature.auth.SignInViewModel
import com.orbit.app.feature.expense.ExpenseViewModel
import com.orbit.app.feature.item.ItemViewModel
import com.orbit.app.feature.item.history.ItemHistoryViewModel
import com.orbit.app.feature.member.SpaceMembersViewModel
import com.orbit.app.feature.member.activity.MemberActivityViewModel
import com.orbit.app.feature.member.away.AwayViewModel
import com.orbit.app.feature.member.fairness.FairnessViewModel
import com.orbit.app.feature.newspace.NewSpaceViewModel
import com.orbit.app.feature.planreview.PlanReviewViewModel
import com.orbit.app.feature.space.SpaceViewModel
import com.orbit.app.feature.spacetemplate.SpaceTemplateViewModel
import com.orbit.app.feature.space.card.SpaceCardViewModel
import com.orbit.app.feature.spacehome.SpaceHomeViewModel
import com.orbit.app.feature.spacehome.calendar.SpaceCalendarViewModel
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesViewModel
import com.orbit.app.feature.contextualtip.ContextualTipViewModel
import com.orbit.app.feature.spacehome.items.SpaceItemsViewModel
import com.orbit.app.feature.spacehome.quickadd.QuickAddViewModel
import com.orbit.app.feature.spacesettings.SpaceSettingsViewModel
import com.orbit.app.feature.spacesettings.invite.InviteViewModel
import com.orbit.app.feature.spacesettings.notifications.NotificationsViewModel
import com.orbit.app.feature.tidyup.TidyUpViewModel
import com.russhwolf.settings.Settings
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.auth.auth
import dev.gitlive.firebase.firestore.firestore
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.bind
import org.koin.dsl.module

/** Single DI entry point. Android passes `androidContext`; iOS calls it with no config. */
fun initKoin(config: KoinAppDeclaration? = null) {
    startKoin {
        config?.invoke(this)
        modules(platformModule, dataModule, featureModule)
    }
}

/** Platform-only implementations (camera, notifications, text recognition, file paths, Google sign-in). */
expect val platformModule: Module

/** How long the app waits for the assistant's answer, in total and without data. */
private const val ASSISTANT_TIMEOUT_MS = 180_000L

val dataModule = module {
    single { Firebase.auth }
    single { Firebase.firestore }
    singleOf(::FirebaseAuthRepository) bind AuthRepository::class
    singleOf(::FirestoreSpaceRepository) bind SpaceRepository::class
    singleOf(::FirestoreItemRepository) bind ItemRepository::class
    singleOf(::FirestoreExpenseRepository) bind ExpenseRepository::class
    singleOf(::FirestorePersonalDataRepository) bind PersonalDataRepository::class
    singleOf(::FirestoreInvitationRepository) bind InvitationRepository::class
    singleOf(::FirestorePlanRepository) bind PlanRepository::class
    singleOf(::FirestoreActivityRepository) bind ActivityRepository::class
    singleOf(::FirestoreUndoRepository) bind UndoRepository::class
    single<AssistantRepository> {
        // A small model on a CPU can take a while to answer a question, and the server sends nothing until it has.
        // The socket timeout too: left unset, OkHttp gives up after 10 s without data and Darwin after 60 s.
        val client = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = ASSISTANT_TIMEOUT_MS
                socketTimeoutMillis = ASSISTANT_TIMEOUT_MS
            }
        }
        ServerAssistantRepository(client, get(), get(), get())
    }
    single { Settings() }
    singleOf(::SettingsContextualTipRepository) bind ContextualTipRepository::class
    singleOf(::SettingsLastSpaceRepository) bind LastSpaceRepository::class
    singleOf(::ReminderSync)
    single { ItemChangePush(HttpClient(), get()) }
    singleOf(::SpaceTopicSync)
    singleOf(::ReceivedChanges)
}

val featureModule = module {
    viewModelOf(::ContextualTipViewModel)
    viewModelOf(::ExpenseViewModel)
    viewModelOf(::SpaceExpensesViewModel)
    single { PendingInvitation() }
    single { PlanDraft() }
    viewModelOf(::AccountViewModel)
    viewModelOf(::ExportDataViewModel)
    viewModelOf(::InterviewViewModel)
    viewModelOf(::QuickAddViewModel)
    viewModelOf(::PlanReviewViewModel)
    viewModelOf(::SpaceTemplateViewModel)
    viewModelOf(::DictationViewModel)
    viewModelOf(::AiConsentViewModel)
    viewModelOf(::SessionViewModel)
    viewModelOf(::SignInViewModel)
    viewModelOf(::CreateAccountViewModel)
    viewModelOf(::ItemViewModel)
    viewModelOf(::ItemHistoryViewModel)
    viewModelOf(::NewSpaceViewModel)
    viewModelOf(::NotificationPermissionViewModel)
    viewModelOf(::SpaceViewModel)
    // The id of these comes from parametersOf in the composable they belong to.
    viewModelOf(::SpaceCardViewModel)
    viewModelOf(::SpaceHomeViewModel)
    viewModelOf(::SpaceItemsViewModel)
    viewModelOf(::SpaceCalendarViewModel)
    viewModelOf(::SpaceMembersViewModel)
    viewModelOf(::FairnessViewModel)
    viewModelOf(::AwayViewModel)
    viewModelOf(::InviteViewModel)
    viewModelOf(::NotificationsViewModel)
    viewModelOf(::MemberActivityViewModel)
    viewModelOf(::SpaceSettingsViewModel)
    viewModelOf(::ActivityViewModel)
    viewModelOf(::TidyUpViewModel)
}
