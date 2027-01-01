package com.metrowin.launcher.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** What a screen reader says for a control that shows only a sign (a cross, an arrow). Put it before the press modifier. */
fun Modifier.describe(text: String): Modifier = semantics { contentDescription = text }
