package org.fractonica.clock.screens.chrome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.look.IdentityCard
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe

/** This device's name while somebody looks for it, over whatever is on screen. */
@Composable
fun IdentityMark() = IdentityCard(LocalAppModel.current.fleet.identity, Scribe(LocalTheme.current, LocalDesignSpace.current))

/** The same over a page that covers the whole screen, and with it the mark the root draws. */
@Composable
fun ShowsIdentity(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(modifier.fillMaxSize()) {
    content()
    IdentityMark()
}
