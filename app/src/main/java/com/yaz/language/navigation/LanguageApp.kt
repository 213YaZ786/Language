package com.yaz.language.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yaz.language.data.settings.SettingsStore
import com.yaz.language.feature.home.HomeScreen
import com.yaz.language.feature.models.ModelsScreen
import com.yaz.language.feature.settings.SettingsScreen
import com.yaz.language.feature.welcome.WelcomeScreen
import com.yaz.language.translate.LanguageStateManager
import com.yaz.language.ui.component.StartRevealOverlay
import com.yaz.language.ui.component.StartRevealState
import com.yaz.language.ui.component.startRevealHole
import com.yaz.language.ui.glass.LocalGlass
import com.yaz.language.ui.glass.glassGround
import org.koin.compose.koinInject

/** The app's places. */
object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val MODELS = "models"
}

/**
 * The app's places: Home, with Models and Settings on top, and the welcome guide opened again from Settings (the first
 * launch one is over Home, [HomeWithGuide]). The one NavHost with PlainBack after it, and the readable width on a wide
 * window, are Calculator's navigation/CalculatorApp.kt
 * https://github.com/213YaZ786/Calculator/blob/main/app/src/main/java/com/yaz/calculator/navigation/CalculatorApp.kt
 */
@Composable
fun LanguageApp(request: ModelsRequest? = null, onHandled: () -> Unit = {}, shared: String? = null, onShared: () -> Unit = {}) {
    val nav = rememberNavController()
    // The language Models should show, from the text panel's "Get languages"; cleared once its row was shown.
    var focus by remember { mutableStateOf<String?>(null) }
    // The panel's "Open in Language": read through states, so the graph below is not built again when a text comes.
    val text by rememberUpdatedState(shared)
    val taken by rememberUpdatedState(onShared)
    FailureToasts(koinInject<LanguageStateManager>().fileEvents)

    // Pages change by Material's fade through on the theme's motion scheme: the one that comes grows from
    // DEFAULT_START_SCALE as it fades in, the one that goes back shrinks to it
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    NavHost(
        nav,
        startDestination = Routes.HOME,
        enterTransition = { scaleIn(spatial, initialScale = DEFAULT_START_SCALE) + fadeIn(effects) },
        exitTransition = { fadeOut(effects) },
        popEnterTransition = { fadeIn(effects) },
        popExitTransition = { scaleOut(spatial, targetScale = DEFAULT_START_SCALE) + fadeOut(effects) }
    ) {
        composable(Routes.WELCOME) {
            // The guide opened again from Settings: its button reads Done and goes back.
            WelcomeScreen(
                reopened = true,
                onLanguages = { nav.navigate(Routes.MODELS) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onStart = { nav.popBackStack() }
            )
        }
        composable(Routes.HOME) {
            HomeWithGuide(
                home = {
                    ReadableScroll {
                        HomeScreen(
                            onSettings = { nav.navigate(Routes.SETTINGS) },
                            onModels = { nav.navigate(Routes.MODELS) },
                            shared = text,
                            onShared = { taken() }
                        )
                    }
                },
                guide = { onStart ->
                    WelcomeScreen(
                        reopened = false,
                        onLanguages = { nav.navigate(Routes.MODELS) },
                        onSettings = { nav.navigate(Routes.SETTINGS) },
                        onStart = onStart
                    )
                }
            )
        }
        composable(Routes.MODELS) {
            ReadableScroll {
                ModelsScreen(
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                    focus = focus,
                    onFocused = { focus = null }
                )
            }
        }
        composable(Routes.SETTINGS) {
            ReadableScroll {
                SettingsScreen(
                    onModels = { nav.navigate(Routes.MODELS) },
                    // The guide on top of Settings; its Done pops back here.
                    onGuide = { nav.navigate(Routes.WELCOME) }
                )
            }
        }
    }

    // Models opens on a request from outside (MainActivity.onCreate or onNewIntent), after the NavHost has its graph:
    // navigate with launchSingleTop, so a second request while Models is in front reuses it (at most one copy on the top
    // of the back stack), as NavOptionsBuilder documents
    // https://github.com/androidx/androidx/blob/androidx-main/navigation/navigation-common/src/commonMain/kotlin/androidx/navigation/NavOptionsBuilder.kt#launchSingleTop
    LaunchedEffect(request) {
        val asked = request ?: return@LaunchedEffect
        focus = asked.language
        nav.navigate(Routes.MODELS) { launchSingleTop = true }
        onHandled()
    }
    // A text handed to Home: Home comes to the front and takes it, once the first launch guide is gone.
    LaunchedEffect(shared) {
        if (shared != null) nav.popBackStack(Routes.HOME, inclusive = false)
    }
    PlainBack(nav)
}

/**
 * [home], and over it the first launch [guide] until it is closed; from its Start button the app opens outward with the
 * sparkle ripple, and back closes it without the ripple. Ported from the guide's part of Frontr's MainTabs: welcomed is
 * its welcomeSeen; BackHandler stands for its PredictiveBackHandler (predictive back is off in these apps); no Readable
 * around the guide, WelcomeContent holds its own 720 dp column. Frontr never shows its update prompt over the guide:
 * Language's is inside HomeScreen, so [home] is composed from the tap that closes the guide.
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L362-L372
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L426-L453
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#L549-L570
 */
@Composable
internal fun HomeWithGuide(
    home: @Composable () -> Unit,
    guide: @Composable (onStart: (origin: Offset) -> Unit) -> Unit,
    store: SettingsStore = koinInject()
) {
    // The guide opens by itself only for someone who never closed it. Saveable, so turning the device keeps it open.
    var showWelcome by rememberSaveable { mutableStateOf(!store.current.welcomed) }

    // The guide stays drawn while the app opens from the Start button outward. Not saved: a turn of the screen ends it.
    val startReveal = remember { StartRevealState() }
    var revealing by remember { mutableStateOf(false) }
    LaunchedEffect(revealing) {
        if (revealing) startReveal.startRipple { revealing = false }
    }

    // [origin] is the Start button's centre, null when the guide closes by back.
    fun closeWelcome(origin: Offset? = null) {
        showWelcome = false
        if (!store.current.welcomed) store.update { it.copy(welcomed = true) }
        if (origin != null && origin != Offset.Unspecified) {
            startReveal.origin = origin
            startReveal.currentPlayTime = 0f
            revealing = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (!showWelcome) home()
        // Declared after Home, so back closes the guide first.
        BackHandler(enabled = showWelcome) { closeWelcome() }

        // Above Home. A Surface also stops touches from reaching the screen underneath.
        if (showWelcome || revealing) {
            // Opaque over the app, with the page's ground and its ambient light. While the reveal runs, a hole opens in it.
            Surface(
                Modifier
                    .fillMaxSize()
                    .then(if (revealing) Modifier.startRevealHole(startReveal) else Modifier)
                    .glassGround(LocalGlass.current, MaterialTheme.colorScheme.background),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                guide { origin -> closeWelcome(origin) }
            }
        }
        // The sparkle ripple over the guide and the app, gone with the reveal.
        if (revealing) StartRevealOverlay(startReveal)
    }
}

/**
 * The scale the incoming page grows from, MaterialFadeThrough's
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/transition/MaterialFadeThrough.java#DEFAULT_START_SCALE
 */
private const val DEFAULT_START_SCALE = 0.92f

/**
 * A request to open Models: the catalogue code of the language to show, null for Models plainly. [token] makes two
 * requests for the same language different, so the second one is handled too.
 */
data class ModelsRequest(val language: String?, val token: Long)
