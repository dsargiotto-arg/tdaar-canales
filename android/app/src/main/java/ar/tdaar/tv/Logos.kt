package ar.tdaar.tv

import android.content.Context
import android.graphics.*
import android.util.LruCache
import android.widget.ImageView
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Carga logos desde la red con caché en memoria y disco; si falla, dibuja un cuadrado con iniciales. */
object Logos {
    private val mem = LruCache<String, Bitmap>(80)
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    fun set(v: ImageView, ch: Channel, size: Int = 96) {
        v.tag = ch.name
        v.setImageBitmap(badge(ch.name, size))
        val url = ch.logo ?: return
        mem.get(url)?.let { v.setImageBitmap(it); return }
        pool.execute {
            val bmp = load(v.context, url, size) ?: return@execute
            mem.put(url, bmp)
            ui.post { if (v.tag == ch.name) v.setImageBitmap(bmp) }
        }
    }

    private fun load(c: Context, url: String, size: Int): Bitmap? = try {
        val f = File(c.cacheDir, "logo_" + MessageDigest.getInstance("MD5").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
        if (!f.exists()) {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()).execute().use {
                if (!it.isSuccessful) return null
                f.writeBytes(it.body!!.bytes())
            }
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        val o2 = BitmapFactory.Options().apply { inSampleSize = (o.outWidth / (size * 2)).coerceAtLeast(1) }
        BitmapFactory.decodeFile(f.path, o2)
    } catch (e: Throwable) { null }

    private fun badge(name: String, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.HSVToColor(floatArrayOf((name.hashCode().mod(360)).toFloat(), 0.55f, 0.55f))
        cv.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 14f, 14f, p)
        p.color = Color.WHITE; p.textSize = size * 0.42f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
        val ini = name.split(" ", "-", "+").filter { it.isNotEmpty() && it[0].isLetterOrDigit() }.take(2).joinToString("") { it.take(1).uppercase() }
        cv.drawText(ini, size / 2f, size / 2f + p.textSize / 3f, p)
        return b
    }
}
