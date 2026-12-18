package ar.tdaar.tv

/** Clasifica una radio por su nombre: 1 = FM, 2 = AM, 3 = sin frecuencia (online). */
object Band {
    private val dec = Regex("""(?<![\d.])(\d{2,3})[.,](\d)(?!\d)""")
    private val int4 = Regex("""(?<![\d.,])(\d{3,4})(?![\d.,])""")
    private val amWord = Regex("""(?i)(?<![a-z])AM(?![a-z])""")
    private val fmWord = Regex("""(?i)(?<![a-z])FM(?![a-z])""")

    // Emisoras AM conocidas de CABA/GBA cuyo nombre no trae la frecuencia
    private val knownAm = listOf("mitre", "continental", "la red", "radio 10", "el mundo", "del plata", "libertad", "rivadavia", "belgrano", "splendid", "radio nacional am")

    fun of(name: String): Int {
        val low = name.lowercase()
        if (!dec.containsMatchIn(name) && !fmWord.containsMatchIn(name) && knownAm.any { low.contains(it) }) return 2
        dec.find(name)?.let {
            val f = (it.groupValues[1] + "." + it.groupValues[2]).toDouble()
            if (f in 87.5..108.0) return 1
        }
        val hasAm = amWord.containsMatchIn(name); val hasFm = fmWord.containsMatchIn(name)
        int4.find(name)?.let {
            val n = it.groupValues[1].toInt()
            if (hasAm && n in 530..1710) return 2
            if (hasFm && n in 87..108) return 1
            if (!hasFm && n in 530..1710) return 2
            if (n in 87..108) return 1
        }
        if (hasAm && !hasFm) return 2
        if (hasFm) return 1
        return 3
    }
}
