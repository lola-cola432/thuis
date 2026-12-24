package nl.thuis.app

/**
 * Welke apps staan op het scherm, en in welke volgorde?
 *
 * Een app die even weg is (verwijderd of net bezig met een update) blijft in de
 * volgorde staan. Komt hij terug, dan staat hij weer op zijn oude plek.
 */
data class Indeling(
    val volgorde: List<String> = emptyList(),
    val verborgen: Set<String> = emptySet(),
) {
    /** Nieuwe apps komen achteraan. */
    fun metNieuwe(aanwezig: List<String>): Indeling {
        val nieuw = aanwezig - volgorde.toSet()
        return if (nieuw.isEmpty()) this else copy(volgorde = volgorde + nieuw)
    }

    fun zichtbaar(aanwezig: Set<String>) = volgorde.filter { it in aanwezig && it !in verborgen }

    fun verberg(app: String) = copy(verborgen = verborgen + app)

    /** Een teruggehaalde app komt achteraan. */
    fun toon(app: String) = Indeling(volgorde - app + app, verborgen - app)

    /** Zet de zichtbare apps in een nieuwe volgorde. Verborgen apps houden hun plek. */
    fun herschik(zichtbaar: List<String>): Indeling {
        val meedoen = zichtbaar.toSet()
        val volgende = zichtbaar.iterator()
        return copy(volgorde = volgorde.map { if (it in meedoen) volgende.next() else it })
    }
}

enum class Richting { LINKS, RECHTS, OP, NEER }

/** Rekent uit naar welk vakje een pijltje gaat. */
object Navigatie {
    /** Het pijltje omhoog ging van de bovenste rij af, naar de knoppen. */
    const val NAAR_BOVEN = -1

    fun stap(plek: Int, richting: Richting, kolommen: Int, aantal: Int, verplaatsen: Boolean = false): Int {
        val kolom = plek % kolommen
        val doel = when (richting) {
            // Bij verplaatsen mag een app ook naar de rij ernaast doorschuiven.
            Richting.LINKS -> if (kolom > 0 || verplaatsen) plek - 1 else plek
            Richting.RECHTS -> if (kolom < kolommen - 1 || verplaatsen) plek + 1 else plek
            Richting.OP -> when {
                plek >= kolommen -> plek - kolommen
                verplaatsen -> plek
                else -> return NAAR_BOVEN
            }
            Richting.NEER ->
                if (plek / kolommen < (aantal - 1) / kolommen) minOf(aantal - 1, plek + kolommen) else plek
        }
        return if (doel in 0 until aantal) doel else plek
    }
}
