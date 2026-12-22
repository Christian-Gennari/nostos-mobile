package page.nostos.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DeviceNameProviderTest {
    @Test
    fun prefersTheNameGivenInSystemSettings() {
        assertEquals(
            "Anna's phone",
            resolveDeviceName(
                preferredName = "Anna's phone",
                manufacturer = "Google",
                model = "Pixel 9",
                rawIds = listOf("tokay", "Pixel 9"),
            ),
        )
    }

    @Test
    fun usesMakerPlusModelWhenNoNameWasGiven() {
        assertEquals(
            "Google Pixel 9",
            resolveDeviceName(
                preferredName = null,
                manufacturer = "Google",
                model = "Pixel 9",
                rawIds = listOf("tokay", "emu64x"),
            ),
        )
        assertEquals(
            "Samsung Galaxy S24",
            resolveDeviceName(
                preferredName = "   ",
                manufacturer = "samsung",
                model = "Galaxy S24",
                rawIds = emptyList(),
            ),
        )
        assertEquals(
            "Google Pixel 9",
            resolveDeviceName(
                preferredName = null,
                manufacturer = "Google",
                model = "Google Pixel 9",
                rawIds = emptyList(),
            ),
        )
    }

    @Test
    fun neverUsesARawProductIdWhenAReadableNameExists() {
        assertEquals(
            "Google Pixel 9",
            resolveDeviceName(
                preferredName = "sdk_gphone64_x86_64",
                manufacturer = "Google",
                model = "Pixel 9",
                rawIds = listOf("sdk_gphone64_x86_64", "emu64xa"),
            ),
        )
        val emulator =
            resolveDeviceName(
                preferredName = "sdk_gphone64_x86_64",
                manufacturer = "Google",
                model = "sdk_gphone64_x86_64",
                rawIds = listOf("sdk_gphone64_x86_64", "emu64xa"),
            )
        assertEquals("Android phone", emulator)
        assertFalse(emulator.contains("sdk_gphone"))
        // A raw product token is never shown even when it matches the model.
        assertEquals(
            "Android phone",
            resolveDeviceName(
                preferredName = null,
                manufacturer = "unknown",
                model = "tokay",
                rawIds = listOf("tokay"),
            ),
        )
    }
}
