package org.isoron.uhabits.core.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HealthConnectDataTypeTest {
    @Test
    fun testFromIdResolvesKnownIds() {
        assertEquals(HealthConnectDataType.STEPS, HealthConnectDataType.fromId("steps"))
        assertEquals(HealthConnectDataType.SLEEP_DURATION, HealthConnectDataType.fromId("sleep_duration"))
    }

    @Test
    fun testFromIdReturnsNullForUnknownOrMissingIds() {
        assertNull(HealthConnectDataType.fromId(null))
        assertNull(HealthConnectDataType.fromId(""))
        assertNull(HealthConnectDataType.fromId("heart_rate"))
    }

    @Test
    fun testIdsAreUniqueAndResolveBack() {
        val entries = HealthConnectDataType.entries
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        for (type in entries) assertEquals(type, HealthConnectDataType.fromId(type.id))
    }

    @Test
    fun testStoredIdsOfEarlierVersionsStayStable() {
        assertEquals("steps", HealthConnectDataType.STEPS.id)
        assertEquals("sleep_duration", HealthConnectDataType.SLEEP_DURATION.id)
    }

    @Test
    fun testEveryTypeHasUnitAndPositiveStepSize() {
        for (type in HealthConnectDataType.entries) {
            assertTrue(type.stepSize > 0, type.id)
            // Durations are shown as h:mm and have no unit text; every other type needs one
            assertEquals(type.isDuration, type.unit.isEmpty(), type.id)
        }
    }

    @Test
    fun testAggregations() {
        assertEquals(HealthConnectAggregation.SUM, HealthConnectDataType.DISTANCE.aggregation)
        assertEquals(HealthConnectAggregation.AVERAGE, HealthConnectDataType.HEART_RATE_AVG.aggregation)
        assertEquals(HealthConnectAggregation.LAST, HealthConnectDataType.WEIGHT.aggregation)
        assertEquals(HealthConnectAggregation.COUNT, HealthConnectDataType.EXERCISE_SESSIONS.aggregation)
    }
}
