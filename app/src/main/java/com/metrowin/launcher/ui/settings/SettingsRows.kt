package com.metrowin.launcher.ui.settings

import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.components.DEFAULT_MIN_SCALE
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.SettingLabel
import com.metrowin.launcher.ui.kids.CheckSquare
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.frame

/**
 * A scrolling page of settings, with the spacing every page shares. When the page was opened for one setting (see
 * [LocalSettingsTarget]) it scrolls to it and lights it for a moment.
 */
@Composable
fun SettingsPage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val focus = rememberSettingsFocus(scroll)
    val margin = with(LocalDensity.current) { 16.dp.roundToPx() }
    LaunchedEffect(focus) { if (focus.target != null) focus.reveal(margin) }
    CompositionLocalProvider(LocalSettingsFocus provides focus) {
        Column(
            modifier
                .fillMaxSize()
                .onGloballyPositioned { focus.viewport(it) }
                .verticalScroll(scroll)
                .padding(horizontal = pageSide(24.dp), vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
            content = {
                content()
                PageResetLine()
                Spacer(Modifier.height(24.dp))
            },
        )
    }
}

/**
 * A control with the "i" of its setting after it, when the setting has a text that says what it is for (see [SettingsInfo]); without an [id], or without
 * a text, the control stands alone as before.
 */
@Composable
internal fun WithInfo(id: String?, title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // A tablet with no phone line has no use for the settings of calls, SIMs and texts.
    if (id != null && com.metrowin.launcher.data.TabletOptions.hidesSetting(id)) return
    @Suppress("NAME_SHADOWING") val modifier = modifier.newMark(id)
    val info = id?.let { SettingsInfo.of(it) }
    if (info == null) {
        Box(modifier) { content() }
        return
    }
    // With big text the words need the whole width: the "i" goes under the control, at its end, instead of beside it.
    if (LocalDensity.current.fontScale >= BIG_TEXT) {
        Column(modifier) {
            content()
            InfoMark(info, title, Modifier.align(Alignment.End), tag = "info:$id")
        }
        return
    }
    Row(modifier, verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) { content() }
        InfoMark(info, title, Modifier.padding(start = 2.dp), tag = "info:$id")
    }
}

/** From this text scale the "i" of a setting sits under it. */
private const val BIG_TEXT = 1.1f

/** A line under a setting that says what it does. */
@Composable
fun SettingHint(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    lineHeight: TextUnit = 19.sp,
    /** How far the text may shrink when a word does not fit the width: a long text with a long word (a path, a link) must not shrink all of it. */
    minScale: Float = DEFAULT_MIN_SCALE,
) {
    MetroText(
        text, size = size, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle,
        maxLines = Int.MAX_VALUE, lineHeight = lineHeight, minScale = minScale, modifier = modifier,
    )
}

/** A heading that groups settings inside a page. */
@Composable
fun SettingHeading(text: String, modifier: Modifier = Modifier, infoId: String? = null) {
    WithInfo(infoId, text, modifier) { MetroText(text, size = 26.sp, modifier = Modifier.semantics { heading() }) }
}

/** The Windows Phone toggle with, optionally, a line under it that says what it does. */
@Composable
fun ToggleSetting(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    tag: String? = null,
    /** The id of this setting in the [SettingsIndex], when it has one. */
    id: String? = null,
) {
    WithInfo(id, label, modifier.settingAnchor(id).alpha(if (enabled) 1f else 0.4f).semantics { if (!enabled) disabled() }) {
        Column {
            MetroToggle(
                label, checked,
                onChange = { if (enabled) onChange(it) },
                modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            )
            if (hint != null) SettingHint(hint, Modifier.padding(top = 2.dp))
            // A switch that is not as it is in a fresh install offers to go back to that, with the value said (the page keeps its own "back to the start" at its end).
            val page = LocalPageReset.current
            if (id != null && page != null && SettingToggles.changed(id, page.settings)) {
                MetroText(
                    stringResource(if (SettingToggles.factory(id) == true) R.string.reset_one_on else R.string.reset_one_off), size = MetroType.Note, weight = FontWeight.Normal,
                    color = com.metrowin.launcher.ui.theme.LocalAccent.current,
                    modifier = Modifier.testTag("reset:$id").metroPress(onClick = { page.change { SettingToggles.reset(id, it) } }).padding(top = 2.dp, bottom = 2.dp),
                )
            }
        }
    }
}

