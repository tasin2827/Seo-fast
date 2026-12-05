package com.example.security

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaDrm
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.example.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class IntegrityResult(
    val isClean: Boolean,
    val reason: String? = null
)

object DeviceSecurityHelper {

    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    private val VIRTUAL_KEYWORDS = listOf(
        "parallel",
        "dualspace",
        "dualaid",
        "excelliance",
        "virtual",
        "libva++",
        "exposed",
        "lbe",
        "ludashi",
        "2accounts",
        "multi",
        "cloner",
        "shelter",
        "island",
        "sandhook"
    )

    fun checkAppIntegrity(context: Context): IntegrityResult {
        // Layer 1: Secondary Android user profile check (Dual Apps / Work Profile / User 10 / 999)
        val userHandleId = Process.myUid() / 100000
        if (userHandleId != 0) {
            return IntegrityResult(
                isClean = false,
                reason = "Blocked: Dual App or secondary user profile detected (User $userHandleId)."
            )
        }

        // Layer 2: Package ID and exact sandbox directory verification
        val pkgName = context.packageName
        if (pkgName != BuildConfig.APPLICATION_ID) {
            return IntegrityResult(
                isClean = false,
                reason = "Blocked: Cloned or tampered package signature detected."
            )
        }

        val filesPath = context.filesDir.absolutePath
        val validPrefix1 = "/data/user/0/$pkgName"
        val validPrefix2 = "/data/data/$pkgName"
        if (!filesPath.startsWith(validPrefix1) && !filesPath.startsWith(validPrefix2)) {
            return IntegrityResult(
                isClean = false,
                reason = "Blocked: Virtualized app sandbox path detected."
            )
        }

        // Layer 3: Scan sandbox paths and /proc/self/maps for virtual containers
        val dataPath = context.dataDir?.absolutePath.orEmpty().lowercase()
        val filesPathLower = filesPath.lowercase()
        for (keyword in VIRTUAL_KEYWORDS) {
            if (filesPathLower.contains(keyword) || dataPath.contains(keyword)) {
                return IntegrityResult(
                    isClean = false,
                    reason = "Blocked: Virtual clone container ($keyword) is not permitted."
                )
            }
        }

        try {
            val mapsFile = File("/proc/self/maps")
            if (mapsFile.exists() && mapsFile.canRead()) {
                mapsFile.useLines { lines ->
                    lines.forEach { line ->
                        val lower = line.lowercase()
                        for (keyword in VIRTUAL_KEYWORDS) {
                            // Avoid false positives on legitimate Android system paths containing 'multi'
                            if (keyword == "multi") {
                                if (lower.contains("multiapp") || lower.contains("multipkg") || lower.contains("multispace")) {
                                    return IntegrityResult(
                                        isClean = false,
                                        reason = "Blocked: Multi-app cloning runtime detected."
                                    )
                                }
                            } else if (keyword == "virtual") {
                                if (lower.contains("virtualapp") || lower.contains("virtualxposed") || lower.contains("libvirtual")) {
                                    return IntegrityResult(
                                        isClean = false,
                                        reason = "Blocked: Virtual container library detected."
                                    )
                                }
                            } else if (lower.contains(keyword)) {
                                return IntegrityResult(
                                    isClean = false,
                                    reason = "Blocked: Cloned environment hook ($keyword) detected."
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Safely ignore restricted proc reads on hardened OEM kernels
        }

        return IntegrityResult(isClean = true)
    }

    /**
     * Clear-Data-Safe Hardware Device ID.
     * Never writes or reads a random UUID in SharedPreferences.
     */
    @SuppressLint("HardwareIds")
    fun getHardwareDeviceId(context: Context): String {
        val widevineHex = readWidevineUniqueIdHex()
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val fingerprintMaterial = buildString {
            append("WV=").append(widevineHex)
            append("|AID=").append(androidId)
            append("|BRAND=").append(Build.BRAND.orEmpty())
            append("|MODEL=").append(Build.MODEL.orEmpty())
            append("|HW=").append(Build.HARDWARE.orEmpty())
            append("|BOARD=").append(Build.BOARD.orEmpty())
        }

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(fingerprintMaterial.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun readWidevineUniqueIdHex(): String {
        var drm: MediaDrm? = null
        return try {
            drm = MediaDrm(WIDEVINE_UUID)
            val bytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
            bytes.joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            ""
        } finally {
            if (drm != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        drm.close()
                    } else {
                        @Suppress("DEPRECATION")
                        drm.release()
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }
}
