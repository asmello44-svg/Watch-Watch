package com.watchwatcher.app.data.specs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpecNormalizerTest {

    @Test
    fun millimetres() {
        assertEquals(41.0, SpecNormalizer.parseMillimetres("41 mm")!!, 0.001)
        assertEquals(39.5, SpecNormalizer.parseMillimetres("Ø 39,5mm")!!, 0.001)
        assertEquals(43.0, SpecNormalizer.parseMillimetres("43 x 25.5 mm")!!, 0.001)
        assertEquals(41.9, SpecNormalizer.parseMillimetres("1.65 in")!!, 0.001)
        assertNull(SpecNormalizer.parseMillimetres("n/a"))
    }

    @Test
    fun waterResistance() {
        assertEquals(300, SpecNormalizer.parseWaterResistance("300 m"))
        assertEquals(300, SpecNormalizer.parseWaterResistance("300m/1000ft"))
        assertEquals(100, SpecNormalizer.parseWaterResistance("10 bar (100 m)"))
        assertEquals(200, SpecNormalizer.parseWaterResistance("20 ATM"))
        assertEquals(305, SpecNormalizer.parseWaterResistance("1,000 ft"))
        assertEquals(100, SpecNormalizer.parseWaterResistance("100 metres / 330 feet"))
        assertEquals(50, SpecNormalizer.parseWaterResistance("50"))
    }

    @Test
    fun powerReserveAndFrequency() {
        assertEquals(70, SpecNormalizer.parseHours("70 hours"))
        assertEquals(72, SpecNormalizer.parseHours("approx. 3 days"))
        assertEquals(72, SpecNormalizer.parseHours("72h"))
        assertEquals(28800, SpecNormalizer.parseFrequency("28,800 vph"))
        assertEquals(28800, SpecNormalizer.parseFrequency("4 Hz"))
        assertEquals(21600, SpecNormalizer.parseFrequency("21'600 A/h"))
        assertEquals(36000, SpecNormalizer.parseFrequency("5 Hz"))
    }

    @Test
    fun movementTypes() {
        assertEquals("Automatic", SpecNormalizer.parseMovementType("Self-winding mechanical"))
        assertEquals("Manual", SpecNormalizer.parseMovementType("Hand-wound"))
        assertEquals("Spring Drive", SpecNormalizer.parseMovementType("Spring Drive 9RA2"))
        assertEquals("Solar quartz", SpecNormalizer.parseMovementType("Eco-Drive"))
        assertEquals("Quartz", SpecNormalizer.parseMovementType("Quartz (battery)"))
        assertNull(SpecNormalizer.parseMovementType("Calibre 3235"))
    }

    @Test
    fun `normalizes a manufacturer spec sheet`() {
        val specs = linkedMapOf(
            "Model case" to "Oyster, 41 mm, Oystersteel",
            "Diameter" to "41 mm",
            "Thickness" to "12.5 mm",
            "Lug width" to "21 mm",
            "Water resistance" to "Waterproof to 300 metres / 1,000 feet",
            "Calibre" to "3235, Manufacture Rolex",
            "Winding" to "Bidirectional self-winding via Perpetual rotor",
            "Power reserve" to "Approximately 70 hours",
            "Crystal" to "Scratch-resistant sapphire",
            "Bracelet" to "Oyster, flat three-piece links",
            "Dial" to "Black",
        )
        val n = SpecNormalizer.normalize(specs)
        assertEquals(41.0, n.caseDiameterMm!!, 0.001)
        assertEquals(12.5, n.caseThicknessMm!!, 0.001)
        assertEquals(21, n.lugWidthMm)
        assertEquals(300, n.waterResistanceM)
        assertEquals("3235, Manufacture Rolex", n.movement)
        assertEquals("Automatic", n.movementType)
        assertEquals(70, n.powerReserveHours)
        assertEquals("Scratch-resistant sapphire", n.crystal)
        assertEquals("Black", n.dialColor)
    }
}
