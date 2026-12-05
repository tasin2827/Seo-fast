package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.AppConfig
import com.example.security.DeviceSecurityHelper
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Date
import java.util.UUID

val Context.sfDataStore by preferencesDataStore(name = AppConfig.PREFS_DATASTORE_NAME)

class SubscriptionRepository(private val context: Context) {

    private val auth = AppConfig.firebaseAuth(context)
    private val db = AppConfig.firestore(context)

    private val _subscriptionState = MutableStateFlow(UserSubscriptionState())
    val subscriptionState: StateFlow<UserSubscriptionState> = _subscriptionState.asStateFlow()

    private val _packages = MutableStateFlow(DEFAULT_PLACEHOLDER_PACKAGES)
    val packages: StateFlow<List<SubscriptionPackage>> = _packages.asStateFlow()

    @Volatile
    private var serverOffsetMs: Long? = null

    private var userListener: ListenerRegistration? = null
    private var paymentListener: ListenerRegistration? = null
    private var packagesListener: ListenerRegistration? = null

    private var latestUserSnap: DocumentSnapshot? = null
    private var latestPayments: List<DocumentSnapshot> = emptyList()
    private var trialDeviceKnownUsed: Boolean = false

    companion object {
        private val KEY_AWAITING_TRIAL = booleanPreferencesKey("awaiting_telegram_trial")
        private val KEY_TRIAL_LEFT_AT = longPreferencesKey("telegram_trial_left_at_elapsed")
    }

    fun trueServerNowMs(): Long {
        val offset = serverOffsetMs
        return if (offset != null) {
            SystemClock.elapsedRealtime() + offset
        } else {
            System.currentTimeMillis()
        }
    }

    suspend fun syncServerClock(): Result<Long> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not signed in."))
        val docRef = db.collection(AppConfig.COL_USERS).document(uid)
        val path = "${AppConfig.COL_USERS}/$uid"
        return try {
            val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
            docRef.update(
                mapOf(
                    "activeDeviceId" to hardwareId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val snap = docRef.get(Source.SERVER).await()
            val serverTs = snap.getTimestamp("updatedAt")
            if (serverTs != null) {
                val nowServer = serverTs.toDate().time
                serverOffsetMs = nowServer - SystemClock.elapsedRealtime()
                recomputeSubscriptionState()
                Result.success(nowServer)
            } else {
                Result.failure(IllegalStateException("Server timestamp unavailable."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isNotFound = (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.NOT_FOUND
            if (!isNotFound) {
                handleFirestoreError(e, OperationType.UPDATE, path)
            }
            Result.failure(e)
        }
    }

    fun startObserving(uid: String) {
        stopObserving()
        if (uid.isBlank()) return

        val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
        val userPath = "${AppConfig.COL_USERS}/$uid"

        // Check if physical device already consumed its 1-time trial
        db.collection(AppConfig.COL_TRIAL_DEVICES).document(hardwareId)
            .get(Source.SERVER)
            .addOnSuccessListener { snap ->
                trialDeviceKnownUsed = snap.exists()
                recomputeSubscriptionState()
            }
            .addOnFailureListener { e ->
                handleFirestoreError(e, OperationType.GET, "${AppConfig.COL_TRIAL_DEVICES}/$hardwareId")
            }

        userListener = db.collection(AppConfig.COL_USERS).document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.GET, userPath)
                    _subscriptionState.value = _subscriptionState.value.copy(
                        lastError = error.friendlyMessage()
                    )
                    return@addSnapshotListener
                }
                latestUserSnap = snapshot
                recomputeSubscriptionState()
            }

        paymentListener = db.collection(AppConfig.COL_PAYMENT_REQUESTS)
            .whereEqualTo("uid", uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, AppConfig.COL_PAYMENT_REQUESTS)
                    return@addSnapshotListener
                }
                latestPayments = snapshot?.documents.orEmpty()
                recomputeSubscriptionState()
            }

        observePackagesLive()
    }

