package iad1tya.echo.music.echomusic.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-03: «Compartir Aura» shares the latest stable release's universal APK, directly. */
class AuraShareLinkTest {
    // Trimmed from the real `releases/latest` answer (v2.0.68, 2026-12-03).
    private val latest = """
        {"tag_name":"v2.0.68","prerelease":false,"assets":[
          {"name":"Aura-Hi-Res-v2-2.0.68-arm64.apk","browser_download_url":"https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/v2.0.68/Aura-Hi-Res-v2-2.0.68-arm64.apk"},
          {"name":"Aura-Hi-Res-v2-2.0.68-universal.apk","browser_download_url":"https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/v2.0.68/Aura-Hi-Res-v2-2.0.68-universal.apk"},
          {"name":"changelog.json","browser_download_url":"https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/v2.0.68/changelog.json"}
        ]}
    """.trimIndent()

    @Test
    fun `the universal APK is picked, never the arm64 one or the changelog`() {
        assertEquals(
            "https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/v2.0.68/Aura-Hi-Res-v2-2.0.68-universal.apk",
            AuraShareLink.universalApkUrl(latest),
        )
    }

    @Test
    fun `no universal asset, a foreign host or a broken body give null (the release page is shared)`() {
        assertNull(AuraShareLink.universalApkUrl("""{"assets":[{"name":"x-arm64.apk","browser_download_url":"https://github.com/a"}]}"""))
        assertNull(AuraShareLink.universalApkUrl("""{"assets":[{"name":"x-universal.apk","browser_download_url":"https://evil.example/x"}]}"""))
        assertNull(AuraShareLink.universalApkUrl("not json"))
        assertNull(AuraShareLink.universalApkUrl("{}"))
    }
}
