package com.aurora.lsp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The mapping the community card uses to turn a product code into a phone name.
 *
 * <p>A wrong entry is worse than none: an unknown code falls back to the code itself, which is
 * honest, while a wrong label tells the reader the curve came from hardware it never came from.
 */
class ModelNamesTest {

    @Test
    fun xiaomi18SeriesIsRecognised() {
        assertEquals("18", ModelNames.friendly("M261DB/"))
        assertEquals("18 Pro", ModelNames.friendly("M154FF/madrid"))
        assertEquals("18 Pro Max", ModelNames.friendly("M610BB/"))
    }

    @Test
    fun seventeenSeriesStillResolves() {
        assertEquals("17 Pro", ModelNames.friendly("25098PN5AC/pandora"))
        assertEquals("17 Ultra", ModelNames.friendly("2512BPNDAC/nezha"))
        assertEquals("17 Pro Max", ModelNames.friendly("2509FPN0BC/popsicle"))
    }

    @Test
    fun unknownDeviceKeepsItsCode() {
        // The product code is the honest answer for anything not in the table.
        assertEquals("9999XX", ModelNames.friendly("9999XX/somewhere"))
    }
}