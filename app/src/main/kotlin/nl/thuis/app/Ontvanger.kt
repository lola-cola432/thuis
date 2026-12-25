package nl.thuis.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hiermee stuur je een foto of app van je telefoon of computer naar de tv.
 *
 * Thuis laat even een kleine webpagina zien op je eigen wifi. Er zit geen dienst of
 * account tussen. Zo blijft het veilig:
 * - De pagina bestaat alleen zolang het scherm "Van telefoon of computer" open is.
 * - Je hebt de code van de tv nodig. Elke keer is dat een nieuwe.
 * - Na [MAX_FOUT] foute codes gaat de pagina dicht.
 * - Alleen apparaten in je eigen huis komen erbij.
 */
class Ontvanger(private val map: File, private val pagina: String, private val gebeurt: Gebeurt) {
    /** Dit gebeurt op de achtergrond. Geef null terug als het gelukt is, en anders wat er mis is. */
    interface Gebeurt {
        fun foto(bestand: File): String?
        fun app(bestand: File, herkomst: String?): String?
        /** De reservekopie als tekst, om op te slaan op je telefoon of computer. */
        fun kopie(): String
        fun kopieTerug(tekst: String): String?
        fun voortgang(procent: Int)
        fun teVaakFout()
    }

    val code = "%06d".format(SecureRandom().nextInt(1_000_000))
    private val deur: ServerSocket = eersteVrije()
    val poort: Int get() = deur.localPort
    private val werkers = Executors.newFixedThreadPool(4)
    private val fout = AtomicInteger()
    private val bezig = AtomicBoolean()

    fun start() = werkers.execute {
        while (!deur.isClosed) {
            val gast = try { deur.accept() } catch (e: IOException) { break }
            val gelukt = runCatching { werkers.execute { gast.use(::help) } }.isSuccess
            if (!gelukt) runCatching { gast.close() }
        }
    }

    /** Laat niemand meer binnen. Wat al bezig is, krijgt nog antwoord. */
    fun stop() {
        runCatching { deur.close() }
        werkers.shutdown()
    }

    private class Nee(val nummer: Int, tekst: String) : IOException(tekst)

    private fun help(gast: Socket) {
        try {
            gast.soTimeout = 30_000
            if (!vanThuis(gast.inetAddress)) return
            val bron = gast.getInputStream().buffered(32 * 1024)
            val regels = leesKop(bron)
            val (soort, pad) = regels.first().split(" ").let { it[0] to it.getOrElse(1) { "/" }.substringBefore('?') }
            val lengte = regels.firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()?.toLongOrNull() ?: 0
            val antwoord = try {
                beantwoord(soort, pad.trim('/'), bron, lengte)
            } catch (e: Nee) {
                e.nummer to e.message.orEmpty()
            } catch (e: IOException) {
                500 to "Dat ging niet goed. Probeer het nog eens."
            }
            stuur(gast, antwoord.first, antwoord.second)
        } catch (e: IOException) {
            // De telefoon is weg. Er is niets veranderd.
        } catch (e: RuntimeException) {
            // Onzin gekregen. Die gooien we weg.
        }
    }

    private fun beantwoord(soort: String, pad: String, bron: InputStream, lengte: Long): Pair<Int, String> {
        if (pad.isEmpty()) return 200 to pagina
        if (pad == "favicon.ico") throw Nee(404, "")
        if (fout.get() >= MAX_FOUT) throw Nee(403, "")
        if (pad.substringBefore('/') != code) {
            if (fout.incrementAndGet() >= MAX_FOUT) gebeurt.teVaakFout()
            throw Nee(403, "Die code klopt niet. Kijk op je tv.")
        }
        val wat = pad.substringAfter('/', "")
        if (wat.isEmpty()) return 200 to pagina
        if (soort == "GET" && wat == "kopie") return 200 to gebeurt.kopie()
        if (soort != "POST") throw Nee(405, "")
        if (!bezig.compareAndSet(false, true)) throw Nee(409, "Er komt al iets binnen. Wacht even.")
        try {
            val probleem = when (wat) {
                "foto" -> bewaar(bron, lengte, MAX_FOTO) { gebeurt.foto(it) }
                "app" -> bewaar(bron, lengte, MAX_APP) { gebeurt.app(it, null) }
                "kopie" -> gebeurt.kopieTerug(String(lees(bron, lengte.coerceIn(0, 200_000).toInt()), Charsets.UTF_8))
                "link" -> haalOp(String(lees(bron, lengte.coerceIn(0, 4000).toInt()), Charsets.UTF_8).trim())
                else -> throw Nee(404, "")
            }
            return if (probleem == null) 200 to "Gelukt. Kijk nu op je tv." else 422 to probleem
        } finally {
            bezig.set(false)
        }
    }

