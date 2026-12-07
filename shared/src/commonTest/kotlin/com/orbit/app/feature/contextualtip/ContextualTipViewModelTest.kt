package com.orbit.app.feature.contextualtip

import com.orbit.app.data.repository.SettingsContextualTipRepository
import com.orbit.app.domain.repository.ContextualTip
import com.orbit.app.testing.FailingContextualTipRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ContextualTipViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun dismissalSurvivesReopeningAndIsSeparateForEachAccountAndTip() = runTest(dispatcher) {
        val auth = InMemoryAuthRepository()
        val settings = MapSettings()
        val tip = ContextualTip.ROTATION
        val before = ContextualTipViewModel(tip, auth, SettingsContextualTipRepository(settings))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { before.uiState.collect {} }
        runCurrent()
        assertFalse(before.uiState.value.visible)

        auth.signIn("ana@orbit.app", "secret")
        runCurrent()
        assertTrue(before.uiState.value.visible)
        before.dismiss()
        runCurrent()
        assertFalse(before.uiState.value.visible)

        val reopened = ContextualTipViewModel(tip, auth, SettingsContextualTipRepository(settings))
        val otherTip = ContextualTipViewModel(ContextualTip.ITEM_COST, auth, SettingsContextualTipRepository(settings))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { reopened.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { otherTip.uiState.collect {} }
        runCurrent()
        assertFalse(reopened.uiState.value.visible)
        assertTrue(otherTip.uiState.value.visible)

        auth.signOut()
        auth.signIn("ben@orbit.app", "secret")
        runCurrent()
        assertTrue(reopened.uiState.value.visible)
    }

    @Test
    fun failedReadLeavesTheCardHidden() = runTest(dispatcher) {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val failing = FailingContextualTipRepository(failRead = true)
        val viewModel = ContextualTipViewModel(ContextualTip.ROTATION, auth, failing)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        assertFalse(viewModel.uiState.value.visible)
    }

    @Test
    fun failedDismissalLeavesTheCardVisibleWithAnError() = runTest(dispatcher) {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val failing = FailingContextualTipRepository(failRead = false)
        val viewModel = ContextualTipViewModel(ContextualTip.ROTATION, auth, failing)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.dismiss()
        runCurrent()

        assertTrue(viewModel.uiState.value.visible)
        assertTrue(viewModel.uiState.value.dismissFailed)
        assertFalse(viewModel.uiState.value.dismissing)
    }
}