    private fun observePackagesLive() {
        packagesListener = db.collection(AppConfig.COL_PACKAGES)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, AppConfig.COL_PACKAGES)
                    loadFallbackPackages()
                    return@addSnapshotListener
                }
                val parsed = parsePackageDocs(snapshot?.documents.orEmpty())
                if (parsed.isNotEmpty()) {
                    _packages.value = parsed
                } else {
                    loadFallbackPackages()
                }
            }
    }

    private fun loadFallbackPackages() {
        db.collection(AppConfig.COL_PLANS_FALLBACK).get()
            .addOnSuccessListener { snap ->
                val parsed = parsePackageDocs(snap.documents)
                if (parsed.isNotEmpty()) {
                    _packages.value = parsed
                } else {
                    db.collection(AppConfig.COL_APP_CONFIG)
                        .document(AppConfig.DOC_PACKAGES_CONFIG)
                        .get()
                        .addOnSuccessListener { cfgSnap ->
                            val listRaw = cfgSnap.get("items") as? List<*>
                            val fromCfg = listRaw?.mapIndexedNotNull { idx, item ->
                                val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
                                mapToPackage("cfg_$idx", map)
                            }.orEmpty()
                            if (fromCfg.isNotEmpty()) {
                                _packages.value = fromCfg
                            }
                        }
                }
            }
    }

    private fun parsePackageDocs(docs: List<DocumentSnapshot>): List<SubscriptionPackage> {
        return docs.mapNotNull { doc ->
            val data = doc.data ?: return@mapNotNull null
            mapToPackage(doc.id, data)
        }.filter { it.active }
            .sortedWith(compareBy<SubscriptionPackage> { it.sortOrder }.thenBy { it.durationDays })
    }

    private fun mapToPackage(id: String, data: Map<*, *>): SubscriptionPackage? {
        val active = (data["active"] as? Boolean) ?: true
        val name = (data["name"] as? String)?.trim().takeUnless { it.isNullOrEmpty() } ?: "Pro Plan"
        val price = (data["price"] as? Number)?.toDouble()
            ?: (data["priceBdt"] as? Number)?.toDouble()
            ?: return null
        val durationDays = (data["durationDays"] as? Number)?.toInt()
            ?: (data["days"] as? Number)?.toInt()
            ?: return null
        val usdRate = (data["usdRate"] as? Number)?.toDouble() ?: AppConfig.DEFAULT_USD_RATE
        val sortOrder = (data["sortOrder"] as? Number)?.toInt() ?: durationDays
        return SubscriptionPackage(
            id = id,
            name = name,
            price = price,
            durationDays = durationDays,
            usdRate = usdRate,
            active = active,
            sortOrder = sortOrder,
            isPlaceholder = false
        )
    }

    fun recomputeSubscriptionState() {
        val currentUser = auth.currentUser ?: return
        val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
        val userSnap = latestUserSnap
        val nowMs = trueServerNowMs()

        val boundDeviceId = userSnap?.getString("boundDeviceId").orEmpty()
        val deviceViolation = boundDeviceId.isNotEmpty() && boundDeviceId != hardwareId

        val userExpiresMs = parseFlexibleTimestampMillis(userSnap?.get("expiresAt"))
        var effectiveExpiresMs = userExpiresMs
        var effectivePlanType = userSnap?.getString("planType").orEmpty().ifEmpty { "none" }

        val paymentRecords = latestPayments.mapNotNull { doc ->
            val createdMs = parseFlexibleTimestampMillis(doc.get("createdAt"))
            val explicitExpiresMs = parseFlexibleTimestampMillis(doc.get("expiresAt"))
            val durationDays = (doc.get("durationDays") as? Number)?.toInt() ?: 15
            val status = doc.getString("status").orEmpty().lowercase()

            if (status == "approved") {
                val approvedExp = explicitExpiresMs ?: createdMs?.plus(durationDays * 86_400_000L)
                val prevExp = effectiveExpiresMs
                if (approvedExp != null && (prevExp == null || approvedExp > prevExp)) {
                    effectiveExpiresMs = approvedExp
                    effectivePlanType = doc.getString("packageName").orEmpty().ifEmpty { "paid" }
                }
            }

            PaymentRequestRecord(
                id = doc.id,
                uid = doc.getString("uid").orEmpty(),
                email = doc.getString("email").orEmpty(),
                packageId = doc.getString("packageId").orEmpty(),
                packageName = doc.getString("packageName").orEmpty(),
                durationDays = durationDays,
                amountBdt = (doc.get("amountBdt") as? Number)?.toDouble() ?: 0.0,
                amountUsd = (doc.get("amountUsd") as? Number)?.toDouble() ?: 0.0,
                method = doc.getString("method").orEmpty(),
                senderNumber = doc.getString("senderNumber").orEmpty(),
                trxId = doc.getString("trxId").orEmpty(),
                senderBinanceId = doc.getString("senderBinanceId").orEmpty(),
                status = status,
                createdAt = doc.getTimestamp("createdAt"),
                expiresAt = doc.getTimestamp("expiresAt")
            )
        }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }

        val hasUsedTrial = (userSnap?.getBoolean("hasUsedTrial") == true) || trialDeviceKnownUsed
        val finalExpMs = effectiveExpiresMs
        val isActive = !deviceViolation && finalExpMs != null && finalExpMs > nowMs

        _subscriptionState.value = UserSubscriptionState(
            uid = currentUser.uid,
            email = userSnap?.getString("email") ?: currentUser.email.orEmpty(),
            boundDeviceId = boundDeviceId,
            planType = if (isActive) effectivePlanType else if (effectiveExpiresMs != null) "expired" else "none",
            hasUsedTrial = hasUsedTrial,
            expiresAtMillis = effectiveExpiresMs,
            isActive = isActive,
            isTrialDeviceUsed = hasUsedTrial,
            serverTimeSynced = serverOffsetMs != null,
            deviceLockViolation = deviceViolation,
            pendingRequests = paymentRecords,
            lastError = null
        )
    }

    suspend fun markAwaitingTelegramTrial() {
        context.sfDataStore.edit { prefs ->
            prefs[KEY_AWAITING_TRIAL] = true
            prefs[KEY_TRIAL_LEFT_AT] = SystemClock.elapsedRealtime()
        }
    }

    suspend fun checkAndGrantTelegramTrialOnResume(): Result<Boolean> {
        val prefs = context.sfDataStore.data.first()
        val awaiting = prefs[KEY_AWAITING_TRIAL] ?: false
        val leftAt = prefs[KEY_TRIAL_LEFT_AT] ?: 0L
        if (!awaiting) return Result.success(false)

        val elapsedAway = SystemClock.elapsedRealtime() - leftAt
        if (elapsedAway < 0L) {
            context.sfDataStore.edit {
                it[KEY_AWAITING_TRIAL] = false
                it[KEY_TRIAL_LEFT_AT] = 0L
            }
            return Result.success(false)
        }
        if (elapsedAway < AppConfig.MIN_TELEGRAM_AWAY_MS) {
            return Result.success(false)
        }

        context.sfDataStore.edit {
            it[KEY_AWAITING_TRIAL] = false
            it[KEY_TRIAL_LEFT_AT] = 0L
        }

        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val hardwareId = DeviceSecurityHelper.getHardwareDeviceId(context)
        syncServerClock()
        val nowMs = trueServerNowMs()
        val expiresAt = Timestamp(Date(nowMs + AppConfig.TRIAL_DURATION_MINUTES * 60_000L))

        val trialRef = db.collection(AppConfig.COL_TRIAL_DEVICES).document(hardwareId)
        val userRef = db.collection(AppConfig.COL_USERS).document(uid)

        return try {
            db.runTransaction { tx ->
                val trialSnap = tx.get(trialRef)
                if (trialSnap.exists()) {
                    throw IllegalStateException("Free trial already used on this device.")
                }
                val userSnap = tx.get(userRef)
                if (userSnap.getBoolean("hasUsedTrial") == true) {
                    throw IllegalStateException("Free trial already claimed by this account.")
                }
                tx.set(
                    trialRef,
                    mapOf(
                        "deviceId" to hardwareId,
                        "uid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    userRef,
                    mapOf(
                        "hasUsedTrial" to true,
                        "planType" to "trial",
                        "expiresAt" to expiresAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            trialDeviceKnownUsed = true
            recomputeSubscriptionState()
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "${AppConfig.COL_TRIAL_DEVICES}/$hardwareId")
            Result.failure(IllegalStateException(e.friendlyMessage("Could not activate free trial.")))
        }
    }

    suspend fun redeemActivationCode(
        rawCode: String,
        targetPackageCard: SubscriptionPackage
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val enteredCode = rawCode.trim()
        if (enteredCode.length < 3 || enteredCode.length > 64 || !enteredCode.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
            return Result.failure(IllegalArgumentException("Invalid activation code format."))
        }

        syncServerClock()
        val nowMs = trueServerNowMs()
        val codeRef = db.collection(AppConfig.COL_ACTIVATION_CODES).document(enteredCode)
        val userRef = db.collection(AppConfig.COL_USERS).document(uid)
        val codePath = "${AppConfig.COL_ACTIVATION_CODES}/$enteredCode"

        return try {
            val codeSnap = codeRef.get(Source.SERVER).await()
            if (!codeSnap.exists()) {
                return Result.failure(IllegalArgumentException("Activation code not found."))
            }
            val isActive = codeSnap.getBoolean("active") == true
            if (!isActive) {
                return Result.failure(IllegalStateException("This activation code is disabled."))
            }
            val maxUses = (codeSnap.get("maxUses") as? Number)?.toInt() ?: 1
            val usedCount = (codeSnap.get("usedCount") as? Number)?.toInt() ?: 0
            if (usedCount >= maxUses) {
                return Result.failure(IllegalStateException("Activation code usage limit reached."))
            }

            val codeTarget = codeSnap.getString("targetPackage").orEmpty().ifEmpty { "any" }
            if (!codeTarget.equals("any", ignoreCase = true) &&
                !codeTarget.equals(targetPackageCard.id, ignoreCase = true) &&
                !codeTarget.equals(targetPackageCard.name, ignoreCase = true)
            ) {
                return Result.failure(
                    IllegalStateException("This code is only valid for the '$codeTarget' package.")
                )
            }

            val codeDuration = (codeSnap.get("durationDays") as? Number)?.toInt() ?: 0
            val effectiveDays = if (codeTarget.equals("any", ignoreCase = true) || codeDuration <= 0) {
                targetPackageCard.durationDays.coerceIn(1, 365)
            } else {
                codeDuration.coerceIn(1, 365)
            }

            db.runTransaction { tx ->
                val freshCode = tx.get(codeRef)
                val freshUser = tx.get(userRef)

                val freshActive = freshCode.getBoolean("active") == true
                val freshUsed = (freshCode.get("usedCount") as? Number)?.toInt() ?: 0
                val freshMax = (freshCode.get("maxUses") as? Number)?.toInt() ?: 1
                if (!freshActive || freshUsed >= freshMax) {
                    throw IllegalStateException("Code expired or already redeemed.")
                }

                val existingExp = parseFlexibleTimestampMillis(freshUser.get("expiresAt")) ?: nowMs
                val baseStart = maxOf(nowMs, existingExp)
                val maxCapMs = nowMs + 365L * 86_400_000L
                val nextExpiryMs = minOf(baseStart + effectiveDays * 86_400_000L, maxCapMs)

                tx.update(
                    codeRef,
                    mapOf(
                        "usedCount" to freshUsed + 1,
                        "lastUsedBy" to uid,
                        "lastUsedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    userRef,
                    mapOf(
                        "planType" to targetPackageCard.name.take(64).ifEmpty { "paid" },
                        "expiresAt" to Timestamp(Date(nextExpiryMs)),
                        "lastActivatedCode" to enteredCode,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            recomputeSubscriptionState()
            Result.success("${targetPackageCard.name} ($effectiveDays Days) activated!")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, codePath)
            Result.failure(IllegalStateException(e.friendlyMessage("Activation code failed.")))
        }
    }

    suspend fun submitPaymentRequest(
        pkg: SubscriptionPackage,
        method: PaymentMethod,
        senderNumber: String,
        trxId: String,
        senderBinanceId: String,
        screenshotUri: Uri?
    ): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in."))

        val cleanSender = senderNumber.trim()
        val cleanTrx = trxId.trim()
        val cleanBinance = senderBinanceId.trim()

        if (method == PaymentMethod.BINANCE) {
            if (cleanBinance.length < 3) {
                return Result.failure(IllegalArgumentException("Enter your Binance Pay ID."))
            }
            if (screenshotUri == null) {
                return Result.failure(IllegalArgumentException("Please attach the Binance payment screenshot."))
            }
        } else {
            if (cleanSender.length < 6) {
                return Result.failure(IllegalArgumentException("Enter a valid sender mobile number."))
            }
            if (cleanTrx.length < 4 || !cleanTrx.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                return Result.failure(IllegalArgumentException("Enter a valid alphanumeric TrxID."))
            }
        }

        val screenshotBase64 = if (screenshotUri != null) {
            compressImageToBase64(screenshotUri)
                ?: return Result.failure(IllegalArgumentException("Failed to process selected screenshot."))
        } else {
            null
        }

        val reqId = "req_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val reqRef = db.collection(AppConfig.COL_PAYMENT_REQUESTS).document(reqId)

        val payload = mutableMapOf<String, Any?>(
            "uid" to user.uid,
            "email" to (user.email ?: "user@sfautopro.app"),
            "packageId" to pkg.id,
            "packageName" to pkg.name,
            "durationDays" to pkg.durationDays,
            "amountBdt" to pkg.price,
            "amountUsd" to ((pkg.usdAmount * 100.0).let { kotlin.math.round(it) / 100.0 }),
            "method" to method.wireValue,
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (method == PaymentMethod.BINANCE) {
            payload["senderBinanceId"] = cleanBinance
            payload["screenshotBase64"] = screenshotBase64
        } else {
            payload["senderNumber"] = cleanSender
            payload["trxId"] = cleanTrx
        }

        val filteredPayload = payload.filterValues { it != null }

        return try {
            if (method == PaymentMethod.BINANCE) {
                reqRef.set(filteredPayload).await()
            } else {
                val trxRef = db.collection(AppConfig.COL_USED_TRX_IDS).document(cleanTrx)
                db.runTransaction { tx ->
                    val existingTrx = tx.get(trxRef)
                    if (existingTrx.exists()) {
                        throw IllegalStateException("This Transaction ID has already been submitted.")
                    }
                    tx.set(
                        trxRef,
                        mapOf(
                            "uid" to user.uid,
                            "trxId" to cleanTrx,
                            "method" to method.wireValue,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(reqRef, filteredPayload)
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "${AppConfig.COL_PAYMENT_REQUESTS}/$reqId")
            Result.failure(IllegalStateException(e.friendlyMessage("Failed to submit payment request.")))
        }
    }

    private suspend fun compressImageToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }

            val maxDim = 800
            var sampleSize = 1
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            while (w / sampleSize > maxDim * 2 || h / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@withContext null

            val scale = minOf(
                maxDim.toFloat() / rawBitmap.width.toFloat(),
                maxDim.toFloat() / rawBitmap.height.toFloat(),
                1f
            )
            val scaledBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                ).also { if (it != rawBitmap) rawBitmap.recycle() }
            } else {
                rawBitmap
            }

            var workingBitmap = scaledBitmap
            val out = ByteArrayOutputStream()
            var quality = 65
            workingBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            while (out.size() > 145_000 && quality > 25) {
                out.reset()
                quality -= 10
                workingBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            while (out.size() > 175_000 && workingBitmap.width > 120 && workingBitmap.height > 120) {
                val smaller = Bitmap.createScaledBitmap(
                    workingBitmap,
                    (workingBitmap.width / 2).coerceAtLeast(1),
                    (workingBitmap.height / 2).coerceAtLeast(1),
                    true
                )
                if (smaller != workingBitmap) workingBitmap.recycle()
                workingBitmap = smaller
                out.reset()
                workingBitmap.compress(Bitmap.CompressFormat.JPEG, 45, out)
            }
            workingBitmap.recycle()

            val bytes = out.toByteArray()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (encoded.length > 245_000) null else encoded
        } catch (_: Throwable) {
            null
        }
    }

    fun stopObserving() {
        userListener?.remove()
        userListener = null
        paymentListener?.remove()
        paymentListener = null
        packagesListener?.remove()
        packagesListener = null
        latestUserSnap = null
        latestPayments = emptyList()
    }
}
