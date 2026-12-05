package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.ServiceLocator
import com.example.service.AutomationForegroundService
import com.example.ui.AppViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.MainShellScreen
import com.example.ui.screens.SubscriptionScreen
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DangerBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ObsidianTealBg
import com.example.ui.theme.SfAutoProTheme
import com.example.ui.theme.SoftMint

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServiceLocator.init(applicationContext)
        ServiceLocator.webViewManager.updateContextForActivity(this)
        enableEdgeToEdge()

        setContent {
            SfAutoProTheme {
                val viewModel: AppViewModel = viewModel()
                val integrityError by viewModel.integrityError.collectAsStateWithLifecycle()
                val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
                val authLoading by viewModel.authLoading.collectAsStateWithLifecycle()
                val authError by viewModel.authError.collectAsStateWithLifecycle()
                val authInfo by viewModel.authInfo.collectAsStateWithLifecycle()
                val subState by viewModel.subscriptionState.collectAsStateWithLifecycle()
                val packages by viewModel.packages.collectAsStateWithLifecycle()
                val subBusy by viewModel.subBusy.collectAsStateWithLifecycle()
                val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
                val actionError by viewModel.actionError.collectAsStateWithLifecycle()

                var showPlansOverride by remember(currentUser?.uid) { mutableStateOf(false) }

                // Runtime POST_NOTIFICATIONS request on Android 13+ (API 33+)
                val notificationPermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                    onResult = { }
                )
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                // Lifecycle observer: Telegram trial on ON_RESUME + 1px overlay reparenting on ON_STOP/ON_START
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> {
                                ServiceLocator.webViewManager.updateContextForActivity(this@MainActivity)
                                ServiceLocator.webViewManager.detachOverlayIfPresent()
                            }
                            Lifecycle.Event.ON_RESUME -> {
                                viewModel.onAppResumed()
                            }
                            Lifecycle.Event.ON_STOP -> {
                                if (ServiceLocator.youtubeEngine.state.value.isRunning) {
                                    ServiceLocator.webViewManager.resetContextToApplication(applicationContext)
                                    ServiceLocator.webViewManager.attachTo1pxOverlay(applicationContext)
                                }
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                if (integrityError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianTealBg)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = DangerBg,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, DangerRed),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Blocked",
                                    tint = DangerRed,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Security Block",
                                    color = CrispWhite,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = integrityError.orEmpty(),
                                    color = SoftMint,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    val screenStage = when {
                        currentUser == null -> "auth"
                        !subState.isActive || showPlansOverride -> "subscription"
                        else -> "main"
                    }

                    Crossfade(targetState = screenStage, label = "root_navigation") { stage ->
                        when (stage) {
                            "auth" -> AuthScreen(
                                isLoading = authLoading,
                                errorMessage = authError,
                                infoMessage = authInfo,
                                hardwareDeviceId = viewModel.hardwareDeviceId,
                                onLogin = viewModel::login,
                                onSignUp = viewModel::signUp,
                                onForgotPassword = viewModel::sendPasswordReset,
                                onClearMessages = viewModel::clearAuthMessages
                            )
                            "subscription" -> key(currentUser?.uid) {
                                BackHandler(enabled = showPlansOverride && subState.isActive) {
                                    showPlansOverride = false
                                }
                                SubscriptionScreen(
                                    subState = subState,
                                    packages = packages,
                                    isBusy = subBusy,
                                    actionMessage = actionMessage,
                                    actionError = actionError,
                                    onStartTrial = viewModel::openTelegramForTrial,
                                    onRedeemCode = viewModel::redeemActivationCode,
                                    onSubmitPayment = viewModel::submitPaymentRequest,
                                    onSignOut = viewModel::signOut,
                                    onBackToApp = if (subState.isActive) {
                                        { showPlansOverride = false }
                                    } else null
                                )
                            }
                            else -> key(currentUser?.uid) {
                                MainShellScreen(
                                    viewModel = viewModel,
                                    onOpenPlans = { showPlansOverride = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        ServiceLocator.webViewManager.resetContextToApplication(applicationContext)
        super.onDestroy()
    }
}
