package com.metrowin.launcher.mail

import androidx.compose.foundation.layout.PaddingValues
import com.metrowin.launcher.ui.components.describe
import com.metrowin.launcher.ui.mini.MiniFrame
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.R
import com.metrowin.launcher.photos.VaultAuth
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors

/**
 * What the user can switch in Mail (the "options" item of the "…" menu). Each one is a thing that was not there before or that changes how
 * Mail looks or acts; what touches privacy, the network, the battery or a permission starts off. Errors, lost data, safety, accessibility and
 * speed are fixed for everybody and have no switch.
 */
enum class MailOption(val key: String, val default: Boolean, @StringRes val label: Int, @StringRes val hint: Int) {
    Rows("rows", true, R.string.mail_opt_rows, R.string.mail_opt_rows_hint),
    Compact("compact", false, R.string.mail_opt_compact, R.string.mail_opt_compact_hint),
    BigText("big_text", false, R.string.mail_opt_big_text, R.string.mail_opt_big_text_hint),
    DarkPages("dark_pages", true, R.string.mail_opt_dark_pages, R.string.mail_opt_dark_pages_hint),
    Transitions("transitions", true, R.string.mail_opt_transitions, R.string.mail_opt_transitions_hint),
    Move("move", true, R.string.mail_opt_move, R.string.mail_opt_move_hint),
    TwoPanes("two_panes", true, R.string.mail_opt_two_panes, R.string.mail_opt_two_panes_hint),
    Contacts("contacts", false, R.string.mail_opt_contacts, R.string.mail_opt_contacts_hint),
    NotifActions("notif_actions", false, R.string.mail_opt_notif_actions, R.string.mail_opt_notif_actions_hint),
    Swipe("swipe", true, R.string.mail_opt_swipe, R.string.mail_opt_swipe_hint),
    Autoconfig("autoconfig", false, R.string.mail_opt_autoconfig, R.string.mail_opt_autoconfig_hint),
    UndoSend("undo_send", true, R.string.mail_opt_undo, R.string.mail_opt_undo_hint),
    FoldQuotes("fold_quotes", true, R.string.mail_opt_fold, R.string.mail_opt_fold_hint),
    ServerDrafts("server_drafts", false, R.string.mail_opt_srvdrafts, R.string.mail_opt_srvdrafts_hint),
    NotifReply("notif_reply", false, R.string.mail_opt_reply, R.string.mail_opt_reply_hint),
    NotifReplyLocked("notif_reply_locked", false, R.string.mail_opt_reply_locked, R.string.mail_opt_reply_locked_hint),
    Offline("offline", false, R.string.mail_opt_offline, R.string.mail_opt_offline_hint),
    RemoteImages("remote_images", false, R.string.mail_opt_remote, R.string.mail_opt_remote_hint),
    AutoReply("auto_reply", false, R.string.mail_opt_autoreply, R.string.mail_opt_autoreply_hint),
    Lock("app_lock", false, R.string.mail_opt_lock, R.string.mail_opt_lock_hint),
    Secure("secure_screen", false, R.string.mail_opt_secure, R.string.mail_opt_secure_hint),}

/** The choices of Mail, in a preference file of its own. */
object MailOptions {
    private const val FILE = "metrowin_mail_options"
    private const val SIGNATURE = "signature"

    private fun prefs(context: Context) = Prefs.open(context.applicationContext, FILE)

    fun on(context: Context, option: MailOption): Boolean = prefs(context).getBoolean(option.key, option.default)

    fun set(context: Context, option: MailOption, on: Boolean) = prefs(context).edit { putBoolean(option.key, on) }

    /** The lines added at the end of a new message ("" for none). */
    fun signature(context: Context): String = prefs(context).getString(SIGNATURE, "").orEmpty()

    fun setSignature(context: Context, text: String) = prefs(context).edit { putString(SIGNATURE, text) }

    /** The signature of one account; none of its own, the general one. */
    fun signature(context: Context, accountId: String): String = pick(prefs(context).getString("$SIGNATURE:$accountId", "").orEmpty(), signature(context))

