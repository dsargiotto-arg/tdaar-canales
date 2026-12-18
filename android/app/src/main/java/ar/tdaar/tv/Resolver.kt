package ar.tdaar.tv

import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.TimeUnit

val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(true).build()

class NpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val b = OkRequest.Builder().url(request.url())
            .method(request.httpMethod(), body ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null)
        b.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
        for ((k, v) in request.headers()) { b.removeHeader(k); v.forEach { b.addHeader(k, it) } }
        http.newCall(b.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("429", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }
}

/** Resultado listo para reproducir: url directa, o una web para abrir en WebView. */
data class Playable(val url: String, val web: Boolean = false, val durationMs: Long = 0)

object Resolver {
    private var inited = false
    private fun init() {
        if (inited) return
        NewPipe.init(NpDownloader(), Localization("es", "AR"), ContentCountry("AR"))
        inited = true
    }

    private fun get(url: String): String {
        val r = OkRequest.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124 Safari/537.36")
            .header("Accept-Language", "es-AR,es;q=0.9")
            .header("Cookie", "CONSENT=YES+1; SOCS=CAI").build()
        http.newCall(r).execute().use { return it.body?.string() ?: "" }
    }

    /** Devuelve el id del video en vivo actual de un canal de YouTube, o null. */
    fun liveVideoId(handle: String): String? {
        val h = if (handle.startsWith("@")) handle else "@$handle"
        val html = get("https://www.youtube.com/$h/live")
        if (!html.contains("\"isLiveNow\":true")) {
            val title = Regex("<title>(.*?)</title>").find(html)?.groupValues?.get(1)?.take(60)
            android.util.Log.i("TDA", "YT_NOLIVE @$handle len=${html.length} title=$title consent=${html.contains("consent.youtube")} bot=${html.contains("unusual traffic") || html.contains("not a bot")}")
            return null
        }
        return Regex("rel=\"canonical\" href=\"https://www.youtube.com/watch\\?v=([\\w-]{11})\"")
            .find(html)?.groupValues?.get(1)
    }

    /** Ids de videos de una pestaña (shorts / videos) de un canal de YouTube. */
    fun channelVideoIds(handle: String, tab: String): List<String> {
        val h = if (handle.startsWith("@")) handle else "@$handle"
        val html = get("https://www.youtube.com/$h/$tab")
        return Regex("\"videoId\":\"([\\w-]{11})\"").findAll(html).map { it.groupValues[1] }.distinct().toList()
    }

    /** Video (no en vivo) de YouTube con audio y video juntos, listo para reproducir. */
    private fun vodPlayable(id: String): Playable? {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val st = info.videoStreams.filter { !it.isVideoOnly && !it.content.isNullOrBlank() }.maxByOrNull { it.height }
        val url = st?.content ?: info.hlsUrl?.takeIf { it.isNotBlank() } ?: return null
        return Playable(url, false, info.duration * 1000)
    }

    /** Resuelve una fuente; si falla, deja el motivo en err[0]. */
    fun resolve(s: Source, err: Array<String>): Playable? {
        return try {
            when (s.kind) {
                "hls", "audio" -> Playable(s.value)
                "web" -> Playable(s.value, web = true)
                "yt" -> {
                    init()
                    val vid = liveVideoId(s.value)
                    if (vid == null) { err[0] = "YouTube @${s.value}: no hay transmisión en vivo"; return null }
                    val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$vid")
                    val u = info.hlsUrl
                    if (u.isNullOrBlank()) { err[0] = "YouTube @${s.value}: sin HLS"; null } else Playable(u)
                }
                "ytvid" -> {   // un video puntual de YouTube (por id)
                    init()
                    val p = vodPlayable(s.value)
                    if (p == null) err[0] = "YouTube ${s.value}: sin stream"
                    p
                }
                "ytrand" -> {   // video o short al azar de un canal: valor "handle|shorts" o "handle|videos"
                    init()
                    val (handle, tab) = s.value.split("|").let { it[0] to (it.getOrNull(1) ?: "videos") }
                    val ids = channelVideoIds(handle, tab).shuffled()
                    if (ids.isEmpty()) { err[0] = "YouTube @$handle: sin videos"; return null }
                    var p: Playable? = null
                    for (id in ids.take(4)) { p = runCatching { vodPlayable(id) }.onFailure { android.util.Log.i("TDA", "YT_VOD_FAIL $id ${it.javaClass.simpleName} ${it.message?.take(120)}") }.getOrNull(); if (p != null) break }
                    if (p == null) err[0] = "YouTube @$handle: no se pudo abrir ningún video"
                    p
                }
                else -> { err[0] = "fuente desconocida ${s.kind}"; null }
            }
        } catch (e: Throwable) {
            err[0] = "${s.kind} ${s.value.take(30)}: ${e.javaClass.simpleName} ${e.message?.take(80)}"; null
        }
    }

    /** Radios de CABA y Buenos Aires desde radio-browser.info (solo estaciones que responden). */
    fun fetchRadios(): List<Channel> {
        val seen = HashSet<String>(); val out = ArrayList<Channel>()
        for (state in listOf("Ciudad Autónoma de Buenos Aires", "Buenos Aires")) {
            val u = "https://de1.api.radio-browser.info/json/stations/search?country=Argentina&state=" +
                java.net.URLEncoder.encode(state, "UTF-8") + "&hidebroken=true&order=clickcount&reverse=true&limit=120"
            val arr = org.json.JSONArray(get(u))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val name = o.getString("name").trim().replace(Regex("\\s+"), " ")
                val url = o.optString("url_resolved")
                if (url.isBlank() || !seen.add(name.lowercase())) continue
                val kind = if (url.contains(".m3u8")) "hls" else "audio"
                out.add(Channel(name, listOf(Source(kind, url)), o.optString("favicon").takeIf { it.startsWith("http") }))
            }
        }
        return out
    }
}
