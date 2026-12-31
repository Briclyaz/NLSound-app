package com.nlsound.app.core.telemetry

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AptabaseTelemetryClientTest {

    private val testEnvironment = AptabaseEnvironment(
        isDebug = false,
        osVersion = "15",
        localeProvider = { "ru-RU" },
        appVersion = "2.0.0",
        appBuildNumber = "200",
        deviceModel = "Pixel 9",
    )

    @Test
    fun resolveEndpoint_handlesCloudSelfHostedDevAndInvalidKeys() {
        assertEquals(
            "https://eu.aptabase.com/api/v0/events",
            AptabaseConfig.resolveEndpoint("A-EU-1234567890"),
        )
        assertEquals(
            "https://us.aptabase.com/api/v0/events",
            AptabaseConfig.resolveEndpoint("A-US-1234567890"),
        )
        assertEquals(
            "http://localhost:3000/api/v0/events",
            AptabaseConfig.resolveEndpoint("A-DEV-0000000000"),
        )
        assertEquals(
            "https://analytics.example.com/api/v0/events",
            AptabaseConfig.resolveEndpoint("A-SH-9988776655", "https://analytics.example.com/"),
        )
        assertNull(AptabaseConfig.resolveEndpoint("A-SH-9988776655", ""))
        assertNull(AptabaseConfig.resolveEndpoint("A-SH-9988776655", "ftp://analytics.example.com"))
        assertNull(AptabaseConfig.resolveEndpoint("INVALID-KEY"))
        assertNull(AptabaseConfig.resolveEndpoint(""))
    }

    @Test
    fun trackAndFlush_serializesOfficialAptabaseBatchPayload() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sentRequests = mutableListOf<Triple<String, String, String>>()
        val transport = AptabaseTransport { url, key, body ->
            sentRequests += Triple(url, key, body)
            true
        }
        val fixedClock = 1_750_000_000_000L
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig(
                appKey = "A-SH-1234567890",
                customHost = "https://metrics.nlsound.dev",
            ),
            environment = testEnvironment,
            transport = transport,
            initialEnabled = true,
            dispatcher = dispatcher,
            clockMs = { fixedClock },
            flushDebounceMs = 60_000L,
        )

        client.track(
            "tweaks_applied",
            mapOf(
                "success" to true,
                "change_count" to 4,
                "trigger" to "manual",
                "ignored_null" to null,
                "ignored_nan" to Double.NaN,
                "" to "blank_key",
            ),
        )
        client.flushSuspending()

        assertEquals(1, sentRequests.size)
        val (url, key, body) = sentRequests.single()
        assertEquals("https://metrics.nlsound.dev/api/v0/events", url)
        assertEquals("A-SH-1234567890", key)

        val arr = Json.parseToJsonElement(body).jsonArray
        assertEquals(1, arr.size)
        val event = arr[0].jsonObject
        assertEquals("tweaks_applied", event["eventName"]!!.jsonPrimitive.content)
        assertEquals("2025-06-15T15:06:40Z", event["timestamp"]!!.jsonPrimitive.content)
        assertTrue(event["sessionId"]!!.jsonPrimitive.content.startsWith("1750000000"))

        val sys = event["systemProps"]!!.jsonObject
        assertEquals("Android", sys["osName"]!!.jsonPrimitive.content)
        assertEquals("15", sys["osVersion"]!!.jsonPrimitive.content)
        assertEquals("2.0.0", sys["appVersion"]!!.jsonPrimitive.content)
        assertEquals("200", sys["appBuildNumber"]!!.jsonPrimitive.content)
        assertEquals("ru-RU", sys["locale"]!!.jsonPrimitive.content)
        assertFalse(sys["isDebug"]!!.jsonPrimitive.boolean)

        val props = event["props"]!!.jsonObject
        assertEquals(3, props.size)
        assertTrue(props["success"]!!.jsonPrimitive.boolean)
        assertEquals(4, props["change_count"]!!.jsonPrimitive.int)
        assertEquals("manual", props["trigger"]!!.jsonPrimitive.content)
    }

    @Test
    fun optOut_disablesTrackingAndClearsQueuedEvents() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var calls = 0
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-EU-1234567890"),
            environment = testEnvironment,
            transport = { _, _, _ ->
                calls++
                true
            },
            initialEnabled = true,
            dispatcher = dispatcher,
            flushDebounceMs = 60_000L,
        )

        client.track("app_started")
        client.setEnabled(false)
        client.track("screen_viewed", mapOf("screen" to "settings"))
        client.flushSuspending()

        assertEquals(0, calls)
    }

    @Test
    fun sessionId_rotatesAfterOneHourIdle() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var nowMs = 1_750_000_000_000L
        val payloads = mutableListOf<String>()
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-US-1234567890"),
            environment = testEnvironment,
            transport = { _, _, body ->
                payloads += body
                true
            },
            dispatcher = dispatcher,
            clockMs = { nowMs },
            flushDebounceMs = 60_000L,
        )

        client.track("event_1")
        nowMs += 10 * 60 * 1_000L
        client.track("event_2")
        nowMs += AptabaseTelemetryClient.SESSION_TIMEOUT_MS + 1_000L
        client.track("event_3")
        client.flushSuspending()

        val events = Json.parseToJsonElement(payloads.single()).jsonArray
        val s1 = events[0].jsonObject["sessionId"]!!.jsonPrimitive.content
        val s2 = events[1].jsonObject["sessionId"]!!.jsonPrimitive.content
        val s3 = events[2].jsonObject["sessionId"]!!.jsonPrimitive.content

        assertEquals(s1, s2)
        assertNotEquals(s1, s3)
    }

    @Test
    fun batching_splitsAtMax25AndRequeuesOnFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val deliveredCounts = mutableListOf<Int>()
        var failNext = true
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-EU-1234567890"),
            environment = testEnvironment,
            transport = { _, _, body ->
                if (failNext) {
                    failNext = false
                    false
                } else {
                    deliveredCounts += Json.parseToJsonElement(body).jsonArray.size
                    true
                }
            },
            dispatcher = dispatcher,
            flushDebounceMs = 60_000L,
        )

        repeat(30) { idx ->
            client.track("evt_$idx")
        }
        // First flush fails -> batch is preserved
        client.flushSuspending()
        assertTrue(deliveredCounts.isEmpty())

        // Second flush succeeds -> split into 25 + 5
        client.flushSuspending()
        assertEquals(listOf(25, 5), deliveredCounts)
    }

    @Test
    fun flushAndAwait_deliversQueuedEventImmediatelyBeforeShutdown() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val delivered = mutableListOf<String>()
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-EU-1234567890"),
            environment = testEnvironment,
            transport = { _, _, body ->
                delivered += body
                true
            },
            dispatcher = dispatcher,
            flushDebounceMs = 60_000L,
        )

        client.track("tweaks_applied", mapOf("success" to true))
        client.flushAndAwait(1_500L)

        assertEquals(1, delivered.size)
        val arr = Json.parseToJsonElement(delivered.single()).jsonArray
        assertEquals("tweaks_applied", arr[0].jsonObject["eventName"]!!.jsonPrimitive.content)
    }

    @Test
    fun buildPreviewJson_rendersFormattedPayloadWithoutSending() {
        var calls = 0
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-EU-1234567890"),
            environment = testEnvironment,
            transport = { _, _, _ ->
                calls++
                true
            },
            initialEnabled = false,
            clockMs = { 1_750_000_000_000L },
        )

        val preview = client.buildPreviewJson(
            "environment_bootstrapped",
            mapOf("codename" to "kalama", "has_dolby" to true),
        )
        assertEquals(0, calls)
        val obj = Json.parseToJsonElement(preview).jsonObject
        assertEquals("environment_bootstrapped", obj["eventName"]!!.jsonPrimitive.content)
        assertEquals("<anonymous-1h-session>", obj["sessionId"]!!.jsonPrimitive.content)
        val props = obj["props"]!!.jsonObject
        assertEquals("kalama", props["codename"]!!.jsonPrimitive.content)
        assertTrue(props["has_dolby"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun telemetrySanitizer_stripsFilePathsAndLongHashes() {
        val raw = "Failed reading /storage/emulated/0/Download/secret.acdb and /odm/etc/dolby/dax-default.xml\nsha=0123456789abcdef0123456789abcdef"
        val clean = TelemetrySanitizer.sanitizeErrorMessage(raw)!!
        assertFalse(clean.contains("/storage/"))
        assertFalse(clean.contains("/odm/"))
        assertFalse(clean.contains("0123456789abcdef"))
        assertTrue(clean.contains("<path>"))
        assertTrue(clean.contains("<hash>"))
        assertFalse(clean.contains("\n"))
    }

    @Test
    fun crashReporter_persistsAndDispatchesOnceWhenEnabledOrPurgesWhenDisabled() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val delivered = mutableListOf<String>()
        val client = AptabaseTelemetryClient(
            config = AptabaseConfig("A-EU-1234567890"),
            environment = testEnvironment,
            transport = { _, _, body ->
                delivered += body
                true
            },
            initialEnabled = true,
            dispatcher = dispatcher,
            flushDebounceMs = 60_000L,
        )

        val tempDir = kotlin.io.path.createTempDirectory("nlsound_crash_test_").toFile()
        try {
            TelemetryCrashReporter.recordScreen("acdb_tuner")
            val cause = IllegalStateException("Bad file /data/adb/modules/nlsound_engine/x")
            val wrapper = RuntimeException("Outer failure", cause)
            TelemetryCrashReporter.writePendingCrash(
                filesDir = tempDir,
                throwable = wrapper,
                threadName = "main",
                appVersion = "2.0.0",
                appBuildNumber = "200",
            )

            assertTrue(TelemetryCrashReporter.dispatchPendingCrashIfAny(tempDir, client))
            assertFalse(TelemetryCrashReporter.dispatchPendingCrashIfAny(tempDir, client))
            client.flushSuspending()

            assertEquals(1, delivered.size)
            val event = Json.parseToJsonElement(delivered.single()).jsonArray[0].jsonObject
            assertEquals("app_crashed", event["eventName"]!!.jsonPrimitive.content)
            val props = event["props"]!!.jsonObject
            assertEquals("java.lang.RuntimeException", props["exception_type"]!!.jsonPrimitive.content)
            assertEquals("java.lang.IllegalStateException", props["cause_type"]!!.jsonPrimitive.content)
            assertEquals("acdb_tuner", props["screen"]!!.jsonPrimitive.content)
            assertFalse(props["message"]!!.jsonPrimitive.content.contains("/data/adb"))

            // When opted out, pending crash is deleted without sending
            client.setEnabled(false)
            TelemetryCrashReporter.writePendingCrash(tempDir, cause, "worker", "2.0.0", "200")
            assertFalse(TelemetryCrashReporter.dispatchPendingCrashIfAny(tempDir, client))
            assertFalse(java.io.File(tempDir, TelemetryCrashReporter.PENDING_CRASH_FILE_NAME).exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
