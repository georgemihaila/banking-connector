package com.example.bankingconnector.ui.setup

import androidx.lifecycle.SavedStateHandle
import com.example.bankingconnector.FakeDestinationSettings
import com.example.bankingconnector.FakeProvider
import com.example.bankingconnector.FakeRuleDao
import com.example.bankingconnector.R
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.repository.DevicePermissions
import com.example.bankingconnector.data.repository.InstalledApp
import com.example.bankingconnector.data.repository.MonitoredAppSource
import com.example.bankingconnector.data.repository.PresetImporter
import com.example.bankingconnector.data.repository.SetupProbe
import com.example.bankingconnector.data.repository.SetupRepository
import com.example.bankingconnector.data.repository.SetupStore
import com.example.bankingconnector.destination.ConfigField
import com.example.bankingconnector.destination.DestinationRegistry
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.net.ClaudeKeyCheck
import com.example.bankingconnector.net.ClaudeKeyProblem
import com.example.bankingconnector.destination.FieldKind
import com.example.bankingconnector.security.AppLock
import com.example.bankingconnector.security.AppLockClock
import com.example.bankingconnector.security.AppLockMode
import com.example.bankingconnector.security.AppLockStore
import com.example.bankingconnector.security.StoredAppLock
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {

    private val ynab = DestinationType.YNAB
    private val settings = FakeDestinationSettings()
    private val registry = DestinationRegistry(
        providers = mapOf(
            ynab to FakeProvider(ynab, listOf(ConfigField("token", R.string.destination_name_ynab, FieldKind.SECRET))),
        ),
        settings = settings,
    )
    private val text = object : DestinationText {
        override fun nameOf(type: DestinationType): String = type.name
        override fun format(id: Int, vararg args: Any): String = "text-$id"
    }
    private val device = FakeDevice()
    private val apps = FakeApps()
    private val store = FakeSetupStore()
    private val lockStore = FakeLockStore()
    private val appLock = AppLock(lockStore, AppLockClock { 1_000L })

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newVm(
        saved: SavedStateHandle = SavedStateHandle(),
        claudeKeys: ClaudeKeyCheck = FakeClaudeKeyCheck(null),
    ) = SetupViewModel(
        savedStateHandle = saved,
        setup = SetupRepository(store, NoDataProbe()),
        registry = registry,
        settings = settings,
        text = text,
        device = device,
        apps = apps,
        presets = PresetImporter(FakeRuleDao(), settings),
        appLock = appLock,
        claudeKeys = claudeKeys,
    )

    /** A wizard that starts on [step], as if it had been left there. */
    private fun vmAt(step: SetupStep, rerun: Boolean = false) = newVm(
        SavedStateHandle(mapOf(SetupViewModel.KEY_STEP to step.name, SetupViewModel.ARG_RERUN to rerun)),
    )

    private fun SetupViewModel.step(): SetupStep = uiState.value.step

    @Test
    fun `starts on the welcome step and opens the destination step on Get started`() {
        val vm = newVm()
        assertEquals(SetupStep.WELCOME, vm.step())
        vm.next()
        assertEquals(SetupStep.DESTINATION, vm.step())
    }

    @Test
    fun `the destination step waits for a configured destination`() {
        val vm = vmAt(SetupStep.DESTINATION)
        assertFalse(vm.uiState.value.canContinue)

        vm.next()
        assertEquals(SetupStep.DESTINATION, vm.step())

        settings.saveConfig(ynab, mapOf("token" to "not-a-real-token"))
        vm.refresh()
        assertTrue(vm.uiState.value.canContinue)
        vm.next()
        assertEquals(SetupStep.PERMISSIONS, vm.step())
    }

    @Test
    fun `the destination step can be skipped without a destination`() {
        val vm = vmAt(SetupStep.DESTINATION)
        assertTrue(vm.uiState.value.canSkip)
        vm.skip()
        assertEquals(SetupStep.PERMISSIONS, vm.step())
    }

    @Test
    fun `notification access is required, so neither Next nor Skip passes the permissions step`() {
        val vm = vmAt(SetupStep.PERMISSIONS)
        assertFalse(vm.uiState.value.canSkip)

        vm.skip()
        vm.next()
        assertEquals(SetupStep.PERMISSIONS, vm.step())

        device.listener = true
        vm.refresh()
        assertTrue(vm.uiState.value.permissions.listener)
        vm.next()
        assertEquals(SetupStep.APPS, vm.step())
    }

    @Test
    fun `the optional steps can all be skipped through to the summary`() {
        val vm = vmAt(SetupStep.APPS)
        vm.skip()
        assertEquals(SetupStep.CLAUDE, vm.step())
        vm.skip()
        assertEquals(SetupStep.PROTECT, vm.step())
        vm.skip()
        assertEquals(SetupStep.DONE, vm.step())
    }

    @Test
    fun `back goes to the step before, and reports leaving the wizard on the welcome step`() {
        val vm = vmAt(SetupStep.APPS)
        assertTrue(vm.back())
        assertEquals(SetupStep.PERMISSIONS, vm.step())

        val welcome = vmAt(SetupStep.WELCOME)
        assertFalse(welcome.back())
        assertEquals(SetupStep.WELCOME, welcome.step())
    }

    @Test
    fun `the step survives a new ViewModel on the same saved state, as after a rotation`() {
        val saved = SavedStateHandle(mapOf(SetupViewModel.KEY_STEP to SetupStep.APPS.name))
        newVm(saved).back()
        assertEquals(SetupStep.PERMISSIONS, newVm(saved).step())
    }

    @Test
    fun `a destination picked in the wizard becomes the active one once it is set up`() {
        val vm = vmAt(SetupStep.DESTINATION)
        vm.pickDestination(ynab)
        vm.refresh()
        assertEquals(DestinationType.MONEYMATTER, settings.activeDestination)

        settings.saveConfig(ynab, mapOf("token" to "not-a-real-token"))
        vm.refresh()
        assertEquals(ynab, settings.activeDestination)
        assertEquals(ynab, vm.uiState.value.activeDestination?.type)
    }

    @Test
    fun `finishing the wizard marks the setup completed`() {
        store.setupCompleted = false
        vmAt(SetupStep.DONE).finish()
        assertEquals(true, store.setupCompleted)
    }

    @Test
    fun `applying the lock on the protect step moves on to the summary`() {
        val vm = vmAt(SetupStep.PROTECT)
        vm.applyLock(AppLockMode.OFF, null)
        assertEquals(SetupStep.DONE, vm.step())
    }

    @Test
    fun `the rerun flag from Settings is kept`() {
        assertTrue(vmAt(SetupStep.WELCOME, rerun = true).uiState.value.rerun)
        assertFalse(vmAt(SetupStep.WELCOME).uiState.value.rerun)
    }

    @Test
    fun `saving the Claude key shows it as set`() {
        val vm = vmAt(SetupStep.CLAUDE)
        assertFalse(vm.uiState.value.claudeKeySet)
        vm.saveClaudeKey("  sk-test  ")
        assertTrue(vm.uiState.value.claudeKeySet)
    }

    @Test
    fun `a Claude key that Claude refuses stays in the step with the reason`() {
        val vm = newVm(
            SavedStateHandle(mapOf(SetupViewModel.KEY_STEP to SetupStep.CLAUDE.name)),
            claudeKeys = FakeClaudeKeyCheck(ClaudeKeyProblem.REJECTED),
        )
        vm.submitClaudeKey("sk-bad")
        assertEquals(SetupStep.CLAUDE, vm.step())
        assertEquals(ClaudeKeyProblem.REJECTED, vm.uiState.value.claudeProblem)
        assertFalse(vm.uiState.value.claudeKeySet)
    }

    @Test
    fun `a Claude key that works is saved and the wizard moves on`() {
        val vm = newVm(
            SavedStateHandle(mapOf(SetupViewModel.KEY_STEP to SetupStep.CLAUDE.name)),
            claudeKeys = FakeClaudeKeyCheck(null),
        )
        vm.submitClaudeKey("  sk-good  ")
        assertEquals(SetupStep.PROTECT, vm.step())
        assertTrue(vm.uiState.value.claudeKeySet)
        assertNull(vm.uiState.value.claudeProblem)
    }

    @Test
    fun `saving the destination from the wizard returns to the wizard, which moves on`() {
        settings.saveConfig(ynab, mapOf("token" to "not-a-real-token"))
        val saved = SavedStateHandle(mapOf(SetupViewModel.KEY_STEP to SetupStep.DESTINATION.name))
        val vm = newVm(saved)
        assertEquals(SetupStep.DESTINATION, vm.step())

        saved[SetupViewModel.KEY_DESTINATION_SAVED] = true
        assertEquals(SetupStep.PERMISSIONS, vm.step())
    }

    private class FakeClaudeKeyCheck(private val problem: ClaudeKeyProblem?) : ClaudeKeyCheck {
        override suspend fun check(key: String): ClaudeKeyProblem? = problem
    }

    private class NoDataProbe : SetupProbe {
        override suspend fun hasSetUpData(): Boolean = false
    }

    private class FakeSetupStore : SetupStore {
        override var setupCompleted: Boolean? = null
        override var claudeKey: String = ""
    }

    private class FakeLockStore : AppLockStore {
        var value = StoredAppLock()
        override fun load(): StoredAppLock = value
        override fun save(value: StoredAppLock) {
            this.value = value
        }
    }

    private class FakeDevice : DevicePermissions {
        var listener = false
        var notifications = false
        var battery = false
        var location = false
        override fun notificationsEnabled(): Boolean = notifications
        override fun listenerEnabled(): Boolean = listener
        override fun batteryUnrestricted(): Boolean = battery
        override fun locationAllowed(): Boolean = location
        override fun listenerSettingsIntent(): Intent = error("not used in these tests")
        override fun batteryIntent(): Intent = error("not used in these tests")
    }

    private class FakeApps : MonitoredAppSource {
        private val list = MutableStateFlow<List<MonitoredApp>>(emptyList())
        override val monitored: Flow<List<MonitoredApp>> get() = list
        override suspend fun installedApps(): List<InstalledApp> = emptyList()
        override suspend fun setEnabled(app: InstalledApp, enabled: Boolean) {
            list.value = list.value.filterNot { it.packageName == app.packageName } +
                MonitoredApp(app.packageName, app.label, enabled)
        }
    }
}
