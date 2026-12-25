package nl.thuis.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Wat er op GitHub klaarstaat: het nummer, de grootte en een controlegetal van het bestand. */
data class Uitgave(val nummer: Long, val grootte: Long, val controle: String) {
    companion object {
        private const val MAX = 30L * 1024 * 1024

        /** Leest versie.txt: "12 345678 9f86d0…". Geeft null als er iets niet klopt. */
        fun lees(tekst: String): Uitgave? {
            val d = tekst.trim().split(" ")
            if (d.size != 3 || !Regex("[0-9a-f]{64}").matches(d[2])) return null
            val nummer = d[0].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val grootte = d[1].toLongOrNull()?.takeIf { it in 1..MAX } ?: return null
            return Uitgave(nummer, grootte, d[2])
        }
    }
}

/**
 * De knop Bijwerken.
 *
 * GitHub bouwt elke verbetering en zet hem bij Releases. Thuis kijkt daar welk nummer
 * het nieuwst is. Android installeert alleen een update met dezelfde sleutel. Je
 * indeling blijft bewaard.
 */
class Bijwerker(private val context: Context) {
    class GeenUitgave : IOException()
    class Kapot : IOException()

    private val basis = "https://github.com/${BuildConfig.GITHUB}/releases"

    /** Vraagt op wat de nieuwste versie is. Alleen op de achtergrond gebruiken. */
    fun nieuwste(): Uitgave = open("$basis/latest/download/versie.txt") { verbinding ->
        val tekst = verbinding.inputStream.use { bron ->
            val buffer = ByteArray(200)
            var vol = 0
            while (vol < buffer.size) {
                val n = bron.read(buffer, vol, buffer.size - vol)
                if (n < 0) break
                vol += n
            }
            String(buffer, 0, vol, Charsets.US_ASCII)
        }
        Uitgave.lees(tekst) ?: throw Kapot()
    }

    fun magInstalleren() = context.packageManager.canRequestPackageInstalls()

    /** Opent de lijst waar je Thuis toestemming geeft. Niet elke tv heeft hetzelfde scherm. */
    fun vraagToestemming(): Boolean = listOf(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(Settings.ACTION_SECURITY_SETTINGS),
    ).any { scherm ->
        runCatching { context.startActivity(scherm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /**
     * Haalt de update op en geeft hem aan Android. Het bestand gaat meteen naar het
     * installatieprogramma, want de Chromecast heeft weinig ruimte.
     * Klopt het controlegetal niet, dan gooien we alles weg.
     */
    fun installeer(uitgave: Uitgave, voortgang: (Int) -> Unit) {
        val wensen = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        wensen.setAppPackageName(context.packageName)
        wensen.setSize(uitgave.grootte)
        if (Build.VERSION.SDK_INT >= 31) {
            wensen.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        Installatie.doe(context, wensen, null) { sessie ->
            open("$basis/download/v${uitgave.nummer}/thuis.apk") { verbinding ->
                val rekenaar = MessageDigest.getInstance("SHA-256")
                var klaar = 0L
                sessie.openWrite("thuis.apk", 0, uitgave.grootte).use { uit ->
                    verbinding.inputStream.use { bron ->
                        val buffer = ByteArray(32 * 1024)
                        var gemeld = -1
                        while (true) {
                            val n = bron.read(buffer)
                            if (n < 0) break
                            klaar += n
                            if (klaar > uitgave.grootte) throw Kapot()
                            rekenaar.update(buffer, 0, n)
                            uit.write(buffer, 0, n)
                            val tien = (klaar * 10 / uitgave.grootte).toInt()
                            if (tien != gemeld) { gemeld = tien; voortgang(tien * 10) }
                        }
                    }
                    sessie.fsync(uit)
                }
                val controle = rekenaar.digest().joinToString("") { "%02x".format(it) }
                if (klaar != uitgave.grootte || controle != uitgave.controle) throw Kapot()
            }
        }
    }

    private fun <T> open(adres: String, lees: (HttpURLConnection) -> T): T {
        val verbinding = URL(adres).openConnection() as HttpURLConnection
        verbinding.connectTimeout = 15_000
        verbinding.readTimeout = 30_000
        verbinding.useCaches = false
        try {
            when (verbinding.responseCode) {
                200 -> return lees(verbinding)
                404 -> throw GeenUitgave()
                else -> throw Kapot()
            }
        } finally {
            verbinding.disconnect()
        }
    }
}

/** Geeft een app aan Android om te installeren. Gebruikt voor Thuis zelf en voor andere apps. */
object Installatie {
    const val NAAM = "naam"

    /** [schrijf] zet de app klaar. Gaat dat mis, dan ruimen we alles op en is er niets veranderd. */
    fun doe(context: Context, wensen: PackageInstaller.SessionParams, naam: String?, schrijf: (PackageInstaller.Session) -> Unit) {
        val installateur = context.packageManager.packageInstaller
        // Resten van een vorige, afgebroken poging opruimen.
        installateur.mySessions.forEach { runCatching { installateur.abandonSession(it.sessionId) } }
        val nummer = installateur.createSession(wensen)
        try {
            installateur.openSession(nummer).use { sessie ->
                schrijf(sessie)
                val vlaggen = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val antwoord = PendingIntent.getBroadcast(
                    context, nummer, Intent(context, InstallatieOntvanger::class.java).putExtra(NAAM, naam), vlaggen,
                )
                sessie.commit(antwoord.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installateur.abandonSession(nummer) }
            throw e
        }
    }
}

/** Hier vertelt Android hoe het installeren gaat. */
class InstallatieOntvanger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val staat = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        // Geen naam betekent: het gaat om Thuis zelf.
        val naam = intent.getStringExtra(Installatie.NAAM)
        if (staat == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val vraag = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            if (runCatching { context.startActivity(vraag.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                meld(PackageInstaller.STATUS_FAILURE, naam)
            }
            return
        }
        meld(staat, naam)
    }

    private fun meld(staat: Int, naam: String?) {
        val tekst = when (staat) {
            PackageInstaller.STATUS_SUCCESS -> if (naam == null) return else R.string.app_klaar
            PackageInstaller.STATUS_FAILURE_ABORTED -> if (naam == null) R.string.versie_gestopt else R.string.app_gestopt
            PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.versie_geen_ruimte
            PackageInstaller.STATUS_FAILURE_CONFLICT -> if (naam == null) R.string.versie_mislukt else R.string.app_botst
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> if (naam == null) R.string.versie_mislukt else R.string.app_past_niet
            else -> if (naam == null) R.string.versie_mislukt else R.string.app_mislukt
        }
        Handler(Looper.getMainLooper()).post { luisteraar?.invoke(tekst, naam) }
    }

    companion object {
        /** Het open scherm van Thuis, of null als dat er niet is. */
        var luisteraar: ((tekst: Int, naam: String?) -> Unit)? = null
    }
}
