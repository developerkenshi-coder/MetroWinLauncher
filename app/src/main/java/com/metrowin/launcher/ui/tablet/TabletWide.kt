package com.metrowin.launcher.ui.tablet

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.metrowin.launcher.data.TabletOptions

/** A tablet page with at least [min] dp of width: room for a second pane. Never a phone. */
@Composable
fun tabletWide(min: Int = 900): Boolean = TabletOptions.on && LocalConfiguration.current.screenWidthDp >= min

/** A tablet held upright. */
@Composable
fun tabletUpright(): Boolean = TabletOptions.on && LocalConfiguration.current.let { it.screenHeightDp > it.screenWidthDp }
