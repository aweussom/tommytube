// Talking to YouTube: InnerTube calls, the visitor identity, and the player-client chain that gives plain audio
// URLs. The Kotlin twin of the server's yt.js, which is ported from TubeHaus (server/tubehaus_server.py: it_call,
// eng_visitor, eng_reroll, ENG_PLAYERS, _eng_player, yt_call), music-only and without SABR/BotGuard or WARP.
// When TubeHaus changes that code, the change goes into yt.js and here.
//
// Invariants (measured 2026-12-01 from the Pi, and 2026-12-12 from a phone on 4G and on Wi-Fi):
//  * every player request carries a visitorData, or YouTube answers "Sign in to confirm you're not a bot";
//  * stream URLs only play from the address that asked for them: the phone asks, the phone fetches;
//  * a googlevideo GET without a Range header is throttled to ~33 KB/s; with one it is many MB/s.
package org.tommytube.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.random.Random

/** status: what kind of failure, as an HTTP status (404 not found, 502 YouTube out of reach, 503 a wall) */
class YtError(message: String, val status: Int = 502) : Exception(message)

/** the one thing this needs from the outside: an HTTP POST (OkHttp in the app, a fake in tests) */
interface Http {
    data class Response(val status: Int, val body: String)
    /** throws on no connection or timeout */
    suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): Response
}

/** where to fetch a song's audio from */
data class Stream(
    val url: String, val mime: String, val size: Long, val itag: Int, val ua: String, val client: String,
    val title: String, val len: Int,
    /** the identity that asked for it */
    val visitor: String? = null,
)
data class Streams(val opus: Stream, val aac: Stream?)

