package com.example.moneymatterconnector.ui.destinations

import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.FakeProvider
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.repository.DestinationStatusRepository
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DestinationsViewModelTest {

    private val ynab = DestinationType.YNAB
    private val firefly = DestinationType.FIREFLY

    private val settings = FakeDestinationSettings()
    private val registry = DestinationRegistry(
        providers = mapOf(
            DestinationType.MONEYMATTER to MoneyMatterProvider(),
            ynab to FakeProvider(ynab, listOf(ConfigField("token", R.string.destination_name_ynab, FieldKind.SECRET))),
            firefly to FakeProvider(firefly, listOf(ConfigField("token", R.string.destination_name_firefly, FieldKind.SECRET))),
        ),
        settings = settings,
    )
    private val text = object : DestinationText {
        override fun nameOf(type: DestinationType): String = type.name
        override fun format(id: Int, vararg args: Any): String = "text-$id"
    }

    private val moneyMatter = mapOf(
        MoneyMatterProvider.KEY_URL to "http://example.test:8080",
        MoneyMatterProvider.KEY_EMAIL to "user@example.com",
        MoneyMatterProvider.KEY_PASSWORD to "not-a-real-password",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        settings.saveConfig(DestinationType.MONEYMATTER, moneyMatter)
        settings.saveConfig(ynab, mapOf("token" to "not-a-real-token"))
        settings.setDefaultAccountId(DestinationType.MONEYMATTER, "bank")
        settings.activeDestination = DestinationType.MONEYMATTER
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = DestinationsViewModel(settings, registry, DestinationStatusRepository(registry), text)

    @Test
    fun switchingMakesTheChosenDestinationActiveAndLeavesTheOthersSaved() {
        val vm = viewModel()

        vm.setActive(ynab)

        assertEquals(ynab, settings.activeDestination)
        assertEquals(ynab, vm.uiState.value.active)
        assertEquals(moneyMatter, settings.config(DestinationType.MONEYMATTER))
        assertEquals(mapOf("token" to "not-a-real-token"), settings.config(ynab))
        assertEquals("bank", settings.defaultAccountId(DestinationType.MONEYMATTER))
    }

    @Test
    fun switchingBackRestoresTheEarlierDestination() {
        settings.saveConfig(firefly, mapOf("token" to "not-a-real-token"))
        val vm = viewModel()
        vm.setActive(ynab)

        vm.setActive(firefly)
        vm.setActive(ynab)

        assertEquals(ynab, settings.activeDestination)
        assertEquals(ynab, vm.uiState.value.active)
        assertEquals(mapOf("token" to "not-a-real-token"), settings.config(firefly))
    }

    @Test
    fun aDestinationWithoutSavedCredentialsCannotBecomeActive() {
        val vm = viewModel()

        vm.setActive(firefly)

        assertEquals(DestinationType.MONEYMATTER, settings.activeDestination)
        assertEquals(DestinationType.MONEYMATTER, vm.uiState.value.active)
        assertFalse(vm.uiState.value.rows.single { it.type == firefly }.configured)
    }

    @Test
    fun theListShowsEveryDestinationWithItsSetUpState() {
        val rows = viewModel().uiState.value.rows

        assertEquals(DestinationType.entries, rows.map { it.type })
        assertTrue(rows.single { it.type == ynab }.configured)
        assertTrue(rows.single { it.type == DestinationType.MONEYMATTER }.active)
        assertFalse(rows.single { it.type == DestinationType.NOTION }.configured)
    }
}
