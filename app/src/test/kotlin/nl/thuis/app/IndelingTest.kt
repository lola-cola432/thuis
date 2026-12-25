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
        Navigatie.stap(plek, r, 4, n, verplaatsen)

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

    @Test fun `alleen een geldig versiebestand telt`() {
        val getal = "a".repeat(64)
        assertEquals(Uitgave(12, 400, getal), Uitgave.lees("12 400 $getal\n"))
        listOf("", "12", "12 400 kort", "0 400 $getal", "12 -1 $getal", "12 99999999999 $getal", "<html> 1 $getal")
            .forEach { assertNull(it, Uitgave.lees(it)) }
    }

    @Test fun `uiterlijk bewaren en kapotte opslag`() {
        val eigen = Uiterlijk(Tegels.KLEIN, Achtergrond.ZWART, namen = false, datum = false, uitleg = false)
        assertEquals(eigen, Uiterlijk.uitTekst(eigen.naarTekst()))
        assertEquals(Uiterlijk(), Uiterlijk.uitTekst(""))
        assertEquals(Uiterlijk(Tegels.GROOT), Uiterlijk.uitTekst("GROOT,ROZE,misschien"))
    }

    @Test fun `zonder eigen foto sla je die over`() {
        val laatste = Uiterlijk(achtergrond = Achtergrond.STERREN)
        assertEquals(Achtergrond.PAARS, laatste.volgende(Keuze.ACHTERGROND).achtergrond)
        assertEquals(Achtergrond.EIGEN, laatste.volgende(Keuze.ACHTERGROND, heeftEigenFoto = true).achtergrond)
    }

    @Test fun `elke keuze komt weer bij het begin uit`() {
        Keuze.entries.forEach { keuze ->
            val rond = generateSequence(Uiterlijk()) { it.volgende(keuze) }.drop(1).take(9).toList()
            assertEquals(true, Uiterlijk() in rond)
        }
    }
}
