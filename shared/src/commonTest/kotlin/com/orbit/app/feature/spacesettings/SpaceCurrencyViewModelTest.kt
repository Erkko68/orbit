package com.orbit.app.feature.spacesettings

import com.orbit.app.core.PendingInvitation
import com.orbit.app.domain.model.*
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.newspace.NewSpaceViewModel
import com.orbit.app.testing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceCurrencyViewModelTest {
    @BeforeTest
    fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun teardown() = Dispatchers.resetMain()

    @Test
    fun creationProposesDeviceCurrencyAndOnlySavesTheSelectedCurrencyOnCreate() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val vm = NewSpaceViewModel(spaces, PendingInvitation(), FakeConnectivity())
        assertEquals(com.orbit.app.core.deviceCurrency(), vm.uiState.value.currency)
        vm.openCurrency()
        vm.searchCurrency("JPY")
        vm.selectCurrency(requireNotNull(SpaceCurrency.of("JPY")))
        assertTrue(spaces.observeSpaces().first().isEmpty())
        vm.onNameChange("Trip")
        vm.createSpace()
        assertEquals("JPY", spaces.observeSpaces().first().single().currency.code)
    }

    @Test
    fun selectionAndDismissalNeverWriteAndSuccessfulSaveChangesOnlyCurrency() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val spaces = InMemorySpaceRepository(auth)
        spaces.createSpace("Home", 1)
        val before = spaces.observeSpaces().first().single()
        val vm = SpaceSettingsViewModel(before.id, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.openCurrency()
        vm.selectCurrency(requireNotNull(SpaceCurrency.of("KWD")))
        vm.dismissCurrency()
        assertEquals(before, spaces.observeSpaces().first().single())
        vm.openCurrency()
        vm.selectCurrency(requireNotNull(SpaceCurrency.of("KWD")))
        vm.saveCurrency()
        assertFalse(vm.uiState.value.pickingCurrency)
        assertEquals(
            before.copy(currency = requireNotNull(SpaceCurrency.of("KWD"))),
            spaces.observeSpaces().first().single()
        )
    }

    @Test
    fun precisionFailureAndConnectionFailureKeepDraftAndAllowRetry() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val id = spaces.createSpace("Home", 0)
        var failure: Exception? = CurrencyPrecisionException()
        var writes = 0
        val repository = object : SpaceRepository by spaces {
            override suspend fun changeCurrency(spaceId: String, currency: SpaceCurrency) {
                writes++
                failure?.let { throw it }
                spaces.changeCurrency(spaceId, currency)
            }
        }
        val vm = SpaceSettingsViewModel(id, repository, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.openCurrency()
        vm.selectCurrency(requireNotNull(SpaceCurrency.of("JPY")))
        vm.saveCurrency()
        assertTrue(vm.uiState.value.currencyPrecisionFailed)
        assertTrue(vm.uiState.value.pickingCurrency)
        assertEquals("EUR", spaces.observeSpaces().first().single().currency.code)
        failure = IllegalStateException("Offline")
        vm.saveCurrency()
        assertTrue(vm.uiState.value.currencyFailed)
        assertFalse(vm.uiState.value.currencyPrecisionFailed)
        failure = null
        vm.saveCurrency()
        assertEquals(3, writes)
        assertFalse(vm.uiState.value.pickingCurrency)
    }

    @Test
    fun memberCannotOpenOrSaveCurrency() = runTest {
        val auth = InMemoryAuthRepository()
        auth.signIn("ana@orbit.app", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val id = spaces.createSpace("Home", 0)
        spaces.addMember(id, Member("bea@orbit.app", "Bea", null, Role.MEMBER))
        auth.signIn("bea@orbit.app", "secret")
        val vm = SpaceSettingsViewModel(id, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.openCurrency()
        vm.selectCurrency(requireNotNull(SpaceCurrency.of("USD")))
        vm.saveCurrency()
        assertFalse(vm.uiState.value.pickingCurrency)
        assertEquals("EUR", spaces.observeSpaces().first().single().currency.code)
    }
}
