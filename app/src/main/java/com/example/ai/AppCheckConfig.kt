package com.example.ai

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PENDING_PUBLISH_PLACEHOLDER = "recaptcha-site-key-pending-publish"

private const val BRIDGE_PREFS = "poolsight_appcheck_bridge"
private const val BRIDGE_KEY_CAPTURED_TOKEN = "captured_debug_token"
private const val BRIDGE_KEY_ACTIVE_MODE = "active_appcheck_mode"

enum class AppCheckActiveMode {
    DEBUG_TOKEN,
    RECAPTCHA,
    UNCONFIGURED
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val debugStorePrefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val bridgePrefs = context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)

            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            if (!intentToken.isNullOrEmpty()) {
                // CRITICAL: synchronous commit() before DebugAppCheckProviderFactory reads it.
                debugStorePrefs.edit()
                    .putString(DEBUG_SECRET_KEY, intentToken)
                    .commit()
                bridgePrefs.edit()
                    .putString(BRIDGE_KEY_CAPTURED_TOKEN, intentToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured from Intent extra.")
            }

            val storedDebugSecret = debugStorePrefs.getString(DEBUG_SECRET_KEY, null)
            val hasRegisteredDebugSecret = !storedDebugSecret.isNullOrBlank()

            if (hasRegisteredDebugSecret || isRunningOnEmulator()) {
                if (!hasRegisteredDebugSecret) {
                    Log.w(TAG, "No debug token found in Intent extra or prefs on emulator.")
                }
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                bridgePrefs.edit()
                    .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.DEBUG_TOKEN.name)
                    .commit()
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            } else {
                // Physical device running an extracted debug APK without emulator launch extras:
                // prefer provisioned reCAPTCHA Enterprise so Firebase AI Logic works out of the box.
                val siteKey = resolveRecaptchaSiteKey(context)
                if (siteKey != null) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    bridgePrefs.edit()
                        .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.RECAPTCHA.name)
                        .commit()
                    Log.d(TAG, "Physical device fallback: RecaptchaAppCheckProviderFactory installed.")
                } else {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    bridgePrefs.edit()
                        .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.DEBUG_TOKEN.name)
                        .commit()
                    Log.w(TAG, "No valid reCAPTCHA key; installed DebugAppCheckProviderFactory.")
                }
            }
        } else {
            val siteKey = resolveRecaptchaSiteKey(context)
            val bridgePrefs = context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)
            if (siteKey != null) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                bridgePrefs.edit()
                    .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.RECAPTCHA.name)
                    .commit()
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                bridgePrefs.edit()
                    .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.UNCONFIGURED.name)
                    .commit()
                Log.e(TAG, "recaptcha_site_key resource missing or blank.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun getStoredDebugToken(context: Context): String? {
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val bridgeToken = context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)
            .getString(BRIDGE_KEY_CAPTURED_TOKEN, null)
        if (!bridgeToken.isNullOrBlank()) return bridgeToken

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        context.getSharedPreferences("$DEBUG_STORE_PREFIX$persistenceKey", Context.MODE_PRIVATE)
            .getString(DEBUG_SECRET_KEY, null)
            ?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read stored debug token", e)
        null
    }
}

fun getActiveAppCheckMode(context: Context): AppCheckActiveMode {
    val raw = context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)
        .getString(BRIDGE_KEY_ACTIVE_MODE, null)
    return AppCheckActiveMode.entries.firstOrNull { it.name == raw }
        ?: AppCheckActiveMode.UNCONFIGURED
}

fun applyManualDebugToken(context: Context, token: String): Boolean {
    val trimmed = token.trim().trim('"', '\'')
    if (trimmed.isEmpty()) return false
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugStorePrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        debugStorePrefs.edit()
            .putString(DEBUG_SECRET_KEY, trimmed)
            .commit()

        context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(BRIDGE_KEY_CAPTURED_TOKEN, trimmed)
            .putString(BRIDGE_KEY_ACTIVE_MODE, AppCheckActiveMode.DEBUG_TOKEN.name)
            .commit()

        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
        Log.d(TAG, "Applied manual virtual-device debug token.")
        true
    } catch (e: Exception) {
        Log.e(TAG, "Failed to apply manual debug token", e)
        false
    }
}

fun clearManualDebugToken(context: Context) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        context.getSharedPreferences("$DEBUG_STORE_PREFIX$persistenceKey", Context.MODE_PRIVATE)
            .edit()
            .remove(DEBUG_SECRET_KEY)
            .commit()
        context.getSharedPreferences(BRIDGE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(BRIDGE_KEY_CAPTURED_TOKEN)
            .commit()
        configureAppCheck(context, null)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to clear manual debug token", e)
    }
}

/** Probes Firebase App Check attestation transparently without bypassing security checks. */
suspend fun verifyAppCheckToken(context: Context): Result<Unit> =
    suspendCancellableCoroutine { cont ->
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseAppCheck.getInstance().getAppCheckToken(true)
                .addOnCompleteListener { task ->
                    if (!cont.isActive) return@addOnCompleteListener
                    if (task.isSuccessful && !task.result?.token.isNullOrBlank()) {
                        cont.resume(Result.success(Unit))
                    } else {
                        val err = task.exception ?: IllegalStateException("App Check returned an empty token.")
                        Log.e(TAG, "App Check verification failed", err)
                        cont.resume(Result.failure(err))
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "App Check probe threw exception", e)
            if (cont.isActive) cont.resume(Result.failure(e))
        }
    }

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    val siteKey = context.getString(resId).trim()
    if (siteKey.isBlank() || siteKey == PENDING_PUBLISH_PLACEHOLDER) return null
    return siteKey
}

internal fun isRunningOnEmulator(): Boolean {
    return (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
        Build.FINGERPRINT.startsWith("generic") ||
        Build.FINGERPRINT.startsWith("unknown") ||
        Build.HARDWARE.contains("goldfish") ||
        Build.HARDWARE.contains("ranchu") ||
        Build.MODEL.contains("google_sdk") ||
        Build.MODEL.contains("Emulator") ||
        Build.MODEL.contains("Android SDK built for x86") ||
        Build.MANUFACTURER.contains("Genymotion") ||
        Build.PRODUCT.contains("sdk_gphone") ||
        Build.PRODUCT.contains("vbox86p") ||
        Build.PRODUCT.contains("emulator") ||
        Build.PRODUCT.contains("simulator")
}
