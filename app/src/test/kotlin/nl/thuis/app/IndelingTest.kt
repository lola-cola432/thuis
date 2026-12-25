package nl.thuis.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndelingTest {
    private val start = Indeling(listOf("a", "b", "c", "d"))

    @Test fun `nieuwe apps komen achteraan`() =
        assertEquals(listOf("a", "b", "c", "d", "e"), start.metNieuwe(listOf("e", "a")).volgorde)

    @Test fun `een verwijderde app houdt zijn plek voor als hij terugkomt`() {
        val later = start.metNieuwe(listOf("a", "c", "d"))
        assertEquals(listOf("a", "c", "d"), later.zichtbaar(setOf("a", "c", "d")))
        assertEquals(listOf("a", "b", "c", "d"), later.zichtbaar(setOf("a", "b", "c", "d")))
    }

    @Test fun `verbergen en terughalen`() {
        val weg = start.verberg("b")
        assertEquals(listOf("a", "c", "d"), weg.zichtbaar(setOf("a", "b", "c", "d")))
        assertEquals(listOf("a", "c", "d", "b"), weg.toon("b").zichtbaar(setOf("a", "b", "c", "d")))
    }

    @Test fun `verplaatsen laat verborgen apps staan`() {
        val nieuw = start.verberg("b").herschik(listOf("d", "a", "c"))
        assertEquals(listOf("d", "b", "a", "c"), nieuw.volgorde)
    }

    private fun stap(plek: Int, r: Richting, n: Int = 6, verplaatsen: Boolean = false) =
        Navigatie.stap(plek, r, 4, listOf(n), verplaatsen)

    @Test fun `pijltjes blijven binnen het rooster`() {
        assertEquals(0, stap(0, Richting.LINKS))
        assertEquals(3, stap(3, Richting.RECHTS))
        assertEquals(4, stap(4, Richting.LINKS))
        assertEquals(5, stap(5, Richting.RECHTS))
        assertEquals(5, stap(3, Richting.NEER)) // korte laatste rij: naar de laatste app
        assertEquals(5, stap(5, Richting.NEER))
        assertEquals(1, stap(5, Richting.OP))
        assertEquals(Navigatie.NAAR_BOVEN, stap(2, Richting.OP))
    }

    @Test fun `bij verplaatsen loop je door naar de volgende rij`() {
        assertEquals(4, stap(3, Richting.RECHTS, verplaatsen = true))
        assertEquals(3, stap(4, Richting.LINKS, verplaatsen = true))
        assertEquals(0, stap(0, Richting.LINKS, verplaatsen = true))
        assertEquals(5, stap(5, Richting.RECHTS, verplaatsen = true))
        assertEquals(2, stap(2, Richting.OP, verplaatsen = true))
    }

    @Test fun `pijltjes lopen van groep naar groep`() {
        // Twee groepen: 0 1 | 2 3 4 5 en daaronder 6
        val groepen = listOf(2, 5)
        fun stap(plek: Int, r: Richting, verplaatsen: Boolean = false) = Navigatie.stap(plek, r, 4, groepen, verplaatsen)
        assertEquals(1, stap(1, Richting.RECHTS))
        assertEquals(3, stap(1, Richting.NEER))
        assertEquals(1, stap(5, Richting.OP))
        assertEquals(6, stap(4, Richting.NEER))
        assertEquals(2, stap(2, Richting.LINKS))
        assertEquals(Navigatie.NAAR_BOVEN, stap(1, Richting.OP))
        // Bij verplaatsen blijft een app in zijn groep.
        assertEquals(1, stap(1, Richting.RECHTS, true))
        assertEquals(1, stap(1, Richting.NEER, true))
        assertEquals(2, stap(2, Richting.LINKS, true))
        assertEquals(3, stap(3, Richting.OP, true))
        assertEquals(6, stap(5, Richting.RECHTS, true))
    }

    @Test fun `groepen staan onder elkaar en schuiven langs elkaar`() {
        val alles = setOf("a", "b", "c", "d")
        val i = start.zetIn("c", Groep.MUZIEK).zetIn("b", Groep.FILMS)
        assertEquals(listOf("b", "c", "a", "d"), i.zichtbaar(alles))
        val gebruikt = i.blokken(alles).map { it.first }
        assertEquals(listOf(Groep.FILMS, Groep.MUZIEK, Groep.OVERIG), gebruikt)
        assertEquals(listOf("c", "b", "a", "d"), i.verschuif(Groep.MUZIEK, -1, gebruikt).zichtbaar(alles))
        assertEquals(i, i.verschuif(Groep.FILMS, -1, gebruikt))
        assertEquals(i, i.verschuif(Groep.SPORT, 1, gebruikt))
        assertEquals(listOf("b", "c", "a", "d"), i.verberg("c").toon("c").zichtbaar(alles))
        assertEquals(start.volgorde, i.zetIn("b", Groep.OVERIG).zetIn("c", Groep.OVERIG).zichtbaar(alles))
        assertEquals(i.groepen, Indeling.leesGroepen(i.groepenTekst() + " x=ROZE <b>=FILMS kapot"))
        assertEquals(Groep.entries.toSet(), Indeling.leesRangorde("MUZIEK ONZIN MUZIEK").toSet())
        assertEquals(Groep.MUZIEK, Indeling.leesRangorde("MUZIEK ONZIN").first())
    }

    @Test fun `alleen een geldig versiebestand telt`() {
        val getal = "a".repeat(64)
        assertEquals(Uitgave(12, 400, getal), Uitgave.lees("12 400 $getal\n"))
        listOf("", "12", "12 400 kort", "0 400 $getal", "12 -1 $getal", "12 99999999999 $getal", "<html> 1 $getal")
            .forEach { assertNull(it, Uitgave.lees(it)) }
    }

    @Test fun `uiterlijk bewaren en kapotte opslag`() {
        val eigen = Uiterlijk(
            Tegels.KLEIN, Achtergrond.ZWART, namen = false, datum = false, uitleg = false, Ruimte.RUIM, Hoeken.ROND, Letters.GROOT, Rust.LANG,
        )
        assertEquals(eigen, Uiterlijk.uitTekst(eigen.naarTekst()))
        assertEquals(Uiterlijk(), Uiterlijk.uitTekst(""))
        assertEquals(Uiterlijk(Tegels.GROOT), Uiterlijk.uitTekst("GROOT,ROZE,misschien"))
        // Zo bewaarde versie 0.15 het. Die keuzes blijven staan.
        assertEquals(Uiterlijk(Tegels.GROOT, Achtergrond.BOS, datum = false), Uiterlijk.uitTekst("GROOT,BOS,true,false,true"))
    }

    @Test fun `reservekopie heen en terug`() {
        val kopie = Kopie(Indeling(listOf("a.b", "c.d"), setOf("c.d"), mapOf("a.b" to Groep.MUZIEK), Groep.entries.reversed()), Uiterlijk(Tegels.GROOT, letters = Letters.HEEL_GROOT))
        assertEquals(kopie, Kopie.uitTekst(kopie.naarTekst()))
        assertEquals(kopie, Kopie.uitTekst(kopie.naarTekst().replace("\n", "\r\n")))
        val leeg = Kopie(Indeling(), Uiterlijk())
        assertEquals(leeg, Kopie.uitTekst(leeg.naarTekst()))
        listOf("", "zomaar tekst", "Thuis reservekopie 1", "<html>\n\n\n\n").forEach { assertNull(it, Kopie.uitTekst(it)) }
        assertEquals(listOf("a.b"), Kopie.uitTekst("Thuis reservekopie 1\n\na.b <script> a.b\n")?.indeling?.volgorde)
    }
}
