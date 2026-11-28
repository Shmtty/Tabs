package io.github.shmtty.tabs.data

import io.github.shmtty.tabs.music.Barre
import io.github.shmtty.tabs.music.Shape
import io.github.shmtty.tabs.music.Strum
import io.github.shmtty.tabs.music.Voicings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

class SourceException(message: String) : Exception(message)

/**
 * Reads song pages. Each page embeds its data as HTML-escaped JSON in
 * `<div class="js-store" data-content="…">`; everything we need is under store.page.data.
 */
class SongSource {
    private val client = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 20_000
            connectTimeoutMillis = 15_000
        }
        expectSuccess = false
    }

    data class Page(val results: List<SongRef>, val page: Int, val pages: Int)

    suspend fun search(query: String, type: Int, page: Int): Page = withContext(Dispatchers.IO) {
        val url = buildString {
            append("https://www.ultimate-guitar.com/search.php?search_type=title&value=")
            append(query.trim().encodeURLParameter())
            if (type > 0) append("&type=").append(type)
            if (page > 1) append("&page=").append(page)
        }
        val data = pageData(url)
        val pagination = data.obj("pagination")
        val results = data.arr("results").mapNotNull { it as? JsonObject }.mapNotNull(::toRef)
        Page(results, pagination?.int("current") ?: page, pagination?.int("total") ?: page)
    }

    suspend fun song(url: String): Song = withContext(Dispatchers.IO) {
        val data = pageData(url)
        val tab = data.obj("tab") ?: throw SourceException("This song couldn't be read.")
        val view = data.obj("tab_view") ?: throw SourceException("This song couldn't be read.")
        val content = cleanText(view.obj("wiki_tab")?.str("content").orEmpty())
        if (content.isBlank()) throw SourceException("This version has no text to show.")
        val meta = view.obj("meta")
        val tuning = meta?.obj("tuning")
        Song(
            ref = SongRef(
                id = tab.long("id") ?: idFromUrl(url),
                url = url,
                song = cleanText(tab.str("song_name").orEmpty()),
                artist = cleanText(tab.str("artist_name").orEmpty()),
                type = tab.str("type").orEmpty(),
                version = tab.int("version") ?: 1,
                rating = tab.double("rating") ?: 0.0,
                votes = tab.int("votes") ?: 0,
            ),
            content = content,
            capo = meta?.int("capo") ?: 0,
            key = meta?.str("tonality")?.takeIf { it.isNotBlank() } ?: tab.str("tonality_name").orEmpty(),
            tuningName = tuning?.str("name").orEmpty(),
            tuning = tuning?.str("value").orEmpty(),
            shapes = parseShapes(view.obj("applicature")),
            strums = parseStrums(view["strummings"]),
        )
    }

    private suspend fun pageData(url: String): JsonObject {
        val response = try {
            client.get(url) {
                header(HttpHeaders.UserAgent, USER_AGENT)
                header(HttpHeaders.Accept, "text/html,application/xhtml+xml")
                header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.8")
            }
        } catch (e: java.net.UnknownHostException) {
            throw SourceException("No connection.")
        } catch (e: java.io.IOException) {
            throw SourceException("No connection.")
        }
        if (!response.status.isSuccess()) {
            throw SourceException("The song site isn't answering right now (${response.status.value}).")
        }
        val html = response.bodyAsText()
        val marker = html.indexOf("class=\"js-store\"")
        if (marker < 0) throw SourceException("The song site changed. This tool needs an update.")
        val a = html.indexOf("data-content=\"", marker).takeIf { it >= 0 }
            ?: throw SourceException("The song site changed. This tool needs an update.")
        val start = a + "data-content=\"".length
        val end = html.indexOf('"', start)
        val json = Json.parseToJsonElement(unescapeHtml(html.substring(start, end))).jsonObject
        return json.obj("store")?.obj("page")?.obj("data")
            ?: throw SourceException("The song site changed. This tool needs an update.")
    }

    private fun toRef(r: JsonObject): SongRef? {
        if (r["marketing_type"].let { it != null && it !is JsonNull }) return null
        val type = r.str("type") ?: return null
        if (type !in READABLE) return null
        if ((r.str("tab_access_type") ?: "public") != "public") return null
        val url = r.str("tab_url") ?: return null
        if (!url.startsWith("https://tabs.ultimate-guitar.com/tab/")) return null
        return SongRef(
            id = r.long("id") ?: idFromUrl(url),
            url = url,
            song = cleanText(r.str("song_name").orEmpty()),
            artist = cleanText(r.str("artist_name").orEmpty()),
            type = type,
            version = r.int("version") ?: 1,
            rating = r.double("rating") ?: 0.0,
            votes = r.int("votes") ?: 0,
        )
    }

    private fun parseShapes(app: JsonObject?): Map<String, List<Shape>> {
        if (app == null) return emptyMap()
        val out = LinkedHashMap<String, List<Shape>>()
        for ((name, value) in app) {
            val variants = (value as? JsonArray) ?: continue
            val shapes = variants.mapNotNull { v ->
                val o = v as? JsonObject ?: return@mapNotNull null
                val highFirst = o.arr("frets").mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                if (highFirst.size != 6) return@mapNotNull null
                val n = highFirst.size
                val frets = highFirst.reversed()
                val barres = o.arr("listCapos").mapNotNull { b ->
                    val bo = b as? JsonObject ?: return@mapNotNull null
                    val fret = bo.int("fret") ?: return@mapNotNull null
                    val s1 = n - 1 - (bo.int("startString") ?: 0)
                    val s2 = n - 1 - (bo.int("lastString") ?: 0)
                    Barre(fret, minOf(s1, s2), maxOf(s1, s2))
                }
                // with fingering given, an empty barre list means "no barre" (e.g. A = three fingers)
                val fingered = o.arr("fingers").any { ((it as? JsonPrimitive)?.intOrNull ?: 0) > 0 }
                if (barres.isEmpty() && !fingered) Voicings.withBarres(frets) else Shape(frets, barres)
            }.take(4)
            if (shapes.isNotEmpty()) out[name] = shapes
        }
        return out
    }

    private fun parseStrums(el: JsonElement?): List<Strum> {
        val arr = el as? JsonArray ?: return emptyList()
        return arr.mapNotNull { p ->
            val o = p as? JsonObject ?: return@mapNotNull null
            val beats = o.arr("measures").mapNotNull { m ->
                when (m) {
                    is JsonObject -> m.int("measure")
                    is JsonPrimitive -> m.intOrNull
                    else -> null
                }
            }
            if (beats.isEmpty()) return@mapNotNull null
            Strum(
                part = o.str("part")?.takeIf { it.isNotBlank() }?.let(::cleanText) ?: "Pattern",
                bpm = o.int("bpm") ?: 0,
                denominator = o.int("denuminator") ?: o.int("denominator") ?: 8,
                triplet = (o["is_triplet"] as? JsonPrimitive)?.let { it.intOrNull == 1 || it.booleanOrNull == true } ?: false,
                beats = beats,
            )
        }
    }

    companion object {
        /** Desktop pages carry their data server-side; mobile pages load it later. */
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val READABLE = setOf("Chords", "Tabs", "Ukulele Chords", "Bass Tabs", "Drum Tabs")

        /** Search filter values (0 = everything). */
        const val TYPE_ALL = 0
        const val TYPE_CHORDS = 300

        fun idFromUrl(url: String): Long =
            Regex("-(\\d+)(?:\\?.*)?$").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: url.hashCode().toLong()

        /**
         * Text as it should read: any leftover HTML entities decoded, and the "unknown character"
         * symbol (U+FFFD) turned back into an apostrophe. Some songs were saved with their curly
         * apostrophes already broken into U+FFFD at the source; in lyrics that's almost always
         * what it stood for, and a straight ' keeps the columns lined up.
         */
        fun cleanText(s: String): String = unescapeHtml(s).replace('�', '\'')

        fun unescapeHtml(s: String): String {
            if (s.indexOf('&') < 0) return s
            val b = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch != '&') { b.append(ch); i++; continue }
                val semi = s.indexOf(';', i)
                if (semi < 0 || semi - i > 10) { b.append(ch); i++; continue }
                val ent = s.substring(i + 1, semi)
                val rep = if (ent.startsWith("#")) runCatching {
                    val cp = if (ent.length > 1 && (ent[1] == 'x' || ent[1] == 'X')) ent.substring(2).toInt(16)
                    else ent.substring(1).toInt()
                    String(Character.toChars(cp))
                }.getOrNull() else HtmlEntities.CODEPOINTS[ent]?.let { String(Character.toChars(it)) }
                if (rep == null) { b.append(ch); i++ } else { b.append(rep); i = semi + 1 }
            }
            return b.toString()
        }
    }
}

private fun JsonObject.obj(k: String) = this[k] as? JsonObject
private fun JsonObject.arr(k: String): JsonArray = (this[k] as? JsonArray) ?: JsonArray(emptyList())
private fun JsonObject.prim(k: String) = this[k] as? JsonPrimitive
private fun JsonObject.str(k: String) = prim(k)?.takeIf { it.isString }?.content
private fun JsonObject.int(k: String) = prim(k)?.let { it.intOrNull ?: it.content.toIntOrNull() }
private fun JsonObject.long(k: String) = prim(k)?.let { it.longOrNull ?: it.content.toLongOrNull() }
private fun JsonObject.double(k: String) = prim(k)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
