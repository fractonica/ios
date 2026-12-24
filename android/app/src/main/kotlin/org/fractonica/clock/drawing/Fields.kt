package org.fractonica.clock.drawing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * What scrolls on a screen: a column cut at its frame, with no bar beside it. A list of many rows wants a `LazyColumn`
 * instead. For a line to type on use `RuledField` of `:look`, with `onTyping = { model.isTyping = it }`.
 */
@Composable
fun Scroll(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), content = content)
