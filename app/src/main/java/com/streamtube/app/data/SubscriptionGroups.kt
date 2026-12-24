package com.streamtube.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The user's own groups of channels ("News", "Music"), by name. They are kept as text in the
 * settings, so a full backup carries them.
 */
object SubscriptionGroups {
    fun decode(text: String): Map<String, Set<String>> = runCatching {
        if (text.isBlank()) emptyMap()
        else Json.parseToJsonElement(text).jsonObject.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content }.toSet() }
    }.getOrDefault(emptyMap())

    fun encode(groups: Map<String, Set<String>>): String =
        JsonObject(groups.mapValues { (_, urls) -> JsonArray(urls.map(::JsonPrimitive)) }).toString()
}
