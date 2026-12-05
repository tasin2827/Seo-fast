package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppConfig
import com.example.data.PaymentMethod
import com.example.data.SubscriptionPackage
import com.example.data.UserSubscriptionState
import com.example.ui.components.EmeraldCard
import com.example.ui.components.EmeraldTextField
import com.example.ui.components.ShimmerGradientButton
import com.example.ui.components.ShimmerSmallButton
import com.example.ui.theme.BrightCyan
import com.example.ui.theme.CardBorderEmerald
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DangerBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldInputBg
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSlateCard
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianTealBg
import com.example.ui.theme.SoftMint
import com.example.ui.theme.WarningAmber
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionScreen(
    subState: UserSubscriptionState,
    packages: List<SubscriptionPackage>,
    isBusy: Boolean,
    actionMessage: String?,
    actionError: String?,
    onStartTrial: () -> Unit,
    onRedeemCode: (String, SubscriptionPackage) -> Unit,
    onSubmitPayment: (SubscriptionPackage, PaymentMethod, String, String, String, Uri?, () -> Unit) -> Unit,
    onSignOut: () -> Unit,
    onBackToApp: (() -> Unit)? = null
) {
    val codeInputs = remember { mutableStateMapOf<String, String>() }
    var selectedPkgForBuy by remember { mutableStateOf<SubscriptionPackage?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianTealBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SF AutoPro Plans",
                        color = CrispWhite,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subState.email.ifEmpty { "Account Subscription" },
                        color = SoftMint,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onBackToApp != null && subState.isActive) {
                        ShimmerSmallButton(
                            text = "Back",
                            onClick = onBackToApp,
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = CrispWhite,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    ShimmerSmallButton(
                        text = "Logout",
                        onClick = onSignOut,
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Logout",
                                tint = CrispWhite,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            if (!actionError.isNullOrBlank()) {
                Surface(
                    color = DangerBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = actionError,
                        color = CrispWhite,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!actionMessage.isNullOrBlank()) {
                Surface(
                    color = EmeraldInputBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, EmeraldPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = actionMessage,
                        color = SoftMint,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Status + 30-Min Free Trial Card
            EmeraldCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = if (subState.isActive) EmeraldPrimary else WarningAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (subState.isActive) "Active Plan: ${subState.planType}"
                        else "Subscription Required",
                        color = CrispWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (subState.isTrialDeviceUsed) {
                        "30-Minute Telegram Free Trial has already been claimed on this device."
                    } else {
                        "Join our Telegram channel and stay 5+ seconds to unlock a one-time 30-Minute Free Trial."
                    },
                    color = SoftMint,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                ShimmerGradientButton(
                    onClick = onStartTrial,
                    enabled = !subState.isTrialDeviceUsed && !isBusy,
                    testTag = "free_trial_button",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = CrispWhite, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (subState.isTrialDeviceUsed) "30-Min Trial Used" else "Get 30-Min Free Trial",
                        color = CrispWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Dynamic Packages + Inline Activation Code box per package
            packages.forEach { pkg ->
                val enteredCode = codeInputs[pkg.id].orEmpty()
                EmeraldCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pkg.name,
                                color = CrispWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = pkg.formattedPriceLine(),
                                color = EmeraldPrimary,
                                fontSize = 15.sp,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = EmeraldInputBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CardBorderEmerald)
                        ) {
                            Text(
                                text = "${pkg.durationDays} Days",
                                color = SoftMint,
                                fontSize = 12.sp,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    ShimmerGradientButton(
                        onClick = { selectedPkgForBuy = pkg },
                        enabled = !isBusy,
                        testTag = "buy_now_${pkg.id}",
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Buy Now",
                            color = CrispWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EmeraldTextField(
                            value = enteredCode,
                            onValueChange = { codeInputs[pkg.id] = it },
                            label = "Activation Code",
                            placeholder = "Enter secret code",
                            leadingIcon = {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = SoftMint, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "code_input_${pkg.id}"
                        )
                        ShimmerSmallButton(
                            text = "Activate",
                            onClick = { onRedeemCode(enteredCode, pkg) },
                            enabled = enteredCode.isNotBlank() && !isBusy,
                            testTag = "activate_code_${pkg.id}"
                        )
                    }
                }
            }

            // Recent Payment Requests Status
            if (subState.pendingRequests.isNotEmpty()) {
                EmeraldCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Recent Payment Requests",
                        color = CrispWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    subState.pendingRequests.take(5).forEach { req ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${req.packageName} (${req.method.uppercase()})",
                                color = SoftMint,
                                fontSize = 13.sp
                            )
                            Text(
                                text = req.status.uppercase(),
                                color = when (req.status.lowercase()) {
                                    "approved" -> EmeraldPrimary
                                    "rejected" -> DangerRed
                                    else -> WarningAmber
                                },
                                fontSize = 12.sp,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    selectedPkgForBuy?.let { pkg ->
        ModalBottomSheet(
            onDismissRequest = { selectedPkgForBuy = null },
            containerColor = EmeraldSlateCard,
            contentColor = CrispWhite
        ) {
            BuyNowPaymentSheet(
                pkg = pkg,
                isBusy = isBusy,
                onSubmit = { method, senderNum, trxId, binanceId, uri ->
                    onSubmitPayment(pkg, method, senderNum, trxId, binanceId, uri) {
                        selectedPkgForBuy = null
                    }
                }
            )
        }
    }
}

@Composable
private fun BuyNowPaymentSheet(
    pkg: SubscriptionPackage,
    isBusy: Boolean,
    onSubmit: (PaymentMethod, String, String, String, Uri?) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var method by remember { mutableStateOf(PaymentMethod.NAGAD) }
    var senderNumber by remember { mutableStateOf("") }
    var trxId by remember { mutableStateOf("") }
    var senderBinanceId by remember { mutableStateOf("") }
    var screenshotUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) screenshotUri = uri }
    )

    val usdFormatted = String.format(Locale.US, "$%.2f", pkg.usdAmount)
    val centsCount = (pkg.usdAmount * 100).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Pay for ${pkg.name} (${pkg.durationDays} Days)",
            color = CrispWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = pkg.formattedPriceLine(),
            color = EmeraldPrimary,
            fontSize = 15.sp,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PaymentMethod.entries.forEach { m ->
                ShimmerSmallButton(
                    text = when (m) {
                        PaymentMethod.NAGAD -> "Nagad"
                        PaymentMethod.BKASH -> "bKash"
                        PaymentMethod.BINANCE -> "Binance"
                    },
                    onClick = { method = m },
                    selected = method == m,
                    modifier = Modifier.weight(1f),
                    testTag = "pay_method_${m.wireValue}"
                )
            }
        }

        val targetAccount = when (method) {
            PaymentMethod.NAGAD -> AppConfig.NAGAD_NUMBER
            PaymentMethod.BKASH -> AppConfig.BKASH_NUMBER
            PaymentMethod.BINANCE -> AppConfig.BINANCE_PAY_ID
        }
        val targetLabel = when (method) {
            PaymentMethod.NAGAD -> "Nagad Personal Number"
            PaymentMethod.BKASH -> "bKash Personal Number"
            PaymentMethod.BINANCE -> "Binance Pay ID"
        }

        Surface(
            color = EmeraldInputBg,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, CardBorderEmerald),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = targetLabel, color = SoftMint, fontSize = 11.sp)
                    Text(
                        text = targetAccount,
                        color = CrispWhite,
                        fontSize = 16.sp,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                    if (method == PaymentMethod.BINANCE) {
                        Text(
                            text = "Payable: $usdFormatted ($centsCount Cents)",
                            color = BrightCyan,
                            fontSize = 12.sp,
                            fontFamily = MonoFontFamily
                        )
                    }
                }
                ShimmerSmallButton(
                    text = "Copy",
                    onClick = {
                        clipboard.setText(AnnotatedString(targetAccount))
                        Toast.makeText(context, "Copied: $targetAccount", Toast.LENGTH_SHORT).show()
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = CrispWhite, modifier = Modifier.size(14.dp))
                    },
                    testTag = "copy_payment_target"
                )
            }
        }

        if (method == PaymentMethod.BINANCE) {
            EmeraldTextField(
                value = senderBinanceId,
                onValueChange = { senderBinanceId = it },
                label = "Your Binance ID",
                placeholder = "e.g., 123456789",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                testTag = "binance_sender_id_input"
            )
            ShimmerSmallButton(
                text = if (screenshotUri != null) "Screenshot Attached ✓" else "Attach Payment Screenshot",
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (screenshotUri != null) Icons.Rounded.CheckCircle else Icons.Rounded.Image,
                        contentDescription = null,
                        tint = CrispWhite,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "pick_screenshot_button"
            )
        } else {
            EmeraldTextField(
                value = senderNumber,
                onValueChange = { senderNumber = it },
                label = "Sender Mobile Number",
                placeholder = "01XXXXXXXXX",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                testTag = "sender_number_input"
            )
            EmeraldTextField(
                value = trxId,
                onValueChange = { trxId = it },
                label = "Transaction ID (TrxID)",
                placeholder = "Unique TrxID",
                testTag = "trx_id_input"
            )
        }

        ShimmerGradientButton(
            onClick = { onSubmit(method, senderNumber, trxId, senderBinanceId, screenshotUri) },
            isLoading = isBusy,
            enabled = !isBusy,
            testTag = "submit_payment_button",
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Submit Payment",
                color = CrispWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}
