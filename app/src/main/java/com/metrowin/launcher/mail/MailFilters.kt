package com.metrowin.launcher.mail

import android.content.Context
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.SecureStore

/** What a rule looks at ([Sender]: name and address; [Subject]) and what it does to a message that comes in. */
enum class RuleField { Sender, Subject }

/** [Trash] is the trash of the account, never a deletion for good. */
enum class RuleAction { Read, Archive, Junk, Trash }

data class MailRule(val field: RuleField, val text: String, val action: RuleAction)

/**
 * The rules for the new mail (see [MailSync.lookAt]): a message whose sender or subject contains the text gets the action. The first rule that
 * fits decides. With no rule nothing runs. Pure (and so tested) apart from [MailRuleStore].
 */
object MailFilters {
    fun matches(rule: MailRule, senderName: String, senderAddress: String, subject: String): Boolean {
        val needle = rule.text.trim().lowercase()
        if (needle.isEmpty()) return false
        return when (rule.field) {
            RuleField.Sender -> needle in senderAddress.lowercase() || needle in senderName.lowercase()
            RuleField.Subject -> needle in subject.lowercase()
        }
    }

    fun pick(rules: List<MailRule>, message: MailMessage): MailRule? = rules.firstOrNull { matches(it, message.senderName, message.senderAddress, message.subject) }

    /** The rule as typed, or null for an empty text; a tab or a line break cannot stay in it (they part the fields of the stored list). */
    fun make(field: RuleField, text: String, action: RuleAction): MailRule? =
        text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT).takeIf { it.isNotEmpty() }?.let { MailRule(field, it, action) }

    /**
     * Runs the first rule that fits on each of [messages]; the messages whose action went through are returned (they are not told about: they
     * were read, or left the inbox). A message whose action fails stays as it is and is told as any other.
     */
    fun run(rules: List<MailRule>, messages: List<MailMessage>, act: (MailMessage, RuleAction) -> Unit): Set<MailMessage> =
        if (rules.isEmpty()) emptySet() else messages.filter { m -> pick(rules, m)?.let { runCatching { act(m, it.action) }.isSuccess } == true }.toSet()

    fun encode(rules: List<MailRule>): String = rules.joinToString("\n") { "${it.field.name}\t${it.action.name}\t${it.text}" }

    fun decode(text: String?): List<MailRule> = text.orEmpty().lines().mapNotNull { line ->
        val p = line.split('\t', limit = 3)
        if (p.size < 3) return@mapNotNull null
        val field = RuleField.entries.firstOrNull { it.name == p[0] } ?: return@mapNotNull null
        val action = RuleAction.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null
        make(field, p[2], action)
    }

    /** Blocking: the action done on the server. A move to a folder that the account has not (no archive, no junk) throws, and so does a trash that is missing: nothing is lost. */
    fun apply(client: MailClient, path: String, message: MailMessage, action: RuleAction) {
        val uid = message.id.toLong()
        when (action) {
            RuleAction.Read -> client.setFlag(path, uid, javax.mail.Flags.Flag.SEEN, true)
            RuleAction.Archive -> client.move(path, uid, null, "\\Archive")
            RuleAction.Junk -> client.move(path, uid, null, "\\Junk")
            RuleAction.Trash -> client.delete(path, uid)
        }
    }

    const val MAX_TEXT = 80
    const val MAX_RULES = 50
}

/** The rules, kept encrypted (they hold addresses). */
object MailRuleStore {
    private const val KEY = "rules"

    private fun prefs(context: Context) = Prefs.open(context.applicationContext, Prefs.MAIL_SECURE)

    fun list(context: Context): List<MailRule> = MailFilters.decode(prefs(context).getString(KEY, null)?.let(SecureStore::decrypt))

    private fun write(context: Context, rules: List<MailRule>) { SecureStore.putSecure(prefs(context), KEY, MailFilters.encode(rules)) }

    /** False when the text is empty or there are too many rules. */
    fun add(context: Context, rule: MailRule?): Boolean {
        val all = list(context)
        if (rule == null || all.size >= MailFilters.MAX_RULES) return false
        write(context, all + rule)
        return true
    }

    fun remove(context: Context, rule: MailRule) = write(context, list(context) - rule)
}
