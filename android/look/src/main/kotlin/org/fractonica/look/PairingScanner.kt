package org.fractonica.look

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.fractonica.instruments.CameraPreview
import org.fractonica.instruments.CodeCamera
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.LiveSource
import org.fractonica.instruments.Permissions
import org.fractonica.link.client.PairingLink

/**
 * The camera, held to the code a hub shows (PAIR on its DEVICES page, or `fr records pair`).
 *
 * It reads the pairing link and hands it back, and that is all: nothing is paired here. HUB's form then shows the address the
 * code named, and the person presses PAIR (AGENTS.md, rule 11). The reading is done in the app, so neither the system's camera
 * nor any other app that claims the link's scheme has a part in it.
 *
 * A layer over everything: whoever shows it takes it away at [dismiss].
 *
 * @param live the cameras this one takes from the hub while it is open. One that lends made pictures has no camera here.
 * @param app which app the system asks about, as its settings name it.
 */
@Composable
fun PairingScanner(live: LiveModel, dismiss: () -> Unit, app: String = "Fractonica", found: (PairingLink) -> Unit) {
    val theme = LocalTheme.current
    val scribe = Scribe(theme, scale = 1f)
    val palette = theme.palette
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val camera = remember { CodeCamera(isReal = live.source == LiveSource.Device) }
    var state by remember { mutableStateOf(CodeCamera.State.Asking) }

    LaunchedEffect(camera) {
        try {
            // Away from the app the system takes the camera back, and the person may come from the settings.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    live.take(LiveModel.Taker.Scanner)
                    state = camera.start()
                    if (state == CodeCamera.State.Running) {
                        found(camera.links.first())
                        dismiss()
                    }
                } finally {
                    withContext(NonCancellable) { camera.stop() }
                    live.giveBack(LiveModel.Taker.Scanner)
                }
            }
        } finally {
            camera.end()
        }
    }
    BackHandler(onBack = dismiss)

    val ground = palette.void.copy(alpha = 0.72f)
    Box(Modifier.fillMaxSize().background(palette.void).pointerInput(Unit) {}) {
        if (state == CodeCamera.State.Running) {
            CameraPreview(camera, Modifier.fillMaxSize())
            // Where to hold the code: a hairline square, nothing more.
            Box(Modifier.align(Alignment.Center).padding(56.dp).aspectRatio(1f).border(1.dp, palette.lumenMid, RoundedCornerShape(14.dp)))
        }
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).padding(20.dp),
            Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth().background(ground, CircleShape).padding(horizontal = 8.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                EngravedButton("Close", scribe, identifier = "scan.close", action = dismiss)
                Line(scribe.engraved("Scan the hub's code", 8.5f, palette.ash), Modifier.padding(end = 8.dp))
            }
            Column(
                Modifier.fillMaxWidth().background(ground, RoundedCornerShape(14.dp)).padding(16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
            ) {
                val words = scribe.letter(words(state, app), 13f, palette.bone)
                Line(words, Modifier.testTag("scan.words"), maxLines = Int.MAX_VALUE, align = TextAlign.Center)
                if (state == CodeCamera.State.Refused) {
                    EngravedButton("Open Settings", scribe, lit = true, identifier = "scan.settings") {
                        context.startActivity(Permissions.settings(context))
                    }
                }
            }
        }
        Box(Modifier.size(1.dp).testTag("scan.state").semantics {
            contentDescription = "Camera"
            stateDescription = state.spoken
        })
    }
}

private fun words(state: CodeCamera.State, app: String): String = when (state) {
    CodeCamera.State.Asking -> "The camera is being asked for."
    CodeCamera.State.Running ->
        "Hold the camera to the code the hub shows: press PAIR on its DEVICES page, or run  fr records pair  on its machine."
    CodeCamera.State.Refused -> "The camera is switched off for $app. Allow it in Settings, or paste the link on the form."
    CodeCamera.State.None -> "This device has no camera to read a code with. Paste the link, or type the address and the code."
}
