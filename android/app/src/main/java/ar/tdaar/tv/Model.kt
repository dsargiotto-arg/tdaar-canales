package ar.tdaar.tv

import org.json.JSONArray
import org.json.JSONObject

data class Source(val kind: String, val value: String)
data class Catalog(val tv: List<Channel>, val radio: List<Channel>, val interior: List<Channel>, val mundo: List<Channel>, val paises: List<Channel> = emptyList(), val cine: List<Channel> = emptyList())
data class Channel(val name: String, val sources: List<Source>, val logo: String? = null,
                   val label: String = name, val country: String? = null, val cc: String? = null, val folder: Boolean = false, val genre: String? = null)

object ChannelRepo {
    fun parse(json: String): Catalog {
        val o = JSONObject(json)
        return Catalog(list(o.optJSONArray("tv")), list(o.optJSONArray("radio")), list(o.optJSONArray("interior")), list(o.optJSONArray("mundo")), list(o.optJSONArray("paises")), list(o.optJSONArray("cine")))
    }

    fun version(json: String): Int = JSONObject(json).optInt("version", 0)

    fun remoteUrl(json: String): String = JSONObject(json).optString("remoteUrl", "")

    private fun list(a: JSONArray?): List<Channel> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { i ->
            val c = a.getJSONObject(i)
            val s = c.getJSONArray("sources")
            Channel(c.getString("name"), (0 until s.length()).map {
                val x = s.getJSONObject(it); Source(x.getString("k"), x.getString("v"))
            }, c.optString("logo").takeIf { it.isNotBlank() },
               c.optString("label", c.getString("name")), c.optString("country").takeIf { it.isNotBlank() }, c.optString("cc").takeIf { it.isNotBlank() }, false, c.optString("genre").takeIf { it.isNotBlank() })
        }
    }
}
