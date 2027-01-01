// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.weather

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class WeatherUnits(val label: String, val tempSymbol: String, val apiParam: String) {
    CELSIUS("Celsius", "°C", "celsius"),
    FAHRENHEIT("Fahrenheit", "°F", "fahrenheit"),
}

enum class WeatherWidgetStyle(val label: String) {
    COMPACT("Compact"),
    STANDARD("Standard"),
    LARGE("Large"),
}

enum class WeatherConditionKind {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    DRIZZLE,
    RAIN,
    SNOW,
    THUNDER,
}

data class WeatherCityResult(
    val name: String,
    val region: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
) {
    val displayLabel: String
        get() = listOf(name, region, country)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
}

data class WeatherSnapshot(
    val temperature: Double,
    val feelsLike: Double,
    val high: Double?,
    val low: Double?,
    val rainChancePercent: Int?,
    val weatherCode: Int,
    val isDay: Boolean,
    val units: WeatherUnits,
    val fetchedAtMs: Long,
    val locationKey: String,
    val cityLabel: String,
) {
    val conditionKind: WeatherConditionKind get() = HomepageWeatherProtocol.wmoKind(weatherCode)
    val conditionLabel: String get() = HomepageWeatherProtocol.wmoLabel(weatherCode)

    fun isFresh(nowMs: Long, expectedLocationKey: String, expectedUnits: WeatherUnits): Boolean =
        locationKey == expectedLocationKey &&
            units == expectedUnits &&
            fetchedAtMs > 0L &&
            nowMs >= fetchedAtMs &&
            (nowMs - fetchedAtMs) < HomepageWeatherProtocol.REFRESH_INTERVAL_MS

    fun toCacheJson(): String = JSONObject()
        .put("temp", temperature)
        .put("feels", feelsLike)
        .put("high", high ?: JSONObject.NULL)
        .put("low", low ?: JSONObject.NULL)
        .put("rain", rainChancePercent ?: JSONObject.NULL)
        .put("code", weatherCode)
        .put("isDay", isDay)
        .put("units", units.name)
        .put("fetchedAtMs", fetchedAtMs)
        .put("locationKey", locationKey)
        .put("cityLabel", cityLabel)
        .toString()
}

sealed class WeatherLoadState {
    data object Idle : WeatherLoadState()
    data object Loading : WeatherLoadState()
    data class Ready(val snapshot: WeatherSnapshot, val stale: Boolean = false) : WeatherLoadState()
    data object NeedsLocation : WeatherLoadState()
    data class Offline(val cached: WeatherSnapshot? = null) : WeatherLoadState()
    data class Error(val message: String, val cached: WeatherSnapshot? = null) : WeatherLoadState()
}

object HomepageWeatherProtocol {
    const val REFRESH_INTERVAL_MS: Long = 30L * 60L * 1000L
    const val ATTRIBUTION_TEXT: String = "Weather data by Open-Meteo.com (CC BY 4.0)"
    const val ATTRIBUTION_URL: String = "https://open-meteo.com/"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    /** Rounds coordinates to 2 decimal places (~1.1 km) to protect privacy. */
    fun roundApprox(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun locationKey(lat: Double, lon: Double): String =
        String.format(Locale.US, "%.2f,%.2f", roundApprox(lat), roundApprox(lon))

    fun forecastUrl(lat: Double, lon: Double, units: WeatherUnits): String {
        val rLat = String.format(Locale.US, "%.2f", roundApprox(lat))
        val rLon = String.format(Locale.US, "%.2f", roundApprox(lon))
        return "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$rLat&longitude=$rLon" +
            "&current=temperature_2m,apparent_temperature,is_day,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&forecast_days=1&timezone=auto&temperature_unit=${units.apiParam}"
    }

    fun geocodingUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
        return "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=6&language=en&format=json"
    }

    fun shouldFetch(
        enabled: Boolean,
        isPrivate: Boolean,
        lat: Double?,
        lon: Double?,
        units: WeatherUnits,
        cached: WeatherSnapshot?,
        nowMs: Long,
        forceRefresh: Boolean = false,
    ): Boolean {
        if (!enabled || isPrivate || lat == null || lon == null) return false
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return false
        val key = locationKey(lat, lon)
        if (cached != null && cached.isFresh(nowMs, key, units)) return false
        // Even on manual/retry taps, avoid hammering Open-Meteo if identical fresh data exists.
        return !forceRefresh || cached == null || !cached.isFresh(nowMs, key, units)
    }

    fun parseForecastJson(
        body: String,
        units: WeatherUnits,
        locationKey: String,
        cityLabel: String,
        nowMs: Long,
    ): WeatherSnapshot? = runCatching {
        val root = JSONObject(body)
        val current = root.getJSONObject("current")
        val temp = current.getDouble("temperature_2m")
        val feels = current.optDouble("apparent_temperature", temp)
        val isDay = current.optInt("is_day", 1) == 1
        val code = current.optInt("weather_code", 0)
        val daily = root.optJSONObject("daily")
        val high = daily?.optJSONArray("temperature_2m_max")?.takeIf { it.length() > 0 }?.optDouble(0)?.takeIf { !it.isNaN() }
        val low = daily?.optJSONArray("temperature_2m_min")?.takeIf { it.length() > 0 }?.optDouble(0)?.takeIf { !it.isNaN() }
        val rain = daily?.optJSONArray("precipitation_probability_max")?.takeIf { it.length() > 0 }?.let {
            if (it.isNull(0)) null else it.optInt(0).coerceIn(0, 100)
        }
        WeatherSnapshot(
            temperature = temp,
            feelsLike = feels,
            high = high,
            low = low,
            rainChancePercent = rain,
            weatherCode = code,
            isDay = isDay,
            units = units,
            fetchedAtMs = nowMs,
            locationKey = locationKey,
            cityLabel = cityLabel,
        )
    }.getOrNull()

