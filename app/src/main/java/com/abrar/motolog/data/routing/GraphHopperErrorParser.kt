package com.abrar.motolog.data.routing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal object GraphHopperErrorParser {

    fun extractErrorMessage(json: Json, body: String): String? {
        return try {
            val jsonElement = json.parseToJsonElement(body)
            val jsonObj = jsonElement as? JsonObject ?: return null
            jsonObj["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: (jsonObj["hints"] as? JsonArray)?.firstOrNull()?.let { firstHint ->
                    (firstHint as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                }
                ?: jsonObj["error"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: jsonObj["message"]?.toString()?.trim('\"')?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun isApiKeyError(statusCode: Int, message: String?): Boolean {
        if (statusCode == 401 || statusCode == 403) return true
        val lower = message?.lowercase() ?: return false
        return lower.contains("api key") ||
            lower.contains("api_key") ||
            lower.contains("authentication") ||
            lower.contains("unauthorized") ||
            lower.contains("pass an api key")
    }
}

