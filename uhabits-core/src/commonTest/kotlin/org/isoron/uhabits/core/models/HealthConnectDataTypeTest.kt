package org.isoron.uhabits.core.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
}
