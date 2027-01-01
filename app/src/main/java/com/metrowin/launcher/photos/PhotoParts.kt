package com.metrowin.launcher.photos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion

/** One round button of a [PhotoBar]. [on] fills the sign (a favourite that is marked). */
internal class BarItem(val icon: PhotoIcon, val label: String, val on: Boolean = false, val tag: String? = null, val main: Boolean = false, val onClick: () -> Unit)

/** The bar at the foot of the hub and of the viewer: round buttons with a drawn sign and a label each, as in the other apps. [veil] lets the picture show through. */
@Composable
internal fun PhotoBar(items: List<BarItem>, modifier: Modifier = Modifier, veil: Float = 1f) {
    val colors = LocalMetroColors.current
    Row(
        modifier.fillMaxWidth().background((colors.containers.getOrElse(0) { colors.surface }).copy(alpha = veil)).padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            Column(Modifier.weight(1f).metroPress(onClick = item.onClick).padding(horizontal = 2.dp).let { if (item.tag != null) it.androidx_testTag(item.tag) else it }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(40.dp).border(2.dp, colors.foreground, CircleShape).clip(CircleShape), contentAlignment = Alignment.Center) {
                    PhotoIconView(if (item.on) item.icon.filled() else item.icon, size = 20.dp)
                }
                MetroText(item.label, size = 11.sp, color = colors.subtle, maxLines = 1, minScale = 0.8f, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

private fun Modifier.androidx_testTag(tag: String) = this.testTag(tag)

private fun PhotoIcon.filled() = if (this == PhotoIcon.Heart) PhotoIcon.HeartFilled else this

/** The loading of the pictures: a thin line of the accent that runs along, and a word. */
@Composable
internal fun Loading(tag: String) {
    val reduced = LocalReduceMotion.current
    val shift by rememberInfiniteTransition(label = "photos-loading").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "run")
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).androidx_testTag(tag), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(LocalMetroColors.current.inactive)) {
            Box(Modifier.width(80.dp).height(4.dp).padding(start = (if (reduced) 120f else shift * 260f).dp).background(LocalAccent.current))
        }
        MetroText(stringResource(R.string.ph_loading), size = 18.sp, color = LocalMetroColors.current.subtle)
    }
}

/** A page with nothing on it: a drawn frame and the words [message]. */
@Composable
internal fun EmptyNote(tag: String, message: String = stringResource(R.string.photos_empty)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).androidx_testTag(tag), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PhotoIllustration(Modifier.size(96.dp), LocalMetroColors.current.subtle)
        MetroText(message, size = 18.sp, color = LocalMetroColors.current.subtle)
    }
}

/** A line with a word of the user's on it, and a button: the question before a deletion, the note after one. */
@Composable
internal fun Notice(text: String, action: String, modifier: Modifier = Modifier, secondary: String? = null, onSecondary: () -> Unit = {}, onAction: () -> Unit) {
    val colors = LocalMetroColors.current
    Row(modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetroText(text, size = 16.sp, modifier = Modifier.weight(1f))
        if (secondary != null) MetroText(secondary, size = 16.sp, color = colors.subtle, modifier = Modifier.metroPress(onClick = onSecondary).padding(8.dp))
        MetroText(action, size = 16.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, modifier = Modifier.metroPress(onClick = onAction).padding(8.dp))
    }
}