    private fun haalOp(link: String): String? {
        val adres = runCatching { URL(link) }.getOrNull()
        if (adres == null || adres.protocol != "https" || adres.host.isNullOrEmpty()) {
            return "Dat is geen goede link. Hij moet beginnen met https://"
        }
        val verbinding = adres.openConnection() as HttpURLConnection
        verbinding.connectTimeout = 15_000
        verbinding.readTimeout = 30_000
        try {
            if (verbinding.responseCode != 200) return "Op die link staat geen bestand."
            val lengte = verbinding.contentLengthLong
            return verbinding.inputStream.use { bewaar(it, lengte, MAX_APP, magOnbekend = true) { app -> gebeurt.app(app, adres.host) } }
        } catch (e: Nee) {
            throw e
        } catch (e: IOException) {
            return "Ophalen lukt niet. Kijk of de link klopt."
        } finally {
            verbinding.disconnect()
        }
    }

    /** Zet het bestand even op de Chromecast. Daarna gaat het altijd weer weg, tenzij [doe] het meeneemt. */
    private fun bewaar(bron: InputStream, lengte: Long, max: Long, magOnbekend: Boolean = false, doe: (File) -> String?): String? {
        if (lengte <= 0 && !magOnbekend) throw Nee(400, "Het bestand is leeg.")
        // Een app installeren kost nog een keer dezelfde ruimte.
        val ruimte = map.usableSpace - OVERHOUDEN
        if (lengte > max) throw Nee(413, "Het bestand is te groot.")
        if (lengte * 2 > ruimte) throw Nee(413, "Er is te weinig ruimte op je Chromecast.")
        val bestand = File.createTempFile(BINNEN, null, map)
        try {
            var klaar = 0L
            var gemeld = -1
            bestand.outputStream().use { uit ->
                val buffer = ByteArray(64 * 1024)
                while (lengte <= 0 || klaar < lengte) {
                    val wil = if (lengte > 0) minOf(buffer.size.toLong(), lengte - klaar).toInt() else buffer.size
                    val n = bron.read(buffer, 0, wil)
                    if (n < 0) break
                    klaar += n
                    if (klaar > max || klaar * 2 > ruimte) throw Nee(413, "Het bestand is te groot.")
                    uit.write(buffer, 0, n)
                    val tien = if (lengte > 0) (klaar * 10 / lengte).toInt() else 0
                    if (tien != gemeld) { gemeld = tien; gebeurt.voortgang(tien * 10) }
                }
            }
            if (lengte > 0 && klaar != lengte) throw Nee(400, "Het bestand kwam niet helemaal binnen.")
            return doe(bestand)
        } finally {
            bestand.delete()
        }
    }

    private fun stuur(gast: Socket, nummer: Int, tekst: String) {
        val inhoud = tekst.toByteArray()
        val soort = if (tekst.startsWith("<!")) "html" else "plain"
        val kop = "HTTP/1.1 $nummer Thuis\r\nContent-Type: text/$soort; charset=utf-8\r\nContent-Length: ${inhoud.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n"
        gast.getOutputStream().apply { write(kop.toByteArray()); write(inhoud); flush() }
    }

    private fun lees(bron: InputStream, lengte: Int): ByteArray {
        val uit = ByteArray(lengte)
        var vol = 0
        while (vol < lengte) {
            val n = bron.read(uit, vol, lengte - vol)
            if (n < 0) break
            vol += n
        }
        return uit.copyOf(vol)
    }

    private fun leesKop(bron: InputStream): List<String> {
        val uit = ByteArrayOutputStream()
        var einde = 0
        while (einde < 2) {
            val b = bron.read()
            if (b < 0 || uit.size() > 16 * 1024) throw IOException()
            if (b == '\n'.code) einde++ else if (b != '\r'.code) einde = 0
            uit.write(b)
        }
        return uit.toString("ISO-8859-1").trim().lines()
    }

    private fun eersteVrije(): ServerSocket {
        for (poort in 8080..8089) runCatching { return ServerSocket(poort) }
        return ServerSocket(0)
    }

    companion object {
        const val MAX_FOUT = 20
        const val BINNEN = "binnen"
        private const val MAX_FOTO = 40L * 1024 * 1024
        private const val MAX_APP = 400L * 1024 * 1024
        private const val OVERHOUDEN = 100L * 1024 * 1024

        private fun vanThuis(adres: InetAddress) =
            adres.isSiteLocalAddress || adres.isLoopbackAddress || adres.isLinkLocalAddress

        /** De test vult hier een vast adres in. */
        var zoekAdres: () -> String? = ::adresInHuis

        /** Het adres van de Chromecast op je eigen wifi, of null zonder wifi. */
        private fun adresInHuis(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                // Wifi of een kabel gaat voor. Een VPN heeft ook een adres, maar daar komt je telefoon niet.
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it.address.size == 4 && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }
}
