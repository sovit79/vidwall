package com.sovit.vidwall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkDownloaderTest {

    @Test
    fun extractUrl_takesFirstLinkAndTrimsTrailingPunctuation() {
        assertEquals(
            "https://www.instagram.com/reel/ABC123/",
            LinkDownloader.extractUrl("봐 https://www.instagram.com/reel/ABC123/.")
        )
        assertNull(LinkDownloader.extractUrl("no link here"))
    }

    @Test
    fun providerOf_matchesOnlyRealHosts() {
        assertEquals(LinkDownloader.Provider.INSTAGRAM, LinkDownloader.providerOf("https://www.instagram.com/reel/ABC/"))
        assertEquals(LinkDownloader.Provider.INSTAGRAM, LinkDownloader.providerOf("https://instagr.am/p/ABC/"))
        assertEquals(LinkDownloader.Provider.X, LinkDownloader.providerOf("https://x.com/user/status/123"))
        assertEquals(LinkDownloader.Provider.X, LinkDownloader.providerOf("https://mobile.twitter.com/user/status/123"))
        assertEquals(LinkDownloader.Provider.THREADS, LinkDownloader.providerOf("https://www.threads.net/@u/post/x"))
        assertEquals(LinkDownloader.Provider.THREADS, LinkDownloader.providerOf("https://www.threads.com/@u/post/x"))
        // 다른 호스트의 URL 안에 문자열로만 들어있는 경우는 거부해야 한다
        assertNull(LinkDownloader.providerOf("https://evil.example/?u=https://x.com/a/status/1"))
        assertNull(LinkDownloader.providerOf("https://notinstagram.com/p/ABC/"))
        assertNull(LinkDownloader.providerOf("not a url"))
    }

    @Test
    fun parseInstagramVideo_extractsAndUnescapesFirstMp4() {
        val html = """<script>x={"xig_polaris_media":{"if_not_gated_logged_out":{"video_versions":[{"type":101,"url":"https:\/\/cdn.example.com\/v\/a.mp4?_nc=1\u0026b=2"},{"type":102,"url":"https:\/\/cdn.example.com\/v\/b.mp4"}]}}}}</script>"""
        assertEquals(
            "https://cdn.example.com/v/a.mp4?_nc=1&b=2",
            LinkDownloader.parseInstagramVideo(html)
        )
    }

    @Test
    fun parseInstagramVideo_returnsNullWhenNoVideoArray() {
        assertNull(LinkDownloader.parseInstagramVideo("<html>xig_polaris_media no video</html>"))
        assertNull(LinkDownloader.parseInstagramVideo(""))
    }
}
