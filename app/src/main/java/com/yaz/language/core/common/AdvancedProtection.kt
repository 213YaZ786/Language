package com.yaz.language.core.common

import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import android.view.Window
import android.view.WindowManager

/**
 * Android's Advanced Protection (Android 16 and later), the switch for people who may be targeted. While it is on,
 * Language's screens are kept out of screenshots, recordings and casting; otherwise screenshots stay allowed. Read when
 * a screen is made, never through a callback: nothing listens while the app is away. As Dialer's
 * core/system/AdvancedProtection.kt.
 */
object AdvancedProtection {

    // Android's AdvancedProtectionManager, asked under QUERY_ADVANCED_PROTECTION_MODE: Android 16 first, any failure
    // leaving it off
    // https://github.com/LineageOS/android_frameworks_base/blob/lineage-23.0/core/java/android/security/advancedprotection/AdvancedProtectionManager.java#isAdvancedProtectionEnabled
    // not ported: isAdvancedProtectionEnabled (platform: Android's own method, called from isOn)
    fun isOn(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return runCatching {
            context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled == true
        }.getOrDefault(false)
    }
}

/**
 * FLAG_SECURE on or off for the window: no screenshot, recording or casting while on.
 * Ported from Mihon (Apache-2.0):
 * https://github.com/mihonapp/mihon/blob/main/app/src/main/java/eu/kanade/tachiyomi/util/view/WindowExtensions.kt#setSecureScreen
 */
fun Window.setSecureScreen(enabled: Boolean) {
    if (enabled) {
        setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
