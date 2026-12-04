package com.example.moneymatterconnector.ui.destinations

import androidx.lifecycle.SavedStateHandle
import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.FakeProvider
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.repository.CatalogRepository
import com.example.moneymatterconnector.data.repository.DestinationStatusRepository
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterProvider
import com.example.moneymatterconnector.destination.webhook.WebhookProvider
import com.example.moneymatterconnector.net.Account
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
class DestinationSettingsViewModelTest {

    private val settings = FakeDestinationSettings()
    private val csv = DestinationType.CSV
    private val registry = DestinationRegistry(
        providers = mapOf(
            DestinationType.MONEYMATTER to MoneyMatterProvider(),
            DestinationType.YNAB to FakeProvider(
                DestinationType.YNAB,
                listOf(ConfigField("token", R.string.destination_name_ynab, FieldKind.SECRET)),
            ),
            csv to FakeProvider(
                csv,
                listOf(
                    ConfigField("file", R.string.destination_name_csv, FieldKind.TEXT),
                    ConfigField("accounts", R.string.destination_name_csv, FieldKind.LOCAL_LIST, required = false),
                ),
            ),
        ),
        settings = settings,
    )
    private val text = object : DestinationText {
        override fun nameOf(type: DestinationType): String = type.name
        override fun format(id: Int, vararg args: Any): String = "text-$id"
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(type: DestinationType) = DestinationSettingsViewModel(
        savedStateHandle = SavedStateHandle(mapOf(DestinationSettingsViewModel.ARG_TYPE to type.name)),
        settings = settings,
        registry = registry,
        catalog = CatalogRepository(settings, registry),
        status = DestinationStatusRepository(registry),
        text = text,
    )

    @Test
    fun theFormIsDrawnFromTheProviderFields() {
        val state = viewModel(DestinationType.MONEYMATTER).uiState.value

        assertTrue(state.available)
        assertEquals(listOf("url", "email", "password"), state.fields.map { it.key })
        assertFalse(state.configured)
    }

    @Test
    fun aTypeWithoutAProviderShowsAsNotAvailable() {
        assertFalse(viewModel(DestinationType.NOTION).uiState.value.available)
    }

    @Test
    fun testingAnIncompleteFormSaysWhatIsMissingAndDoesNotConnect() {
        val vm = viewModel(DestinationType.MONEYMATTER)

        vm.testConnection()

        val state = vm.uiState.value
        assertFalse(state.message!!.ok)
        assertFalse(state.testing)
        assertFalse(state.configured)
        assertFalse(registry.isConfigured(DestinationType.MONEYMATTER))
    }

    @Test
    fun savingTidiesTheValuesAndMarksTheDestinationSetUp() {
        val vm = viewModel(DestinationType.MONEYMATTER)
        vm.onValueChange(MoneyMatterProvider.KEY_URL, " http://example.test:8080/ ")
        vm.onValueChange(MoneyMatterProvider.KEY_EMAIL, " user@example.com ")
        vm.onValueChange(MoneyMatterProvider.KEY_PASSWORD, " not-a-real-password ")

        vm.save()

        assertEquals(
            mapOf(
                MoneyMatterProvider.KEY_URL to "http://example.test:8080",
                MoneyMatterProvider.KEY_EMAIL to "user@example.com",
                MoneyMatterProvider.KEY_PASSWORD to " not-a-real-password ",
            ),
            settings.config(DestinationType.MONEYMATTER),
        )
        assertTrue(vm.uiState.value.configured)
        assertTrue(vm.uiState.value.saved)
    }

    @Test
    fun removingCredentialsKeepsOtherDestinationsAndTheDefaultAccount() {
        settings.saveConfig(DestinationType.MONEYMATTER, mapOf(MoneyMatterProvider.KEY_URL to "http://example.test"))
        settings.saveConfig(DestinationType.YNAB, mapOf("token" to "not-a-real-token"))
        settings.setDefaultAccountId(DestinationType.MONEYMATTER, "bank")
        val vm = viewModel(DestinationType.MONEYMATTER)

        vm.askRemove()
        assertTrue(vm.uiState.value.confirmRemove)
        vm.removeCredentials()

        assertTrue(settings.config(DestinationType.MONEYMATTER).isEmpty())
        assertEquals(mapOf("token" to "not-a-real-token"), settings.config(DestinationType.YNAB))
        assertEquals("bank", settings.defaultAccountId(DestinationType.MONEYMATTER))
        assertFalse(vm.uiState.value.configured)
        assertFalse(vm.uiState.value.confirmRemove)
    }

    @Test
    fun cancellingTheRemoveDialogKeepsTheCredentials() {
        settings.saveConfig(DestinationType.YNAB, mapOf("token" to "not-a-real-token"))
        val vm = viewModel(DestinationType.YNAB)

        vm.askRemove()
        vm.cancelRemove()

        assertFalse(vm.uiState.value.confirmRemove)
        assertEquals(mapOf("token" to "not-a-real-token"), settings.config(DestinationType.YNAB))
    }

    @Test
    fun localListItemsAreAddedOnceAndCanBeRemoved() {
        val vm = viewModel(csv)

        vm.addListItem("accounts", "Bank")
        vm.addListItem("accounts", " Bank ")
        vm.addListItem("accounts", "Cash")
        assertEquals("Bank\nCash", vm.uiState.value.values["accounts"])

        vm.removeListItem("accounts", "Bank")
        assertEquals("Cash", vm.uiState.value.values["accounts"])
    }

    @Test
    fun savingALocalListDestinationRefreshesItsPickersWithoutTestConnection() {
        val webhook = DestinationType.WEBHOOK
        val webhookRegistry = DestinationRegistry(mapOf(webhook to WebhookProvider()), settings)
        val vm = DestinationSettingsViewModel(
            savedStateHandle = SavedStateHandle(mapOf(DestinationSettingsViewModel.ARG_TYPE to webhook.name)),
            settings = settings,
            registry = webhookRegistry,
            catalog = CatalogRepository(settings, webhookRegistry),
            status = DestinationStatusRepository(webhookRegistry),
            text = text,
        )
        vm.onValueChange(WebhookProvider.KEY_URL, "https://example.test/hook")
        vm.addListItem(WebhookProvider.KEY_ACCOUNTS, "Bank")
        vm.addListItem(WebhookProvider.KEY_ACCOUNTS, "Cash")
        vm.addListItem(WebhookProvider.KEY_CATEGORIES, "Food")

        vm.save()

        val catalog = settings.catalog(webhook)
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.name })
        assertEquals(listOf("Food"), catalog.categories.map { it.id })
    }

    @Test
    fun savingARemoteDestinationKeepsItsFetchedCatalog() {
        val fetched = Catalog(accounts = listOf(Account("acc-1", "Checking")))
        settings.saveCatalog(DestinationType.MONEYMATTER, fetched)
        val vm = viewModel(DestinationType.MONEYMATTER)
        vm.onValueChange(MoneyMatterProvider.KEY_URL, "http://example.test")
        vm.onValueChange(MoneyMatterProvider.KEY_EMAIL, "user@example.com")
        vm.onValueChange(MoneyMatterProvider.KEY_PASSWORD, "not-a-real-password")

        vm.save()

        assertEquals(fetched, settings.catalog(DestinationType.MONEYMATTER))
    }

    @Test
    fun aTypeWithoutAProviderSavesNothing() {
        val vm = viewModel(DestinationType.NOTION)

        vm.save()

        assertTrue(settings.config(DestinationType.NOTION).isEmpty())
    }
}
