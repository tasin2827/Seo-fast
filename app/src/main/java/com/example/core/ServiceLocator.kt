package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import com.example.audio.CaptchaAlarmManager
import com.example.automation.SeoFastYouTubeEngine
import com.example.automation.WebViewManager
import com.example.data.AuthRepository
import com.example.data.StatsRepository
import com.example.data.SubscriptionRepository
import com.example.proxy.ProxyManager

@SuppressLint("StaticFieldLeak")
object ServiceLocator {

    @Volatile
    private var initialized = false

    lateinit var authRepository: AuthRepository
        private set
    lateinit var subscriptionRepository: SubscriptionRepository
        private set
    lateinit var statsRepository: StatsRepository
        private set
    lateinit var proxyManager: ProxyManager
        private set
    lateinit var captchaAlarmManager: CaptchaAlarmManager
        private set
    lateinit var webViewManager: WebViewManager
        private set
    lateinit var youtubeEngine: SeoFastYouTubeEngine
        private set

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            authRepository = AuthRepository(appCtx)
            subscriptionRepository = SubscriptionRepository(appCtx)
            statsRepository = StatsRepository(appCtx)
            proxyManager = ProxyManager(appCtx)
            captchaAlarmManager = CaptchaAlarmManager(appCtx)
            webViewManager = WebViewManager(appCtx)
            youtubeEngine = SeoFastYouTubeEngine(
                webViewManager = webViewManager,
                statsRepository = statsRepository,
                captchaAlarmManager = captchaAlarmManager,
                proxyManager = proxyManager,
                subscriptionRepository = subscriptionRepository
            )
            initialized = true
        }
    }
}
