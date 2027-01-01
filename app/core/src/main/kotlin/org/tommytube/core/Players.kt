// The values YouTube makes us change now and then: the clients we say we are, and which audio format we take. They
// are in players.json at the root of the repository, which the server's yt.js reads too. The app ships with a copy,
// and fetches the one on `main` (Yt.renew), so a change there needs no new APK.
package org.tommytube.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** (context.client, X-YouTube-Client-Name, User-Agent) */
data class PlayerClient(val client: Map<String, Any>, val cid: Int, val ua: String) {
    val name get() = client["clientName"] as String
}

data class Players(
    val browserUa: String, val web: Map<String, Any>, val remix: Map<String, Any>,
    /** tried in order */
    val players: List<PlayerClient>,
    /** the formats to take, best first */
    val opus: List<Int>, val aac: List<Int>,
) {
    companion object {
        /** raised when the file changes so that an older app can't read it; that app then keeps what it has */
        private const val FORMAT = 1

        /** the copy the app was built with */
        val bundled: Players by lazy {
            parse(Players::class.java.getResourceAsStream("/players.json")!!.use { it.readBytes().decodeToString() })
        }

        /** throws on anything that couldn't be used: what is fetched replaces values that work */
        fun parse(text: String): Players {
            val d = Json.parseToJsonElement(text)
            require(d["format"].num()?.toInt() == FORMAT) { "players.json: format ${d["format"]}" }
            return Players(
                header(d["browserUa"], "browserUa"), client(d["web"], "web"), client(d["remix"], "remix"),
                d["players"].arr().map {
                    PlayerClient(client(it["client"], "players"), requireNotNull(it["cid"].num()) { "players.json: cid" }.toInt(), header(it["ua"], "ua"))
                }.also { require(it.isNotEmpty()) { "players.json: no players" } },
                itags(d["itags"]["opus"]), itags(d["itags"]["aac"]),
            )
        }

        /** a text that goes in an HTTP header: OkHttp throws on anything but printable ASCII */
        private fun header(e: JsonElement?, what: String): String =
            e.str().orEmpty().also { s -> require(s.isNotBlank() && s.all { it in ' '..'~' }) { "players.json: $what" } }

        private fun client(e: JsonElement?, what: String): Map<String, Any> {
            header(e["clientName"], "$what clientName")
            header(e["clientVersion"], "$what clientVersion")
            return (e as JsonObject).mapValues { (k, v) ->
                val p = requireNotNull(v as? JsonPrimitive) { "players.json: $what $k" }
                if (p.isString) p.content else p.longOrNull ?: p.doubleOrNull ?: p.content
            }
        }

        private fun itags(e: JsonElement?): List<Int> =
            e.arr().mapNotNull { it.num()?.toInt() }.also { require(it.isNotEmpty()) { "players.json: itags" } }
    }
}
