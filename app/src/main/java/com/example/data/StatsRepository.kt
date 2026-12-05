package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.core.AppConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DailyStatsSnapshot(
    val dateKey: String = todayDateKey(),
    val ytCompleted: Int = 0,
    val surfCompleted: Int = 0,
    val captchaHits: Int = 0,
    val activeSeconds: Long = 0L,
    val lastBalance: String = "0.00 ₽",
    val earningsRub: Double = 0.0
)

fun todayDateKey(): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

class StatsRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statsMutex = Mutex()
    private val auth = AppConfig.firebaseAuth(context)
    private val db = AppConfig.firestore(context)

    private val _dailyStats = MutableStateFlow(DailyStatsSnapshot())
    val dailyStats: StateFlow<DailyStatsSnapshot> = _dailyStats.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<String>>(emptyList())
    val consoleLogs: StateFlow<List<String>> = _consoleLogs.asStateFlow()

    companion object {
        private val KEY_DATE = stringPreferencesKey("stats_date_key")
        private val KEY_YT_DONE = intPreferencesKey("stats_yt_done")
        private val KEY_SURF_DONE = intPreferencesKey("stats_surf_done")
        private val KEY_CAPTCHA_HITS = intPreferencesKey("stats_captcha_hits")
        private val KEY_ACTIVE_SECS = longPreferencesKey("stats_active_secs")
        private val KEY_LAST_BALANCE = stringPreferencesKey("stats_last_balance")
        private val KEY_EARNINGS_RUB = doublePreferencesKey("stats_earnings_rub")
        private val KEY_BUFFER_SECS = intPreferencesKey("watch_buffer_seconds")
    }

    private var initialBalanceNumeric: Double? = null

    suspend fun loadTodayStats() = statsMutex.withLock {
        val today = todayDateKey()
        val prefs = context.sfDataStore.data.first()
        val storedDate = prefs[KEY_DATE]
        val snapshot = if (storedDate == today) {
            DailyStatsSnapshot(
                dateKey = today,
                ytCompleted = prefs[KEY_YT_DONE] ?: 0,
                surfCompleted = prefs[KEY_SURF_DONE] ?: 0,
                captchaHits = prefs[KEY_CAPTCHA_HITS] ?: 0,
                activeSeconds = prefs[KEY_ACTIVE_SECS] ?: 0L,
                lastBalance = prefs[KEY_LAST_BALANCE] ?: "0.00 ₽",
                earningsRub = prefs[KEY_EARNINGS_RUB] ?: 0.0
            )
        } else {
            context.sfDataStore.edit {
                it[KEY_DATE] = today
                it[KEY_YT_DONE] = 0
                it[KEY_SURF_DONE] = 0
                it[KEY_CAPTCHA_HITS] = 0
                it[KEY_ACTIVE_SECS] = 0L
                it[KEY_EARNINGS_RUB] = 0.0
            }
            DailyStatsSnapshot(
                dateKey = today,
                lastBalance = prefs[KEY_LAST_BALANCE] ?: "0.00 ₽"
            )
        }
        _dailyStats.value = snapshot
    }

    suspend fun getWatchBufferSeconds(): Int {
        val prefs = context.sfDataStore.data.first()
        return (prefs[KEY_BUFFER_SECS] ?: AppConfig.DEFAULT_WATCH_BUFFER_SECONDS).coerceIn(1, 15)
    }

    suspend fun setWatchBufferSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 15)
        context.sfDataStore.edit { it[KEY_BUFFER_SECS] = clamped }
    }

    fun appendLog(line: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$time] $line"
        val updated = (_consoleLogs.value + entry).takeLast(200)
        _consoleLogs.value = updated
    }

    fun clearLogs() {
        _consoleLogs.value = emptyList()
    }

    fun recordYoutubeCompleted(scrapedBalanceText: String?) {
        scope.launch {
            statsMutex.withLock {
                ensureTodayRollover()
                val cur = _dailyStats.value
                val updatedBalance = scrapedBalanceText?.takeIf { it.isNotBlank() } ?: cur.lastBalance
                val parsedBalance = parseNumericBalance(updatedBalance)
                var nextEarnings = cur.earningsRub
                if (parsedBalance != null) {
                    val base = initialBalanceNumeric
                    if (base == null) {
                        initialBalanceNumeric = parsedBalance
                    } else if (parsedBalance > base) {
                        nextEarnings = (parsedBalance - base).coerceAtLeast(cur.earningsRub)
                    }
                }
                val next = cur.copy(
                    ytCompleted = cur.ytCompleted + 1,
                    lastBalance = updatedBalance,
                    earningsRub = nextEarnings
                )
                persistStats(next)
            }
        }
    }

    fun updateScrapedBalance(scrapedBalanceText: String?) {
        if (scrapedBalanceText.isNullOrBlank()) return
        scope.launch {
            statsMutex.withLock {
                ensureTodayRollover()
                val cur = _dailyStats.value
                val parsedBalance = parseNumericBalance(scrapedBalanceText)
                var nextEarnings = cur.earningsRub
                if (parsedBalance != null) {
                    val base = initialBalanceNumeric
                    if (base == null) {
                        initialBalanceNumeric = parsedBalance
                    } else if (parsedBalance > base) {
                        nextEarnings = (parsedBalance - base).coerceAtLeast(cur.earningsRub)
                    }
                }
                val next = cur.copy(
                    lastBalance = scrapedBalanceText,
                    earningsRub = nextEarnings
                )
                persistStats(next)
            }
        }
    }

    fun recordCaptchaHit() {
        scope.launch {
            statsMutex.withLock {
                ensureTodayRollover()
                val cur = _dailyStats.value
                persistStats(cur.copy(captchaHits = cur.captchaHits + 1))
            }
        }
    }

    fun incrementActiveSecond() {
        scope.launch {
            statsMutex.withLock {
                ensureTodayRollover()
                val cur = _dailyStats.value
                val next = cur.copy(activeSeconds = cur.activeSeconds + 1L)
                _dailyStats.value = next
                if (next.activeSeconds % 15L == 0L) {
                    persistStats(next)
                }
            }
        }
    }

    private suspend fun ensureTodayRollover() {
        val today = todayDateKey()
        if (_dailyStats.value.dateKey != today) {
            initialBalanceNumeric = null
            val reset = DailyStatsSnapshot(dateKey = today, lastBalance = _dailyStats.value.lastBalance)
            persistStats(reset)
        }
    }

    private suspend fun persistStats(stats: DailyStatsSnapshot) {
        _dailyStats.value = stats
        context.sfDataStore.edit { prefs ->
            prefs[KEY_DATE] = stats.dateKey
            prefs[KEY_YT_DONE] = stats.ytCompleted
            prefs[KEY_SURF_DONE] = stats.surfCompleted
            prefs[KEY_CAPTCHA_HITS] = stats.captchaHits
            prefs[KEY_ACTIVE_SECS] = stats.activeSeconds
            prefs[KEY_LAST_BALANCE] = stats.lastBalance
            prefs[KEY_EARNINGS_RUB] = stats.earningsRub
        }

        val uid = auth.currentUser?.uid ?: return
        val docPath = "${AppConfig.COL_USERS}/$uid/${AppConfig.COL_DAILY_STATS}/${stats.dateKey}"
        val payload = mapOf(
            "dateKey" to stats.dateKey,
            "ytCompleted" to stats.ytCompleted,
            "surfCompleted" to stats.surfCompleted,
            "captchaHits" to stats.captchaHits,
            "activeSeconds" to stats.activeSeconds.toInt(),
            "lastBalance" to stats.lastBalance.take(40),
            "earningsRub" to stats.earningsRub,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection(AppConfig.COL_USERS)
            .document(uid)
            .collection(AppConfig.COL_DAILY_STATS)
            .document(stats.dateKey)
            .set(payload, SetOptions.merge())
            .addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.WRITE, docPath)
            }
    }

    private fun parseNumericBalance(text: String): Double? {
        val match = Regex("([0-9]+(?:[.,][0-9]+)?)").find(text) ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()
    }
}
