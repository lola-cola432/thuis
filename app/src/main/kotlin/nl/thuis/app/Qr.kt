package nl.thuis.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Maakt een QR-code van een kort adres. Altijd dezelfde maat (versie 3, niveau L):
 * 29 bij 29 blokjes, en daar passen 53 tekens in. Dat is genoeg voor een adres in huis,
 * en scheelt een hele bibliotheek.
 */
object Qr {
    const val MAAT = 29
    private const val DATA = 55
    private const val HERSTEL = 15

    /** Geeft per rij welke blokjes zwart zijn. */
    fun maak(tekst: String): Array<BooleanArray> {
        val data = codeer(tekst.toByteArray(Charsets.ISO_8859_1))
        val zwart = Array(MAAT) { BooleanArray(MAAT) }
        val vast = Array(MAAT) { BooleanArray(MAAT) }
        fun zet(x: Int, y: Int, aan: Boolean) {
            if (x in 0 until MAAT && y in 0 until MAAT) { zwart[y][x] = aan; vast[y][x] = true }
        }
        // De stippellijnen, de drie grote hoeken en het kleine vierkant.
        for (i in 0 until MAAT) { zet(6, i, i % 2 == 0); zet(i, 6, i % 2 == 0) }
        for ((mx, my) in listOf(3 to 3, MAAT - 4 to 3, 3 to MAAT - 4)) {
            for (dy in -4..4) for (dx in -4..4) zet(mx + dx, my + dy, afstand(dx, dy).let { it != 2 && it != 4 })
        }
        for (dy in -2..2) for (dx in -2..2) zet(22 + dx, 22 + dy, afstand(dx, dy) != 1)
        zetSoort(::zet)

        // De tekst loopt slingerend van rechtsonder naar links.
        var bit = 0
        var x = MAAT - 1
        var omhoog = true
        while (x > 0) {
            if (x == 6) x--
            for (stap in 0 until MAAT) {
                val y = if (omhoog) MAAT - 1 - stap else stap
                for (kolom in intArrayOf(x, x - 1)) {
                    if (vast[y][kolom]) continue
                    val aan = bit < data.size * 8 && data[bit / 8] shr (7 - bit % 8) and 1 == 1
                    zwart[y][kolom] = aan != ((kolom + y) % 2 == 0)
                    bit++
                }
            }
            omhoog = !omhoog
            x -= 2
        }
        return zwart
    }

    private fun afstand(dx: Int, dy: Int) = maxOf(Math.abs(dx), Math.abs(dy))

    /** Vertelt de camera welk niveau en welk patroon we gebruiken. Staat er twee keer in. */
    private fun zetSoort(zet: (Int, Int, Boolean) -> Unit) {
        val soort = 1 shl 3 // Niveau L, patroon 0.
        var rest = soort
        repeat(10) { rest = (rest shl 1) xor ((rest shr 9) * 0x537) }
        val bits = (soort shl 10 or rest) xor 0x5412
        fun bit(i: Int) = bits shr i and 1 == 1
        for (i in 0..5) zet(8, i, bit(i))
        zet(8, 7, bit(6)); zet(8, 8, bit(7)); zet(7, 8, bit(8))
        for (i in 9..14) zet(14 - i, 8, bit(i))
        for (i in 0..7) zet(MAAT - 1 - i, 8, bit(i))
        for (i in 8..14) zet(8, MAAT - 15 + i, bit(i))
        zet(8, MAAT - 8, true)
    }

    private fun codeer(tekst: ByteArray): IntArray {
        require(tekst.size <= DATA - 2) { "Te lang voor deze QR-code" }
        val uit = IntArray(DATA + HERSTEL)
        // Vier bits soort (0100), acht bits lengte, de tekst, en dan opvulling.
        uit[0] = 0x40 or (tekst.size shr 4)
        uit[1] = tekst.size and 15 shl 4
        tekst.forEachIndexed { i, b ->
            uit[i + 1] = uit[i + 1] or (b.toInt() and 0xFF shr 4)
            uit[i + 2] = b.toInt() and 15 shl 4
        }
        for (i in tekst.size + 2 until DATA) uit[i] = if ((i - tekst.size) % 2 == 0) 0xEC else 0x11
        herstel(uit).copyInto(uit, DATA)
        return uit
    }

    /** Extra getallen waarmee de camera foutjes kan herstellen (Reed-Solomon). */
    private fun herstel(data: IntArray): IntArray {
        val deler = IntArray(HERSTEL).also { it[HERSTEL - 1] = 1 }
        var macht = 1
        repeat(HERSTEL) {
            for (j in 0 until HERSTEL) {
                deler[j] = keer(deler[j], macht)
                if (j + 1 < HERSTEL) deler[j] = deler[j] xor deler[j + 1]
            }
            macht = keer(macht, 2)
        }
        val rest = IntArray(HERSTEL)
        for (i in 0 until DATA) {
            val factor = data[i] xor rest[0]
            rest.copyInto(rest, 0, 1)
            rest[HERSTEL - 1] = 0
            for (j in 0 until HERSTEL) rest[j] = rest[j] xor keer(deler[j], factor)
        }
        return rest
    }

    private fun keer(a: Int, b: Int): Int {
        var uit = 0
        for (i in 7 downTo 0) {
            uit = (uit shl 1) xor ((uit shr 7) * 0x11D)
            uit = uit xor ((b shr i and 1) * a)
        }
        return uit
    }
}

/** Tekent de QR-code, met de witte rand die een camera nodig heeft. */
class QrVak(context: Context, tekst: String) : View(context) {
    private val blokjes = Qr.maak(tekst)
    private val kwast = Paint().apply { color = Color.BLACK }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        val s = width / (Qr.MAAT + 2 * RAND)
        val begin = (width - s * Qr.MAAT) / 2
        for (y in 0 until Qr.MAAT) for (x in 0 until Qr.MAAT) if (blokjes[y][x]) {
            val l = (begin + x * s).toFloat()
            val b = (begin + y * s).toFloat()
            canvas.drawRect(l, b, l + s, b + s, kwast)
        }
    }

    private companion object { const val RAND = 4 }
}
