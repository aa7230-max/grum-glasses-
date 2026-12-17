package com.fersaiyan.cyanbridge.shared.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** HeyCyan glasses that advertise a model name instead of "HeyCyan" (shared classifier, Android and iOS). */
class HeyCyanModelNameTest {
    @Test
    fun modelNamesFromTheFieldAreHeyCyan() {
        listOf("M02S_CA12", "M02_3300", "A02S_1F3B", "CY 01_84CA", "M08T_E158", "M08T_A95F").forEach { name ->
            assertEquals(DeviceClass.HEY_CYAN, BleDeviceClassifier.guessDeviceClass(name), name)
        }
    }

    /** The owner's PEJE unit (Prism Pro app) advertises "M08T_E158": an AQC firmware M08T on the HeyCyan protocol. */
    @Test
    fun m08tUnitIsHeyCyanAndBonded() {
        assertTrue(BleDeviceClassifier.isHeyCyanModelName("M08T_E158"))
        assertTrue(BleDeviceClassifier.isBondedGlassesName("M08T_E158"))
    }

    @Test
    fun lookalikeNamesStayUnknown() {
        // M08 without the T, or a model number glued to other letters, is only a vendor-list hint.
        listOf("XM02S_1234", "M023_1234", "CY01 speaker", "XM08T_1234", "M08TE158").forEach { name ->
            assertEquals(DeviceClass.UNKNOWN, BleDeviceClassifier.guessDeviceClass(name), name)
        }
    }
}