class Yt(
    private val http: Http,
    var hl: String = "en",
    var gl: String = "NO",
    /** the identity kept from last time, if any; `onVisitor` is told of every new one, to keep it */
    visitor: String? = null,
    private val onVisitor: (String) -> Unit = {},
    private val log: (String) -> Unit = {},
    /** told about every sign of a wall (429/503 from InnerTube, LOGIN_REQUIRED on a player) */
    var onWall: (String) -> Unit = {},
    /** the clients and formats to use (players.json): the app's own copy, or one fetched earlier */
    @Volatile var players: Players = Players.bundled,
    /** the players.json in the repository now, or null when it can't be had; `onPlayers` is told of a new one, to keep it */
    private val fetchPlayers: suspend () -> String? = { null },
    private val onPlayers: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        /** the "Songs" filter of a search (ytmusicapi's params) */
        const val SONGS = "EgWKAQIIAWoQEBAQBRAJEAoQBBAVEA4QEQ=="

        private val json = Json { ignoreUnknownKeys = true }

        /** pick the audio: Opus (251, ~130 kbit/s) when there is one, else AAC (140, 128 kbit/s), else the best audio */
        fun pickAudio(formats: List<JsonElement>, prefer: String = "opus", players: Players = Players.bundled): JsonElement? {
            val audio = formats.filter {
                !it["url"].str().isNullOrEmpty() && it["mimeType"].str()?.startsWith("audio/") == true &&
                    (it["isDrc"] as? JsonPrimitive)?.content != "true" && (it["contentLength"].num() ?: 0.0) > 0
            }.filter { val t = it["audioTrack"]; t == null || (t["audioIsDefault"] as? JsonPrimitive)?.content != "false" } // the original-language track, not a dub
            val pick = (if (prefer == "aac") players.aac else players.opus)
                .firstNotNullOfOrNull { itag -> audio.firstOrNull { it["itag"].num()?.toInt() == itag } }
            return pick ?: audio.maxByOrNull { it["bitrate"].num() ?: 0.0 }
        }
    }

    // ---------------------------------------------------------------- players.json
    private val renewLock = Mutex()
    private var renewed = Long.MIN_VALUE // when the repository last answered

    /**
     * Look for newer values than `used`, the ones that just failed; true = there are some, so try again. The repository
     * is asked at most every ten minutes: a song nobody may play fails the same way as an outdated client.
     */
    suspend fun renew(used: Players): Boolean = renewLock.withLock {
        if (players != used) return true // another song found them already
        if (renewed != Long.MIN_VALUE && now() - renewed < 10 * 60_000L) return false
        val text = try { fetchPlayers() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { log("players.json: $e"); null }
        if (text == null) return false
        renewed = now()
        val new = try { Players.parse(text) } catch (e: Exception) { log("players.json not used: ${e.message}"); return false }
        if (new == used) return false
        players = new
        onPlayers(text)
        log("players.json: new values, ${new.players.joinToString { "${it.name} ${it.client["clientVersion"]}" }}")
        true
    }

    // ---------------------------------------------------------------- visitor identity
    private var visitor: String? = visitor
    private val visitorLock = Mutex()
    private val rerolls = ArrayDeque<Long>() // times of the last identity replacements

    private suspend fun fetchVisitor(): String? = try {
        call("visitor_id", JsonObject(emptyMap()), withVisitor = false)["responseContext"]["visitorData"].str()
            ?.takeIf { it.isNotEmpty() }?.also(onVisitor)
    } catch (e: Exception) {
        log("visitor FAIL ${e.message}")
        null
    }

    suspend fun visitorId(): String? = visitor ?: visitorLock.withLock { visitor ?: fetchVisitor().also { visitor = it } }

    /** a new identity for a walled one; at most twice in six hours, so a walled address can't loop */
    private suspend fun reroll(): Boolean {
        val t = now()
        while (rerolls.isNotEmpty() && t - rerolls.first() > 6 * 3600_000L) rerolls.removeFirst()
        if (rerolls.size >= 2) return false
        val v = fetchVisitor() ?: return false
        rerolls.addLast(t)
        visitor = v
        proven = false
        refusals.clear()
        log("new visitor identity")
        return true
    }

    // Some identities get a player answer that looks fine and then 403 for every audio file, for as long as they
    // are used (measured 2026-12-31: 6 of 16 fresh ones, the others never). The same rule as in yt.js: an identity
    // that never delivered is replaced when a song's second URL is refused too; one that has delivered only when
    // two different songs are refused in a row.
    private var proven = false
    private val refusals = HashSet<String>() // songs refused since the last one that was delivered
    private val trust = Mutex()

    /** the song's file came */
    suspend fun delivered(s: Stream) = trust.withLock { if (s.visitor == visitor) { proven = true; refusals.clear() } }

    /** a song's fresh URL was refused as well (403); true = there is another identity to try with */
    suspend fun refused(vid: String, s: Stream): Boolean = trust.withLock {
        if (s.visitor != visitor) return true // replaced already, for another song
        refusals.add(vid)
        if (proven && refusals.size < 2) return false
        reroll()
    }

    // ---------------------------------------------------------------- InnerTube
    private fun context(client: Map<String, Any>, extra: Map<String, String>): JsonObject = buildJsonObject {
        for ((k, v) in client) if (v is Number) put(k, v) else put(k, v.toString())
        for ((k, v) in extra) put(k, v)
    }

    /**
     * One InnerTube POST. 429/503 wait 1-2 s, then 3-6 s.
     * music: music.youtube.com with WEB_REMIX; or a player client (client, cid, ua).
     */
    suspend fun call(
        endpoint: String, body: JsonObject, music: Boolean = false, client: Map<String, Any>? = null, cid: Int = 1,
        ua: String = players.browserUa, withVisitor: Boolean = true, timeoutMs: Long = 15_000,
    ): JsonElement {
        val c = client ?: if (music) players.remix else players.web
        val v = if (withVisitor) visitorId() else null
        val host = if (music) "music.youtube.com" else "www.youtube.com"
        val ctx = context(c, buildMap {
            put("hl", hl); put("gl", gl)
            if (!music) put("userAgent", ua)
            if (v != null) put("visitorData", v)
        })
        val headers = buildMap {
            put("Content-Type", "application/json"); put("User-Agent", ua)
            put("X-YouTube-Client-Name", if (music) "67" else cid.toString())
            put("X-YouTube-Client-Version", c["clientVersion"].toString())
            put("Origin", "https://$host"); put("Referer", "https://$host/"); put("Accept-Language", hl)
            if (v != null) put("X-Goog-Visitor-Id", v)
        }
        val data = JsonObject(mapOf("context" to JsonObject(mapOf("client" to ctx))) + body).toString()
        for (attempt in 0 until 3) {
            val r = try {
                http.post("https://$host/youtubei/v1/$endpoint?prettyPrint=false", headers, data, timeoutMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt < 1) continue
                throw YtError("No connection to YouTube (${e::class.simpleName})", 502)
            }
            if (r.status == 429 || r.status == 503) onWall("$endpoint answered ${r.status}")
            if ((r.status == 429 || r.status == 503) && attempt < 2) {
                delay(if (attempt == 0) 1000 + Random.nextLong(1000) else 3000 + Random.nextLong(3000))
                continue
            }
            if (r.status == 400 || r.status == 404) throw YtError("YouTube didn't find that", 404)
            if (r.status >= 300) throw YtError("YouTube answered ${r.status}", 502)
            return try { json.parseToJsonElement(r.body) } catch (e: Exception) { throw YtError("YouTube sent something that isn't JSON", 502) }
        }
        throw YtError("YouTube is busy", 502)
    }

    // ---------------------------------------------------------------- the player chain
    private fun walled(d: JsonElement?): Boolean {
        val ps = d["playabilityStatus"]
        return ps["status"].str() == "LOGIN_REQUIRED" && !Regex("\\bage\\b", RegexOption.IGNORE_CASE).containsMatchIn(ps["reason"].str() ?: "")
    }
    private fun playable(d: JsonElement?) =
        d["playabilityStatus"]["status"].str() == "OK" && d["streamingData"]["adaptiveFormats"].arr().any { !it["url"].str().isNullOrEmpty() }

    private class Answer(val d: JsonElement, val client: String, val ua: String, val visitor: String?)

    /** the first player answer with plain stream URLs; all walled -> a new visitor identity, once */
    private suspend fun askPlayers(vid: String, use: Players): Answer {
        var firstRefusal: JsonElement? = null
        val refused = { reason: String -> json.parseToJsonElement("""{"playabilityStatus":{"status":"ERROR","reason":${JsonPrimitive(reason)}}}""") }
        val body = buildJsonObject { put("videoId", vid); put("contentCheckOk", true); put("racyCheckOk", true) }
        for (attempt in 0 until 2) {
            var allWalled = true
            for (p in use.players) {
                val who = visitorId()
                val d = try {
                    call("player", body, client = p.client, cid = p.cid, ua = p.ua, timeoutMs = 20_000)
                } catch (e: YtError) {
                    if (e.status == 404) throw e
                    if (firstRefusal == null) firstRefusal = refused(e.message ?: "")
                    allWalled = false
                    continue
                }
                if (playable(d)) return Answer(d, p.name, p.ua, who)
                if (!walled(d)) { allWalled = false; if (firstRefusal == null || walled(firstRefusal)) firstRefusal = d }
                else { if (firstRefusal == null) firstRefusal = d; onWall("${p.name} player: LOGIN_REQUIRED") }
            }
            if (!allWalled || attempt > 0 || !reroll()) break
        }
        val ps = firstRefusal["playabilityStatus"]
        throw YtError(ps["reason"].str()?.takeIf { it.isNotEmpty() } ?: ps["status"].str() ?: "YouTube gave no stream", if (walled(firstRefusal)) 503 else 404)
    }

    // video id -> the streams, kept until shortly before their URL expires
    private class Kept(val until: Long, val streams: Streams)
    private val streams = HashMap<String, Kept>()
    private val streamLock = Mutex()

    /**
     * where to fetch a song's audio from, cached until shortly before its URL expires. prefer: "opus" (WebM, the
     * default) or "aac" (MP4); one player answer serves both. fresh: ask again (the URL was refused).
     */
    suspend fun stream(vid: String, fresh: Boolean = false, prefer: String = "opus"): Stream {
        val both = streamLock.withLock {
            streams[vid]?.takeIf { !fresh && now() < it.until && it.streams.opus.visitor == visitor }?.streams ?: ask(vid).also { s ->
                val expire = Regex("[?&]expire=(\\d+)").find(s.opus.url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000) ?: (now() + 3600_000L)
                streams[vid] = Kept(minOf(expire - 10 * 60_000L, now() + 5 * 3600_000L), s)
                if (streams.size > 500) streams.entries.removeIf { now() > it.value.until }
                if (streams.size > 500) streams.keys.take(100).forEach(streams::remove)
            }
        }
        return (if (prefer == "aac") both.aac else both.opus) ?: both.opus
    }

    private suspend fun ask(vid: String): Streams {
        val t0 = now()
        var use = players
        val a = try {
            askPlayers(vid, use)
        } catch (e: YtError) {
            // perhaps YouTube has closed these clients: once more if the repository has others
            if (!renew(use)) throw e
            use = players
            askPlayers(vid, use)
        }
        val formats = a.d["streamingData"]["adaptiveFormats"].arr()
        val make = { f: JsonElement? ->
            f?.let {
                Stream(
                    it["url"].str()!!, it["mimeType"].str()!!.substringBefore(";"), it["contentLength"].num()!!.toLong(), it["itag"].num()!!.toInt(),
                    a.ua, a.client, a.d["videoDetails"]["title"].str() ?: "", a.d["videoDetails"]["lengthSeconds"].num()?.toInt() ?: 0, a.visitor,
                )
            }
        }
        val opus = make(pickAudio(formats, "opus", use)) ?: throw YtError("No audio for this video", 404)
        val aac = make(pickAudio(formats, "aac", use))
        log("player $vid ${a.client} itag ${opus.itag}/${aac?.itag} in ${now() - t0} ms")
        return Streams(opus, aac)
    }

    suspend fun forget(vid: String) { streamLock.withLock { streams.remove(vid) } }

    // ---------------------------------------------------------------- what the app asks for (the server's /api)
    suspend fun searchSongs(query: String): List<Song> =
        Music.searchSongs(call("search", buildJsonObject { put("query", query); put("params", SONGS) }, music = true))
    suspend fun searchCards(query: String): SearchCards = Music.searchCards(call("search", buildJsonObject { put("query", query) }, music = true))
    suspend fun suggestions(input: String): List<String> =
        Music.suggestions(call("music/get_search_suggestions", buildJsonObject { put("input", input) }, music = true))
    suspend fun collection(id: String): Collection {
        // a playlist id (PL…, OLAK…, RD…) is browsed as VL<id>
        val browseId = if (Regex("^(OLAK|PL|RD)").containsMatchIn(id)) "VL$id" else id
        return Music.collection(call("browse", buildJsonObject { put("browseId", browseId) }, music = true), id)
    }
    suspend fun artist(id: String): Artist = Music.artist(call("browse", buildJsonObject { put("browseId", id) }, music = true), id)
    /** YouTube Music's own radio for a song, or (list given) an artist's radio/shuffle as it is */
    suspend fun radio(vid: String = "", list: String = ""): List<Song> = Music.queue(call("next", buildJsonObject {
        if (vid.isNotEmpty()) put("videoId", vid)
        put("playlistId", list.ifEmpty { "RDAMVM$vid" })
    }, music = true))
}
