package nl.thuis.app

/** Een kopje op het scherm, met zijn apps eronder. De namen staan in strings.xml. */
enum class Groep { FAVORIET, FILMS, TV, MUZIEK, SPELLETJES, KINDEREN, SPORT, NIEUWS, OVERIG }

/**
 * Welke apps staan op het scherm, en in welke volgorde?
 *
 * Een app die even weg is (verwijderd of net bezig met een update) blijft in de
 * volgorde staan. Komt hij terug, dan staat hij weer op zijn oude plek.
 */
data class Indeling(
    val volgorde: List<String> = emptyList(),
    val verborgen: Set<String> = emptySet(),
    /** Een app die hier niet in staat, hoort bij [Groep.OVERIG]. */
    val groepen: Map<String, Groep> = emptyMap(),
    /** De groepen van boven naar beneden. */
    val rangorde: List<Groep> = Groep.entries,
) {
    /** Nieuwe apps komen achteraan. */
    fun metNieuwe(aanwezig: List<String>): Indeling {
        val nieuw = aanwezig - volgorde.toSet()
        return if (nieuw.isEmpty()) this else copy(volgorde = volgorde + nieuw)
    }

    fun groep(app: String) = groepen[app] ?: Groep.OVERIG

    /** De groepen met apps erin, zoals ze onder elkaar staan. */
    fun blokken(aanwezig: Set<String>): List<Pair<Groep, List<String>>> {
        val perGroep = volgorde.filter { it in aanwezig && it !in verborgen }.groupBy(::groep)
        return rangorde.mapNotNull { groep -> perGroep[groep]?.let { groep to it } }
    }

    fun zichtbaar(aanwezig: Set<String>) = blokken(aanwezig).flatMap { it.second }

    fun zetIn(app: String, groep: Groep) =
        copy(groepen = if (groep == Groep.OVERIG) groepen - app else groepen + (app to groep))

    /** Schuift een groep één plek op, langs de groepen die je ook echt ziet. */
    fun verschuif(groep: Groep, stap: Int, gebruikt: List<Groep>): Indeling {
        val van = gebruikt.indexOf(groep)
        val naar = van + stap
        if (van < 0 || naar !in gebruikt.indices) return this
        val volgende = gebruikt.toMutableList().apply { add(naar, removeAt(van)) }.iterator()
        return copy(rangorde = rangorde.map { if (it in gebruikt) volgende.next() else it })
    }

    fun groepenTekst() = groepen.entries.joinToString(" ") { "${it.key}=${it.value.name}" }
    fun rangordeTekst() = rangorde.joinToString(" ") { it.name }

    fun verberg(app: String) = copy(verborgen = verborgen + app)

    /** Een teruggehaalde app komt achteraan. */
    fun toon(app: String) = copy(volgorde = volgorde - app + app, verborgen = verborgen - app)

    /** Zet de zichtbare apps in een nieuwe volgorde. Verborgen apps houden hun plek. */
    fun herschik(zichtbaar: List<String>): Indeling {
        val meedoen = zichtbaar.toSet()
        val volgende = zichtbaar.iterator()
        return copy(volgorde = volgorde.map { if (it in meedoen) volgende.next() else it })
    }

    companion object {
        private val PAKKET = Regex("[A-Za-z0-9_.]{1,255}")

        fun leesPakketten(tekst: String) = tekst.split(" ").filter { PAKKET.matches(it) }.distinct()

        /** Een onbekende groep telt niet mee. Die apps staan dan bij de andere apps. */
        fun leesGroepen(tekst: String): Map<String, Groep> = tekst.split(" ").mapNotNull { stuk ->
            val app = stuk.substringBefore("=")
            val groep = Groep.entries.find { it.name == stuk.substringAfter("=", "") }
            if (groep == null || groep == Groep.OVERIG || !PAKKET.matches(app)) null else app to groep
        }.toMap()

        /** Er mist nooit een groep, ook niet als er later een bijkomt. */
        fun leesRangorde(tekst: String): List<Groep> {
            val bekend = tekst.split(" ").mapNotNull { naam -> Groep.entries.find { it.name == naam } }.distinct()
            return bekend + (Groep.entries - bekend.toSet())
        }
    }
}

enum class Richting { LINKS, RECHTS, OP, NEER }

/** Rekent uit naar welk vakje een pijltje gaat. */
object Navigatie {
    /** Het pijltje omhoog ging van de bovenste rij af, naar de knoppen. */
    const val NAAR_BOVEN = -1

    /** Elke groep begint op een nieuwe rij. [groepen] is hoeveel vakken er in elke groep zitten. */
    fun rijen(kolommen: Int, groepen: List<Int>): List<IntRange> {
        var begin = 0
        return groepen.flatMap { aantal ->
            val eind = begin + aantal
            (begin until eind step kolommen).map { it until minOf(it + kolommen, eind) }.also { begin = eind }
        }
    }

    /** Bij verplaatsen blijft een app in zijn eigen groep. */
    fun stap(plek: Int, richting: Richting, kolommen: Int, groepen: List<Int>, verplaatsen: Boolean = false): Int {
        val rijen = rijen(kolommen, groepen)
        val rij = rijen.indexOfFirst { plek in it }
        if (rij < 0) return plek
        val kolom = plek - rijen[rij].first
        fun inRij(nummer: Int) = rijen.getOrNull(nummer)?.let { minOf(it.first + kolom, it.last) }
        val doel = when (richting) {
            // Bij verplaatsen mag een app ook naar de rij ernaast doorschuiven.
            Richting.LINKS -> if (kolom > 0 || verplaatsen) plek - 1 else plek
            Richting.RECHTS -> if (plek < rijen[rij].last || verplaatsen) plek + 1 else plek
            Richting.OP -> inRij(rij - 1) ?: if (verplaatsen) plek else return NAAR_BOVEN
            Richting.NEER -> inRij(rij + 1) ?: plek
        }
        return if (doel in 0 until groepen.sum() && (!verplaatsen || groepVan(doel, groepen) == groepVan(plek, groepen))) doel else plek
    }

    private fun groepVan(plek: Int, groepen: List<Int>): Int {
        var eind = 0
        return groepen.indexOfFirst { eind += it; plek < eind }
    }
}