/** The switches of the hub (the "⋯" button of its bar), the space between pictures and the grouping of the dates. */
@Composable
internal fun OptionsPanel(prefs: PhotoPrefs, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    MiniFrame {
        MetroText(stringResource(R.string.ph_options_title), size = 36.sp, modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp).androidx_testTag("photos:options"))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PhotoOption.entries.forEach { option -> MetroToggle(stringResource(optionLabel(option)), prefs[option], { prefs.set(option, it) }) }
            val context = androidx.compose.ui.platform.LocalContext.current
            var openWith by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(PhotoOpenWith.on(context)) }
            MetroToggle(stringResource(R.string.hf_open_with), openWith, { PhotoOpenWith.set(context, it); openWith = PhotoOpenWith.on(context) }, Modifier.androidx_testTag("photos:open-with"))
            MetroText(stringResource(R.string.hf_open_with_hint), size = 14.sp, color = LocalMetroColors.current.subtle)
            MetroText(stringResource(R.string.hf_max_items), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(PhotoPaging.CHOICES.map { if (it == 0) context.getString(R.string.hf_max_auto) else "${it / 1000}k" }, PhotoPaging.CHOICES.indexOf(prefs.maxItems).coerceAtLeast(0), { prefs.maxItems = PhotoPaging.CHOICES[it] }, Modifier.androidx_testTag("photos:max-items"))
            MetroText(stringResource(R.string.hf_max_items_hint), size = 14.sp, color = LocalMetroColors.current.subtle)
            MetroText(stringResource(R.string.hf_album_sort), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(listOf(R.string.hf_sort_name, R.string.hf_sort_recent, R.string.hf_sort_size).map { stringResource(it) }, prefs.albumSort.ordinal, { prefs.albumSort = AlbumSort.entries[it] }, Modifier.androidx_testTag("photos:album-sort"))
            MetroText(stringResource(R.string.hf_burst_gap), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            val gaps = listOf(800, 1500, 3000, 6000)
            ChoiceRow(gaps.map { "${it / 1000f} s" }, gaps.indexOf(prefs.burstGap).coerceAtLeast(0), { prefs.burstGap = gaps[it] })
            MetroText(stringResource(R.string.hf_slide_seconds), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            val slides = listOf(3, 5, 8, 15)
            ChoiceRow(slides.map { "$it s" }, slides.indexOf(prefs.slideSeconds).coerceAtLeast(0), { prefs.slideSeconds = slides[it] })
            MetroText(stringResource(R.string.hf_share_quality), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(listOf(R.string.hf_q_original, R.string.hf_q_medium, R.string.hf_q_small).map { stringResource(it) }, prefs.shareQuality.ordinal, { prefs.shareQuality = ShareQuality.entries[it] }, Modifier.androidx_testTag("photos:share-quality"))
            MetroText(stringResource(R.string.hf_vault_grace), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            val graces = listOf(0, 30, 60, -1)
            ChoiceRow(listOf(R.string.hf_grace_now, R.string.hf_grace_30, R.string.hf_grace_60, R.string.hf_grace_screen).map { stringResource(it) }, graces.indexOf(prefs.vaultGrace).coerceAtLeast(0), { prefs.vaultGrace = graces[it] }, Modifier.androidx_testTag("photos:vault-grace"))
            MetroText(stringResource(R.string.ph_gap), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(PhotoPrefs.GAPS.map { "$it" }, PhotoPrefs.GAPS.indexOf(prefs.gap).coerceAtLeast(0), { prefs.gap = PhotoPrefs.GAPS[it] })
            MetroText(stringResource(R.string.ph_group), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 12.dp))
            ChoiceRow(Granularity.entries.map { stringResource(granularityLabel(it)) }, prefs.granularity.ordinal, { prefs.granularity = Granularity.entries[it] })
        }
        MetroButton(stringResource(R.string.ph_done), Modifier.padding(24.dp), onClick = onClose)
    }
}

internal fun granularityLabel(g: Granularity) = when (g) { Granularity.Day -> R.string.ph_group_day; Granularity.Month -> R.string.ph_group_month; Granularity.Year -> R.string.ph_group_year }

internal fun optionLabel(option: PhotoOption): Int = when (option) {
    PhotoOption.Select -> R.string.ph_opt_select
    PhotoOption.FavoriteEdit -> R.string.ph_opt_favorite_edit
    PhotoOption.Search -> R.string.ph_opt_search
    PhotoOption.KeepRatio -> R.string.ph_opt_keep_ratio
    PhotoOption.DateScrubber -> R.string.ph_opt_date_scrubber
    PhotoOption.Mosaic -> R.string.ph_opt_mosaic
    PhotoOption.CameraFirst -> R.string.ph_opt_camera_first
    PhotoOption.Memories -> R.string.ph_opt_memories
    PhotoOption.ViewerFx -> R.string.ph_opt_viewer_fx
    PhotoOption.Immersive -> R.string.ph_opt_immersive
    PhotoOption.SwipeClose -> R.string.ph_opt_swipe_close
    PhotoOption.Filmstrip -> R.string.ph_opt_filmstrip
    PhotoOption.AdaptiveBackground -> R.string.ph_opt_adaptive_background
    PhotoOption.Extras -> R.string.ph_opt_extras
    PhotoOption.StripMetadata -> R.string.ph_opt_strip_metadata
    PhotoOption.TrashNotice -> R.string.hf_opt_trash_notice
    PhotoOption.SlideshowMusic -> R.string.hf_opt_slideshow_music
    PhotoOption.RememberPlace -> R.string.hf_opt_remember_place
    PhotoOption.Duplicates -> R.string.ph_opt_duplicates
    PhotoOption.Bursts -> R.string.ph_opt_bursts
    PhotoOption.SidePane -> R.string.ph_opt_side_pane
    PhotoOption.HighContrast -> R.string.ph_opt_high_contrast
    PhotoOption.Backdrop -> R.string.hf_opt_backdrop
    PhotoOption.WeekMemories -> R.string.hf_opt_week_memories
    PhotoOption.Hints -> R.string.ph_opt_hints
    PhotoOption.FavoriteMark -> R.string.ph_opt_favorite_mark
    PhotoOption.NeutralPlaceholder -> R.string.ph_opt_neutral_placeholder
}

/** The name of a colour of [PhotoColors] in the language of the phone. */
internal fun colorLabel(i: Int): Int = when (i) {
    0 -> R.string.ph_color_red; 1 -> R.string.ph_color_orange; 2 -> R.string.ph_color_yellow; 3 -> R.string.ph_color_green; 4 -> R.string.ph_color_cyan; 5 -> R.string.ph_color_blue
    6 -> R.string.ph_color_purple; 7 -> R.string.ph_color_pink; 8 -> R.string.ph_color_black; 9 -> R.string.ph_color_white; 10 -> R.string.ph_color_grey; else -> R.string.ph_color_brown
}