/**
 * Settings few people need, under a heading that is closed until it is touched (the page keeps it open or closed). It opens by itself
 * when the page was opened for one of its settings ([ids], ids of the [SettingsIndex]), so a search never lands on a hidden control.
 */
@Composable
fun AdvancedGroup(ids: List<String>, modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val target = LocalSettingsTarget.current
    var open by rememberSaveable(ids.firstOrNull()) { mutableStateOf(AdvancedGroups.openAll) }
    val shown = open || target in ids
    val colors = LocalMetroColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("advanced:${ids.firstOrNull()}")
                .metroPress(onClick = { open = !shown })
                .semantics { heading() }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetroText(title ?: stringResource(R.string.settings_advanced), size = 26.sp, modifier = Modifier.weight(1f))
            MetroText(if (shown) "−" else "+", size = MetroType.Heading, weight = FontWeight.Normal, color = colors.subtle)
        }
        if (shown) content()
    }
}

/** Open from the start: for the tests, which look for every setting of a page. */
internal object AdvancedGroups {
    @Volatile var openAll = false
}

/** Mutually exclusive options one under the other, for choices that are too long to sit side by side. */
@Composable
fun OptionList(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tag: String? = null,
    id: String? = null,
) {
    WithInfo(id, label, modifier.settingAnchor(id).then(if (tag != null) Modifier.testTag(tag) else Modifier)) { Column {
        SettingLabel(label)
        options.forEachIndexed { index, text ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .testTag("${tag ?: "option"}:$index")
                    .metroPress(onClick = { onSelect(index) })
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckSquare(index == selected)
                Spacer(Modifier.width(14.dp))
                MetroText(text, size = MetroType.Subtitle, modifier = Modifier.weight(1f))
            }
        }
        if (hint != null) SettingHint(hint, Modifier.padding(top = Spacing.Small))
    } }
}

private const val UNFOLD_MAX = 5

/**
 * A choice that shows only what is chosen until it is touched, then unfolds the options one under the other. For
 * choices with many options, where [OptionList] would take the whole page.
 */
@Composable
fun DropdownSetting(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "dropdown",
    id: String? = null,
    /** The font to write option [index] in (the list of fonts shows each name in its own font); null writes it in the font of the page. */
    optionFont: ((Int) -> androidx.compose.ui.text.font.FontFamily?)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val colors = LocalMetroColors.current
    // Windows Phone's ListPicker: more than five choices open on a page of their own, where the screen can give one.
    val page = com.metrowin.launcher.ui.theme.LocalStyle.current.isClassic && options.size > UNFOLD_MAX && com.metrowin.launcher.ui.components.LocalDialogSlot.current != null
    val choices: @Composable () -> Unit = {
        Column(Modifier.padding(top = 6.dp)) {
            options.forEachIndexed { index, text ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .testTag("$tag:$index")
                        .metroPress(onClick = {
                            onSelect(index)
                            open = false
                        })
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckSquare(index == selected)
                    Spacer(Modifier.width(14.dp))
                    val face = optionFont?.invoke(index)
                    if (face == null) MetroText(text, size = MetroType.Lead, modifier = Modifier.weight(1f))
                    else androidx.compose.runtime.CompositionLocalProvider(com.metrowin.launcher.ui.theme.LocalStyle provides com.metrowin.launcher.ui.theme.LocalStyle.current.withType(false, false, face)) {
                        MetroText(text, size = MetroType.Lead, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
    if (open && page) com.metrowin.launcher.ui.components.PageDialog {
        com.metrowin.launcher.ui.components.DialogFrame(onCancel = { open = false }, title = label, fullPage = true) { choices() }
    }
    WithInfo(id, label, modifier.settingAnchor(id)) { Column {
        SettingLabel(label)
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("$tag:header")
                .metroPress(onClick = { open = !open })
                .frame(2.dp, colors.foreground)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetroText(options.getOrElse(selected) { "" }, size = 19.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
            MetroText(if (open) "−" else "+", size = MetroType.Heading, weight = FontWeight.Normal, color = colors.subtle)
        }
        if (open && !page) choices()
    } }
}

/** A number with a button each side to make it smaller or bigger. */
@Composable
fun StepperSetting(
    label: String,
    value: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    hint: String? = null,
    tag: String? = null,
    id: String? = null,
) {
    WithInfo(id, label, modifier.settingAnchor(id).then(if (tag != null) Modifier.testTag(tag) else Modifier)) { Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MetroText(label, size = MetroType.Subtitle, modifier = Modifier.weight(1f))
            StepButton("−", stringResource(R.string.stepper_minus), canDecrement, onDecrement, tag?.let { "$it:minus" })
            // "100%" and "1.5 s" fit, and a longer value pushes the label's room, not the number.
            MetroText(value, size = 22.sp, maxLines = 1, modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 6.dp))
            StepButton("+", stringResource(R.string.stepper_plus), canIncrement, onIncrement, tag?.let { "$it:plus" })
        }
        if (hint != null) SettingHint(hint, Modifier.padding(top = 2.dp))
    } }
}

@Composable
private fun StepButton(symbol: String, description: String, enabled: Boolean, onClick: () -> Unit, tag: String?) {
    Box(
        Modifier
            .size(48.dp)
            .semantics { contentDescription = description; if (!enabled) disabled() }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .alpha(if (enabled) 1f else 0.35f)
            .then(if (enabled) Modifier.metroPress(onClick = onClick) else Modifier)
            .frame(2.dp, LocalMetroColors.current.foreground),
        contentAlignment = Alignment.Center,
    ) {
        MetroText(symbol, size = MetroType.Heading, weight = FontWeight.Normal)
    }
}

/** A button that does something, with a line under it that says what. */
@Composable
fun ActionSetting(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    tag: String? = null,
    id: String? = null,
) {
    WithInfo(id, text, modifier.settingAnchor(id)) { Column {
        MetroButton(
            text,
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.4f)
                // TalkBack says "dimmed" for a button that does nothing.
                .semantics { if (!enabled) disabled() }
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        ) { if (enabled) onClick() }
        if (hint != null) SettingHint(hint, Modifier.padding(top = Spacing.Medium))
    } }
}

/** A fact the user cannot change: a label and its value. */
@Composable
fun InfoSetting(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MetroText(label, size = MetroType.Lead, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.weight(1f))
        MetroText(value, size = MetroType.Lead, weight = FontWeight.Normal)
    }
}

