package io.github.jnbp.nextstop

import io.github.jnbp.nextstop.ui.uiTagsAsIds
import io.github.jnbp.nextstop.ui.RepeatPlanner
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.github.jnbp.nextstop.data.AppLanguage
import io.github.jnbp.nextstop.ui.HapticSetting
import io.github.jnbp.nextstop.ui.RailTunnelAsset
import io.github.jnbp.nextstop.ui.AppScreen
import io.github.jnbp.nextstop.ui.RegionUpgradePage
import io.github.jnbp.nextstop.ui.RegionUpgradeState
import io.github.jnbp.nextstop.ui.RegionsPageHost
import io.github.jnbp.nextstop.ui.ProvideGatedHaptics
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.ui.ACTION_OPEN_TRIP
import io.github.jnbp.nextstop.ui.AppLinks
import io.github.jnbp.nextstop.ui.AppRoot
import io.github.jnbp.nextstop.ui.AppVisibility
import io.github.jnbp.nextstop.ui.MapMotion
import io.github.jnbp.nextstop.ui.SystemAnimation
import io.github.jnbp.nextstop.ui.DisruptionWatch
import io.github.jnbp.nextstop.ui.DisruptionTap
import io.github.jnbp.nextstop.ui.PlannedTripTap
import io.github.jnbp.nextstop.ui.BackTouch
import io.github.jnbp.nextstop.ui.BackWindows
import io.github.jnbp.nextstop.ui.PerfLabOverlay
import io.github.jnbp.nextstop.ui.OpenJourneyKeeper
import io.github.jnbp.nextstop.ui.Resume
import io.github.jnbp.nextstop.ui.ResumeLog
import io.github.jnbp.nextstop.ui.SetupState
import io.github.jnbp.nextstop.ui.SetupWizard
import io.github.jnbp.nextstop.ui.rememberShownAppScreen
import io.github.jnbp.nextstop.ui.wantedAppScreen
import io.github.jnbp.nextstop.ui.SplashContinuation
import io.github.jnbp.nextstop.ui.animationsAllowed
import io.github.jnbp.nextstop.ui.UpdateNoticeHost
import io.github.jnbp.nextstop.update.StoreBuild
import io.github.jnbp.nextstop.ui.Startup
import io.github.jnbp.nextstop.ui.TripState
import io.github.jnbp.nextstop.ui.refreshTripNotification
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.Appearance
import io.github.jnbp.nextstop.ui.theme.DarkChoice
import io.github.jnbp.nextstop.ui.theme.appPalette
import io.github.jnbp.nextstop.ui.theme.NextStopTheme
import io.github.jnbp.nextstop.ui.StatusBarMap
import io.github.jnbp.nextstop.ui.statusBarOnDark
import io.github.jnbp.nextstop.ui.theme.appInDark
import io.github.jnbp.nextstop.ui.theme.systemDark
import io.github.jnbp.nextstop.wear.PhoneBridge
import io.github.jnbp.nextstop.widget.WidgetLaunch
import io.github.jnbp.nextstop.widget.WidgetUpdates

// With animations on the splash screen stays as long as its logo animation (splash_icon, under
// 1 s) runs; it fades out in SPLASH_EXIT_MILLIS. Its end counts as done (Startup.splashDone) at
// the latest SPLASH_GONE_LATEST after it let go, also when the system shows no splash screen.
private const val SPLASH_ANIMATION_MILLIS = 800L
private const val SPLASH_EXIT_MILLIS = 260L
private const val SPLASH_GONE_LATEST = 600L

// The scrims behind three-button navigation, as the defaults of enableEdgeToEdge.
private val NAV_SCRIM_LIGHT = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val NAV_SCRIM_DARK = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Gives the status bar light icons over a dark map and dark ones over a light map while a page
 * on the map is shown (see StatusBarMap), else as the app ([dark]). A composable of its own, so
 * a change recomposes only this. Applied again whenever [after] (what the bars were last set
 * for, the palette among it) changes, so it always comes after that and wins.
 */
