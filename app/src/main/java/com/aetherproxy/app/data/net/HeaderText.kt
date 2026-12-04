package com.aetherproxy.app.data.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Turns the user's header text (`Name: Value` lines, or a JSON object) into a map. */
object HeaderText {
    fun parse(text: String): Map<String, String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyMap()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            if (obj is JsonObject) {
                return obj.mapNotNull { (key, value) ->
                    (value as? JsonPrimitive)?.contentOrNull?.let { key.trim() to it.trim() }
                }.filter { it.first.isNotEmpty() }.toMap()
            }
        }
        return trimmed.lines().mapNotNull { line ->
            val clean = line.trim()
            if (clean.isEmpty() || clean.startsWith("#")) return@mapNotNull null
            val index = clean.indexOf(':')
            if (index <= 0) return@mapNotNull null
            clean.substring(0, index).trim() to clean.substring(index + 1).trim()
        }.toMap()
    }
}
