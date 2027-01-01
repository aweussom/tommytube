package org.tommytube.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YtTest {
    private fun f(itag: Int, extra: String = ""): JsonElement = Json.parseToJsonElement(
        """{"itag":$itag,"url":"u$itag","mimeType":"${if (itag == 140) "audio/mp4" else "audio/webm"}; codecs=x","contentLength":"100"$extra}""")

    @Test fun `pickAudio - Opus first, AAC on request, no dubs, no DRC`() {
        val formats = listOf(Json.parseToJsonElement("""{"itag":137,"url":"v","mimeType":"video/mp4","contentLength":"9"}"""),
            f(140), f(251, ""","isDrc":true"""), f(251), f(250))
        assertEquals(251, Yt.pickAudio(formats)["itag"].num()?.toInt())
        assertNull(Yt.pickAudio(formats)["isDrc"])
        assertEquals(140, Yt.pickAudio(formats, "aac")["itag"].num()?.toInt())
        val dubbed = listOf(f(251, ""","audioTrack":{"audioIsDefault":false}"""), f(140, ""","audioTrack":{"audioIsDefault":true}"""))
        assertEquals(140, Yt.pickAudio(dubbed)["itag"].num()?.toInt())
        assertNull(Yt.pickAudio(emptyList()))
    }

    /** answers by endpoint and client name; records what was asked */
    private class Fake(val answer: (endpoint: String, client: String, visitor: String?) -> Http.Response) : Http {
        val asked = mutableListOf<String>()
        override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): Http.Response {
            val endpoint = url.substringAfter("/youtubei/v1/").substringBefore("?")
            val c = Json.parseToJsonElement(body)["context"]["client"]
            val client = c["clientName"].str()!!
            asked.add("$endpoint:$client")
            // the visitor identity goes in both the context and the header, or in neither
            assertEquals(c["visitorData"].str(), headers["X-Goog-Visitor-Id"])
            return answer(endpoint, client, headers["X-Goog-Visitor-Id"])
        }
    }
    private val ok = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"T","lengthSeconds":"226"},"streamingData":{"adaptiveFormats":[
        {"itag":251,"url":"https://x.googlevideo.com/v?expire=4102444800&ip=1.2.3.4","mimeType":"audio/webm; codecs=\"opus\"","contentLength":"3776511"},
        {"itag":140,"url":"https://x.googlevideo.com/a?expire=4102444800","mimeType":"audio/mp4; codecs=\"mp4a\"","contentLength":"3650000"}]}}"""
    private val wall = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}"""
    private fun visitor(n: Int) = Http.Response(200, """{"responseContext":{"visitorData":"V$n"}}""")

    @Test fun `stream - a visitor identity first, then the first player that answers, kept for the next ask`() = runTest {
        val kept = mutableListOf<String>()
        val http = Fake { e, c, v ->
            if (e == "visitor_id") visitor(1)
            else { assertEquals("V1", v); Http.Response(200, if (c == "VISIONOS") wall.replace("LOGIN_REQUIRED", "UNPLAYABLE") else ok) }
        }
        val yt = Yt(http, onVisitor = kept::add)
        val s = yt.stream("HzdD8kbDzZA")
        assertEquals(listOf("visitor_id:WEB", "player:VISIONOS", "player:IOS_PRODUCER"), http.asked)
        assertEquals(listOf("V1"), kept)
        assertEquals("IOS_PRODUCER", s.client)
        assertEquals("audio/webm", s.mime)
        assertEquals(3776511L, s.size)
        assertEquals(226, s.len)
        assertEquals("audio/mp4", yt.stream("HzdD8kbDzZA", prefer = "aac").mime)
        assertEquals(3, http.asked.size, "the second ask came from the cache")
        yt.stream("HzdD8kbDzZA", fresh = true)
        assertEquals(5, http.asked.size, "fresh asks again")
    }

    @Test fun `stream - every player walled - one new identity, then 503 and the wall reported`() = runTest {
        var n = 0
        val walls = mutableListOf<String>()
        val http = Fake { e, _, _ -> if (e == "visitor_id") visitor(++n) else Http.Response(200, wall) }
        val yt = Yt(http, visitor = "V0", onWall = walls::add)
        val e = assertFailsWith<YtError> { yt.stream("HzdD8kbDzZA") }
        assertEquals(503, e.status)
        assertTrue("not a bot" in e.message!!)
        assertEquals(1, n, "one new identity")
        assertEquals(4, http.asked.count { it.startsWith("player:") }, "the chain twice")
        assertEquals(4, walls.size)
    }

    @Test fun `refused - an identity that never delivered is replaced, one that has only after two songs`() = runTest {
        var n = 0
        val http = Fake { e, _, _ -> if (e == "visitor_id") visitor(++n) else Http.Response(200, ok) }
        val yt = Yt(http)
        val a = yt.stream("a")
        assertEquals("V1", a.visitor)
        assertTrue(yt.refused("a", a), "never delivered: replaced at once")
        assertTrue(yt.refused("b", a), "replaced already, for the other song")
        assertEquals(2, n)
        val b = yt.stream("a")
        assertEquals("V2", b.visitor, "the old identity's URL isn't used again")
        yt.delivered(b)
        assertFalse(yt.refused("x", b))
        assertFalse(yt.refused("x", b), "the same song again says nothing new")
        yt.delivered(b)
        assertFalse(yt.refused("y", b), "a delivery in between: counted afresh")
        assertTrue(yt.refused("z", b))
        assertEquals(3, n)
        assertFalse(yt.refused("a", yt.stream("a")), "two new identities in six hours, no more")
        assertEquals(3, n)
    }

    private fun table(client: String) = """{"format":1,"browserUa":"B","web":{"clientName":"WEB","clientVersion":"1"},"remix":{"clientName":"WEB_REMIX","clientVersion":"1"},
        "players":[{"client":{"clientName":"$client","clientVersion":"2","androidSdkVersion":34},"cid":5,"ua":"U"}],"itags":{"opus":[251],"aac":[140]}}"""

    @Test fun `players - when every client fails, newer ones from the repository are tried, and kept`() = runTest {
        var t = 0L
        var fetches = 0
        var repository: String? = null
        val kept = mutableListOf<String>()
        val http = Fake { _, c, _ -> Http.Response(200, if (c == "NEW") ok else wall.replace("LOGIN_REQUIRED", "UNPLAYABLE")) }
        val yt = Yt(http, visitor = "V0", fetchPlayers = { fetches++; repository }, onPlayers = kept::add, now = { t })
        assertFailsWith<YtError> { yt.stream("a") }
        repository = table("NEW")
        assertEquals("NEW", yt.stream("a").client, "no answer from the repository last time: asked again at once")
        assertEquals(listOf(table("NEW")), kept)
        assertTrue(yt.renew(Players.bundled), "another song that failed with the old ones")
        assertEquals(2, fetches)
        assertFalse(yt.renew(yt.players), "asked just now")
        assertEquals(2, fetches)
        t += 11 * 60_000L
        assertFalse(yt.renew(yt.players), "asked again, and nothing new")
        assertEquals(3, fetches)
    }

    @Test fun `players - a fetched file that can't be used changes nothing`() = runTest {
        val good = table("NEW")
        assertEquals(34L, Players.parse(good).players[0].client["androidSdkVersion"])
        val bad = listOf("", "404: Not Found", "{}", good.replace("\"format\":1", "\"format\":2"), good.replace("\"cid\":5,", ""), good.replace("\"U\"", "\"Ü\""),
            good.replace("\"clientVersion\":\"2\",", ""), good.replace("[251]", "[]"), good.replace(Regex("\"players\":\\[.*\\],\"itags\""), "\"players\":[],\"itags\""))
        for (b in bad) {
            assertTrue(b != good)
            val yt = Yt(Fake { _, _, _ -> Http.Response(200, ok) }, visitor = "V0", fetchPlayers = { b }, onPlayers = { error("kept $b") })
            assertFalse(yt.renew(yt.players), b)
            assertEquals(Players.bundled, yt.players)
        }
    }

    @Test fun `call - 404 is not found, and a search is parsed`() = runTest {
        val http = Fake { e, c, _ ->
            when (e) {
                "browse" -> Http.Response(404, "")
                else -> { assertEquals("WEB_REMIX", c); Http.Response(200, "{}") }
            }
        }
        val yt = Yt(http, visitor = "V0")
        assertEquals(404, assertFailsWith<YtError> { yt.call("browse", JsonObject(emptyMap()), music = true) }.status)
        assertEquals(emptyList(), yt.searchSongs("x"))
    }
}