    /** The account's own signature when it has one, else the general one. */
    fun pick(own: String, general: String) = own.ifBlank { general }

    fun ownSignature(context: Context, accountId: String): String = prefs(context).getString("$SIGNATURE:$accountId", "").orEmpty()

    fun setSignature(context: Context, accountId: String, text: String) = prefs(context).edit { putString("$SIGNATURE:$accountId", text) }

    /** The fields of the out-of-office: [AUTO_FROM], [AUTO_TO] (days, as typed) and [AUTO_TEXT]. */
    fun text(context: Context, key: String): String = prefs(context).getString(key, "").orEmpty()

    fun setText(context: Context, key: String, value: String) = prefs(context).edit { putString(key, value) }

    /** The out-of-office to run now, or null when it is off, has no text, or a day was mistyped. */
    fun autoReply(context: Context): AutoReply.Config? =
        if (!on(context, MailOption.AutoReply)) null else AutoReply.config(text(context, AUTO_FROM), text(context, AUTO_TO), text(context, AUTO_TEXT))

    const val AUTO_FROM = "auto_from"
    const val AUTO_TO = "auto_to"
    const val AUTO_TEXT = "auto_text"
}

/** The page of the choices: a switch for each [MailOption] and the signature. */
@Composable
fun MailOptionsView(onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    val values = remember { mutableStateOf(MailOption.entries.associateWith { MailOptions.on(context, it) }) }
    var signature by remember { mutableStateOf(MailOptions.signature(context)) }
    val accounts = remember { MailRepository(context.applicationContext).loadAccounts() }
    var blocked by remember { mutableStateOf(MailBlockList.list(context).sorted()) }
    var newBlock by remember { mutableStateOf("") }
    var imageSenders by remember { mutableStateOf(MailImageSenders.list(context).sorted()) }
    var rules by remember { mutableStateOf(MailRuleStore.list(context)) }
    var ruleField by remember { mutableStateOf(RuleField.Sender) }
    var ruleAction by remember { mutableStateOf(RuleAction.Read) }
    var ruleText by remember { mutableStateOf("") }
    MiniFrame(contentPadding = PaddingValues(horizontal = 24.dp)) {
        MetroText(stringResource(R.string.mail_opt_title), size = 34.sp, weight = FontWeight.Light, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MailOption.entries.forEach { option ->
                MetroToggle(
                    stringResource(option.label), values.value.getValue(option),
                    { on ->
                        // The lock asks for the lock screen of the phone: without one there is nothing to ask.
                        if (option == MailOption.Lock && on && !VaultAuth.available(context)) { MetroToast.show(context, R.string.mini_lock_none); return@MetroToggle }
                        MailOptions.set(context, option, on)
                        // Each time it is turned on, everybody can get the answer once more.
                        if (option == MailOption.AutoReply && on) MailAnswered.clear(context)
                        // Turning the offline copy off throws away what it kept.
                        if (option == MailOption.Offline && !on) MailOffline.of(context).clear()
                        values.value = values.value + (option to on)
                        onChanged()
                    },
                    Modifier.testTag("mail:opt:${option.key}"),
                )
                PageNote(stringResource(option.hint), Modifier.padding(bottom = 8.dp))
            }
            MetroText(stringResource(R.string.mail_opt_autoreply), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
            listOf(MailOptions.AUTO_FROM to R.string.mail_auto_from, MailOptions.AUTO_TO to R.string.mail_auto_to, MailOptions.AUTO_TEXT to R.string.mail_auto_text).forEach { (key, label) ->
                var value by remember { mutableStateOf(MailOptions.text(context, key)) }
                MetroTextField(value, { value = it; MailOptions.setText(context, key, it) }, stringResource(label), Modifier.testTag("mail:opt:$key"), singleLine = key != MailOptions.AUTO_TEXT)
            }
            MetroText(stringResource(R.string.mail_opt_signature), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
            MetroTextField(signature, { signature = it; MailOptions.setSignature(context, it) }, stringResource(R.string.mail_opt_signature_hint), Modifier.testTag("mail:opt:signature"), singleLine = false)
            // One signature for each account that wants its own (work and home); an empty one uses the general signature above.
            accounts.forEach { account ->
                var own by remember(account.id) { mutableStateOf(MailOptions.ownSignature(context, account.id)) }
                MetroText(stringResource(R.string.mail_opt_signature_for, account.email), size = 16.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
                MetroTextField(own, { own = it; MailOptions.setSignature(context, account.id, it) }, stringResource(R.string.mail_opt_signature_hint), Modifier.testTag("mail:opt:signature:${account.id}"), singleLine = false)
            }
            if (imageSenders.isNotEmpty()) {
                MetroText(stringResource(R.string.mail_opt_image_senders), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 16.dp))
                imageSenders.forEach { entry ->
                    MetroText(
                        "$entry   ✕", size = 16.sp, weight = FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().describe(stringResource(R.string.mail_images_forget, entry)).metroPress(onClick = { MailImageSenders.remove(context, entry); imageSenders = MailImageSenders.list(context).sorted() }).padding(vertical = 8.dp).testTag("mail:imagesender:$entry"),
                    )
                }
            }
            MetroText(stringResource(R.string.mail_opt_blocked), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 16.dp))
            PageNote(stringResource(R.string.mail_opt_blocked_hint))
            blocked.forEach { entry ->
                MetroText(
                    "$entry   ✕", size = 16.sp, weight = FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().describe(stringResource(R.string.a11y_unblock, entry)).metroPress(onClick = { MailBlockList.remove(context, entry); blocked = MailBlockList.list(context).sorted() }).padding(vertical = 8.dp).testTag("mail:blocked:$entry"),
                )
            }
            MetroTextField(newBlock, { newBlock = it }, stringResource(R.string.mail_opt_block_add), Modifier.testTag("mail:opt:block"))
            MetroButton(stringResource(R.string.mail_block_do), Modifier.fillMaxWidth().padding(top = 4.dp)) {
                if (MailBlockList.add(context, newBlock)) { newBlock = ""; blocked = MailBlockList.list(context).sorted() }
            }
            // Rules for the new mail: none until the user makes one.
            MetroText(stringResource(R.string.mail_rules_title), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 16.dp))
            PageNote(stringResource(R.string.mail_rules_hint))
            rules.forEach { rule ->
                val line = stringResource(R.string.mail_rule_line, stringResource(rule.field.label()), rule.text, stringResource(rule.action.label()))
                MetroText(
                    "$line   ✕", size = 16.sp, weight = FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().describe(stringResource(R.string.mail_rule_delete, line)).metroPress(onClick = { MailRuleStore.remove(context, rule); rules = MailRuleStore.list(context) }).padding(vertical = 8.dp).testTag("mail:rule:${rule.text}"),
                )
            }
            MetroButton(stringResource(ruleField.label()), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("mail:rule:field")) { ruleField = RuleField.entries[(ruleField.ordinal + 1) % RuleField.entries.size] }
            MetroTextField(ruleText, { ruleText = it }, stringResource(R.string.mail_rule_text), Modifier.testTag("mail:rule:text"))
            MetroButton(stringResource(ruleAction.label()), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("mail:rule:action")) { ruleAction = RuleAction.entries[(ruleAction.ordinal + 1) % RuleAction.entries.size] }
            MetroButton(stringResource(R.string.mail_rule_add), Modifier.fillMaxWidth().padding(top = 4.dp).testTag("mail:rule:add")) {
                if (MailRuleStore.add(context, MailFilters.make(ruleField, ruleText, ruleAction))) { ruleText = ""; rules = MailRuleStore.list(context) }
            }
        }
        MetroButton(stringResource(R.string.mail_back), Modifier.fillMaxWidth().padding(vertical = 12.dp), onClick = onBack)
    }
}

@StringRes private fun RuleField.label() = if (this == RuleField.Sender) R.string.mail_rule_sender else R.string.mail_rule_subject

@StringRes private fun RuleAction.label() = when (this) {
    RuleAction.Read -> R.string.mail_rule_read
    RuleAction.Archive -> R.string.mail_rule_archive
    RuleAction.Junk -> R.string.mail_rule_junk
    RuleAction.Trash -> R.string.mail_rule_trash
}
