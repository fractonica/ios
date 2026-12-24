package org.fractonica.device

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.fractonica.instruments.ActivityPermissions
import org.fractonica.instruments.Awake
import org.fractonica.instruments.LoneDevice
import org.fractonica.look.Face
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.LocalTheme
import org.fractonica.look.Theme
import org.fractonica.look.systemReducesMotion

class MainActivity : ComponentActivity() {
    private lateinit var lone: LoneDevice

    // A phone's page is as wide as a phone held upright.
    @SuppressLint("SourceLockedOrientationActivity")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Face.load(this)
        ActivityPermissions(this)
        Awake.shared.follow(this)
        lone = (application as DeviceApp).model(DeviceLaunch.parse(intent.getStringExtra("args").takeIf { BuildConfig.DEBUG }))
        if (resources.configuration.smallestScreenWidthDp < 600) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            CompositionLocalProvider(
                LocalTheme provides Theme.astrolabe, LocalReduceMotion provides systemReducesMotion(),
                // The pages are drawings: they do not follow the system's font size.
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f),
            ) { DevicePages(lone) }
        }
    }

    // It is among the hub's devices while it is on screen.
    override fun onStart() {
        super.onStart()
        lone.activate()
    }

    override fun onStop() {
        super.onStop()
        // Not while the system only makes the activity anew.
        if (!isChangingConfigurations) lone.rest()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The system's bars show an Earth clock (AGENTS.md, rule 3), and come back with each window over this one.
        if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
