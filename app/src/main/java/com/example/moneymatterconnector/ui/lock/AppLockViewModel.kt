package com.example.moneymatterconnector.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.security.AppLock
import com.example.moneymatterconnector.security.AppLockMode
import com.example.moneymatterconnector.security.AppLockState
import com.example.moneymatterconnector.security.LockGrace
import com.example.moneymatterconnector.security.PinResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Connects the lock screen and the app lock settings to [AppLock]. */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val appLock: AppLock,
) : ViewModel() {

    val state: StateFlow<AppLockState> = appLock.state

    suspend fun submitPin(pin: String): PinResult = appLock.submitPin(pin)

    fun unlockWithBiometrics() = appLock.unlockWithBiometrics()

    /** See [AppLock.applySetup]. The caller has checked the PIN and confirmed the change. */
    fun applySetup(mode: AppLockMode, newPin: String?) {
        viewModelScope.launch { appLock.applySetup(mode, newPin) }
    }

    fun setGrace(grace: LockGrace) {
        viewModelScope.launch { appLock.setGrace(grace) }
    }
}