@Composable
private fun FollowStatusBar(dark: Boolean, after: Any?, apply: (Boolean) -> Unit) {
    val barDark = statusBarOnDark(dark, StatusBarMap.under, StatusBarMap.dark)
    DisposableEffect(dark, barDark, after) {
        apply(barDark)
        onDispose {}
    }
}

class MainActivity : ComponentActivity() {
    // True while the end of the splash screen plays in Compose (see SplashContinuation).
    private var splashContinues by mutableStateOf(false)

    // True once this page was started: a later onStart brings back a page that was kept.
    private var startedOnce = false

    // False when the system has animations switched off: the splash then ends plainly.
    // Read once for the splash (see SystemAnimation, read at the start of onCreate).
    private val animationsOn: Boolean by lazy { animationsAllowed(SystemAnimation.now) }

    // How long the splash holds for its logo animation, at the system's animator duration scale.
    private val splashHoldMillis: Long by lazy { SystemAnimation.millis(SPLASH_ANIMATION_MILLIS) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The system's animator duration scale, before anything is drawn (followed from onStart).
        SystemAnimation.read(this)
        AppLanguage.init(this)
        Appearance.load(this)
        val darkAtStart = when (Appearance.darkChoice) {
            DarkChoice.Light -> false
            DarkChoice.Dark -> true
            DarkChoice.System -> systemDark(this)
        }
        followBars(darkAtStart)
        // Behind the app lies its own ground, not the white of the platform theme: whatever is
        // not drawn yet when the page comes back (the map's surface, the first frame) is not a flash.
        followGround(appPalette(this, Appearance.colorChoice, Appearance.accent, darkAtStart).ground.toArgb())
        // A page that is built again keeps what it showed; only a fresh start follows the tap.
        if (savedInstanceState == null) followTap(intent)
        // The setup comes first until it was finished or skipped once.
        val prefs = AppPrefs(this)
        if (!prefs.setupDone) SetupState.open = true
        // Else, once after an update: the step "Deine Region" for those who set up before it existed.
        RegionUpgradeState.decide(this, prefs)
        // The buffers of the transfer rating and the walking pace as set (also done by NextStopApp
        // for every entry point; again here in case the settings were restored meanwhile).
        prefs.applyRatingSettings()
        // The rail tunnels of the sunny side's hint, read in the background before the first ride card asks.
        RailTunnelAsset.warm(this)
        // Only a real start keeps the splash screen for its logo; a page that comes back or is
        // built again (restored after the end of the process) shows what it had at once.
        if (Resume.created(restored = savedInstanceState != null)) holdSplash() else dropSplash()
        // The open journey page kept on the device comes back with a restored page (see OpenJourneyKeeper).
        OpenJourneyKeeper.created(this, restored = savedInstanceState != null)
        HapticSetting.load(this)
        // rv145: the update check of this build (Play's In-App Updates or the GitHub release check).
        StoreBuild.updates.created(this)
        setContent {
            ProvideGatedHaptics {
            NextStopTheme {
                val dark = appInDark()
                val palette = AppColors.palette
                // The icons of the status and navigation bars, and the notification of a trip, follow the choice.
                DisposableEffect(dark, palette) {
                    followBars(dark)
                    followGround(palette.ground.toArgb())
                    refreshTripNotification(this@MainActivity)
                    onDispose {}
                }
                // The status bar over a page on the map follows the map's style instead (after the above, so it wins).
                FollowStatusBar(dark, after = palette) { barDark -> followBars(dark, barDark) }
                // The setup takes the place of the app; once it closes, the app starts afresh with its choices.
                Box(modifier = Modifier.fillMaxSize().uiTagsAsIds()) {
                    // Once after an update the step "Deine Region" takes its place in the same way (RegionUpgradePage).
                    // rv98: leaving the app waits a frame, in which its map comes to rest (#284, see AppScreenSwitch.kt).
                    val screen = rememberShownAppScreen(wantedAppScreen())
                    Crossfade(targetState = screen, animationSpec = tween(400), label = "setup") { shown ->
                        when (shown) {
                            AppScreen.Setup -> SetupWizard(onDone = { SetupState.open = false })
                            AppScreen.RegionUpgrade -> RegionUpgradePage()
                            AppScreen.App -> AppRoot()
                        }
                    }
                    // The page "Regionen" over whatever page asked for it (see RegionsPage).
                    if (!SetupState.open) RegionsPageHost()
                    // rv145: the calm notice of a newer version, over the app's page only (not over the setup).
                    if (screen == AppScreen.App && !SetupState.open) UpdateNoticeHost()
                    // rv111: the sheet "Why ~09:20?" over whatever page an estimated time was tapped on.
                    io.github.jnbp.nextstop.ui.EstimateWhyHost()
                    // Debug and staging builds, or unlocked developer options: the panel of the performance lab, when opened.
                    PerfLabOverlay()
                    // The splash screen ends over the app: its blue and logo fade into it.
                    if (splashContinues) {
                        SplashContinuation(
                            onDone = {
                                splashContinues = false
                                Startup.splashDone = true
                            },
                        )
                    }
                }
            }
            }
        }
    }

