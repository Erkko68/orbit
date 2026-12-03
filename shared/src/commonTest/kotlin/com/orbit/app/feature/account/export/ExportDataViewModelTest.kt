package com.orbit.app.feature.account.export

import com.orbit.app.core.share.JsonFileSharer
import com.orbit.app.domain.repository.ExportCategory
import com.orbit.app.testing.FakePersonalDataRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ExportDataViewModelTest {
    @BeforeTest
    fun setup() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun teardown() = Dispatchers.resetMain()

    @Test
    fun allCategoriesStartSelectedAndNoneDisablesExport() = runTest {
        val repository = FakePersonalDataRepository()
        val vm = ExportDataViewModel(repository, JsonFileSharer {})
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        assertEquals(ExportCategory.entries.toSet(), vm.uiState.value.selected)
        ExportCategory.entries.forEach(vm::toggle)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canExport)
        vm.export()
        assertTrue(repository.requests.isEmpty())
        vm.toggle(ExportCategory.PROFILE)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canExport)
    }

    @Test
    fun exportsOnlySelectionAndHandsResultToSharing() = runTest {
        val repository = FakePersonalDataRepository()
        val shared = mutableListOf<String>()
        val vm = ExportDataViewModel(repository, JsonFileSharer { shared += it })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        ExportCategory.entries.filter { it != ExportCategory.EXPENSES }.forEach(vm::toggle)
        vm.export()
        advanceUntilIdle()
        assertEquals(listOf(setOf(ExportCategory.EXPENSES)), repository.requests)
        assertEquals(listOf(repository.contents), shared)
        assertFalse(vm.uiState.value.failed)
    }

    @Test
    fun readAndSharingFailuresCanBeRetried() = runTest {
        val repository = FakePersonalDataRepository().apply { failure = IllegalStateException("read failed") }
        var failShare = false
        val vm = ExportDataViewModel(repository, JsonFileSharer { check(!failShare) })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        vm.export(); advanceUntilIdle()
        assertTrue(vm.uiState.value.failed)
        repository.failure = null
        failShare = true
        vm.export(); advanceUntilIdle()
        assertTrue(vm.uiState.value.failed)
        vm.toggle(ExportCategory.PROFILE); advanceUntilIdle()
        assertFalse(vm.uiState.value.failed)
        failShare = false
        vm.export(); advanceUntilIdle()
        assertTrue(vm.uiState.value.shared)
    }

    @Test
    fun doubleTapAndEditsAreIgnoredDuringExportAndDismissCancelsIt() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = FakePersonalDataRepository().apply { this.gate = gate }
        var shared = false
        val vm = ExportDataViewModel(repository, JsonFileSharer { shared = true })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
        vm.export()
        vm.export()
        vm.toggle(ExportCategory.PROFILE)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.exporting)
        assertEquals(ExportCategory.entries.toSet(), vm.uiState.value.selected)
        vm.dismiss()
        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(shared)
        assertFalse(vm.uiState.value.exporting)
        assertEquals(1, repository.requests.size)
    }
}
