package com.metrowin.launcher

import com.metrowin.launcher.fdroid.FdEnv
import com.metrowin.launcher.fdroid.FdroidIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.StringReader

/** The reading of the index of a repository: the version that runs here, the words in the language of the phone, the facts the filters need. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdroidIndexTest {
    private val sha = "a".repeat(64)

    private fun version(code: Int, minSdk: Int = 21, native: String = "[]", extra: String = "", perms: String = """[{"name":"android.permission.INTERNET"}]""") =
        """"h$code":{"added":$code,"file":{"name":"/org.x_$code.apk","sha256":"$sha","size":1000},"manifest":{"versionName":"v$code","versionCode":$code,"usesSdk":{"minSdkVersion":$minSdk},"nativecode":$native,"usesPermission":$perms}$extra}"""

    private fun index(versions: String, name: String = """{"en-US":"Name","it":"Nome","de":"Name DE"}""", summary: String = """{"en-US":"Sum","it":"Somma"}""") =
        """{"repo":{"name":{"en-US":"F-Droid"},"timestamp":77,"mirrors":[{"url":"https://m.example/repo"},{"url":"http://insecure.example/repo"}],
            "categories":{"Internet":{"name":{"en-US":"Internet","it":"Internet"}},"Games":{"name":{"en-US":"Games","it":"Giochi"}}},
            "antiFeatures":{"Ads":{"name":{"en-US":"Contains ads","it":"Contiene pubblicità"}}}},
            "packages":{"org.x":{"metadata":{"name":$name,"summary":$summary,"license":"GPL-3.0-or-later","authorName":"Ann","added":3,"webSite":"https://x.example",
            "description":{"en-US":"<b>Long</b> text"},"icon":{"en-US":{"name":"/org.x/en-US/icon.png"}},"categories":["Internet","System"],"lastUpdated":5},
            "versions":{$versions}}}}"""

    private fun env(locales: List<String> = listOf("it"), sdk: Int = 30, abis: Set<String> = setOf("arm64-v8a"), all: Boolean = false) = FdEnv(locales, sdk, abis, all)

    private fun parse(json: String, locales: List<String> = listOf("it"), sdk: Int = 30, abis: Set<String> = setOf("arm64-v8a"), all: Boolean = false) =
        FdroidIndex.parse(StringReader(json), env(locales, sdk, abis, all))

    @Test fun takesTheNewestVersionThatRunsHere() {
        val app = parse(index(version(1) + "," + version(3, minSdk = 99) + "," + version(2))).single()
        assertEquals(2L, app.versionCode)
        assertEquals("v2", app.versionName)
        assertEquals("/org.x_2.apk", app.apk)
        assertEquals(listOf("INTERNET"), app.permissions)
        assertEquals(listOf("Internet", "System"), app.categories)
        assertEquals("/org.x/en-US/icon.png", app.icon)
        assertEquals("GPL-3.0-or-later", app.license)
        assertEquals("Ann", app.author)
        assertEquals("", app.compat)
    }

    @Test fun usesTheLanguageOfThePhoneThenEnglish() {
        val it = parse(index(version(1)), listOf("it-IT", "it")).single()
        assertEquals("Nome", it.name)
        assertEquals("Somma", it.summary)
        // No Italian description: English; the page sets the tags (see FdDescription), the search reads the plain words.
        assertEquals("<b>Long</b> text", it.description)
        assertEquals("Name", parse(index(version(1)), listOf("fr")).single().name)
    }

    @Test fun anAppThatCannotRunIsKeptWithItsReason() {
        assertEquals("sdk", parse(index(version(1, minSdk = 99))).single().compat)
        assertEquals("abi", parse(index(version(1, native = """["x86"]"""))).single().compat)
        assertEquals("", parse(index(version(1, native = """["arm64-v8a"]"""))).single().compat)
        // An older version that runs wins over a newer one that does not.
        assertEquals(1L, parse(index(version(1) + "," + version(2, native = """["x86"]"""))).single().versionCode)
    }

    @Test fun theBetaChannelIsLeftOutUnlessItIsAllThereIs() {
        val beta = ""","releaseChannels":["Beta"]"""
        assertEquals(1L, parse(index(version(1) + "," + version(2, extra = beta))).single().versionCode)
        assertEquals(2L, parse(index(version(2, extra = beta))).single().versionCode)
    }

    @Test fun aVersionWithoutAProperHashOrNameIsNotKept() {
        assertTrue(parse(index(""""h":{"file":{"name":"/a.apk","sha256":"short","size":1},"manifest":{"versionName":"v","versionCode":1,"usesSdk":{"minSdkVersion":1}}}""")).isEmpty())
    }

    @Test fun anAppWithoutNameKeepsItsPackageName() {
        assertEquals("org.x", parse(index(version(1), name = "{}")).single().name)
    }

    @Test fun antiFeaturesAndTheLanguageFlagComeFromTheVersionAndTheTexts() {
        val a = parse(index(version(1, extra = ""","antiFeatures":{"Ads":{},"Tracking":{}}"""))).single()
        assertEquals(listOf("Ads", "Tracking"), a.anti)
        assertTrue(a.localized)
        assertFalse(parse(index(version(1)), listOf("fr")).single().localized)
    }

    @Test fun theRepositoryTellsItsLabelsMirrorsAndTime() {
        var info: com.metrowin.launcher.fdroid.FdRepoInfo? = null
        info = FdroidIndex.parse(StringReader(index(version(1))), env()) { }
        assertEquals(77L, info.stamp)
        assertEquals(listOf("https://m.example/repo"), info.mirrors)
        assertEquals("Giochi", info.categories["Games"])
        assertEquals("Contiene pubblicità", info.antiFeatures["Ads"])
    }

    @Test fun otherLanguagesAreKeptForTheSearchOnlyWhenAsked() {
        val parsed = ArrayList<com.metrowin.launcher.fdroid.FdParsed>()
        FdroidIndex.parse(StringReader(index(version(1))), env(all = true)) { parsed += it }
        assertTrue(parsed.single().body.contains("Name DE"))
        parsed.clear()
        FdroidIndex.parse(StringReader(index(version(1))), env()) { parsed += it }
        assertFalse(parsed.single().body.contains("Name DE"))
    }

    @Test fun olderVersionsAreKeptToGoBack() {
        val parsed = ArrayList<com.metrowin.launcher.fdroid.FdParsed>()
        FdroidIndex.parse(StringReader(index((1..10).joinToString(",") { version(it) })), env()) { parsed += it }
        assertEquals(8, parsed.single().versions.size)
        assertEquals(10L, parsed.single().versions.first().code)
    }

    @Test fun theOldFormatGivesTheSameLine() {
        val v1 = """{"repo":{"name":"Old","timestamp":9},"apps":[{"packageName":"org.old","name":"Old app","summary":"s","license":"MIT","categories":["Games"],"icon":"i.png","lastUpdated":4,
            "localized":{"it":{"name":"Vecchia"}}}],"packages":{"org.old":[{"versionCode":2,"versionName":"2","apkName":"org.old_2.apk","hash":"$sha","hashType":"sha256","size":10,"minSdkVersion":40,
            "uses-permission":[["android.permission.CAMERA",null]]},{"versionCode":1,"versionName":"1","apkName":"org.old_1.apk","hash":"$sha","hashType":"sha256","size":9,"minSdkVersion":16}]}}"""
        val out = ArrayList<com.metrowin.launcher.fdroid.FdParsed>()
        val info = FdroidIndex.parseV1(v1, env()) { out += it }
        val app = out.single().app
        assertEquals("Vecchia", app.name)
        assertEquals(1L, app.versionCode)
        assertEquals("/org.old_1.apk", app.apk)
        assertEquals("/icons-640/i.png", app.icon)
        assertEquals(2, out.single().versions.size)
        assertEquals("sdk", out.single().versions.first().compat)
        assertEquals(1, info.format)
    }

    @Test fun descriptionIsPlainTextAndShort() {
        assertEquals("a\n\nb", FdroidIndex.clean("<p>a</p>\n\n\n\n<i>b</i>"))
        assertEquals(800, FdroidIndex.clean("x".repeat(2000)).length)
    }

    @Test fun readsTheFactsOfThePage() {
        val json = """{"repo":{"name":{"en-US":"R"},"antiFeatures":{"Ads":{"name":{"en-US":"Ads"},"description":{"en-US":"Shows ads","it":"Mostra pubblicità"}}}},
            "packages":{"org.x":{"metadata":{"name":{"en-US":"X"},"description":{"en-US":"d","it":"d it","de":"d de"},"authorName":"Ann","liberapay":"ann","openCollective":"annx","bitcoin":"1ABC","donate":["https://ko-fi.com/ann","ftp://no"],
            "translation":"https://t.example","featureGraphic":{"en-US":{"name":"/org.x/en-US/feature.png"}},
            "screenshots":{"phone":{"en-US":[{"name":"/org.x/en-US/phoneScreenshots/1.png"},{"name":"../x.png"}]},"tenInch":{"en-US":[{"name":"/t.png"}]}}},
            "versions":{"h1":{"added":1,"file":{"name":"/a.apk","sha256":"$sha","size":10},"manifest":{"versionName":"1","versionCode":1,"usesSdk":{"minSdkVersion":21,"targetSdkVersion":34},
            "nativecode":["arm64-v8a"],"signer":{"sha256":["$sha"]},"usesPermission":[{"name":"android.permission.CAMERA"}]},"antiFeatures":{"Ads":{"it":"Pubblicità di terzi"}},"whatsNew":{"it":"Novità"}}}}}}"""
        val out = ArrayList<com.metrowin.launcher.fdroid.FdParsed>()
        val info = FdroidIndex.parse(StringReader(json), env()) { out += it }
        val a = out.single().app
        assertEquals(listOf("/org.x/en-US/phoneScreenshots/1.png"), a.shots)
        assertEquals("/org.x/en-US/feature.png", a.feature)
        assertEquals("https://t.example", a.translation)
        assertEquals(listOf("https://liberapay.com/ann", "https://opencollective.com/annx", "bitcoin:1ABC", "https://ko-fi.com/ann"), a.donate.split('\n'))
        assertEquals(listOf("de", "en", "it"), a.langs)
        assertEquals(34, a.target)
        assertEquals(sha, a.signer)
        assertEquals(listOf("arm64-v8a"), a.abis)
        assertEquals("Pubblicità di terzi", a.antiText["Ads"])
        assertEquals("Mostra pubblicità", info.antiDescriptions["Ads"])
        val v = out.single().versions.single()
        assertEquals(listOf("CAMERA"), v.permissions)
        assertEquals(34, v.target)
        assertEquals("Novità", v.whatsNew)
        // The words the search reads have no tags.
        assertEquals("d it Novità", out.single().body)
    }
}
