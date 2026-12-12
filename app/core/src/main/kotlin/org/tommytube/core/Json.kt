// YouTube's answers are deep JSON that changes shape; these read them by structure, never failing on a part
// that isn't there (music.js does the same with ?. and its all/first).
package org.tommytube.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)
fun JsonElement?.arr(): List<JsonElement> = this as? JsonArray ?: emptyList()
/** a JSON string's text, else null */
fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
/** a JSON number (or a string holding one), else null */
fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

/** every value stored under `key` anywhere below this, in document order (does not descend into matches) */
fun JsonElement?.all(key: String, out: MutableList<JsonElement> = mutableListOf()): MutableList<JsonElement> {
    when (this) {
        is JsonArray -> for (x in this) x.all(key, out)
        is JsonObject -> for ((k, v) in this) if (k == key) out.add(v) else v.all(key, out)
        else -> {}
    }
    return out
}
fun JsonElement?.first(key: String): JsonElement? = all(key).firstOrNull()