    /**
     * Keeps the splash screen until its logo animation has played (not at all with animations
     * off); then Compose fades the blue and the logo into the app (SplashContinuation), where
     * the map, if it is still loading, shows the logo in grey on the ground of the app (see
     * MapBackground). The map does not wait under the splash screen: it comes in only once the
     * splash screen is gone ([Startup.splashDone]), so its entrance and the rest of the start
     * are seen. Without animations the splash only fades out.
     */
    private fun holdSplash() {
        val content = findViewById<View>(android.R.id.content)
        val since = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val held = SystemClock.uptimeMillis() - since
                    // The logo animation plays to its end first, when animations are on.
                    val ready = !animationsOn || held >= splashHoldMillis
                    if (ready) {
                        content.viewTreeObserver.removeOnPreDrawListener(this)
                        if (animationsOn) {
                            // Done when SplashContinuation ends; this only covers a start without it.
                            content.postDelayed({ Startup.splashDone = true }, SPLASH_GONE_LATEST)
                        } else {
                            Startup.splashDone = true
                        }
                    }
                    return ready
                }
            },
        )
        // Nothing else may ask for a frame while it waits: one is asked for at the end of the wait.
        content.postDelayed({ content.invalidate() }, splashHoldMillis)
        splashScreen.setOnExitAnimationListener { splash ->
            if (animationsOn) {
                // Compose takes over with the same picture and fades it into the app; the
                // system splash goes once that picture was drawn (two frames later).
                splashContinues = true
                splash.postOnAnimation { splash.postOnAnimation { splash.remove() } }
            } else {
                splash.animate()
                    .alpha(0f)
                    .scaleX(1.06f)
                    .scaleY(1.06f)
                    .setDuration(SPLASH_EXIT_MILLIS)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { splash.remove() }
                    .start()
            }
        }
    }

    /**
     * A page that comes back or is built again: the splash screen the system may show for it
     * (after the end of the process) goes with the first frame, without the logo or the blue
     * fading over the app, and nothing waits for it.
     */
    private fun dropSplash() {
        splashScreen.setOnExitAnimationListener { splash -> splash.remove() }
    }

    // The ground of the window, under everything the app draws.
    private fun followGround(color: Int) {
        window.setBackgroundDrawable(ColorDrawable(color))
    }

    // Light icons on dark pages and dark icons on light ones; the status bar by [statusDark] (over the map, its style).
    private fun followBars(dark: Boolean, statusDark: Boolean = dark) {
        val bar = if (statusDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        val navigation = if (dark) {
            SystemBarStyle.dark(NAV_SCRIM_DARK)
        } else {
            SystemBarStyle.light(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK)
        }
        enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = navigation)
    }

    // Every touch passes BackTouch first: it keeps the progress of a back gesture coming to the
    // app when something in the page has asked the window not to intercept the touches.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        BackTouch.beforeDispatch(window, ev, navigationEventDispatcher)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) ResumeLog.once("first touch")
        return super.dispatchTouchEvent(ev)
    }

    // The window is attached now (its view root exists): from here on the system works out the
    // progress of a back gesture in it and sends it, as it does for a dialog (see BackWindows).
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        BackWindows.handProgressToSystem(this)
    }

    override fun onStart() {
        // Debug and staging builds: how long the page takes to show and take touches again.
        if (ResumeLog.on) {
            ResumeLog.started(if (startedOnce) "page kept" else "page created")
            startedOnce = true
            window.decorView.viewTreeObserver.registerFrameCommitCallback { ResumeLog.once("first frame") }
        }
        super.onStart()
        // Follows a change of the animator duration scale while the app is in front.
        SystemAnimation.start(this)
        // rv150: whether this phone animates the map (see MapMotion); once per process.
        MapMotion.install(this)
        AppVisibility.set(true)
        // The widgets get the position of the app and fresh data while it is in front.
        WidgetUpdates.onAppForeground(this)
        // The watch gets favourites, places and the position of the phone, and every later change of them.
        PhoneBridge.watchPlaces(this)
        // The disruption watch checks the routes with the bell while the app is in front
        // (there is no job every n minutes, see the battery rule); reads files, so off the main thread.
        val app = applicationContext
        lifecycleScope.launch(Dispatchers.IO) { DisruptionWatch.checkInFront(app) }
        // rv88plan: the recurring trips due (from the evening before) are planned while the app is in front.
        RepeatPlanner.inFront(app)
        // rv145: looks for a newer version while the app is in front, at most once a day (see update/).
        StoreBuild.updates.inFront(this)
    }

    override fun onStop() {
        super.onStop()
        SystemAnimation.stop(this)
        // Loops on a timer rest from here on (see AppVisibility).
        AppVisibility.set(false)
        StoreBuild.updates.inBack(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        followTap(intent)
    }

    // A tap on the notification of a trip, or on the trip widget, opens the page of the trip;
    // one of the disruption watch opens "My routes" at its notices, one of a planned trip that trip;
    // a tap on another widget opens the departures of its stop or starts its connection; a
    // link of the app (see AppLinks) opens what it names, and so do a place shared by another
    // app and its "navigate here" link (geo:, google.navigation:, Google Maps).
    private fun followTap(intent: Intent?) {
        // "Maps & beenden" of the trip notification (#189): the trip ends and Google Maps opens.
        if (io.github.jnbp.nextstop.ui.followMapsAndEnd(this, intent)) return
        if (intent?.action == ACTION_OPEN_TRIP) {
            TripState.openRequested.value = true
            // "Vorschau" of the notification of a shortcut (#120).
            intent.getStringExtra(io.github.jnbp.nextstop.ui.EXTRA_FASTER_PREVIEW)?.let { io.github.jnbp.nextstop.ui.ShortcutPreview.open(it) }
        }
        // A notification of the disruption watch: "My routes", at the notices it reported.
        DisruptionTap.follow(intent)
        // The reminder of a planned trip: that trip's page (or the companion, once it started).
        PlannedTripTap.follow(this, intent)
        // A trip of the watch the phone could not take over in the background: followed now.
        PhoneBridge.followTap(intent)
        WidgetLaunch.follow(intent)
        // rv119: a trip shared by another app (a text, a calendar entry, a ticket PDF); a shared
        // text that reads as no trip stays a shared place (AppLinks).
        if (io.github.jnbp.nextstop.ui.TripImportIntake.follow(intent)) return
        // A link of the app: a launcher shortcut, a stop on the home screen, a shared route.
        AppLinks.follow(intent)
    }
}
