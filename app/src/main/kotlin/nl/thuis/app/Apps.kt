package nl.thuis.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.util.Locale

/** Eén app op de Chromecast. */
data class App(
    val pakket: String,
    val scherm: String,
    val naam: String,
    val voorTv: Boolean,
    /** Verandert als de app een update krijgt. Dan halen we naam en plaatje opnieuw op. */
    val stempel: Long,
    val kleur: Int = Kleur.NEUTRAAL,
) {
    fun openen(): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(if (voorTv) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName(pakket, scherm))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    fun naarRegel() = listOf(pakket, scherm, naam.replace(Regex("\\s+"), " "), voorTv, stempel, kleur).joinToString("\t")

    companion object {
        /** Geeft null bij een kapotte regel. Dan zoeken we de app gewoon opnieuw op. */
        fun uitRegel(regel: String): App? {
            val d = regel.split("\t")
            if (d.size != 6) return null
            return App(d[0], d[1], d[2], d[3].toBoolean(), d[4].toLongOrNull() ?: return null, d[5].toIntOrNull() ?: return null)
        }
    }
}

/** Zoekt op welke apps je kunt openen. Altijd op de achtergrond gebruiken. */
class AppZoeker(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    fun zoek(bekend: List<App>): List<App> {
        val vorige = bekend.associateBy { it.pakket }
        val gevonden = LinkedHashMap<String, App>()
        for (soort in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val voorTv = soort == Intent.CATEGORY_LEANBACK_LAUNCHER
            for (gevondenApp in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(soort), 0)) {
                val info = gevondenApp.activityInfo
                val pakket = info.packageName
                if (pakket == context.packageName || pakket in gevonden) continue
                // Onderdelen van het systeem zonder tv-scherm zijn geen echte apps.
                val vanSysteem = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                if (!voorTv && vanSysteem) continue
                gevonden[pakket] = lees(gevondenApp, voorTv, vorige[pakket]) ?: continue
            }
        }
        return gevonden.values.sortedBy { it.naam.lowercase(Locale.ROOT) }
    }

    private fun lees(gevonden: ResolveInfo, voorTv: Boolean, vorige: App?): App? = try {
        val info = gevonden.activityInfo
        val stempel = pm.getPackageInfo(info.packageName, 0).lastUpdateTime
        if (vorige != null && vorige.stempel == stempel && vorige.scherm == info.name) vorige
        else App(info.packageName, info.name, gevonden.loadLabel(pm).toString(), voorTv, stempel)
    } catch (e: PackageManager.NameNotFoundException) {
        null // Net verwijderd terwijl we keken.
    }

    /** Het plaatje van een app, precies zo groot als nodig. Null als de app er geen heeft. */
    fun plaatje(app: App, maat: Int): Bitmap? = try {
        val info = pm.getActivityInfo(ComponentName(app.pakket, app.scherm), 0)
        if (info.iconResource == 0) null
        else {
            val tekening = info.loadIcon(pm)
            val bitmap = Bitmap.createBitmap(maat, maat, Bitmap.Config.ARGB_8888)
            tekening.setBounds(0, 0, maat, maat)
            tekening.draw(Canvas(bitmap))
            bitmap
        }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (e: RuntimeException) {
        null // Een kapot plaatje van een andere app mag Thuis niet laten stoppen.
    }
}

/** Kiest een rustige tegelkleur die bij het plaatje past. Witte letters blijven altijd leesbaar. */
object Kleur {
    const val NEUTRAAL = 0xFF5A4650.toInt()
    private const val VAKJES = 12

    fun van(plaatje: Bitmap): Int {
        val pixels = IntArray(plaatje.width * plaatje.height)
        plaatje.getPixels(pixels, 0, plaatje.width, 0, 0, plaatje.width, plaatje.height)
        val gewicht = FloatArray(VAKJES)
        val tint = FloatArray(VAKJES)
        val hsv = FloatArray(3)
        var gekeken = 0
        for (i in pixels.indices step 7) {
            if (Color.alpha(pixels[i]) < 128) continue
            gekeken++
            Color.colorToHSV(pixels[i], hsv)
            val telt = hsv[1] * hsv[2]
            if (telt < 0.2f) continue
            val vakje = (hsv[0] / 360f * VAKJES).toInt().coerceIn(0, VAKJES - 1)
            gewicht[vakje] += telt
            tint[vakje] += hsv[0] * telt
        }
        val beste = gewicht.indices.maxByOrNull { gewicht[it] } ?: return NEUTRAAL
        if (gewicht[beste] < gekeken * 0.04f || gewicht[beste] == 0f) return NEUTRAAL
        return rustig(tint[beste] / gewicht[beste])
    }

    /** Maakt de kleur donkerder tot wit er goed op te lezen is. */
    fun rustig(tint: Float): Int {
        var licht = 0.62f
        while (licht > 0.2f) {
            val kleur = Color.HSVToColor(floatArrayOf(tint, 0.62f, licht))
            if (1.05f / (Color.luminance(kleur) + 0.05f) >= 6f) return kleur
            licht -= 0.02f
        }
        return NEUTRAAL
    }
}
