package com.watchwatcher.app.data.specs

import kotlin.math.roundToInt

/**
 * Maps the free-form specification labels used by manufacturers ("Case diameter",
 * "Water-resistance", "Calibre", "Power reserve"...) to structured fields.
 */
object SpecNormalizer {

    fun normalize(specs: Map<String, String>): NormalizedSpecs {
        fun find(vararg keys: String, exclude: List<String> = emptyList()): String? =
            specs.entries.firstOrNull { (k, _) ->
                val key = k.lowercase()
                keys.any { key.contains(it) } && exclude.none { key.contains(it) }
            }?.value

        val diameterRaw = find("diameter", "case size", "case width", "dimension", "size", exclude = listOf("lug", "crown", "dial", "strap", "bracelet"))
        val thicknessRaw = find("thickness", "height", "case depth", exclude = listOf("lug"))
        val lugRaw = find("lug width", "between lugs", "strap width", "bracelet width", "lug size")
        val wrRaw = find("water resist", "water-resist", "waterproof", "water proof", "depth rating", "water")
        val reserveRaw = find("power reserve", "power-reserve", "autonomy", "reserve de marche")
        val freqRaw = find("frequency", "beat", "vibrations", "vph")
        val movementRaw = find("calibre", "caliber", "movement", "mechanism", exclude = listOf("type", "frequency"))
        val movementTypeRaw = find("movement type", "winding", "movement", "calibre type", "caliber type")
        val materialRaw = find("case material", "material", exclude = listOf("strap", "bracelet", "crystal", "dial", "bezel insert"))
        val crystalRaw = find("crystal", "glass")
        val dialRaw = find("dial colour", "dial color", "dial")
        val braceletRaw = find("bracelet", "strap")

        return NormalizedSpecs(
            caseDiameterMm = diameterRaw?.let(::parseMillimetres)?.takeIf { it in 15.0..70.0 },
            caseThicknessMm = thicknessRaw?.let(::parseMillimetres)?.takeIf { it in 3.0..30.0 },
            lugWidthMm = lugRaw?.let(::parseMillimetres)?.roundToInt()?.takeIf { it in 8..30 },
            caseMaterial = materialRaw?.take(80),
            dialColor = dialRaw?.take(60),
            crystal = crystalRaw?.take(80),
            waterResistanceM = wrRaw?.let(::parseWaterResistance),
            movement = movementRaw?.take(80),
            movementType = (movementTypeRaw ?: movementRaw)?.let(::parseMovementType),
            powerReserveHours = reserveRaw?.let(::parseHours),
            frequencyVph = freqRaw?.let(::parseFrequency),
            bracelet = braceletRaw?.take(80),
        )
    }

    private val number = Regex("(\\d+(?:[.,]\\d+)?)")

    /** "41 mm", "Ø 39,5mm", "1.65 in", "43 x 25.5 mm" -> first dimension in mm. */
    fun parseMillimetres(raw: String): Double? {
        val text = raw.lowercase()
        val match = number.find(text) ?: return null
        val value = match.value.replace(',', '.').toDoubleOrNull() ?: return null
        val isInches = Regex("\\d\\s*(in\\b|inch|\")").containsMatchIn(text) && !text.contains("mm")
        return if (isInches) (value * 25.4 * 10).roundToInt() / 10.0 else value
    }

    /** "300 m", "1,000 ft", "30 bar", "10 ATM", "100 metres / 330 feet" -> metres. */
    fun parseWaterResistance(raw: String): Int? {
        val text = raw.lowercase().replace(",", "")
        Regex("(\\d+(?:\\.\\d+)?)\\s*(m\\b|metre|meter|mtr)").find(text)?.let { return it.groupValues[1].toDouble().roundToInt() }
        Regex("(\\d+(?:\\.\\d+)?)\\s*(bar|atm)").find(text)?.let { return (it.groupValues[1].toDouble() * 10).roundToInt() }
        Regex("(\\d+(?:\\.\\d+)?)\\s*(ft|feet)").find(text)?.let { return (it.groupValues[1].toDouble() * 0.3048).roundToInt() }
        return Regex("^(\\d{2,5})$").find(text.trim())?.groupValues?.get(1)?.toIntOrNull()
    }

    /** "70 hours", "approx. 3 days", "72h" -> hours. */
    fun parseHours(raw: String): Int? {
        val text = raw.lowercase()
        Regex("(\\d+(?:[.,]\\d+)?)\\s*(h\\b|hr|hour|heure|std)").find(text)?.let {
            return it.groupValues[1].replace(',', '.').toDouble().roundToInt()
        }
        Regex("(\\d+(?:[.,]\\d+)?)\\s*(day|jour)").find(text)?.let {
            return (it.groupValues[1].replace(',', '.').toDouble() * 24).roundToInt()
        }
        return number.find(text)?.value?.replace(',', '.')?.toDoubleOrNull()?.roundToInt()?.takeIf { it in 20..2000 }
    }

    /** "28,800 vph", "4 Hz", "21'600 A/h" -> vibrations per hour. */
    fun parseFrequency(raw: String): Int? {
        val text = raw.lowercase().replace(",", "").replace("'", "").replace("’", "").replace(" ", "")
        Regex("(\\d+(?:\\.\\d+)?)hz").find(text)?.let { return (it.groupValues[1].toDouble() * 7200).roundToInt() }
        Regex("(\\d{4,6})").find(text)?.let { return it.groupValues[1].toInt().takeIf { v -> v in 14400..72000 } }
        return null
    }

    fun parseMovementType(raw: String): String? {
        val t = raw.lowercase()
        return when {
            "spring drive" in t -> "Spring Drive"
            "solar" in t || "eco-drive" in t || "eco drive" in t -> "Solar quartz"
            "kinetic" in t -> "Kinetic"
            "quartz" in t || "battery" in t -> "Quartz"
            "self-winding" in t || "self winding" in t || "automatic" in t || "selfwinding" in t || "auto" in t -> "Automatic"
            "manual" in t || "hand-wound" in t || "hand wound" in t || "hand-winding" in t || "handwinding" in t -> "Manual"
            "mechanical" in t -> "Mechanical"
            else -> null
        }
    }
}
