package com.fersaiyan.cyanbridge.shared.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The owner's SKY Fit AI Glasses A1 (model AG-A1, HeyCyan protocol) advertises its own name, not "HeyCyan". */
class SkyAgA1NameTest {
    @Test
    fun skyAgA1NamesAreHeyCyan() {
        listOf("SKY AG-A1", "AG-A1", "AG-A1_1A2B", "AGA1", "A1_1F3B", "SKY_AG-A1", "sky ag-a1 3F2C", "SKY-AG-A1").forEach { name ->
            assertEquals(DeviceClass.HEY_CYAN, BleDeviceClassifier.guessDeviceClass(name), name)
            assertTrue(BleDeviceClassifier.isSkyAgA1Name(name), name)
        }
    }

    @Test
    fun otherProductsStayOut() {
        listOf("Skyworth TV", "Skyworth", "Ray-Ban Meta 0176", "XM02S_1234", "A10_headset").forEach { name ->
            assertFalse(BleDeviceClassifier.isSkyAgA1Name(name), name)
        }
        assertEquals(DeviceClass.META_RAYBAN, BleDeviceClassifier.guessDeviceClass("Ray-Ban Meta 0176"))
        assertEquals(DeviceClass.UNKNOWN, BleDeviceClassifier.guessDeviceClass("Skyworth TV"))
    }

    @Test
    fun bondedPickerListsHeyCyanProtocolUnitsToo() {
        assertTrue(BleDeviceClassifier.isBondedGlassesName("SKY AG-A1"))
        assertTrue(BleDeviceClassifier.isBondedGlassesName("HeyCyan"))
        assertTrue(BleDeviceClassifier.isBondedGlassesName("M02S_CA12"))
        assertTrue(BleDeviceClassifier.isBondedGlassesName("M08T_E158"))
        assertFalse(BleDeviceClassifier.isBondedGlassesName("Skyworth TV"))
        assertFalse(BleDeviceClassifier.isBondedGlassesName(null))
    }
}
