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
        val eigen = Uiterlijk(
            Tegels.KLEIN, Achtergrond.ZWART, namen = false, datum = false, uitleg = false, Ruimte.RUIM, Hoeken.ROND, Letters.GROOT,
        )
        assertEquals(eigen, Uiterlijk.uitTekst(eigen.naarTekst()))
        assertEquals(Uiterlijk(), Uiterlijk.uitTekst(""))
        assertEquals(Uiterlijk(Tegels.GROOT), Uiterlijk.uitTekst("GROOT,ROZE,misschien"))
        // Zo bewaarde versie 0.15 het. Die keuzes blijven staan.
        assertEquals(Uiterlijk(Tegels.GROOT, Achtergrond.BOS, datum = false), Uiterlijk.uitTekst("GROOT,BOS,true,false,true"))
    }

    @Test fun `reservekopie heen en terug`() {
        val kopie = Kopie(Indeling(listOf("a.b", "c.d"), setOf("c.d")), Uiterlijk(Tegels.GROOT, letters = Letters.HEEL_GROOT))
        assertEquals(kopie, Kopie.uitTekst(kopie.naarTekst()))
        assertEquals(kopie, Kopie.uitTekst(kopie.naarTekst().replace("\n", "\r\n")))
        val leeg = Kopie(Indeling(), Uiterlijk())
        assertEquals(leeg, Kopie.uitTekst(leeg.naarTekst()))
        listOf("", "zomaar tekst", "Thuis reservekopie 1", "<html>\n\n\n\n").forEach { assertNull(it, Kopie.uitTekst(it)) }
        assertEquals(listOf("a.b"), Kopie.uitTekst("Thuis reservekopie 1\n\na.b <script> a.b\n")?.indeling?.volgorde)
    }
}
