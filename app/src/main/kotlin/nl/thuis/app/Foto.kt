package nl.thuis.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import java.io.File
import java.io.IOException

/**
 * De foto achter de tegels. Altijd op de achtergrond gebruiken.
 *
 * Een foto is al donker gemaakt en precies zo groot als het scherm voor we hem bewaren.
 * Tekenen kost dan niet meer dan het kleurverloop. Hij neemt wel ongeveer 8 MB geheugen in.
 */
class Foto(private val context: Context) {
    private val eigen = File(context.filesDir, "achtergrond.jpg")

    val heeftEigen get() = eigen.exists()

    /** De foto of het verloop, klaar om neer te zetten. */
    fun laad(achtergrond: Achtergrond, breed: Int, hoog: Int): Bitmap =
        (if (achtergrond.isFoto) lees(achtergrond, breed, hoog) else null) ?: verloop(achtergrond, breed, hoog)

    private fun lees(achtergrond: Achtergrond, breed: Int, hoog: Int): Bitmap? = try {
        val bron = if (achtergrond == Achtergrond.EIGEN) ImageDecoder.createSource(eigen)
        else ImageDecoder.createSource(context.resources, achtergrond.foto)
        ImageDecoder.decodeBitmap(bron) { lezer, _, _ ->
            lezer.setTargetSize(breed, hoog)
            lezer.allocator = geheugen
        }
    } catch (e: IOException) {
        null // Weg of kapot. Dan nemen we het verloop.
    } catch (e: RuntimeException) {
        null
    }

    /**
     * Het kleurverloop als plaatje. Een plaatje neerzetten is lichter voor de Chromecast dan
     * het verloop elke keer uitrekenen. Een kwart van de beeldpunten is genoeg.
     */
    private fun verloop(achtergrond: Achtergrond, breed: Int, hoog: Int): Bitmap {
        val b = breed / 2
        val h = hoog / 2
        val beeld = Bitmap.createBitmap(b, h, Bitmap.Config.ARGB_8888)
        val kwast = Paint(Paint.DITHER_FLAG)
        val midden = Kleur.meng(achtergrond.onder, achtergrond.boven, .2f)
        kwast.shader = LinearGradient(
            0f, h.toFloat(), b.toFloat(), 0f,
            intArrayOf(achtergrond.onder, midden, achtergrond.boven), null, Shader.TileMode.CLAMP,
        )
        Canvas(beeld).drawPaint(kwast)
        if (geheugen != ImageDecoder.ALLOCATOR_HARDWARE) return beeld
        return beeld.copy(Bitmap.Config.HARDWARE, false) ?: beeld
    }

    /** Maakt van een foto van de telefoon een achtergrond. Geeft false als het geen goede foto is. */
    fun bewaar(nieuw: File, breed: Int, hoog: Int): Boolean = try {
        val beeld = ImageDecoder.decodeBitmap(ImageDecoder.createSource(nieuw)) { lezer, info, _ ->
            // Vul het hele scherm. Wat niet past, valt er aan de randen af.
            val schaal = maxOf(breed / info.size.width.toFloat(), hoog / info.size.height.toFloat())
            val b = Math.ceil(info.size.width * schaal.toDouble()).toInt().coerceAtLeast(breed)
            val h = Math.ceil(info.size.height * schaal.toDouble()).toInt().coerceAtLeast(hoog)
            lezer.setTargetSize(b, h)
            val x = (b - breed) / 2
            val y = (h - hoog) / 2
            lezer.crop = Rect(x, y, x + breed, y + hoog)
            lezer.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            lezer.isMutableRequired = true
        }
        Canvas(beeld).drawColor(sluier(beeld) shl 24)
        val tijdelijk = File(eigen.path + ".nieuw")
        tijdelijk.outputStream().use { beeld.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        beeld.recycle()
        tijdelijk.renameTo(eigen)
    } catch (e: IOException) {
        false
    } catch (e: RuntimeException) {
        false
    }

    /** Hoe lichter de foto, hoe donkerder de sluier. Zo blijven witte letters altijd leesbaar. */
    private fun sluier(beeld: Bitmap): Int {
        val licht = ArrayList<Int>()
        for (y in 0 until beeld.height step 20) for (x in 0 until beeld.width step 20) {
            val p = beeld.getPixel(x, y)
            licht += (Color.red(p) * 3 + Color.green(p) * 6 + Color.blue(p)) / 10
        }
        licht.sort()
        val bijnaLichtste = licht[licht.size * 9 / 10].coerceAtLeast(1)
        return (255 * (1 - LICHT / bijnaLichtste).coerceIn(.2f, .75f)).toInt()
    }

    companion object {
        private const val LICHT = 80f
        /** De foto staat alleen in het geheugen van de beeldchip, en dus niet dubbel. */
        var geheugen = ImageDecoder.ALLOCATOR_HARDWARE
    }
}