/**
 * Choosing an app: what is chosen now, and a touch opens a short list with a search box on top (at most [LIMIT] shown, the
 * rest found by typing), so that a phone with hundreds of apps does not put them all on the page.
 */
@Composable
fun AppPickerSetting(
    label: String,
    apps: List<com.metrowin.launcher.model.AppItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "apppicker",
    /** When set and an app is chosen, a button beside it takes the choice away. */
    onClear: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val colors = LocalMetroColors.current
    val chosen = apps.firstOrNull { it.id == selectedId }
    Column(modifier) {
        SettingLabel(label)
        Row(
            Modifier.fillMaxWidth().testTag("$tag:header").metroPress(onClick = { open = !open }).frame(2.dp, colors.foreground).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (chosen != null) {
                com.metrowin.launcher.ui.components.AppSquare(chosen, 30.dp)
                Spacer(Modifier.width(12.dp))
            }
            MetroText(
                chosen?.label ?: stringResource(R.string.gest_app_choose), size = 19.sp, weight = FontWeight.Normal,
                color = if (chosen == null) colors.subtle else colors.foreground, modifier = Modifier.weight(1f),
            )
            MetroText(if (open) "−" else "+", size = MetroType.Heading, weight = FontWeight.Normal, color = colors.subtle)
        }
        if (onClear != null && chosen != null) {
            MetroText(
                stringResource(R.string.settings_clear_choice), size = MetroType.Body, weight = FontWeight.Normal, color = com.metrowin.launcher.ui.theme.LocalAccent.current,
                modifier = Modifier.testTag("$tag:clear").metroPress(onClick = onClear).padding(vertical = Spacing.Medium),
            )
        }
        if (open) {
            Column(Modifier.padding(top = Spacing.Medium)) {
                com.metrowin.launcher.ui.components.MetroTextField(
                    value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.search_apps),
                    modifier = Modifier.testTag("$tag:query"),
                )
                val shown = remember(apps, query) { com.metrowin.launcher.data.AppSearch.filter(apps, query).take(LIMIT) }
                shown.forEach { app ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .testTag("$tag:${app.id}")
                            .metroPress(onClick = {
                                onSelect(app.id)
                                open = false
                                query = ""
                            })
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.metrowin.launcher.ui.components.AppSquare(app, 36.dp)
                        Spacer(Modifier.width(14.dp))
                        MetroText(app.label, size = 19.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private const val LIMIT = 30
