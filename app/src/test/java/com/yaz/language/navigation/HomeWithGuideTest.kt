package com.yaz.language.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.di.appModule
import com.yaz.language.feature.welcome.WelcomeContent
import com.yaz.language.ui.component.SetupTile
import com.yaz.language.ui.icon.AppIcons
import com.yaz.language.ui.theme.AppTheme
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The first launch guide over Home: shown alone on a first launch, left by Start when the ripple ends or at once by back,
 * and Home directly on the next launch. Home is a stand-in (HomeScreen needs the native engine), the guide is the real
 * WelcomeContent. Written as Frontr's FrontrBackTest starts Koin, sends back and steps the compose clock
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/navigation/FrontrBackTest.kt#start
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/navigation/FrontrBackTest.kt#stop
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/navigation/FrontrBackTest.kt#settle
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/navigation/FrontrBackTest.kt#hasEnabledBack
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/navigation/FrontrBackTest.kt#onScreen
 */
@RunWith(RobolectricTestRunner::class)
// Native graphics, for the ripple's RuntimeShader
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class HomeWithGuideTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // The launch on screen: a new one remembers nothing, as a process that starts again
    private var launch by mutableIntStateOf(0)
    private lateinit var store: SettingsStore

    private val tiles = listOf(
        SetupTile(
            id = "microphone", name = "Microphone", title = "Microphone", icon = AppIcons.Mic, state = "Not allowed",
            summary = "", done = false, required = true, onClick = {}
        )
    )

    private val startButton = hasContentDescription("Start")
    private val home = hasText(HOME)

    @Before
    fun start() {
        val context = compose.activity.applicationContext
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        stopKoin()
        startKoin {
            androidContext(context)
            modules(appModule)
        }
        store = GlobalContext.get().get<SettingsStore>()
        compose.setContent {
            AppTheme {
                key(launch) {
                    HomeWithGuide(
                        home = { Text(HOME) },
                        guide = { onStart -> WelcomeContent(tiles, reopened = false, onStart = onStart) },
                        store = store
                    )
                }
            }
        }
        compose.mainClock.autoAdvance = false
        settle(500)
    }

    @After
    fun stop() {
        compose.mainClock.autoAdvance = true
        stopKoin()
    }

    @Test
    fun theFirstLaunchShowsTheGuideAndHomeIsNotComposed() {
        assertTrue("the guide is shown", onScreen(startButton))
        assertFalse("Home waits for the guide to close", onScreen(home))
        assertTrue("back is the guide's", hasEnabledBack())
        assertFalse(store.current.welcomed)
    }

    @Test
    fun startMarksWelcomedAndTheGuideLeavesWhenTheRippleEnds() {
        compose.onNode(startButton).performClick()
        settle(500)
        assertTrue(store.current.welcomed)
        assertTrue("Home is composed under the opening guide", onScreen(home))
        assertTrue("the guide is drawn while the ripple runs", onScreen(startButton))
        settle(3_000)
        assertFalse("the guide left with the ripple", onScreen(startButton))
        assertTrue(onScreen(home))
    }

    @Test
    fun backClosesTheGuideAtOnceWithoutTheRipple() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(100)
        assertTrue(store.current.welcomed)
        assertFalse("no ripple: the guide is gone at once", onScreen(startButton))
        assertTrue(onScreen(home))
        assertFalse("nothing holds back on Home", hasEnabledBack())
    }

    @Test
    fun theNextLaunchShowsHomeDirectly() {
        compose.onNode(startButton).performClick()
        settle(3_000)
        // What the next process reads: the file the first one wrote
        compose.runOnUiThread {
            store = SettingsStore(compose.activity.applicationContext)
            launch++
        }
        settle(500)
        assertTrue(onScreen(home))
        assertFalse(onScreen(startButton))
        assertFalse(hasEnabledBack())
    }

    private fun hasEnabledBack(): Boolean {
        var enabled = false
        compose.runOnUiThread { enabled = compose.activity.onBackPressedDispatcher.hasEnabledCallbacks() }
        return enabled
    }

    private fun onScreen(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // The Compose clock and the main looper stepped together
    private fun settle(durationMillis: Long) {
        var remainingMillis = durationMillis
        while (remainingMillis > 0) {
            val stepMillis = minOf(STEP_MILLIS, remainingMillis)
            compose.mainClock.advanceTimeBy(stepMillis)
            ShadowLooper.idleMainLooper(stepMillis, TimeUnit.MILLISECONDS)
            compose.waitForIdle()
            remainingMillis -= stepMillis
        }
    }

    private companion object {
        const val HOME = "home stand-in"
        const val STEP_MILLIS = 50L
    }
}
