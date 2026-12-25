package com.sovit.vidwall

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 인스타그램·X(트위터)·스레드 링크(text/plain 공유)에서 동영상 파일을 받아 저장한다.
 * 서버 없이 앱 안에서 동작한다.
 */
object LinkDownloader {
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/154.0.0.0 Safari/537.36"

    enum class Provider { INSTAGRAM, X, THREADS, TIKTOK, YOUTUBE }

    sealed class Result {
        data class Saved(val file: File) : Result()
        data class Failed(val reason: String) : Result()
    }

    fun extractUrl(text: String): String? =
        Regex("https?://[^\\s\"<>]+").find(text)?.value?.trimEnd('.', ',', ')')

    /** 링크 문자열의 호스트가 지원 대상(인스타/instagr.am, X/twitter, 스레드)인지 판별한다. */
    fun providerOf(link: String): Provider? {
        val host = try {
            URI(link).host?.lowercase()
        } catch (_: Throwable) {
            null
        } ?: return null
        fun matches(domain: String) = host == domain || host.endsWith(".$domain")
        return when {
            matches("instagram.com") || matches("instagr.am") -> Provider.INSTAGRAM
            matches("x.com") || matches("twitter.com") -> Provider.X
            matches("threads.net") || matches("threads.com") -> Provider.THREADS
            matches("tiktok.com") || matches("vm.tiktok.com") || matches("vt.tiktok.com") -> Provider.TIKTOK
            matches("youtube.com") || matches("youtu.be") || matches("youtube-nocookie.com") -> Provider.YOUTUBE
            else -> null
        }
    }

    fun download(ctx: Context, rawText: String): Result {
        val link = extractUrl(rawText) ?: return Result.Failed(ctx.getString(R.string.ld_no_link))
        val provider = providerOf(link) ?: return Result.Failed(ctx.getString(R.string.ld_unsupported))
        val mediaUrl = try {
            when (provider) {
                Provider.INSTAGRAM -> instagramVideoUrl(link)
                Provider.X -> xVideoUrl(link)
                Provider.THREADS -> threadsVideoUrl(link)
                Provider.TIKTOK -> tiktokVideoUrl(link)
                Provider.YOUTUBE -> youtubeVideoUrl(link)
            }
        } catch (t: Throwable) {
            Result.Failed(ctx.getString(R.string.ld_fetch_failed, t.message ?: t.javaClass.simpleName)).let { return it }
        } ?: return Result.Failed(ctx.getString(R.string.ld_no_video))

        var out: File? = null
        return try {
            out = File(VideoRepo.videosDir(ctx), "video_${System.currentTimeMillis()}.mp4")
            httpGetToFile(mediaUrl, out)
            if (out.length() < 1024) {
                out.delete()
                Result.Failed(ctx.getString(R.string.ld_empty_file))
            } else {
                Result.Saved(out)
            }
        } catch (t: Throwable) {
            try { out?.delete() } catch (_: Throwable) {}
            Result.Failed(ctx.getString(R.string.ld_download_failed, t.message ?: t.javaClass.simpleName))
        }
    }

    // ---------- 인스타그램 ----------

    private fun instagramVideoUrl(link: String): String? {
        val id = Regex("instagram\\.com/(?:[A-Za-z0-9_.]+/)?(?:p|reels?|tv)/([A-Za-z0-9_-]+)")
            .find(link)?.groupValues?.get(1)
            ?: Regex("instagr\\.am/(?:p|reel)/([A-Za-z0-9_-]+)").find(link)?.groupValues?.get(1)
            ?: return null
        val cookies = mutableMapOf<String, String>()
        val h = mapOf(
            "User-Agent" to UA,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-us,en;q=0.5",
            "Sec-Fetch-Mode" to "navigate",
        )
        httpGetText("https://www.instagram.com/", h, cookies)
        val html = httpGetText("https://www.instagram.com/p/$id", h, cookies)
        return parseInstagramVideo(html)
    }

    fun parseInstagramVideo(html: String): String? {
        val anchor = html.indexOf("xig_polaris_media")
        if (anchor < 0) return null
        val vIdx = html.indexOf("\"video_versions\":[", anchor)
        if (vIdx < 0) return null
        val start = vIdx + "\"video_versions\":".length
        val end = html.indexOf(']', start)
        if (end < 0) return null
        val arr = html.substring(start, end)
        val urls = Regex("\"url\":\"([^\"]+)\"").findAll(arr)
            .map { unescapeJson(it.groupValues[1]) }
            .filter { it.startsWith("http") }
            .toList()
        if (urls.isEmpty()) return null
        // 첫 항목이 가장 높은 화질인 경우가 많지만 mp4를 우선 선택
        return urls.firstOrNull { it.contains(".mp4") } ?: urls.first()
    }

