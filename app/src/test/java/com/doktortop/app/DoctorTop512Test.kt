package com.doktortop.app

import com.doktortop.app.data.InMemorySessionKeyValueStore
import com.doktortop.app.data.JwtTokenValidator
import com.doktortop.app.data.Role
import com.doktortop.app.data.SecureSessionManager
import com.doktortop.app.data.SessionUser
import com.doktortop.app.data.SupportedLanguages
import com.doktortop.app.demo.LanguageBridgeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

/**
 * Automated verification suite for DoctorTop 5.1.2:
 * - Secure Remember Me session persistence, expiry, corruption recovery & account switching
 * - 6-language support (EN default, UZ, RU, ES, AR RTL, ZH-CN) & exact XML resource parity
 * - WCAG 2.2 AA color contrast ratios in Light & Dark palettes
 */
class DoctorTop512Test {

    private val baseNowMs = 1_767_100_000_000L

    private fun makeJwt(expSec: Long, sub: String = "user-1"): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString("""{"sub":"$sub","exp":$expSec}""".toByteArray(Charsets.UTF_8))
        val sig = enc.encodeToString("test-signature".toByteArray(Charsets.UTF_8))
        return "$header.$payload.$sig"
    }

    private fun sampleUser(id: String = "u-1", username: String = "patient1") = SessionUser(
        id = id,
        role = Role.PATIENT,
        fullName = "Test Patient",
        username = username,
        email = "$username@example.com",
        phone = "+998901234567",
        phoneVerified = false,
        countryCode = "UZ",
        preferredLanguage = "en",
        clinicId = null
    )

    // --------------------------------------------------------- 1. REMEMBER ME & SESSION SECURITY

    @Test
    fun rememberMeDisabled_doesNotPersistSessionAcrossProcessRestart() {
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { baseNowMs })
        val token = makeJwt((baseNowMs / 1000L) + 3600L)

        mgr.saveSession(token, sampleUser(), demoMode = false, rememberMe = false)
        assertEquals(token, mgr.token())
        assertFalse(mgr.isRemembered())
        assertTrue("Remember Me OFF must write ZERO keys to persistent storage", store.snapshotKeys().isEmpty())

        mgr.simulateProcessRestartForTest()
        assertNull(mgr.currentUser())
        assertNull(mgr.token())
    }

    @Test
    fun rememberMeEnabled_persistsAndRestoresValidSessionAcrossProcessRestart() {
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { baseNowMs })
        val token = makeJwt((baseNowMs / 1000L) + 86_400L)
        val user = sampleUser("u-42", "alice")

        mgr.saveSession(token, user, demoMode = false, rememberMe = true)
        assertTrue(mgr.isRemembered())
        assertTrue(store.snapshotKeys().isNotEmpty())

        // Simulate process kill & cold relaunch
        mgr.simulateProcessRestartForTest()
        assertNotNull(mgr.currentUser())
        assertEquals("u-42", mgr.currentUser()?.id)
        assertEquals("alice", mgr.currentUser()?.username)
        assertEquals(token, mgr.token())
        assertTrue(mgr.isRemembered())
    }

    @Test
    fun logout_clearsBothMemoryAndPersistedSession() {
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { baseNowMs })
        val token = makeJwt((baseNowMs / 1000L) + 86_400L)

        mgr.saveSession(token, sampleUser(), demoMode = false, rememberMe = true)
        assertTrue(store.snapshotKeys().isNotEmpty())

        mgr.clearSession()
        assertNull(mgr.currentUser())
        assertNull(mgr.token())
        assertTrue(store.snapshotKeys().isEmpty())

        mgr.simulateProcessRestartForTest()
        assertNull("Next app launch must not silently log back in after logout", mgr.currentUser())
    }

    @Test
    fun expiredToken_isRejectedAndPurgedWithExpiredNotice() {
        var now = baseNowMs
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { now })
        val token = makeJwt((baseNowMs / 1000L) + 3600L)

        mgr.saveSession(token, sampleUser(), demoMode = false, rememberMe = true)
        mgr.simulateProcessRestartForTest()

        // Advance clock 2 hours (past 1h exp)
        now = baseNowMs + 7200_000L
        assertNull(mgr.currentUser())
        assertNull(mgr.token())
        assertTrue("Expired persisted session must be purged", store.snapshotKeys().isEmpty())
        assertTrue("Expired session notice should be raised once", mgr.consumeExpiredNotice())
        assertFalse(mgr.consumeExpiredNotice())
    }

    @Test
    fun invalidOrMalformedToken_neverEntersAuthenticatedState() {
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { baseNowMs })

        assertFalse(JwtTokenValidator.isTokenValid("not-a-jwt", baseNowMs))
        assertFalse(JwtTokenValidator.isTokenValid("a.b", baseNowMs))
        assertFalse(JwtTokenValidator.isTokenValid("", baseNowMs))

        mgr.saveSession("malformed.token.value", sampleUser(), demoMode = false, rememberMe = true)
        assertTrue("Invalid token must NOT be persisted", store.snapshotKeys().isEmpty())
        assertNull(mgr.currentUser())
    }

    @Test
    fun corruptedEncryptedPayload_failsClosedAndPurgesStorage() {
        val store = InMemorySessionKeyValueStore()
        store.writeString("encrypted_session_payload", "{corrupted::not-json")
        val mgr = SecureSessionManager(store, clock = { baseNowMs })

        assertNull(mgr.currentUser())
        assertNull(mgr.token())
        assertTrue("Corrupted payload must be purged cleanly", store.snapshotKeys().isEmpty())
    }

    @Test
    fun switchingAccounts_replacesPreviousAccountAndNeverStoresPasswords() {
        val store = InMemorySessionKeyValueStore()
        val mgr = SecureSessionManager(store, clock = { baseNowMs })
        val tokA = makeJwt((baseNowMs / 1000L) + 86_400L, sub = "u-a")
        val tokB = makeJwt((baseNowMs / 1000L) + 86_400L, sub = "u-b")

        mgr.saveSession(tokA, sampleUser("u-a", "accountA"), demoMode = false, rememberMe = true)
        mgr.saveSession(tokB, sampleUser("u-b", "accountB"), demoMode = false, rememberMe = true)

        mgr.simulateProcessRestartForTest()
        assertEquals("u-b", mgr.currentUser()?.id)
        assertEquals("accountB", mgr.currentUser()?.username)

        // Verify zero password fields or literals in persisted storage
        val allStored = store.snapshotValues().joinToString("\n").lowercase()
        assertFalse("Persisted session must NEVER contain a password key", allStored.contains("\"password\""))
        assertFalse("Previous account A must not remain in storage", allStored.contains("accounta"))

        // Switching to rememberMe = false wipes persisted storage completely
        mgr.saveSession(tokA, sampleUser("u-a", "accountA"), demoMode = false, rememberMe = false)
        assertTrue(store.snapshotKeys().isEmpty())
    }

    @Test
    fun tokensAreNeverLoggedInSessionOrApiSources() {
        val mainDir = resolveAppResDir().parentFile!! // app/src/main
        val files = listOf(
            File(mainDir, "java/com/doktortop/app/data/SecureSessionManager.kt"),
            File(mainDir, "java/com/doktortop/app/data/ApiClient.kt"),
            File(mainDir, "java/com/doktortop/app/data/AppPrefs.kt")
        )
        for (f in files) {
            assertTrue("Expected source file ${f.path}", f.exists())
            val src = f.readText(Charsets.UTF_8)
            assertFalse("No android.util.Log calls allowed in ${f.name}", src.contains("Log."))
            assertFalse("No println calls allowed in ${f.name}", src.contains("println("))
        }
    }

    // --------------------------------------------------------- 2. SIX LANGUAGES, RTL & RESOURCE PARITY

    @Test
    fun defaultLanguageIsEnglishAndAllSixLanguagesSupportedWithNativeNames() {
        assertEquals("en", SupportedLanguages.DEFAULT_TAG)
        assertEquals(6, SupportedLanguages.all.size)
        assertEquals(listOf("en", "uz", "ru", "es", "ar", "zh-CN"), SupportedLanguages.all.map { it.tag })
        assertEquals(
            listOf("English", "O\u2018zbekcha", "\u0420\u0443\u0441\u0441\u043a\u0438\u0439", "Espa\u00f1ol", "\u0627\u0644\u0639\u0631\u0628\u064a\u0629", "\u7b80\u4f53\u4e2d\u6587"),
            SupportedLanguages.all.map { it.nativeName }
        )
        assertTrue(SupportedLanguages.isRtl("ar"))
        assertFalse(SupportedLanguages.isRtl("en"))
        assertEquals("zh-CN", SupportedLanguages.normalize("zh_CN"))
        assertEquals("en", SupportedLanguages.normalize("unknown-locale"))
    }

    @Test
    fun languageBridge_coversAllSixLanguagesIncludingArabicAndChineseScripts() {
        assertEquals(21, LanguageBridgeRepository.phrases.size)
        for (phrase in LanguageBridgeRepository.phrases) {
            for (lang in SupportedLanguages.all) {
                val txt = phrase.textFor(lang.tag)
                assertTrue("Blank phrase ${phrase.id} for ${lang.tag}", txt.isNotBlank())
            }
            assertTrue("Arabic script expected in ${phrase.id}", phrase.ar.any { it in '\u0600'..'\u06FF' })
            assertTrue("Chinese script expected in ${phrase.id}", phrase.zhCn.any { it in '\u4E00'..'\u9FFF' })
        }
    }

    @Test
    fun allSixLocaleStringTables_haveExactParityZeroBlanksAndZeroPlaceholders() {
        val resDir = resolveAppResDir()
        val locales = listOf("values", "values-en", "values-uz", "values-ru", "values-es", "values-ar", "values-zh-rCN")
        val baseMap = parseStringXml(File(resDir, "values/strings.xml"))
        assertTrue("Expected >= 700 string keys in default English table", baseMap.size >= 700)
        // Confirm default values/strings.xml is English
        assertEquals("Log in", baseMap["btn_login"])
        assertEquals("Remember me on this device", baseMap["remember_me_label"])

        for (loc in locales) {
            val map = parseStringXml(File(resDir, "$loc/strings.xml"))
            assertEquals("Key count mismatch in $loc", baseMap.keys, map.keys)
            for ((k, v) in map) {
                assertTrue("Blank value for $k in $loc", v.isNotBlank())
                assertFalse("Placeholder TODO found in $loc/$k", v.contains("TODO"))
                assertFalse("Placeholder TRANSLATE found in $loc/$k", v.contains("TRANSLATE"))
            }
            if (loc == "values-ar") {
                assertTrue("Arabic values-ar must contain Arabic script", map["btn_login"]!!.any { it in '\u0600'..'\u06FF' })
            }
            if (loc == "values-zh-rCN") {
                assertTrue("Chinese values-zh-rCN must contain Han characters", map["btn_login"]!!.any { it in '\u4E00'..'\u9FFF' })
            }
        }
    }

    // --------------------------------------------------------- 3. WCAG 2.2 AA CONTRAST VERIFICATION

    @Test
    fun wcagContrastRatios_meetAAInBothLightAndDarkThemes() {
        val resDir = resolveAppResDir()
        val light = parseColorXml(File(resDir, "values/colors.xml"))
        val dark = parseColorXml(File(resDir, "values-night/colors.xml"))

        // Light mode contrast checks (WCAG 2.2 AA normal text >= 4.5:1)
        assertTrue("Light text_primary on surface >= 4.5", contrastRatio(light["text_primary"]!!, light["surface"]!!) >= 4.5)
        assertTrue("Light text_secondary on surface >= 4.5", contrastRatio(light["text_secondary"]!!, light["surface"]!!) >= 4.5)
        assertTrue("Light text_muted on surface >= 4.5", contrastRatio(light["text_muted"]!!, light["surface"]!!) >= 4.5)
        assertTrue("Light text_muted on background >= 4.5", contrastRatio(light["text_muted"]!!, light["background"]!!) >= 4.5)
        assertTrue("Light heading_text on surface >= 4.5", contrastRatio(light["heading_text"]!!, light["surface"]!!) >= 4.5)
        assertTrue("Light on_primary on primary >= 4.5", contrastRatio(light["on_primary"]!!, light["primary"]!!) >= 4.5)
        assertTrue("Light hero_text on hero_start >= 4.5", contrastRatio(light["hero_text"]!!, light["hero_start"]!!) >= 4.5)

        // Dark mode contrast checks (WCAG 2.2 AA normal text >= 4.5:1)
        assertTrue("Dark text_primary on surface >= 4.5", contrastRatio(dark["text_primary"]!!, dark["surface"]!!) >= 4.5)
        assertTrue("Dark text_secondary on surface >= 4.5", contrastRatio(dark["text_secondary"]!!, dark["surface"]!!) >= 4.5)
        assertTrue("Dark text_muted on surface >= 4.5", contrastRatio(dark["text_muted"]!!, dark["surface"]!!) >= 4.5)
        assertTrue("Dark heading_text on surface >= 4.5", contrastRatio(dark["heading_text"]!!, dark["surface"]!!) >= 4.5)
        assertTrue("Dark on_primary on primary >= 4.5", contrastRatio(dark["on_primary"]!!, dark["primary"]!!) >= 4.5)
    }

    // --------------------------------------------------------- Helpers

    private fun resolveAppResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.first { it.exists() && it.isDirectory }
    }

    private fun parseStringXml(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val out = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            out[name] = el.textContent ?: ""
        }
        return out
    }

    private fun parseColorXml(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("color")
        val out = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            out[name] = (el.textContent ?: "").trim()
        }
        return out
    }

    private fun contrastRatio(hex1: String, hex2: String): Double {
        val l1 = relativeLuminance(hex1)
        val l2 = relativeLuminance(hex2)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(hex: String): Double {
        val clean = hex.removePrefix("#")
        val r = clean.substring(0, 2).toInt(16) / 255.0
        val g = clean.substring(2, 4).toInt(16) / 255.0
        val b = clean.substring(4, 6).toInt(16) / 255.0
        fun lin(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }
}
