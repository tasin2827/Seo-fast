package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automation.EngineUiState
import com.example.automation.WebTab
import com.example.core.AppConfig
import com.example.core.ServiceLocator
import com.example.data.DailyStatsSnapshot
import com.example.data.PaymentMethod
import com.example.data.SubscriptionPackage
import com.example.data.UserSubscriptionState
import com.example.proxy.ProxyConfigModel
import com.example.proxy.ProxyTestResult
import com.example.security.DeviceSecurityHelper
import com.example.service.AutomationForegroundService
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class BottomNavTab(val label: String) {
    DASHBOARD("Dashboard"),
    AUTOMATION("Automation"),
    STATS("Daily Stats"),
    SETTINGS("Proxy & Settings")
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    init {
        ServiceLocator.init(application.applicationContext)
    }

    private val authRepo = ServiceLocator.authRepository
    private val subRepo = ServiceLocator.subscriptionRepository
    private val statsRepo = ServiceLocator.statsRepository
    private val proxyManager = ServiceLocator.proxyManager
    private val alarmManager = ServiceLocator.captchaAlarmManager
    val webViewManager = ServiceLocator.webViewManager
    private val youtubeEngine = ServiceLocator.youtubeEngine

    private val _currentUser = MutableStateFlow<FirebaseUser?>(authRepo.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _integrityError = MutableStateFlow<String?>(null)
    val integrityError: StateFlow<String?> = _integrityError.asStateFlow()

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authInfo = MutableStateFlow<String?>(null)
    val authInfo: StateFlow<String?> = _authInfo.asStateFlow()

    private val _selectedBottomTab = MutableStateFlow(BottomNavTab.DASHBOARD)
    val selectedBottomTab: StateFlow<BottomNavTab> = _selectedBottomTab.asStateFlow()

    private val _isFullscreenWeb = MutableStateFlow(false)
    val isFullscreenWeb: StateFlow<Boolean> = _isFullscreenWeb.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    private val _subBusy = MutableStateFlow(false)
    val subBusy: StateFlow<Boolean> = _subBusy.asStateFlow()

    private val _proxyTestResult = MutableStateFlow<ProxyTestResult?>(null)
    val proxyTestResult: StateFlow<ProxyTestResult?> = _proxyTestResult.asStateFlow()

    private val _proxyTesting = MutableStateFlow(false)
    val proxyTesting: StateFlow<Boolean> = _proxyTesting.asStateFlow()

    private val _watchBufferSeconds = MutableStateFlow(AppConfig.DEFAULT_WATCH_BUFFER_SECONDS)
    val watchBufferSeconds: StateFlow<Int> = _watchBufferSeconds.asStateFlow()

    val subscriptionState: StateFlow<UserSubscriptionState> = subRepo.subscriptionState
    val packages: StateFlow<List<SubscriptionPackage>> = subRepo.packages
    val dailyStats: StateFlow<DailyStatsSnapshot> = statsRepo.dailyStats
    val consoleLogs: StateFlow<List<String>> = statsRepo.consoleLogs
    val engineState: StateFlow<EngineUiState> = youtubeEngine.state
    val proxyConfig: StateFlow<ProxyConfigModel> = proxyManager.config
    val bridgeActive: StateFlow<Boolean> = proxyManager.bridgeActive
    val verifiedIp: StateFlow<String?> = proxyManager.verifiedIp
    val alarmVolume: StateFlow<Float> = alarmManager.volume
    val alarmRinging: StateFlow<Boolean> = alarmManager.isRinging
    val selectedWebTab: StateFlow<WebTab> = webViewManager.selectedTab
    val currentWebUrl: StateFlow<String> = webViewManager.currentUrl

    val hardwareDeviceId: String = DeviceSecurityHelper.getHardwareDeviceId(application)

    init {
        val integrity = DeviceSecurityHelper.checkAppIntegrity(application)
        if (!integrity.isClean) {
            _integrityError.value = integrity.reason ?: "Cloned environment detected."
        }

        viewModelScope.launch {
            statsRepo.loadTodayStats()
            _watchBufferSeconds.value = statsRepo.getWatchBufferSeconds()
            alarmManager.loadVolume()
            val savedProxy = proxyManager.loadSavedConfig()
            if (savedProxy.enabled && savedProxy.isValid) {
                proxyManager.ensureAppliedForEngine()
            }
        }

        viewModelScope.launch {
            authRepo.observeAuthState().collect { user ->
                _currentUser.value = user
                if (user != null) {
                    val lockRes = authRepo.verifyExistingSessionDeviceLock()
                    if (lockRes.isFailure) {
                        _authError.value = lockRes.exceptionOrNull()?.message
                    } else {
                        subRepo.startObserving(user.uid)
                        subRepo.syncServerClock()
                    }
                } else {
                    if (youtubeEngine.state.value.isRunning) {
                        AutomationForegroundService.stopEngine(getApplication())
                    }
                    subRepo.stopObserving()
                }
            }
        }

        // Watch for subscription expiration or device lock violation while running
        viewModelScope.launch {
            subRepo.subscriptionState.collect { sub ->
                if (sub.deviceLockViolation && _currentUser.value != null) {
                    _authError.value = "Account locked to another device."
                    signOut()
                } else if (!sub.isActive && youtubeEngine.state.value.isRunning) {
                    AutomationForegroundService.stopEngine(getApplication())
                }
            }
        }
    }

    fun selectBottomTab(tab: BottomNavTab) {
        _selectedBottomTab.value = tab
        if (tab != BottomNavTab.AUTOMATION) {
            _isFullscreenWeb.value = false
        }
    }

    fun toggleFullscreenWeb(fullscreen: Boolean) {
        _isFullscreenWeb.value = fullscreen
        if (fullscreen) {
            _selectedBottomTab.value = BottomNavTab.AUTOMATION
        }
    }

    fun clearAuthMessages() {
        _authError.value = null
        _authInfo.value = null
    }

    fun clearActionMessages() {
        _actionMessage.value = null
        _actionError.value = null
    }

    fun login(email: String, password: String) {
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            _authInfo.value = null
            val res = authRepo.login(email, password)
            _authLoading.value = false
            res.onFailure { _authError.value = it.message ?: "Login failed." }
        }
    }

    fun signUp(email: String, password: String, confirmPassword: String) {
        if (password != confirmPassword) {
            _authError.value = "Passwords do not match."
            return
        }
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            _authInfo.value = null
            val res = authRepo.signUp(email, password)
            _authLoading.value = false
            res.onFailure { _authError.value = it.message ?: "Sign up failed." }
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            _authLoading.value = true
            _authError.value = null
            _authInfo.value = null
            val res = authRepo.sendPasswordReset(email)
            _authLoading.value = false
            res.onSuccess {
                _authInfo.value = "Password reset link sent to $email."
            }.onFailure {
                _authError.value = it.message ?: "Could not send reset email."
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            if (youtubeEngine.state.value.isRunning) {
                AutomationForegroundService.stopEngine(getApplication())
            }
            subRepo.stopObserving()
            authRepo.signOut()
        }
    }

    fun openTelegramForTrial() {
        viewModelScope.launch {
            subRepo.markAwaitingTelegramTrial()
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.TELEGRAM_TRIAL_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { getApplication<Application>().startActivity(intent) }
                .onFailure { _actionError.value = "Could not open Telegram link." }
        }
    }

    fun onAppResumed() {
        viewModelScope.launch {
            if (_currentUser.value != null) {
                subRepo.syncServerClock()
                val res = subRepo.checkAndGrantTelegramTrialOnResume()
                res.onSuccess { granted ->
                    if (granted) {
                        _actionMessage.value = "30-Minute Free Trial activated!"
                    }
                }.onFailure { err ->
                    _actionError.value = err.message
                }
            }
        }
    }

    fun redeemActivationCode(code: String, pkg: SubscriptionPackage) {
        viewModelScope.launch {
            _subBusy.value = true
            clearActionMessages()
            val res = subRepo.redeemActivationCode(code, pkg)
            _subBusy.value = false
            res.onSuccess { msg -> _actionMessage.value = msg }
                .onFailure { err -> _actionError.value = err.message }
        }
    }

    fun submitPaymentRequest(
        pkg: SubscriptionPackage,
        method: PaymentMethod,
        senderNumber: String,
        trxId: String,
        senderBinanceId: String,
        screenshotUri: Uri?,
        onSuccessClose: () -> Unit
    ) {
        viewModelScope.launch {
            _subBusy.value = true
            clearActionMessages()
            val res = subRepo.submitPaymentRequest(
                pkg = pkg,
                method = method,
                senderNumber = senderNumber,
                trxId = trxId,
                senderBinanceId = senderBinanceId,
                screenshotUri = screenshotUri
            )
            _subBusy.value = false
            res.onSuccess {
                _actionMessage.value = "Payment request submitted! Awaiting admin approval."
                onSuccessClose()
            }.onFailure { err ->
                _actionError.value = err.message
            }
        }
    }

    fun setSelectedHours(hours: Int) = youtubeEngine.setSelectedHours(hours)

    fun setSurfingReadyToggle(enabled: Boolean) = youtubeEngine.setSurfingReadyToggle(enabled)

    fun startAutomation(hours: Int) {
        if (!subscriptionState.value.isActive) {
            _actionError.value = "Active subscription required to start automation."
            return
        }
        AutomationForegroundService.startEngine(getApplication(), hours)
    }

    fun stopAutomation() {
        AutomationForegroundService.stopEngine(getApplication())
    }

    fun muteCaptchaAlarm() = youtubeEngine.muteCaptchaAlarm()

    fun resumeAfterCaptcha() = youtubeEngine.resumeAfterCaptchaOrLogin()

    fun goToCaptchaTab() {
        val tab = youtubeEngine.state.value.captchaTab ?: WebTab.YT_VIEWER
        webViewManager.selectTab(tab)
        _selectedBottomTab.value = BottomNavTab.AUTOMATION
    }

    fun goToLoginTab() {
        webViewManager.selectTab(WebTab.YT_MAIN)
        _selectedBottomTab.value = BottomNavTab.AUTOMATION
    }

    fun saveAndApplyProxy(cfg: ProxyConfigModel) {
        viewModelScope.launch {
            clearActionMessages()
            val res = proxyManager.saveAndApply(cfg)
            res.onSuccess { msg -> _actionMessage.value = msg }
                .onFailure { err -> _actionError.value = err.message }
        }
    }

    fun testProxy(cfg: ProxyConfigModel) {
        viewModelScope.launch {
            _proxyTesting.value = true
            _proxyTestResult.value = null
            val res = proxyManager.testProxyAndVerifyIp(cfg)
            _proxyTesting.value = false
            _proxyTestResult.value = res
        }
    }

    fun parseQuickPaste(raw: String, fallback: com.example.proxy.ProxyProtocol): ProxyConfigModel? {
        return proxyManager.parseQuickPaste(raw, fallback)
    }

    fun setAlarmVolume(volume: Float) {
        viewModelScope.launch { alarmManager.setVolume(volume) }
    }

    fun testAlarmSound() = alarmManager.playTestSound()

    fun setWatchBufferSeconds(seconds: Int) {
        viewModelScope.launch {
            statsRepo.setWatchBufferSeconds(seconds)
            _watchBufferSeconds.value = seconds.coerceIn(1, 15)
        }
    }

    fun clearLogs() = statsRepo.clearLogs()

    fun trueServerNowMs(): Long = subRepo.trueServerNowMs()

    fun connectNordVpnSocksPreset(host: String, username: String, password: String) {
        val normalizedHost = host.trim().ifEmpty { "nl.socks.nordhold.net" }
        val cfg = ProxyConfigModel(
            enabled = true,
            protocol = com.example.proxy.ProxyProtocol.SOCKS5,
            host = normalizedHost,
            port = 1080,
            username = username.trim(),
            password = password
        )
        saveAndApplyProxy(cfg)
    }

    fun openExternalVpnApp() {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val nordIntent = pm.getLaunchIntentForPackage("com.nordvpn.android")
        val wgIntent = pm.getLaunchIntentForPackage("com.wireguard.android")
        val targetIntent = (nordIntent ?: wgIntent ?: Intent(Settings.ACTION_VPN_SETTINGS)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(targetIntent) }
            .onFailure {
                runCatching {
                    app.startActivity(
                        Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure {
                    _actionError.value = "Could not open VPN settings."
                }
            }
    }

    fun openOverlaySettings() {
        val pkg = getApplication<Application>().packageName
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$pkg")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(intent) }
    }
}
