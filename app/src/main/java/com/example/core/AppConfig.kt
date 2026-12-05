package com.example.core

import android.content.Context
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object AppConfig {
    private const val TARGET_FIREBASE_APP_NAME = "seoFastTarget"

    const val SEO_FAST_YOUTUBE_URL = "https://seo-fast.ru/work_youtube"
    const val SEO_FAST_SURF_URL = "https://seo-fast.ru/work_surfing"
    const val TELEGRAM_TRIAL_URL = "https://t.me/autoearn25"

    const val NAGAD_NUMBER = "01905424467"
    const val BKASH_NUMBER = "01586121973"
    const val BINANCE_PAY_ID = "919132377"
    const val DEFAULT_USD_RATE = 125.0

    const val TRIAL_DURATION_MINUTES = 30L
    const val MIN_TELEGRAM_AWAY_MS = 5_000L
    const val DEFAULT_WATCH_BUFFER_SECONDS = 4

    const val PREFS_DATASTORE_NAME = "sf_autopro_prefs"

    const val COL_USERS = "users"
    const val COL_TRIAL_DEVICES = "trial_devices"
    const val COL_PACKAGES = "packages"
    const val COL_PLANS_FALLBACK = "plans"
    const val COL_APP_CONFIG = "app_config"
    const val DOC_PACKAGES_CONFIG = "packages"
    const val COL_ACTIVATION_CODES = "activation_codes"
    const val COL_PAYMENT_REQUESTS = "payment_requests"
    const val COL_USED_TRX_IDS = "used_trx_ids"
    const val COL_DAILY_STATS = "daily_stats"

    @Volatile
    private var cachedFirebaseApp: FirebaseApp? = null

    fun getTargetFirebaseApp(context: Context): FirebaseApp {
        cachedFirebaseApp?.let { return it }
        synchronized(this) {
            cachedFirebaseApp?.let { return it }
            val appCtx = context.applicationContext
            val existing = FirebaseApp.getApps(appCtx).firstOrNull { it.name == TARGET_FIREBASE_APP_NAME }
            if (existing != null) {
                cachedFirebaseApp = existing
                return existing
            }
            val options = FirebaseOptions.Builder()
                .setApiKey(appCtx.getString(R.string.sf_firebase_api_key))
                .setApplicationId(appCtx.getString(R.string.sf_firebase_app_id))
                .setProjectId(appCtx.getString(R.string.sf_firebase_project_id))
                .setStorageBucket(appCtx.getString(R.string.sf_firebase_storage_bucket))
                .setGcmSenderId(appCtx.getString(R.string.sf_firebase_messaging_sender_id))
                .build()
            val initialized = FirebaseApp.initializeApp(appCtx, options, TARGET_FIREBASE_APP_NAME)
            cachedFirebaseApp = initialized
            return initialized
        }
    }

    fun firebaseAuth(context: Context): FirebaseAuth {
        return FirebaseAuth.getInstance(getTargetFirebaseApp(context))
    }

    fun currentFirebaseAuthOrNull(): FirebaseAuth? {
        return cachedFirebaseApp?.let { FirebaseAuth.getInstance(it) }
    }

    fun firestore(context: Context): FirebaseFirestore {
        return FirebaseFirestore.getInstance(getTargetFirebaseApp(context))
    }
}
