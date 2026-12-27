package com.nightly.app.data

import com.nightly.app.domain.GarminSleep
import com.nightly.app.domain.Restlessness
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

class GarminException(message: String, val keyRejected: Boolean = false) : Exception(message)

/**
 * Garmin Connect Personal API.
 *
 * Each person uses their own key. The key and the token made from it stay on this phone and are only
 * ever sent to Garmin.
 * Docs: https://developer.garmin.com/gc-developer-program/personal/personal-api
 */
class GarminClient(private val http: HttpClient) {
    private data class Token(val key: String, val value: String, val expiresAt: Instant)

    private val tokenLock = Mutex()
    private var token: Token? = null

    /** Throws [GarminException] if Garmin does not accept the key. */
    suspend fun checkKey(apiKey: String) {
        tokenLock.withLock { token = requestToken(apiKey) }
    }

    suspend fun sleep(apiKey: String, night: LocalDate): GarminSleep? {
        val body = getJson(apiKey, "/sleep-service/sleep/dailySleep", mapOf("date" to night.toString()))
        return (body as? JsonObject)?.let(GarminSleepParser::parse)
    }

    /** Garmin allows at most 31 days per request. */
    suspend fun sleep(apiKey: String, from: LocalDate, to: LocalDate): List<GarminSleep> {
        val body = getJson(
            apiKey,
            "/sleep-service/sleep/dailySleepSummariesByDate",
            mapOf("startDate" to from.toString(), "endDate" to to.toString()),
        )
        return (body as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(GarminSleepParser::parse) }
    }

    private suspend fun getJson(apiKey: String, path: String, query: Map<String, String>): JsonElement? {
        var response = call(accessToken(apiKey), path, query)
        if (response.status.value == 401) {
            // The token can end early, so try once more with a new one.
            tokenLock.withLock { token = null }
            response = call(accessToken(apiKey), path, query)
        }
        if (response.status.value == 204 || response.status.value == 404) return null
        response.requireSuccess()
        val text = response.bodyAsText()
        if (text.isBlank()) return null
        return try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            throw GarminException("Garmin sent an answer Nightly could not read")
        }
    }

    private suspend fun call(token: String, path: String, query: Map<String, String>) =
        http.get(BASE_URL + path) {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Accept, "application/json")
            query.forEach { (name, value) -> parameter(name, value) }
        }

    private suspend fun accessToken(apiKey: String): String = tokenLock.withLock {
        val current = token
        if (current != null && current.key == apiKey && current.expiresAt > Instant.now()) {
            current.value
        } else {
            requestToken(apiKey).also { token = it }.value
        }
    }

    private suspend fun requestToken(apiKey: String): Token {
        val response = http.post("$BASE_URL/personalapitoken-service/personal-api/personal-api-key/token") {
            header(HttpHeaders.Authorization, "ApiKey $apiKey")
        }
        response.requireSuccess()
        // Garmin answers with the bare token as text. The JSON form is accepted as well, in case that changes.
        val text = response.bodyAsText().trim()
        val value = runCatching { Json.parseToJsonElement(text) }.getOrNull().let { json ->
            when (json) {
                is JsonObject -> (json["access_token"] as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> json.contentOrNull
                else -> text
            }
        }
        if (value.isNullOrBlank()) throw GarminException("Garmin did not return an access token")
        // Tokens last 24 hours at most.
        return Token(apiKey, value, Instant.now().plusSeconds(23 * 3600))
    }

    private fun HttpResponse.requireSuccess() {
        if (status.isSuccess()) return
        throw when (status.value) {
            400, 401, 403 -> GarminException(
                "Garmin did not accept your key. It may have expired, so create a new one.",
                keyRejected = true,
            )
            429 -> GarminException("Garmin is limiting requests right now. Try again in a while.")
            else -> GarminException("Garmin is not responding properly (error ${status.value})")
        }
    }

    companion object {
        const val BASE_URL = "https://personal.connectapi.garmin.com"
        const val KEY_PAGE = "https://connect.garmin.com/app/settings/personalApiToken"
    }
}

/** Reads Garmin's DailySleepDTO. Every field is optional there, so nothing is assumed to exist. */
object GarminSleepParser {
    fun parse(json: JsonObject): GarminSleep? {
        val night = json.text("calendarDate")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        val asleep = json.int("sleepTimeSeconds")?.takeIf { it > 0 }
        val start = json.time("sleepStartTimestampGMT")
        val end = json.time("sleepEndTimestampGMT")
        if (night == null || asleep == null || start == null || end == null || end <= start) return null

        val scores = json["sleepScores"] as? JsonObject
        val local = json.time("sleepEndTimestampLocal")
        return GarminSleep(
            night = night,
            startedAt = start,
            endedAt = end,
            offset = offsetBetween(end, local),
            asleepSeconds = asleep,
            deepSeconds = json.int("deepSleepSeconds"),
            lightSeconds = json.int("lightSleepSeconds"),
            // Watches without REM detection report zero, which would read as "no REM sleep".
            remSeconds = json.int("remSleepSeconds").takeUnless { json.text("deviceRemCapable") == "false" },
            awakeSeconds = json.int("awakeSleepSeconds"),
            awakeCount = json.int("awakeCount"),
            score = (scores?.get("overall") as? JsonObject)?.int("value")?.takeIf { it in 1..100 },
            restlessness = when ((scores?.get("restlessness") as? JsonObject)?.text("qualifierKey")?.uppercase()) {
                "EXCELLENT", "GOOD" -> Restlessness.Calm
                "FAIR" -> Restlessness.Some
                "POOR" -> Restlessness.Restless
                else -> null
            },
            avgHeartRate = json.float("avgHeartRate")?.takeIf { it in 20f..250f },
            avgSpo2 = json.float("averageSpO2Value")?.takeIf { it in 50f..100f },
            avgRespiration = json.float("averageRespirationValue")?.takeIf { it in 1f..80f },
        )
    }

    private fun offsetBetween(utc: Instant, local: Instant?): ZoneOffset {
        val seconds = local?.let { it.epochSecond - utc.epochSecond }
        return if (seconds != null && seconds in -18 * 3600L..18 * 3600L) {
            ZoneOffset.ofTotalSeconds(seconds.toInt() / 60 * 60)
        } else {
            java.time.ZoneId.systemDefault().rules.getOffset(utc)
        }
    }

    private fun JsonObject.primitive(name: String) = this[name] as? JsonPrimitive
    private fun JsonObject.text(name: String) = primitive(name)?.contentOrNull
    private fun JsonObject.int(name: String) = primitive(name)?.doubleOrNull?.toInt()?.takeIf { it >= 0 }
    private fun JsonObject.float(name: String) = primitive(name)?.doubleOrNull?.toFloat()

    /** The schema calls these date-times "in ms", so both forms are read. */
    private fun JsonObject.time(name: String): Instant? {
        val value = primitive(name) ?: return null
        value.longOrNull?.let { return Instant.ofEpochMilli(it) }
        val text = value.contentOrNull?.replace(' ', 'T') ?: return null
        return runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC) }.getOrNull()
    }
}
