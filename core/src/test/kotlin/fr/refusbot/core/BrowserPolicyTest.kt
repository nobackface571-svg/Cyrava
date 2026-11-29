package fr.refusbot.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPolicyTest {
    @Test fun chrome_firefox_and_samsung_internet_are_browsers() {
        assertTrue(BrowserPolicy.isBrowser("com.android.chrome"))
        assertTrue(BrowserPolicy.isBrowser("org.mozilla.firefox"))
        assertTrue(BrowserPolicy.isBrowser("com.sec.android.app.sbrowser"))
        assertFalse(BrowserPolicy.isBrowser("com.openai.chatgpt"))
    }

    /** Décision du 21/11/2026 : dans un navigateur, toute reconnaissance certaine suffit (Didomi, TCF, inconnue). */
    @Test fun certain_recognition_in_browser_is_known() {
        assertTrue(BrowserPolicy.knownInBrowser("com.android.chrome", Confidence.CERTAIN))
        assertTrue(BrowserPolicy.knownInBrowser("org.mozilla.firefox", Confidence.CERTAIN))
        assertTrue(BrowserPolicy.knownInBrowser("com.opera.browser", Confidence.CERTAIN))
    }

    @Test fun uncertain_recognition_in_browser_stays_new() {
        assertFalse(BrowserPolicy.knownInBrowser("com.android.chrome", Confidence.PROBABLE))
        assertFalse(BrowserPolicy.knownInBrowser("org.mozilla.firefox", Confidence.INSUFFISANT))
    }

    @Test fun ordinary_apps_keep_the_per_app_rule() {
        assertFalse(BrowserPolicy.knownInBrowser("com.example.game", Confidence.CERTAIN))
    }

    /** Ajouts du 29/11/2026 : autres navigateurs reconnus, aucun n'est marqué « non pris en charge ». */
    @Test fun browsers_added_on_29_november_are_recognised() {
        val added = listOf(
            "org.mozilla.klar", "org.mozilla.fennec_fdroid", "org.ironfoxoss.ironfox", "us.spotco.fennec_dos",
            "io.github.forkmaintainers.iceraven", "org.torproject.torbrowser", "org.torproject.torbrowser_alpha",
            "com.brave.browser_beta", "com.brave.browser_nightly", "com.microsoft.emmx.beta",
            "com.microsoft.emmx.dev", "com.microsoft.emmx.canary", "com.opera.gx", "com.opera.browser.beta",
            "com.opera.mini.native.beta", "com.opera.touch", "com.vivaldi.browser.snapshot", "org.cromite.cromite",
            "org.bromite.bromite", "app.vanadium.browser", "com.ecosia.android", "com.qwant.liberty",
            "com.yandex.browser", "com.naver.whale", "com.aloha.browser", "com.coccoc.trinhduyet",
            "org.adblockplus.browser", "com.stoutner.privacybrowser.standard", "mark.via.gp",
            "com.mi.globalbrowser", "com.huawei.browser", "com.heytap.browser",
        )
        for (pkg in added) {
            assertTrue(pkg, BrowserPolicy.isBrowser(pkg))
            assertFalse(pkg, BrowserPolicy.isUnsupported(pkg))
        }
        // Identifiant réel avec majuscules (UC Browser) : reconnu malgré la casse.
        assertTrue(BrowserPolicy.isBrowser("com.UCMobile.intl"))
        assertTrue(BrowserPolicy.isBrowser("com.duckduckgo.mobile.android"))
    }

    @Test fun samsung_internet_is_marked_unsupported() {
        assertTrue(BrowserPolicy.isUnsupported("com.sec.android.app.sbrowser"))
        assertTrue(BrowserPolicy.isUnsupported("com.sec.android.app.sbrowser.beta"))
        assertFalse(BrowserPolicy.isUnsupported("com.android.chrome"))
        assertFalse(BrowserPolicy.isUnsupported("org.mozilla.firefox"))
    }
}
