package com.yaz.language.core.common

import android.Manifest
import android.app.Application
import android.security.advancedprotection.AdvancedProtectionManager
import android.view.WindowManager
import com.yaz.language.MainActivity
import com.yaz.language.di.appModule
import com.yaz.language.processtext.ProcessTextActivity
import com.yaz.language.recognize.RecognizeActivity
import com.yaz.language.share.TranscribeActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * The four screens' windows under Android's Advanced Protection and without it, through Robolectric's
 * ShadowAdvancedProtectionManager as the fake manager, its hidden setAdvancedProtectionEnabled reached by reflection, as
 * SMS's AdvancedProtectionTest
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowAdvancedProtectionManager.java
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class AdvancedProtectionTest {

    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        stopKoin()
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        startKoin {
            androidContext(app)
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        advancedProtection(false)
        stopKoin()
    }

    private fun advancedProtection(on: Boolean) {
        ReflectionHelpers.callInstanceMethod<Unit>(
            app.getSystemService(AdvancedProtectionManager::class.java),
            "setAdvancedProtectionEnabled",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, on),
        )
    }

    private fun secureScreens(): List<Boolean> = listOf(
        MainActivity::class.java,
        RecognizeActivity::class.java,
        ProcessTextActivity::class.java,
        TranscribeActivity::class.java,
    ).map {
        val window = Robolectric.buildActivity(it).create().get().window
        window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    }

    @Test
    fun theScreensAreKeptFromScreenshotsUnderAdvancedProtectionAlone() {
        assertEquals(List(4) { false }, secureScreens())
        advancedProtection(true)
        assertEquals(List(4) { true }, secureScreens())
    }
}
