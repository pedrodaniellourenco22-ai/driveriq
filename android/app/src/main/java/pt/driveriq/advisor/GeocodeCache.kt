package pt.driveriq.advisor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Answers of the phone's geocoder, kept so the same address is asked once: Google receives the address text every time it is asked,
 * so the fewer the better (and a repeated place answers at once, offline). The newest are kept, [GeocodeStore.max] at most, in a
 * file on the phone only.
 */
class GeocodeStore(private val file: File, val max: Int = 300) {
    data class Hit(val lat: Double, val lng: Double, val postalCode: String?, val locality: String?)

    private val map = LinkedHashMap<String, Hit>()

    init {
        runCatching {
            if (file.exists()) {
                val o = JSONObject(file.readText())
                for (k in o.keys()) o.getJSONArray(k).let { a ->
                    map[k] = Hit(a.getDouble(0), a.getDouble(1), a.optString(2).ifEmpty { null }, a.optString(3).ifEmpty { null })
                }
            }
        }
    }

    @Synchronized
    fun get(address: String): Hit? = map[key(address)]

    @Synchronized
    fun put(address: String, hit: Hit) {
        val k = key(address)
        map.remove(k)
        map[k] = hit
        while (map.size > max) map.remove(map.keys.first())
        runCatching {
            val o = JSONObject()
            for ((key, h) in map) o.put(key, JSONArray().put(h.lat).put(h.lng).put(h.postalCode ?: "").put(h.locality ?: ""))
            file.writeText(o.toString())
        }
    }

    @Synchronized
    fun size(): Int = map.size

    companion object {
        /** The address as it is looked up: lower case, single spaces. */
        fun key(address: String): String = address.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
    }
}

/** The geocoder cache of this phone (files/geocoder-cache.json). */
object GeocodeCache {
    @Volatile private var store: GeocodeStore? = null

    private fun store(context: Context): GeocodeStore =
        store ?: synchronized(this) { store ?: GeocodeStore(File(context.filesDir, "geocoder-cache.json")).also { store = it } }

    fun get(context: Context, address: String): GeocodeStore.Hit? = store(context).get(address)

    fun put(context: Context, address: String, hit: GeocodeStore.Hit) = store(context).put(address, hit)
}
