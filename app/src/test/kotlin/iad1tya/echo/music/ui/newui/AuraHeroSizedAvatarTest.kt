package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.ui.utils.resizePlayerCover
import org.junit.Assert.assertEquals
import org.junit.Test

/** Row 1077: «Tu sonido de hoy» asks for a channel avatar at its own size; every other picture is left as it was. */
class AuraHeroSizedAvatarTest {
    private fun hero(url: String) = url.resizePlayerCover(1400).auraHeroSizedAvatar(1400)

    @Test
    fun `a channel avatar is asked for at the hero's size`() {
        assertEquals(
            "https://yt3.ggpht.com/ytc/tok-s9=w1400-h1400-p-l95-rj",
            hero("https://yt3.ggpht.com/ytc/tok-s9=s176-c-k-c0x00ffffff-no-rj-mo"),
        )
        assertEquals(
            "https://yt3.googleusercontent.com/tok=w1400-h1400-p-l95-rj",
            hero("https://yt3.googleusercontent.com/tok=s900-c-k-c0x00ffffff-no-rj"),
        )
    }

    @Test
    fun `anything else is unchanged`() {
        assertEquals("https://yt3.googleusercontent.com/tok=w1400-h1400-p-l95-rj", hero("https://yt3.googleusercontent.com/tok=w60-h60-p-l90-rj"))
        assertEquals("https://lh3.googleusercontent.com/abc=w1400-h1400-p-l95-rj", hero("https://lh3.googleusercontent.com/abc=w120-h120-p-l90-rj"))
        assertEquals("https://yt3.ggpht.com/tok", hero("https://yt3.ggpht.com/tok"))
        assertEquals("https://i.ytimg.com/vi/x/hqdefault.jpg", hero("https://i.ytimg.com/vi/x/sddefault.jpg"))
    }
}
