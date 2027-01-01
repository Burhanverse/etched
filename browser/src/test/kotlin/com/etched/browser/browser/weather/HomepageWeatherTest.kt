// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package com.etched.browser.browser.weather

import com.etched.browser.browser.BrowserSettings
import com.etched.browser.browser.sync.SyncSettingsPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomepageWeatherTest {

    @Test
    fun weatherIsOffByDefaultAndNeverFetchesWhenOffOrPrivate() {
        val defaults = BrowserSettings()
        assertFalse(defaults.homepageWeatherEnabled)
        assertNull(defaults.homepageWeatherLat)
        assertNull(defaults.homepageWeatherLon)

        assertFalse(
            HomepageWeatherProtocol.shouldFetch(
                enabled = false,
                isPrivate = false,
                lat = 51.51,
                lon = -0.13,
                units = WeatherUnits.CELSIUS,
                cached = null,
                nowMs = 1000L,
            ),
        )
        assertFalse(
            HomepageWeatherProtocol.shouldFetch(
                enabled = true,
                isPrivate = true,
                lat = 51.51,
                lon = -0.13,
                units = WeatherUnits.CELSIUS,
                cached = null,
                nowMs = 1000L,
            ),
        )
        assertFalse(
            HomepageWeatherProtocol.shouldFetch(
                enabled = true,
                isPrivate = false,
                lat = null,
                lon = null,
                units = WeatherUnits.CELSIUS,
                cached = null,
                nowMs = 1000L,
            ),
        )
    }

    @Test
    fun forecastParsingCacheRoundTripAndThirtyMinuteThrottle() {
        val raw = """
            {
              "current": {
                "temperature_2m": 18.4,
                "apparent_temperature": 17.2,
                "is_day": 1,
                "weather_code": 2
              },
              "daily": {
                "temperature_2m_max": [21.6],
                "temperature_2m_min": [12.1],
                "precipitation_probability_max": [35]
              }
            }
        """.trimIndent()
        val key = HomepageWeatherProtocol.locationKey(51.5074, -0.1278)
        assertEquals("51.51,-0.13", key)
        val snap = HomepageWeatherProtocol.parseForecastJson(raw, WeatherUnits.CELSIUS, key, "London", 1_000_000L)
        assertNotNull(snap)
        snap!!
        assertEquals(18.4, snap.temperature, 0.01)
        assertEquals(17.2, snap.feelsLike, 0.01)
        assertEquals(21.6, snap.high ?: 0.0, 0.01)
        assertEquals(12.1, snap.low ?: 0.0, 0.01)
        assertEquals(35, snap.rainChancePercent)
        assertEquals(WeatherConditionKind.PARTLY_CLOUDY, snap.conditionKind)
        assertEquals("Partly cloudy", snap.conditionLabel)

        val restored = HomepageWeatherProtocol.parseCacheJson(snap.toCacheJson())
        assertEquals(snap, restored)

        // Fresh at +29m -> no fetch
        assertFalse(
            HomepageWeatherProtocol.shouldFetch(
                enabled = true,
                isPrivate = false,
                lat = 51.5074,
                lon = -0.1278,
                units = WeatherUnits.CELSIUS,
                cached = snap,
                nowMs = 1_000_000L + 29 * 60_000L,
            ),
        )
        // Stale at +31m -> fetch
        assertTrue(
            HomepageWeatherProtocol.shouldFetch(
                enabled = true,
                isPrivate = false,
                lat = 51.5074,
                lon = -0.1278,
                units = WeatherUnits.CELSIUS,
                cached = snap,
                nowMs = 1_000_000L + 31 * 60_000L,
            ),
        )
        // Unit changed -> fetch immediately
        assertTrue(
            HomepageWeatherProtocol.shouldFetch(
                enabled = true,
                isPrivate = false,
                lat = 51.5074,
                lon = -0.1278,
                units = WeatherUnits.FAHRENHEIT,
                cached = snap,
                nowMs = 1_000_000L + 60_000L,
            ),
        )
    }

    @Test
    fun geocodingParsingAndBackupAllowlistValidation() {
        val raw = """
            {
              "results": [
                {"name": "Tokyo", "admin1": "Tokyo", "country": "Japan", "latitude": 35.6895, "longitude": 139.6917},
                {"name": "Bad", "latitude": 999.0, "longitude": 0.0}
              ]
            }
        """.trimIndent()
        val results = HomepageWeatherProtocol.parseGeocodingJson(raw)
        assertEquals(1, results.size)
        assertEquals("Tokyo, Japan", results[0].displayLabel)
        assertEquals(35.69, results[0].latitude, 0.001)
        assertEquals(139.69, results[0].longitude, 0.001)

        assertTrue(SyncSettingsPolicy.isAllowedKey("homepageWeatherEnabled"))
        assertTrue(SyncSettingsPolicy.isAllowedKey("homepageWeatherUnits"))
        assertTrue(SyncSettingsPolicy.isAllowedKey("homepageWeatherStyle"))
        assertTrue(SyncSettingsPolicy.validateValue("homepageWeatherLat", "51.51"))
        assertFalse(SyncSettingsPolicy.validateValue("homepageWeatherLat", "120.0"))
        assertTrue(SyncSettingsPolicy.validateValue("homepageWeatherLon", "-0.13"))
        assertFalse(SyncSettingsPolicy.validateValue("homepageWeatherLon", "-200.0"))
        assertTrue(SyncSettingsPolicy.validateValue("homepageWeatherUnits", "FAHRENHEIT"))
        assertTrue(SyncSettingsPolicy.validateValue("homepageWeatherStyle", "LARGE"))
    }
}
