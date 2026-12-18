package ar.tdaar.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newCachedThreadPool()
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var web: WebView
    private lateinit var banner: TextView
    private lateinit var bannerLogo: ImageView
    private lateinit var bannerBox: LinearLayout
    private lateinit var loadingBox: LinearLayout
    private lateinit var radioPanel: LinearLayout
    private lateinit var radioLogo: ImageView
    private lateinit var radioName: TextView
    private var radioPlaying = false
    private lateinit var listPanel: LinearLayout
    private val tabs4 = ArrayList<TextView>()
    private lateinit var hint: TextView
    private val isTv by lazy { (getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION && !intent.getBooleanExtra("phone", false) }
    private val u get() = if (isTv) 1f else 1.35f            // escala de la interfaz (celular/tablet más grande)
    private fun px(v: Int) = (v * u).toInt()
    private fun sp(tvSize: Float, phoneSize: Float) = if (isTv) tvSize else phoneSize
    private fun panelWidth(): Int {
        if (isTv) return 960
        val w = resources.displayMetrics.widthPixels
        return if (w < 1500) ViewGroup.LayoutParams.MATCH_PARENT else (w * 0.5).toInt()
    }
    private val modeNames = listOf("TV", "INTERIOR", "FM", "AM", "ONLINE", "RADIO\nMUNDO", "TV\nMUNDO", "CINE Y\nDEPORTE", "★")
    private lateinit var listView: ListView
    private lateinit var adapter: ArrayAdapter<Channel>

    private var tv: List<Channel> = emptyList()
    private var radio: List<Channel> = emptyList()
    private var interior: List<Channel> = emptyList()
    private var mundo: List<Channel> = emptyList()
    private var paises: List<Channel> = emptyList()
    private var cine: List<Channel> = emptyList()
    private var drill7: String? = null
    private val favs = HashSet<String>()
    private var tab = 0   // pestaña que se está mirando en la lista (no cambia lo que suena)
    private var mode = 0   // 0 TV, 1 FM, 2 AM, 3 radios online sin frecuencia
    private var current = -1
    private var srcIndex = 0
    private val errors = ArrayList<String>()
    private var sameRetries = 0           // reintentos de la misma fuente antes de pasar a la siguiente
    private val startFallbacks = ArrayDeque<String>()   // solo en el arranque: si Telefe falla, A24, luego otros que andan
    private var introActive = false       // Short de Emint360 al iniciar la app
    private var startIdx = 0              // posición de Telefe en la lista de TV
    private lateinit var clockView: TextView
    private val tick = object : Runnable { override fun run() { updateClock(); ui.postDelayed(this, 500) } }
    private var token = 0   // invalida resoluciones viejas al hacer zapping
    private val prefs by lazy { getSharedPreferences("tdaar", MODE_PRIVATE) }

    private var playing: List<Channel> = emptyList()   // lista desde la que se está reproduciendo (para zapping)
    private val cur get() = playing
    private var drill5: String? = null   // país abierto en RADIO MUNDO
    private var drill6: String? = null
    private var drillG5: String? = null  // género abierto dentro del país (RADIO MUNDO)   // país abierto en TV MUNDO
    private val collator = java.text.Collator.getInstance(java.util.Locale("es")).apply { strength = java.text.Collator.PRIMARY }
    private fun byCountry(all: List<Channel>, drill: String?): List<Channel> =
        if (drill == null) all.groupBy { it.country ?: "Otros" }.map { (c, l) ->
            Channel("$c (${l.size})", emptyList(), l.firstOrNull { it.cc != null }?.cc?.let { "https://flagcdn.com/w160/$it.png" },
                label = "$c  ·  ${l.size}", country = c, folder = true)
        }.sortedWith { a, b -> collator.compare(a.country, b.country) }
        else all.filter { (it.country ?: "Otros") == drill }.sortedWith { a, b -> collator.compare(a.label, b.label) }
    private fun radioMundo(): List<Channel> {
        if (drill5 == null) return byCountry(mundo, null)
        val inC = mundo.filter { (it.country ?: "Otros") == drill5 }
        if (inC.size >= 12 && drillG5 == null)
            return inC.groupBy { it.genre ?: "Otros" }.map { (g, l) -> Channel("g:$g", emptyList(), label = "$g  ·  ${l.size}", country = g, folder = true) }
                .sortedWith { a, b -> collator.compare(a.country, b.country) }
        val l = if (inC.size >= 12) inC.filter { (it.genre ?: "Otros") == drillG5 } else inC
        return byName(l)
    }
    private fun byName(l: List<Channel>) = l.sortedWith { x, y -> collator.compare(x.label, y.label) }
    private val freqRe = Regex("""(?<![\d.])(\d{2,4}(?:[.,]\d)?)(?![\d])""")
    private val dial = mapOf("mitre" to 790.0, "continental" to 590.0, "la red" to 910.0, "radio 10" to 710.0, "el mundo" to 1070.0,
        "del plata" to 1030.0, "libertad" to 1260.0, "rivadavia" to 630.0, "belgrano" to 650.0, "splendid" to 990.0, "nacional am" to 870.0)
    private fun freqOf(n: String): Double {
        freqRe.findAll(n).forEach { m ->
            val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@forEach
            if (v in 87.5..108.0 || v in 530.0..1710.0) return v
        }
        val l = n.lowercase()
        return dial.entries.firstOrNull { l.contains(it.key) }?.value ?: 99999.0
    }
    private fun byFreq(l: List<Channel>) = l.sortedWith(compareBy<Channel> { freqOf(it.name) }.thenComparator { x, y -> collator.compare(x.label, y.label) })
    private fun listFor(m: Int): List<Channel> = when (m) {
        0 -> byName(tv)
        1 -> byName(interior)
        2, 3 -> byFreq(radio.filter { Band.of(it.name) == m - 1 })
        4 -> byName(radio.filter { Band.of(it.name) == 3 })
        5 -> radioMundo()
        6 -> byCountry(paises, drill6)
        7 -> byCountry(cine, drill7)
        else -> byName((tv + interior + radio + mundo + paises + cine).filter { it.name in favs })
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val dsf = OkHttpDataSource.Factory(http).setUserAgent("Mozilla/5.0 (Linux; Android 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, dsf))
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))   // más reintentos de segmentos que fallan
        // más colchón de buffer: 25 s mínimo, hasta 50 s, para aguantar bajones de internet
        val lc = DefaultLoadControl.Builder().setBufferDurationsMs(25_000, 50_000, 2_500, 5_000).setPrioritizeTimeOverSizeThresholds(true).build()
        player = ExoPlayer.Builder(this).setMediaSourceFactory(factory).setLoadControl(lc).build()
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (!radioPlaying) return
                // radio con imagen (YouTube): se ve el video; radio solo audio: queda el logo
                radioPanel.visibility = if (tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) View.GONE else View.VISIBLE
            }
            override fun onPlaybackStateChanged(st: Int) {
                ui.removeCallbacksAndMessages("buf")
                if (st == Player.STATE_READY) { loadingBox.visibility = View.GONE; sameRetries = 0; if (!introActive) startFallbacks.clear(); Log.i("TDA", "READY ${if (introActive) "INTRO" else cur.getOrNull(current)?.name}") }
                if (st == Player.STATE_BUFFERING) {
                    loadingBox.visibility = View.VISIBLE
                    Log.i("TDA", "BUFFERING ${if (introActive) "INTRO" else cur.getOrNull(current)?.name}")
                    // si se queda cargando más de 25 s, vuelve a pedir la misma fuente
                    if (!introActive) ui.postAtTime({
                        if (player.playbackState == Player.STATE_BUFFERING && sameRetries < 3) { sameRetries++; Log.i("TDA", "WATCHDOG ${cur.getOrNull(current)?.name}"); start() }
                    }, "buf", android.os.SystemClock.uptimeMillis() + 25000)
                }
                if (st == Player.STATE_ENDED) onEnded()
            }
            override fun onPlayerError(e: PlaybackException) {
                Log.i("TDA", "PLAYER_ERROR ${if (introActive) "INTRO" else cur.getOrNull(current)?.name} ${e.errorCodeName} ${e.cause?.message}")
                if (introActive) { endIntro(); return }
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { player.seekToDefaultPosition(); player.prepare(); return }
                if (sameRetries < 2) { sameRetries++; Log.i("TDA", "RETRY ${cur.getOrNull(current)?.name}"); start(); return }  // los links de YouTube vencen: se vuelve a resolver
                sameRetries = 0
                errors.add("${e.errorCodeName}: ${(e.cause?.message ?: e.message ?: "").take(90)}")
                nextSource()
            }
        })
        playerView = PlayerView(this).apply { useController = false; player = this@MainActivity.player }
        root.addView(playerView, -1, -1)

        web = WebView(this).apply {
            visibility = View.GONE
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            webViewClient = WebViewClient(); webChromeClient = WebChromeClient()
        }
        root.addView(web, -1, -1)

        radioLogo = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        radioName = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = sp(34f, 24f); setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER; setPadding(0, px(30), 0, 0)
        }
        radioPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE
            setBackgroundColor(0xFF0A0F1E.toInt())
            addView(radioLogo, LinearLayout.LayoutParams(px(420), px(420))); addView(radioName, LinearLayout.LayoutParams(-2, -2))
        }
        root.addView(radioPanel, -1, -1)

        loadingBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE
            setBackgroundColor(0x99000000.toInt()); setPadding(px(60), px(40), px(60), px(40))
            addView(ProgressBar(context).apply { isIndeterminate = true }, LinearLayout.LayoutParams(px(110), px(110)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            addView(TextView(context).apply {
                text = "Cargando, aguarde…"; setTextColor(Color.WHITE); textSize = sp(26f, 18f); gravity = Gravity.CENTER
                setSingleLine(true); setPadding(0, px(24), 0, 0)
            }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
        root.addView(loadingBox, FrameLayout.LayoutParams(px(560), -2, Gravity.CENTER))

        clockView = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = sp(26f, 18f); setTypeface(null, Typeface.BOLD); visibility = View.GONE
            setBackgroundColor(0xAA000000.toInt()); setPadding(px(24), px(12), px(24), px(12))
        }
        root.addView(clockView, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, px(30), px(30), 0) })

        bannerLogo = ImageView(this)
        banner = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = sp(22f, 16f); setTypeface(null, Typeface.BOLD); setPadding(px(24), 0, px(8), 0); maxWidth = if (isTv) 1300 else resources.displayMetrics.widthPixels - px(260)
        }
        bannerBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xBB000000.toInt()); setPadding(px(24), px(16), px(32), px(16))
            addView(bannerLogo, LinearLayout.LayoutParams(px(110), px(110))); addView(banner)
        }
        root.addView(bannerBox, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(px(40), 0, 0, px(40)) })

        listPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            setBackgroundColor(0xEE101018.toInt())
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeNames.forEachIndexed { i, n ->
            val t = tab(n); tabs4.add(t)
            t.setOnClickListener { tab = i; refreshList() }
            tabs.addView(t, if (isTv) LinearLayout.LayoutParams(106, -2) else LinearLayout.LayoutParams(-2, -2))
        }
        listPanel.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabs) })
        hint = TextView(this).apply {
            setTextColor(Color.LTGRAY); textSize = sp(14f, 13f); setPadding(px(24), px(10), px(24), px(10))
            setOnClickListener { goUp() }
        }
        val hintRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hintRow.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        if (!isTv) hintRow.addView(TextView(this).apply {
            text = "⟳ Girar"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            setPadding(px(28), px(16), px(28), px(16)); setBackgroundColor(0xFF3366FF.toInt())
            setOnClickListener {
                val portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                requestedOrientation = if (portrait) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                       else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, px(16), 0) })
        listPanel.addView(hintRow)
        adapter = object : ArrayAdapter<Channel>(this, 0, ArrayList()) {
            override fun getView(p: Int, v: View?, g: ViewGroup): View {
                val row = (v as? LinearLayout) ?: LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(24), px(10), px(24), px(10))
                    addView(ImageView(context).apply { id = 1; scaleType = ImageView.ScaleType.FIT_CENTER },
                        LinearLayout.LayoutParams(px(96), px(96)))
                    addView(TextView(context).apply { id = 2; setTextColor(Color.WHITE); textSize = sp(22f, 17f); setPadding(px(24), 0, 0, 0) })
                }
                val ch = getItem(p)!!
                Logos.set(row.findViewById(1), ch, px(96))
                row.findViewById<TextView>(2).text = if (ch.folder) "›  " + ch.label else (if (ch.name in favs) "★ " else "") + ch.label
                return row
            }
        }
        listView = ListView(this).apply {
            adapter = this@MainActivity.adapter
            selector = android.graphics.drawable.ColorDrawable(0x553366FF)
            divider = null; itemsCanFocus = false; isFocusable = true
            setOnItemClickListener { _, _, pos, _ ->
                val item = listFor(tab).getOrNull(pos) ?: return@setOnItemClickListener
                if (item.folder) {
                    if (tab == 5) { if (drill5 == null) { drill5 = item.country; drillG5 = null } else drillG5 = item.country } else if (tab == 6) drill6 = item.country else drill7 = item.country
                    refreshList(); listView.setSelection(0)
                }
                else { mode = tab; playing = listFor(tab); hideList(); play(pos) }
            }
            setOnItemLongClickListener { _, _, pos, _ -> listFor(tab).getOrNull(pos)?.takeIf { !it.folder }?.let { toggleFav(it, pos) }; true }
        }
        listPanel.addView(listView, -1, -1)
        root.addView(listPanel, FrameLayout.LayoutParams(panelWidth(), -1, Gravity.START))
        val gd = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean { if (introActive) endIntro(); return true }
            override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                if (listPanel.visibility == View.VISIBLE) hideList() else showList(); return true
            }
            override fun onFling(a: android.view.MotionEvent?, b: android.view.MotionEvent, vx: Float, vy: Float): Boolean {
                if (a == null || listPanel.visibility == View.VISIBLE) return false
                val dy = b.y - a.y; val dx = b.x - a.x
                if (Math.abs(dy) > 140 && Math.abs(dy) > Math.abs(dx)) { play(if (dy < 0) current + 1 else current - 1); return true }
                return false
            }
        })
        root.setOnTouchListener { _, e -> gd.onTouchEvent(e) }
        setContentView(root)

        prefs.getStringSet("favs", null)?.let { favs.addAll(it) }
        ui.post(tick)
        loadChannels()
    }

    private fun tab(t: String) = TextView(this).apply {
        text = t; gravity = Gravity.CENTER; textSize = sp(16f, 13f); setPadding(if (isTv) 0 else px(22), px(24), if (isTv) 0 else px(22), px(24)); setTypeface(null, Typeface.BOLD)
    }

    private fun loadChannels() {
        io.execute {
            val local = assets.open("channels.json").bufferedReader().use { it.readText() }
            val cached = java.io.File(filesDir, "channels.json")
            // Se usa la lista de mayor versión entre la incluida en la app, la guardada y la de GitHub
            var json = local; var best = ChannelRepo.version(local)
            if (cached.exists()) runCatching {
                val c = cached.readText(); ChannelRepo.parse(c)
                if (ChannelRepo.version(c) > best) { json = c; best = ChannelRepo.version(c) }
            }
            val remote = runCatching { ChannelRepo.remoteUrl(local) }.getOrDefault("")
            if (remote.isNotBlank()) runCatching {
                val r = http.newCall(okhttp3.Request.Builder().url(remote).build()).execute().use { it.body?.string() ?: "" }
                ChannelRepo.parse(r)
                if (ChannelRepo.version(r) >= best) { cached.writeText(r); json = r; best = ChannelRepo.version(r) }
            }
            val cat = ChannelRepo.parse(json); val t = cat.tv; val r = cat.radio; val it2 = cat.interior; val mu = cat.mundo; val pa = cat.paises; val ci = cat.cine
            ui.post {
                tv = t; radio = r; interior = it2; mundo = mu; paises = pa; cine = ci
                mode = 0; playing = listFor(0); current = -1
                startIdx = playing.indexOfFirst { it.name.equals("Telefe", true) }.coerceAtLeast(0)   // siempre arranca en Telefe
                beginIntro()
                refreshList()
            }
            // Radios actualizadas de CABA / Buenos Aires
            runCatching { Resolver.fetchRadios() }.getOrNull()?.takeIf { it.size > 10 }?.let { live ->
                val names = r.map { it.name.lowercase() }.toSet()
                val favs = live.associate { it.name.lowercase() to it.logo }
                val merged = r.map { if (it.logo == null) it.copy(logo = favs[it.name.lowercase()]) else it } +
                    live.filter { it.name.lowercase() !in names }
                ui.post { radio = merged; if (listPanel.visibility == View.VISIBLE) refreshList() }
            }
        }
    }

    private fun fmt(sec: Long) = "%d:%02d".format(sec / 60, sec % 60)

    private fun updateClock() {
        val d = player.duration
        val finite = d != C.TIME_UNSET && d > 0 && !player.isCurrentMediaItemLive &&
            (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING)
        if (!finite) { clockView.visibility = View.GONE; return }
        val rem = ((d - player.currentPosition).coerceAtLeast(0) + 999) / 1000
        clockView.text = if (introActive) "Telefe en ${fmt(rem)}   ·   " + (if (isTv) "OK para saltar" else "tocá para saltar") else "⏱ ${fmt(rem)}"
        clockView.visibility = View.VISIBLE
    }

    /** Al abrir la app: un Short de Emint360 al azar con cuenta atrás, y después Telefe. */
    private fun beginIntro() {
        introActive = true; loadingBox.visibility = View.VISIBLE
        val my = ++token
        io.execute {
            val err = arrayOf("")
            val p = Resolver.resolve(Source("ytrand", "emint360|shorts"), err)
            Log.i("TDA", "INTRO ${if (p == null) "FAIL " + err[0] else "ok"}")
            ui.post {
                if (!introActive || my != token) return@post
                if (p == null) { endIntro(); return@post }
                player.setMediaItem(MediaItem.fromUri(p.url)); player.prepare(); player.playWhenReady = true
            }
        }
        // si en 12 s no arrancó el Short, sigue directo a Telefe
        ui.postDelayed({ if (introActive && my == token && player.playbackState != Player.STATE_READY) endIntro() }, 12000)
    }

    private fun endIntro() {
        if (!introActive) return
        introActive = false; ++token; clockView.visibility = View.GONE
        player.stop(); player.clearMediaItems()
        startFallbacks.clear(); startFallbacks.addAll(listOf("A24", "TV Pública (Canal 7)", "América TV", "Canal 26"))
        play(startIdx)
    }

    private fun onEnded() {
        if (introActive) { endIntro(); return }
        val ch = cur.getOrNull(current) ?: return
        if (ch.sources.firstOrNull()?.kind == "ytrand") { srcIndex = 0; start() }   // PodCast: sigue con otro al azar
    }

    private fun play(i: Int) {
        if (cur.isEmpty()) return
        sameRetries = 0
        current = (i + cur.size) % cur.size; srcIndex = 0; errors.clear()
        prefs.edit().putInt("last", current).putInt("mode2", mode).apply()
        val chx = cur[current]
        radioPlaying = radio.any { it.name == chx.name } || mundo.any { it.name == chx.name }
        player.stop(); player.clearMediaItems()   // corta al instante lo anterior (evita que se superpongan sonidos)
        if (radioPlaying) { Logos.set(radioLogo, chx, 420); radioName.text = chx.name; radioPanel.visibility = View.VISIBLE }
        else radioPanel.visibility = View.GONE
        showBanner(chx.name, chx)
        start()
    }

    private fun nextSource() { srcIndex++; start() }

    private fun start() {
        val ch = cur[current]; val my = ++token
        loadingBox.visibility = View.VISIBLE
        if (srcIndex == 0) { web.visibility = View.GONE; web.loadUrl("about:blank") }
        if (srcIndex >= ch.sources.size && startFallbacks.isNotEmpty() && mode == 0) {   // el canal de arranque no abre: prueba el siguiente
            while (startFallbacks.isNotEmpty()) {
                val n = startFallbacks.removeFirst()
                val k = cur.indexOfFirst { it.name.equals(n, true) }
                if (k >= 0 && k != current) { Log.i("TDA", "FALLBACK $n"); play(k); return }
            }
        }
        if (srcIndex >= ch.sources.size) { player.stop(); loadingBox.visibility = View.GONE; showBanner("${ch.name} — sin señal, reintentando…", ch, 8000)
            ui.postDelayed({ if (my == token) { srcIndex = 0; errors.clear(); start() } }, 20000)
            return }
        val src = ch.sources[srcIndex]
        io.execute {
            val err = arrayOf("")
            val p = Resolver.resolve(src, err)
            Log.i("TDA", "RESOLVE ${ch.name} ${src.kind}:${src.value} -> ${if (p == null) "FAIL " + err[0] else "ok"}")
            ui.post {
                if (my != token) return@post
                if (p == null) { errors.add(err[0]); nextSource(); return@post }
                if (p.web) {
                    loadingBox.visibility = View.GONE
                    player.stop(); web.visibility = View.VISIBLE; web.loadUrl(p.url, mapOf("Referer" to "https://www.emint360.com/"))
                } else {
                    web.visibility = View.GONE; web.loadUrl("about:blank")
                    player.setMediaItem(MediaItem.Builder().setUri(p.url).setLiveConfiguration(
                        MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(20000).setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()).build())
                    player.prepare(); player.playWhenReady = true
                }
            }
        }
    }

    private fun showBanner(t: String, ch: Channel? = cur.getOrNull(current), ms: Long = 3500) {
        banner.text = t; bannerBox.visibility = View.VISIBLE
        if (ch != null) Logos.set(bannerLogo, ch, px(110))
        ui.removeCallbacksAndMessages("b")
        ui.postAtTime({ bannerBox.visibility = View.GONE }, "b", android.os.SystemClock.uptimeMillis() + ms)
    }

    private fun refreshList() {
        tabs4.forEachIndexed { i, t ->
            t.setTextColor(if (i == tab) Color.WHITE else Color.GRAY)
            t.setBackgroundColor(if (i == tab) 0xFF3366FF.toInt() else 0)
        }
        updateHint()
        adapter.clear(); adapter.addAll(listFor(tab)); adapter.notifyDataSetChanged()
        val inFolder = listFor(tab).firstOrNull()?.folder == true
        listView.setSelection(if (tab == mode && !inFolder) current.coerceIn(0, (listFor(tab).size - 1).coerceAtLeast(0)) else 0)
    }

    private fun toggleFav(ch: Channel, pos: Int = -1) {
        val on = favs.add(ch.name)
        if (!on) favs.remove(ch.name)
        prefs.edit().putStringSet("favs", HashSet(favs)).apply()
        showBanner(if (on) "★ ${ch.name} agregado a Favoritos" else "${ch.name} quitado de Favoritos", ch)
        if (listPanel.visibility == View.VISIBLE) {
            val before = if (pos >= 0) pos else listView.selectedItemPosition
            refreshList()
            val max = (listFor(tab).size - 1).coerceAtLeast(0)
            listView.setSelection(before.coerceIn(0, max))
        }
    }

    private fun goUp(): Boolean {
        if (tab == 5 && drillG5 != null) { drillG5 = null; refreshList(); return true }
        if (tab == 5 && drill5 != null) { drill5 = null; refreshList(); return true }
        if (tab == 6 && drill6 != null) { drill6 = null; refreshList(); return true }
        if (tab == 7 && drill7 != null) { drill7 = null; refreshList(); return true }
        return false
    }
    private fun updateHint() {
        val inside = (tab == 5 && drill5 != null) || (tab == 6 && drill6 != null) || (tab == 7 && drill7 != null)
        hint.text = if (inside) "‹  Volver" else if (isTv) "Mantené OK sobre un canal para agregarlo o quitarlo de ★ Favoritos"
                    else "Tocá para ver · mantené presionado para agregar a ★ Favoritos"
        hint.setTextColor(if (inside) Color.WHITE else Color.LTGRAY)
        hint.textSize = if (inside) sp(18f, 16f) else sp(14f, 13f)
    }
    private fun showList() { tab = mode; refreshList(); listPanel.visibility = View.VISIBLE; listView.requestFocus() }
    private fun hideList() { listPanel.visibility = View.GONE }

    override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
        if (introActive) { endIntro(); return true }   // cualquier tecla salta el Short
        val listOpen = listPanel.visibility == View.VISIBLE
        if (listOpen) {
            when (k) {
                KeyEvent.KEYCODE_BACK -> {
                    if (goUp()) return true
                    finish(); return true   // 2da vez seguida: sale de la app
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val step = if (k == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else modeNames.size - 1
                    var m = (tab + step) % modeNames.size
                    // saltea pestañas vacías (ej. ONLINE si no hay radios sin frecuencia)
                    while (listFor(m).isEmpty() && m != tab && m != 8) m = (m + step) % modeNames.size
                    tab = m; refreshList(); return true
                }
            }
            return super.onKeyDown(k, e)
        }
        if (k == KeyEvent.KEYCODE_BACK) {   // 1ra vez: vuelve al menú
            showList()
            android.widget.Toast.makeText(this, "Atrás de nuevo para salir", android.widget.Toast.LENGTH_SHORT).show()
            return true
        }
        when (k) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { play(current + 1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { play(current - 1); return true }
            KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_PROG_YELLOW -> { cur.getOrNull(current)?.let { toggleFav(it) }; return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { showList(); return true }
        }
        return super.onKeyDown(k, e)
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isTv) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        listPanel.layoutParams = (listPanel.layoutParams as FrameLayout.LayoutParams).apply { width = panelWidth() }
        banner.maxWidth = if (isTv) 1300 else resources.displayMetrics.widthPixels - px(260)
    }

    override fun onStop() { super.onStop(); player.playWhenReady = false }
    override fun onStart() { super.onStart(); if (introActive) endIntro() else if (current >= 0) start() }
    override fun onDestroy() { super.onDestroy(); player.release(); web.destroy(); io.shutdownNow() }
}