    fun parseGeocodingJson(body: String): List<WeatherCityResult> = runCatching {
        val root = JSONObject(body)
        val arr = root.optJSONArray("results") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val lat = obj.optDouble("latitude", Double.NaN)
                val lon = obj.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                add(
                    WeatherCityResult(
                        name = name,
                        region = obj.optString("admin1").trim(),
                        country = obj.optString("country").trim(),
                        latitude = roundApprox(lat),
                        longitude = roundApprox(lon),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    fun parseCacheJson(raw: String?): WeatherSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val units = WeatherUnits.entries.firstOrNull { it.name == obj.optString("units") } ?: WeatherUnits.CELSIUS
            WeatherSnapshot(
                temperature = obj.getDouble("temp"),
                feelsLike = obj.optDouble("feels", obj.getDouble("temp")),
                high = if (obj.isNull("high")) null else obj.optDouble("high").takeIf { !it.isNaN() },
                low = if (obj.isNull("low")) null else obj.optDouble("low").takeIf { !it.isNaN() },
                rainChancePercent = if (obj.isNull("rain")) null else obj.optInt("rain").coerceIn(0, 100),
                weatherCode = obj.optInt("code", 0),
                isDay = obj.optBoolean("isDay", true),
                units = units,
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
                locationKey = obj.optString("locationKey", ""),
                cityLabel = obj.optString("cityLabel", ""),
            )
        }.getOrNull()
    }

    fun formatTemp(value: Double, includeUnit: Boolean = false, units: WeatherUnits = WeatherUnits.CELSIUS): String =
        if (includeUnit) "${value.roundToInt()}${units.tempSymbol}" else "${value.roundToInt()}°"

    fun wmoKind(code: Int): WeatherConditionKind = when (code) {
        0, 1 -> WeatherConditionKind.CLEAR
        2 -> WeatherConditionKind.PARTLY_CLOUDY
        3 -> WeatherConditionKind.CLOUDY
        45, 48 -> WeatherConditionKind.FOG
        51, 53, 55, 56, 57 -> WeatherConditionKind.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> WeatherConditionKind.RAIN
        71, 73, 75, 77, 85, 86 -> WeatherConditionKind.SNOW
        95, 96, 99 -> WeatherConditionKind.THUNDER
        else -> WeatherConditionKind.CLOUDY
    }

    fun wmoLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75 -> "Snow"
        77 -> "Snow grains"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm & hail"
        else -> "Cloudy"
    }

    internal fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "EtchedBrowser/1.0")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

class HomepageWeatherStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCached(): WeatherSnapshot? =
        HomepageWeatherProtocol.parseCacheJson(prefs.getString(KEY_CACHE, null))

    fun saveCached(snapshot: WeatherSnapshot) {
        prefs.edit().putString(KEY_CACHE, snapshot.toCacheJson()).apply()
    }

    fun clearCache() {
        prefs.edit().remove(KEY_CACHE).apply()
    }

    suspend fun searchCities(query: String): Result<List<WeatherCityResult>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext Result.success(emptyList())
        runCatching {
            val body = HomepageWeatherProtocol.httpGet(HomepageWeatherProtocol.geocodingUrl(clean))
            HomepageWeatherProtocol.parseGeocodingJson(body)
        }
    }

    suspend fun loadWeather(
        enabled: Boolean,
        isPrivate: Boolean,
        lat: Double?,
        lon: Double?,
        cityLabel: String,
        units: WeatherUnits,
        nowMs: Long = System.currentTimeMillis(),
        forceRefresh: Boolean = false,
    ): WeatherLoadState {
        if (!enabled || isPrivate) return WeatherLoadState.Idle
        if (lat == null || lon == null) return WeatherLoadState.NeedsLocation
        val cached = loadCached()
        val key = HomepageWeatherProtocol.locationKey(lat, lon)
        if (!HomepageWeatherProtocol.shouldFetch(enabled, isPrivate, lat, lon, units, cached, nowMs, forceRefresh)) {
            return if (cached != null) WeatherLoadState.Ready(cached) else WeatherLoadState.Idle
        }
        val validCached = cached?.takeIf { it.locationKey == key && it.units == units }
        return withContext(Dispatchers.IO) {
            try {
                val body = HomepageWeatherProtocol.httpGet(HomepageWeatherProtocol.forecastUrl(lat, lon, units))
                val parsed = HomepageWeatherProtocol.parseForecastJson(body, units, key, cityLabel, nowMs)
                if (parsed != null) {
                    saveCached(parsed)
                    WeatherLoadState.Ready(parsed)
                } else {
                    WeatherLoadState.Error("Couldn't read forecast", cached = validCached)
                }
            } catch (_: IOException) {
                WeatherLoadState.Offline(cached = validCached)
            } catch (_: Throwable) {
                WeatherLoadState.Error("Weather unavailable", cached = validCached)
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "etched_weather_cache"
        const val KEY_CACHE = "snapshot_json"
    }
}
