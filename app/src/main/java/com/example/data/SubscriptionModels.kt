package com.example.data

import androidx.annotation.Keep
import com.example.core.AppConfig
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

@Keep
@IgnoreExtraProperties
data class SubscriptionPackage(
    @DocumentId val id: String = "",
    val name: String = "Pro Plan",
    val price: Double = 50.0,
    val durationDays: Int = 15,
    val usdRate: Double = AppConfig.DEFAULT_USD_RATE,
    val active: Boolean = true,
    val sortOrder: Int = 0,
    val isPlaceholder: Boolean = false
) {
    val usdAmount: Double
        get() {
            val rate = if (usdRate > 0.0) usdRate else AppConfig.DEFAULT_USD_RATE
            return price / rate
        }

    fun formattedPriceLine(): String {
        val bdtInt = price.roundToInt()
        val usd = usdAmount
        val usdFormatted = String.format(Locale.US, "$%.2f", usd)
        val centsLabel = if (usd < 1.0) {
            " (${(usd * 100).roundToInt()} Cents)"
        } else {
            ""
        }
        return "$bdtInt ৳ • $usdFormatted$centsLabel"
    }
}

enum class PaymentMethod(val wireValue: String, val label: String) {
    NAGAD("nagad", "Nagad (Personal)"),
    BKASH("bkash", "bKash (Personal)"),
    BINANCE("binance", "Binance Pay")
}

@Keep
@IgnoreExtraProperties
data class PaymentRequestRecord(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val packageId: String = "",
    val packageName: String = "",
    val durationDays: Int = 15,
    val amountBdt: Double = 0.0,
    val amountUsd: Double = 0.0,
    val method: String = "",
    val senderNumber: String = "",
    val trxId: String = "",
    val senderBinanceId: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
    val expiresAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSubscriptionState(
    val uid: String = "",
    val email: String = "",
    val boundDeviceId: String = "",
    val planType: String = "none",
    @get:PropertyName("hasUsedTrial") @PropertyName("hasUsedTrial")
    val hasUsedTrial: Boolean = false,
    val expiresAtMillis: Long? = null,
    val isActive: Boolean = false,
    val isTrialDeviceUsed: Boolean = false,
    val serverTimeSynced: Boolean = false,
    val deviceLockViolation: Boolean = false,
    val pendingRequests: List<PaymentRequestRecord> = emptyList(),
    val lastError: String? = null
)

fun parseFlexibleTimestampMillis(raw: Any?): Long? {
    return when (raw) {
        null -> null
        is Timestamp -> raw.toDate().time
        is Number -> {
            val v = raw.toLong()
            if (v <= 0L) null else if (v < 10_000_000_000L) v * 1000L else v
        }
        is String -> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            trimmed.toLongOrNull()?.let { num ->
                return if (num < 10_000_000_000L) num * 1000L else num
            }
            runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrNull()
        }
        else -> null
    }
}

val DEFAULT_PLACEHOLDER_PACKAGES = listOf(
    SubscriptionPackage(
        id = "placeholder_15d",
        name = "Starter 15 Days",
        price = 50.0,
        durationDays = 15,
        usdRate = AppConfig.DEFAULT_USD_RATE,
        active = true,
        sortOrder = 1,
        isPlaceholder = true
    ),
    SubscriptionPackage(
        id = "placeholder_30d",
        name = "Pro 30 Days",
        price = 100.0,
        durationDays = 30,
        usdRate = AppConfig.DEFAULT_USD_RATE,
        active = true,
        sortOrder = 2,
        isPlaceholder = true
    )
)
