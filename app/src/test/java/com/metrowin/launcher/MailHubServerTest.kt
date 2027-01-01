package com.metrowin.launcher

import com.icegreen.greenmail.junit4.GreenMailRule
import com.icegreen.greenmail.user.GreenMailUser
import com.icegreen.greenmail.util.ServerSetup
import com.metrowin.launcher.mail.Draft
import com.metrowin.launcher.mail.MailAccount
import com.metrowin.launcher.mail.MailClient
import java.util.Properties
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Session
import javax.mail.Store
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The folder tools, the drafts on the server and the message as a file, against a server that lives in the test (GreenMail). */
class MailHubServerTest {
    @get:Rule val green = GreenMailRule(
        arrayOf(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP), ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP)),
    )
    private lateinit var user: GreenMailUser
    private lateinit var client: MailClient
    private val address = "me@localhost"

    @Before fun setUp() {
        user = green.setUser(address, "pw")
        val account = MailAccount("t", address, "Test", "127.0.0.1", green.imap.port, "127.0.0.1", green.smtp.port, requiresAppPassword = false)
        val plain = Properties().apply {
            put("mail.imap.starttls.enable", "false"); put("mail.imap.starttls.required", "false"); put("mail.imap.ssl.checkserveridentity", "false")
            put("mail.smtp.starttls.enable", "false"); put("mail.smtp.starttls.required", "false"); put("mail.smtp.ssl.checkserveridentity", "false")
        }
        client = MailClient(account, plain) { "pw" }
    }

    @After fun tearDown() = client.close()

    private fun deliver(subject: String) {
        val m = MimeMessage(Session.getInstance(Properties())).apply {
            setFrom(InternetAddress("a@example.com")); setRecipients(Message.RecipientType.TO, address); setSubject(subject); setText("text of $subject")
        }
        user.deliver(m)
    }

    /** What a second login sees in [path]: the subjects. */
    private fun subjects(path: String): List<String> {
        val props = Properties().apply { put("mail.imap.starttls.enable", "false") }
        val store: Store = Session.getInstance(props).getStore("imap")
        store.connect("127.0.0.1", green.imap.port, address, "pw")
        try {
            val folder = store.getFolder(path)
            folder.open(Folder.READ_ONLY)
            return folder.messages.map { it.subject.orEmpty() }.also { folder.close(false) }
        } finally {
            store.close()
        }
    }

    private fun folderNames() = client.folders().map { it.path }

    @Test fun aFolderCanBeMadeRenamedAndDeleted() {
        client.createFolder("Work")
        assertTrue("Work" in folderNames())
        client.renameFolder("Work", "Jobs")
        assertTrue("Jobs" in folderNames() && "Work" !in folderNames())
        client.deleteFolder("Jobs")
        assertFalse("Jobs" in folderNames())
    }

    @Test fun theInboxAndTheFoldersWithAJobCannotBeRenamedOrDeleted() {
        client.createFolder("Trash")
        for (action in listOf<() -> Unit>({ client.deleteFolder("INBOX") }, { client.renameFolder("INBOX", "X") }, { client.deleteFolder("Trash") }, { client.renameFolder("Trash", "Y") })) {
            try {
                action()
                fail("must be refused")
            } catch (_: IllegalStateException) {
            }
        }
        assertTrue("Trash" in folderNames())
    }

    @Test fun onlyTheTrashAndTheJunkCanBeEmptiedAndThenNothingStaysInThem() {
        deliver("keep")
        client.createFolder("Trash")
        client.createFolder("Other")
        val props = Properties().apply { put("mail.imap.starttls.enable", "false") }
        val store: Store = Session.getInstance(props).getStore("imap")
        store.connect("127.0.0.1", green.imap.port, address, "pw")
        try {
            val trash = store.getFolder("Trash").also { it.open(Folder.READ_WRITE) }
            trash.appendMessages(arrayOf(MimeMessage(Session.getInstance(Properties())).apply { setFrom(InternetAddress("a@example.com")); subject = "old"; setText("x") }))
            trash.close(false)
        } finally {
            store.close()
        }
        assertEquals(listOf("old"), subjects("Trash"))
        try {
            client.emptyFolder("Other")
            fail("a folder that is not trash or junk must not be emptied")
        } catch (_: IllegalStateException) {
        }
        try {
            client.emptyFolder("INBOX")
            fail("the inbox must not be emptied")
        } catch (_: IllegalStateException) {
        }
        assertEquals(listOf("keep"), subjects("INBOX"))
        client.emptyFolder("Trash")
        assertEquals(emptyList<String>(), subjects("Trash"))
    }

    @Test fun aDraftCopyReplacesTheEarlierOneAndGoesWhenDropped() {
        client.createFolder("Drafts")
        client.saveDraftCopy("d1", Draft(to = "a@b.com", subject = "first", text = "one"))
        client.saveDraftCopy("d1", Draft(to = "a@b.com", subject = "second", text = "two"))
        client.saveDraftCopy("d2", Draft(subject = "other", text = "x"))
        assertEquals(listOf("second", "other"), subjects("Drafts"))
        client.dropDraftCopy("d1")
        assertEquals(listOf("other"), subjects("Drafts"))
    }

    @Test fun noDraftsFolderMeansNothingIsDoneAndNoError() {
        client.saveDraftCopy("d1", Draft(subject = "x", text = "y"))
        client.dropDraftCopy("d1")
    }

    @Test fun theWholeMessageComesOutAsAFileAndReadsBack() {
        deliver("export me")
        val uid = client.messages("INBOX", 10).single().id.toLong()
        val bytes = client.raw("INBOX", uid)
        val (header, body) = MailClient.parseEml(bytes)
        assertEquals("export me", header.subject)
        assertEquals("a@example.com", header.senderAddress)
        assertEquals("text of export me", body.text)
    }
}
