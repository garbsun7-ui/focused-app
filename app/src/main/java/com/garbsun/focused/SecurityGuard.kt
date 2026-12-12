package com.garbsun.focused

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object SecurityGuard {

    data class GateResult(
        val allowed: Boolean,
        val title: String = "",
        val message: String = "",
        val actionUrl: String = ""
    )

    fun verifyLocalIntegrity(context: Context): GateResult {
        if (!BuildConfig.DEBUG) {
            if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 ||
                Debug.isDebuggerConnected() ||
                Debug.waitingForDebugger()
            ) {
                return GateResult(
                    allowed = false,
                    title = "Security Alert",
                    message = "Debugging or tampering tools are not allowed with Focused."
                )
            }
            if (hasHookingFramework()) {
                return GateResult(
                    allowed = false,
                    title = "Security Alert",
                    message = "Unauthorized hooking environment detected."
                )
            }
            val expected = BuildConfig.EXPECTED_CERT_SHA256.trim().uppercase()
            if (expected.isNotEmpty()) {
                val actual = getSigningCertSha256(context)
                if (actual != expected) {
                    return GateResult(
                        allowed = false,
                        title = "Unofficial Modified App",
                        message = "This APK signature does not match the official Focused release. Please install the official version.",
                        actionUrl = "https://play.google.com/store/apps/details?id=${context.packageName}"
                    )
                }
            }
        }
        return GateResult(allowed = true)
    }

    fun checkRemoteGate(context: Context): GateResult {
        val prefs = context.getSharedPreferences("focused_prefs", Context.MODE_PRIVATE)
        val urlStr = BuildConfig.VERSION_CHECK_URL
        if (urlStr.isBlank()) return GateResult(allowed = true)

        var jsonText: String? = null
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                prefs.edit().putString("cached_version_gate", jsonText).apply()
            }
            conn.disconnect()
        } catch (_: Throwable) {
            // Fall back to last cached gate policy if offline
            jsonText = prefs.getString("cached_version_gate", null)
        }

        if (jsonText.isNullOrBlank()) return GateResult(allowed = true)

        return try {
            val obj = JSONObject(jsonText)
            val minVer = obj.optInt("minSupportedVersionCode", 1)
            val requirePlay = obj.optBoolean("requirePlayStore", false)
            val playUrl = obj.optString(
                "playStoreUrl",
                "https://play.google.com/store/apps/details?id=${context.packageName}"
            )
            val customMsg = obj.optString(
                "updateMessage",
                "A newer official version of Focused is available on Google Play Store. Please update to continue."
            )

            if (BuildConfig.VERSION_CODE < minVer) {
                return GateResult(
                    allowed = false,
                    title = "Update From Google Play",
                    message = customMsg,
                    actionUrl = playUrl
                )
            }

            if (requirePlay && !isInstalledFromPlayStore(context)) {
                return GateResult(
                    allowed = false,
                    title = "Official Play Store Required",
                    message = "Website/sideloaded builds are now retired. Please install the official Focused app from Google Play Store.",
                    actionUrl = playUrl
                )
            }

            GateResult(allowed = true)
        } catch (_: Throwable) {
            GateResult(allowed = true)
        }
    }

    private fun isInstalledFromPlayStore(context: Context): Boolean {
        return try {
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
            installer == "com.android.vending"
        } catch (_: Throwable) {
            false
        }
    }

    private fun getSigningCertSha256(context: Context): String {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val sig = pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull() ?: return ""
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            digest.joinToString("") { "%02X".format(it) }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun hasHookingFramework(): Boolean {
        val classes = arrayOf(
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XC_MethodHook"
        )
        for (c in classes) {
            try {
                Class.forName(c)
                return true
            } catch (_: ClassNotFoundException) {}
        }
        return false
    }
}
