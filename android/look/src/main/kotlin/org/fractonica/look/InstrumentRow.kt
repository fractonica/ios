package org.fractonica.look

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import org.fractonica.instruments.DeviceReading

/**
 * One instrument that is lent: its name, how it stands, its switch. The small app Fractonica Device shows the same rows.
 *
 * @param more what stands under the row, above its rule.
 */
@Composable
fun InstrumentRow(
    line: DeviceReading.Line, scribe: Scribe, modifier: Modifier = Modifier, more: @Composable () -> Unit = {}, set: (Boolean) -> Unit,
) {
    val palette = scribe.palette
    val name = line.instrument.name
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(60f).coerceAtLeast(52.dp)).padding(vertical = scribe.length(8f)),
            Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).testTag("device.$name").clearAndSetSemantics {
                    contentDescription = line.instrument.word
                    stateDescription = line.state
                },
                Arrangement.spacedBy(scribe.length(4f)),
            ) {
                Line(scribe.engraved(line.instrument.word, 8.5f, palette.bone))
                Line(scribe.letter(line.state, 11f, if (line.isLive) palette.lumen else palette.ash), maxLines = Int.MAX_VALUE)
            }
            if (line.canSwitch) {
                val word = if (line.isOn) "On" else "Off"
                EngravedButton(
                    word, scribe, lit = line.isOn, identifier = "device.$name.switch",
                    // What it is a switch of, and not only how it stands.
                    modifier = Modifier.semantics {
                        contentDescription = line.instrument.word
                        stateDescription = word
                    },
                ) { set(!line.isOn) }
            }
        }
        more()
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
    }
}
