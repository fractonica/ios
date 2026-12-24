package org.fractonica.instruments

import android.content.Intent
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * The page on the glass, and what the system opens for its fields: its camera, its list of files.
 *
 * It keeps nothing out of the edges by itself: a web view cannot be told of any but the glass's own, so whoever shows it leaves
 * them free, and the keyboard's place too (docs/design/screen-s1.md, S5).
 */
@Composable
fun ScreenView(screen: ScreenModel, modifier: Modifier = Modifier) {
    val page = screen.hubPage ?: return
    val launcher = rememberLauncherForActivityResult(StartActivityForResult()) { page.ended(it.resultCode, it.data) }
    AndroidView(factory = { FrameLayout(it).also(page::show) }, modifier, onRelease = page::leave)
    DisposableEffect(page, launcher) {
        val mine: (Intent) -> Unit = launcher::launch
        page.opens = mine
        onDispose { if (page.opens === mine) page.opens = null }
    }
}