    // ---------- X (트위터) ----------

    private fun xVideoUrl(link: String): String? {
        val id = Regex("(?:twitter|x)\\.com/[^/]+/status(?:es)?/(\\d+)").find(link)?.groupValues?.get(1)
            ?: return null
        for (api in listOf(
            "https://api.fxtwitter.com/status/$id",
            "https://api.vxtwitter.com/Twitter/status/$id",
            "https://cdn.syndication.twimg.com/tweet-result?id=$id&lang=en&token=a",
        )) {
            try {
                val body = httpGetText(api, mapOf("User-Agent" to UA, "Accept" to "application/json"), mutableMapOf())
                val m = Regex("\"videos\":\\[[^\\]]*?\"url\":\"(https:[^\"]+)\"").find(body)
                    ?: Regex("\"url\":\"(https:[^\"]+\\.mp4[^\"]*)\"").find(body)
                if (m != null) {
                    val u = unescapeJson(m.groupValues[1])
                    if (u.startsWith("http")) return u
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    // ---------- 스레드 ----------

    private fun threadsVideoUrl(link: String): String? {
        val html = httpGetText(
            link,
            mapOf(
                "User-Agent" to UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-us,en;q=0.5",
            ),
            mutableMapOf()
        )
        val m = Regex("\"video_versions\":\\[.*?\\]").find(html)
            ?: Regex("\"video_url\":\"([^\"]+)\"").find(html)
        if (m == null) return null
        val url = Regex("\"url\":\"([^\"]+)\"").find(m.value)?.groupValues?.get(1)
            ?: Regex("\"video_url\":\"([^\"]+)\"").find(m.value)?.groupValues?.get(1)
            ?: return null
        val u = unescapeJson(url)
        return if (u.startsWith("http")) u else null
    }

    // ---------- TikTok ----------

    private fun tiktokVideoUrl(link: String): String? {
        // Short links (vm/vt.tiktok.com) redirect to the full URL; follow it.
        val resolved = try {
            val conn = (URL(link).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
            }
            val loc = conn.getHeaderField("Location")
            conn.disconnect()
            loc ?: link
        } catch (_: Throwable) { link }
        val html = httpGetText(
            resolved,
            mapOf(
                "User-Agent" to UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-us,en;q=0.5",
            ),
            mutableMapOf()
        )
        // __UNIVERSAL_DATA_FOR_REHYDRATION__ JSON contains playAddr / downloadAddr
        val m = Regex("\"playAddr\":\"([^\"]+)\"|\"downloadAddr\":\"([^\"]+)\"")
            .find(html)
        if (m != null) {
            val u = unescapeJson(m.groupValues[1].ifBlank { m.groupValues[2] })
            if (u.startsWith("http")) return u
        }
        return null
    }

    // ---------- YouTube (Shorts / watch) ----------

    private fun youtubeVideoUrl(link: String): String? {
        val id = Regex("(?:youtu\\.be/|youtube\\.com/(?:watch\\?v=|shorts/|embed/))([A-Za-z0-9_-]{11})")
            .find(link)?.groupValues?.get(1) ?: return null
        // Try the public oEmbed + player response for a direct googlevideo URL.
        val html = httpGetText(
            "https://www.youtube.com/watch?v=$id",
            mapOf(
                "User-Agent" to UA,
                "Accept-Language" to "en-us,en;q=0.5",
            ),
            mutableMapOf()
        )
        val m = Regex("\"url\":\"(https://[^\"]+?googlevideo\\.com[^\"]+?)\"")
            .find(html)
        if (m != null) {
            val u = unescapeJson(m.groupValues[1])
            if (u.startsWith("http")) return u
        }
        return null
    }

    // ---------- HTTP helpers ----------

    private fun httpGetText(url: String, headers: Map<String, String>, cookies: MutableMap<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 25000
            instanceFollowRedirects = true
            setRequestProperty("Accept-Encoding", "identity")
        }
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (cookies.isNotEmpty()) {
            conn.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            storeCookies(conn, cookies)
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun storeCookies(conn: HttpURLConnection, cookies: MutableMap<String, String>) {
        val sets = conn.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten()
        for (line in sets) {
            val pair = line.substringBefore(';')
            val name = pair.substringBefore('=')
            val value = pair.substringAfter('=', "")
            if (name.isNotBlank() && value.isNotBlank()) cookies[name] = value
        }
    }

    private fun httpGetToFile(url: String, out: File) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it, 1 shl 16) } }
        } finally {
            conn.disconnect()
        }
    }

    private fun unescapeJson(s: String): String {
        var r = s.replace("\\/", "/")
        r = Regex("\\\\u([0-9a-fA-F]{4})").replace(r) { m ->
            m.groupValues[1].toInt(16).toChar().toString()
        }
        return r
    }
}
