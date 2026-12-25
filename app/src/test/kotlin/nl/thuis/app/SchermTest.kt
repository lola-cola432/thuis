package nl.thuis.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper

/** Bedient het scherm zoals met de afstandsbediening. Foto's komen in app/build/fotos. */
@RunWith(RobolectricTestRunner::class)
class SchermTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var besturing: ActivityController<MainActivity>
    private val tv get() = besturing.get()

    private val namen = listOf(
        "Disney+", "Netflix", "NPO Start", "Plex", "Prime Video", "Spotify", "Videoland", "YouTube", "YouTube Music", "Zwelgje",
    )

    @Before fun begin() {
        // Niet naar GitHub kijken tijdens de test.
        Foto.geheugen = ImageDecoder.ALLOCATOR_SOFTWARE
        Ontvanger.zoekAdres = { "192.168.1.23" }
        Opslag(context).laatstGekeken = System.currentTimeMillis()
        namen.forEachIndexed { i, naam -> zetApp(naam, Color.HSVToColor(floatArrayOf(i * 36f, .9f, .9f))) }
    }

    @After fun eind() { if (::besturing.isInitialized) besturing.pause().stop().destroy() }

    private fun pakket(naam: String) = "nl.test." + naam.filter { it.isLetter() }.lowercase()

    private fun zetApp(naam: String, kleur: Int, tvPlaatje: Boolean = true) {
        val pm = shadowOf(context.packageManager)
        val app = ApplicationInfo().apply { packageName = pakket(naam); this.name = naam }
        val scherm = ActivityInfo().apply {
            packageName = pakket(naam); name = pakket(naam) + ".Start"; applicationInfo = app
            nonLocalizedLabel = naam; icon = 1; banner = if (tvPlaatje) 2 else 0; exported = true
        }
        pm.installPackage(PackageInfo().apply {
            packageName = pakket(naam); applicationInfo = app; lastUpdateTime = 5
        })
        pm.addOrUpdateActivity(scherm)
        val plek = ComponentName(scherm.packageName, scherm.name)
        pm.addIntentFilterForActivity(plek, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT)
        })
        pm.addDrawableResolution(scherm.packageName, 1, ColorDrawable(kleur))
        pm.addDrawableResolution(scherm.packageName, 2, NepPlaatje(naam, kleur))
    }

    private fun open() {
        besturing = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        wacht()
    }

    private fun wacht() {
        repeat(20) { Thread.sleep(20); ShadowLooper.idleMainLooper() }
    }

    private fun druk(vararg knoppen: Int) = knoppen.forEach { knop ->
        tv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, knop))
        tv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, knop))
        ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private fun okLang() {
        tv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, OK))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        // Zo doet een echte afstandsbediening het: OK blijft zich herhalen tot je loslaat.
        repeat(3) { tv.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, OK, it + 1)) }
        tv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, OK))
        ShadowLooper.idleMainLooper()
    }

    private fun gekozen(): String = when (val v = tv.window.decorView.findFocus()) {
        is TextView -> v.text.toString()
        else -> v?.contentDescription.toString()
    }

    private fun alles(v: View = tv.window.decorView): List<View> =
        if (v.visibility != View.VISIBLE) emptyList()
        else listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { alles(v.getChildAt(it)) } else emptyList()

    private fun staatEr(tekst: String) = alles().any { it is TextView && tekst in it.text }
    private fun volgorde() = Opslag(context).indeling.zichtbaar(namen.map(::pakket).toSet())

    private fun foto(naam: String) {
        val v = tv.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val map = File("build/fotos").apply { mkdirs() }
        File(map, "$naam.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `apps staan er en OK opent de gekozen app`() {
        open()
        foto("1-thuis")
        assertEquals("Disney+", gekozen())
        druk(RECHTS, NEER)
        assertEquals("Zwelgje", gekozen())
        druk(OK)
        val intent = shadowOf(tv).nextStartedActivity
        assertEquals(pakket("Zwelgje"), intent.component?.packageName)
    }

    @Test fun `met veel apps schuift het scherm mee`() {
        val extra = listOf(
            "Apple TV", "ARD", "Arte", "BBC iPlayer", "Canvas", "Foto's", "Kodi", "Nieuws", "Pathé Thuis",
            "Radio", "Sport", "Tubi", "VLC", "Weer", "Een app met een heel lange naam",
        )
        extra.forEachIndexed { i, naam -> zetApp(naam, Color.HSVToColor(floatArrayOf(i * 47f % 360, .8f, .7f)), i % 5 != 0) }
        open()
        druk(RECHTS, NEER)
        foto("2-veel-apps")
        druk(NEER, NEER, NEER, NEER)
        assertEquals("Zwelgje", gekozen())
        foto("2-onderaan")
    }

    @Test fun `wie al iets koos in een oudere versie krijgt ook kleinere tegels`() {
        // Versie 0.8 bewaarde dit bij 6 op een rij, met een blauwe achtergrond.
        context.getSharedPreferences("thuis", 0).edit().putString("uiterlijk", "GEWOON,BLAUW,true,true,true").commit()
        open()
        druk(RECHTS, RECHTS, RECHTS, RECHTS, RECHTS, RECHTS, RECHTS, RECHTS)
        assertEquals("YouTube", gekozen())
    }

    @Test fun `kleinste tegels`() {
        listOf("Apple TV", "Arte", "BBC iPlayer", "Pathé Thuis", "Kodi", "VLC", "Een app met een heel lange naam")
            .forEachIndexed { i, naam -> zetApp(naam, Color.HSVToColor(floatArrayOf(i * 47f % 360, .8f, .7f)), i % 3 != 0) }
        Opslag(context).uiterlijk = Uiterlijk(Tegels.KLEIN)
        open()
        druk(RECHTS, NEER)
        foto("2-klein")
    }

    @Test fun `lang op OK opent het menu en kiest nog niets`() {
        open()
        okLang()
        assertEquals("Verplaatsen", gekozen())
        assertNull(shadowOf(tv).nextStartedActivity)
        foto("3-menu")
        druk(OP, LINKS)
        assertEquals("Verplaatsen", gekozen())
        druk(NEER, NEER, NEER, NEER, NEER, NEER)
        assertEquals("Annuleren", gekozen())
        druk(OK)
        assertEquals("Disney+", gekozen())
    }

    @Test fun `bijwerken gaat naar de Play Store, of anders naar de app zelf`() {
        val pm = shadowOf(context.packageManager)
        val winkel = ComponentName("com.android.vending", "Winkel")
        pm.addActivityIfNotPresent(winkel)
        pm.addIntentFilterForActivity(winkel, IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme("market"); addCategory(Intent.CATEGORY_DEFAULT)
        })
        pm.setInstallSourceInfo(pakket("Disney+"), "com.android.vending", "com.android.vending")
        open()
        okLang(); druk(NEER, NEER)
        assertEquals("Bijwerken", gekozen())
        foto("3-bijwerken")
        druk(OK)
        val pagina = shadowOf(tv).nextStartedActivity
        assertEquals("market://details?id=" + pakket("Disney+"), pagina.dataString)
        assertEquals("com.android.vending", pagina.`package`)

        // Netflix komt in deze test niet uit de Play Store.
        druk(RECHTS); okLang(); druk(NEER, NEER)
        assertEquals("Bijwerken in de app", gekozen())
        druk(OK)
        assertEquals(pakket("Netflix"), shadowOf(tv).nextStartedActivity.component?.packageName)
    }

    /** Wat er na de code op het scherm staat. */
    private fun code() = alles().filterIsInstance<TextView>().firstNotNullOf { Regex("Code: (\\d{3} \\d{3})").find(it.text) }.groupValues[1].replace(" ", "")

    private fun stuur(pad: String, inhoud: ByteArray?): Pair<Int, String> {
        var uit: Pair<Int, String>? = null
        val draad = Thread {
            val v = URL("http://127.0.0.1:${poort()}/$pad").openConnection() as HttpURLConnection
            if (inhoud != null) { v.doOutput = true; v.outputStream.use { it.write(inhoud) } }
            val nummer = v.responseCode
            uit = nummer to (if (nummer < 400) v.inputStream else v.errorStream).use { it.readBytes().decodeToString() }
        }
        draad.start(); draad.join(20_000)
        wacht()
        return uit!!
    }
    private fun poort() = alles().filterIsInstance<TextView>().firstNotNullOf { Regex("192.168.1.23:(\\d+)").find(it.text) }.groupValues[1]

    @Test fun `eigen foto sturen vanaf de telefoon`() {
        open()
        druk(OP, OK, NEER, NEER, NEER, OK, *IntArray(9) { NEER }, OK)
        assertEquals("Klaar", gekozen())
        foto("8-sturen")
        val code = code()
        assertTrue(stuur("", null).second.startsWith("<!DOCTYPE html>"))
        assertEquals(403, stuur(if (code == "000000") "000001/foto" else "000000/foto", ByteArray(9)).first)
        assertEquals(422, stuur("$code/foto", "geen foto".toByteArray()).first)
        assertTrue(staatEr("Deze foto lukt niet"))
        val licht = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val uit = java.io.ByteArrayOutputStream().also { licht.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        assertEquals(200, stuur("$code/foto", uit.toByteArray()).first)
        assertTrue(staatEr("Je foto is nu de achtergrond"))
        assertEquals(Achtergrond.EIGEN, Opslag(context).uiterlijk.achtergrond)
        val bewaard = android.graphics.BitmapFactory.decodeFile(File(context.filesDir, "achtergrond.jpg").path)
        assertEquals(1920 to 1080, bewaard.width to bewaard.height)
        assertTrue("wit moet donker genoeg worden", Color.red(bewaard.getPixel(9, 9)) < 95)
        druk(TERUG)
        assertEquals("Achtergrond. Je eigen foto", gekozen())
        foto("8-eigen-foto")
    }

    @Test fun `iets anders dan een app wordt niet geinstalleerd`() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        open()
        druk(OP, OK, NEER, NEER, NEER, NEER, NEER)
        assertEquals("Nieuwe apps. Play Store, telefoon of computer", gekozen())
        druk(OK)
        foto("8-nieuwe-apps")
        assertEquals("Play Store", gekozen())
        druk(NEER, OK)
        assertEquals("Klaar", gekozen())
        assertEquals(422, stuur("${code()}/app", "geen app".toByteArray()).first)
        assertEquals(422, stuur("${code()}/link", "http://voorbeeld.nl/a.apk".toByteArray()).first)
        assertEquals(422, stuur("${code()}/kopie", "geen kopie".toByteArray()).first)
        assertEquals(Kopie(Opslag(context).indeling, Uiterlijk()), Kopie.uitTekst(stuur("${code()}/kopie", null).second))
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("binnen") })
        val poort = poort()
        druk(TERUG)
        assertEquals("Nieuwe apps. Play Store, telefoon of computer", gekozen())
        assertTrue(runCatching { java.net.Socket("127.0.0.1", poort.toInt()).close() }.isFailure)
    }

    @Test fun `foto als achtergrond`() {
        for (soort in listOf(Achtergrond.MEER, Achtergrond.BOS, Achtergrond.AVOND, Achtergrond.STERREN)) {
            Opslag(context).uiterlijk = Uiterlijk(achtergrond = soort)
            open()
            foto("9-${soort.name.lowercase()}")
            if (soort != Achtergrond.STERREN) besturing.pause().stop().destroy()
        }
    }

    @Test fun `verplaatsen vastzetten`() {
        open()
        okLang(); druk(OK, RECHTS, NEER)
        foto("4-verplaatsen")
        druk(OK)
        assertEquals("Disney+", gekozen())
        assertEquals(9, volgorde().indexOf(pakket("Disney+")))
        assertTrue(staatEr("Disney+ staat nu hier."))
        assertNull(shadowOf(tv).nextStartedActivity)
    }

    @Test fun `verplaatsen met Terug zet alles zoals het was`() {
        open()
        val eerst = volgorde()
        okLang(); druk(OK, RECHTS, NEER, TERUG)
        assertEquals(eerst, volgorde())
        assertEquals("Disney+", gekozen())
        assertFalse(tv.isFinishing)
    }

    @Test fun `verbergen en met Terug herstellen`() {
        open()
        druk(RECHTS); okLang(); druk(NEER, OK)
        assertFalse(pakket("Netflix") in volgorde())
        assertEquals("NPO Start", gekozen())
        foto("5-verborgen")
        druk(TERUG)
        assertEquals(1, volgorde().indexOf(pakket("Netflix")))
        assertEquals("Netflix", gekozen())
    }

    @Test fun `verborgen app terughalen via Aanpassen`() {
        open()
        okLang(); druk(NEER, OK)
        druk(OP)
        assertEquals("Aanpassen", gekozen())
        druk(OK)
        assertEquals("Apps. Kies wat je ziet", gekozen())
        foto("6-aanpassen")
        druk(OK)
        assertEquals("Disney+. Verborgen", gekozen())
        druk(OK)
        assertEquals("Disney+. Op het scherm", gekozen())
        assertEquals(pakket("Disney+"), volgorde().last())
        foto("6-apps")
        druk(TERUG)
        assertEquals("Apps. Kies wat je ziet", gekozen())
        druk(TERUG)
        assertEquals("Aanpassen", gekozen())
        druk(NEER)
        assertEquals("Netflix", gekozen())
    }

    @Test fun `keuzes in het paneel zie je meteen en blijven bewaard`() {
        open()
        druk(OP, OK, NEER, NEER)
        assertEquals("Tegels. Gewoon, 8 op een rij", gekozen())
        druk(RECHTS, OK)
        assertEquals("Gewoon, 8 op een rij", gekozen())
        druk(OP, OK)
        wacht()
        assertEquals(Tegels.GROOT, Opslag(context).uiterlijk.tegels)
        foto("6-tegels")
        druk(TERUG)
        assertEquals("Grootte. Groot, 6 op een rij", gekozen())
        druk(NEER, NEER, OK, NEER, OK, LINKS)
        assertEquals("Hoeken. Rond", gekozen())
        druk(NEER, OK)
        assertEquals("Namen van apps. Uit", gekozen())
        druk(OK, TERUG, NEER, OK)
        assertEquals("Paars", gekozen())
        druk(NEER, OK, TERUG, NEER, OK, OK)
        druk(NEER, NEER, OK, TERUG)
        assertEquals("Letters. Heel groot", gekozen())
        druk(TERUG, TERUG)
        wacht()
        assertEquals("Aanpassen", gekozen())
        val verwacht = Uiterlijk(Tegels.GROOT, Achtergrond.BLAUW, hoeken = Hoeken.ROND, letters = Letters.HEEL_GROOT)
        assertEquals(verwacht, Opslag(context).uiterlijk)
        foto("7-rond-en-groot")
    }

    @Test fun `groepen maken, ordenen en erin lopen`() {
        open()
        // Een app in een groep zetten met OK lang. Je blijft bij die app.
        druk(RECHTS); okLang(); druk(NEER, NEER, NEER)
        assertEquals("Groep kiezen", gekozen())
        druk(OK)
        assertTrue(staatEr("Groep: Netflix"))
        assertEquals("Andere apps", gekozen())
        druk(OP, OP, OP, OP, OP, OP, OP)
        assertEquals("Films en series", gekozen())
        foto("10-groep-kiezen")
        druk(OK)
        assertEquals("Netflix", gekozen())
        assertTrue(staatEr("Films en series"))
        assertTrue(staatEr("Andere apps"))
        druk(NEER)
        assertEquals("Disney+", gekozen())
        druk(OP)
        assertEquals("Netflix", gekozen())

        // Meer apps tegelijk, via Aanpassen.
        druk(OP, OK, NEER)
        assertEquals("Groepen. Zet apps bij elkaar", gekozen())
        druk(OK)
        assertEquals("Films en series. 1 app", gekozen())
        druk(NEER, NEER, NEER, NEER)
        assertEquals("Muziek. Nog geen apps", gekozen())
        druk(OK, *IntArray(7) { NEER })
        assertEquals("Spotify. Andere apps", gekozen())
        druk(OK)
        assertEquals("Spotify. Muziek", gekozen())
        druk(NEER, NEER, NEER, OK)
        assertEquals("YouTube Music. Muziek", gekozen())
        druk(*IntArray(10) { OP })
        assertEquals("Groep omhoog. Nu op plek 2 van 3", gekozen())
        druk(OK)
        assertEquals("Groep omhoog. Nu op plek 1 van 3", gekozen())
        foto("10-groepen-ordenen")
        assertEquals(listOf("Spotify", "YouTube Music", "Netflix", "Disney+").map(::pakket), volgorde().take(4))
        druk(TERUG, TERUG, TERUG)
        assertEquals("Aanpassen", gekozen())
        druk(NEER)
        assertEquals("Spotify", gekozen())
        foto("10-groepen")

        // Verplaatsen blijft binnen de groep.
        okLang(); druk(OK, RECHTS, RECHTS, NEER, OK)
        assertEquals(listOf("YouTube Music", "Spotify", "Netflix").map(::pakket), volgorde().take(3))
        val bewaard = Opslag(context).indeling
        assertEquals(bewaard, Kopie.uitTekst(Kopie(bewaard, Uiterlijk()).naarTekst())?.indeling)
        druk(OP, RECHTS, NEER)
        assertEquals("Spotify", gekozen())
    }

    @Test fun `groepen met grote tegels schuiven netjes mee`() {
        Opslag(context).uiterlijk = Uiterlijk(Tegels.HEEL_GROOT, letters = Letters.HEEL_GROOT)
        val i = Indeling(namen.map(::pakket))
        Opslag(context).indeling = i.zetIn(pakket("Netflix"), Groep.FILMS).zetIn(pakket("Plex"), Groep.FILMS).zetIn(pakket("Spotify"), Groep.MUZIEK)
        open()
        foto("10-groot-boven")
        repeat(4) {
            druk(NEER)
            val vak = tv.window.decorView.findFocus()
            val hoek = IntArray(2).also(vak::getLocationInWindow)
            val ruimte = (vak as Vak).uitsteek
            assertTrue("${gekozen()} valt boven uit beeld", hoek[1] + ruimte >= 200)
            assertTrue("${gekozen()} valt onder uit beeld", hoek[1] + vak.height - ruimte <= 955)
        }
        assertEquals("YouTube", gekozen())
        foto("10-groot-onder")
        assertFalse("de naam van een rij erboven piept eruit", alles().any { it.contentDescription == "Spotify" })
        druk(OP, OP)
        assertEquals("Spotify", gekozen())
        druk(OP)
        assertEquals("Netflix", gekozen())
    }

    @Test fun `reservekopie maken, alles naar standaard, en terugzetten`() {
        Opslag(context).uiterlijk = Uiterlijk(Tegels.HEEL_GROOT, ruimte = Ruimte.RUIM)
        open()
        okLang(); druk(NEER, OK)
        val eigen = volgorde()
        druk(OP, OK, *IntArray(7) { NEER })
        assertEquals("Reservekopie. Nog geen kopie", gekozen())
        druk(OK, OK)
        assertTrue(staatEr("De kopie is gemaakt"))
        foto("6-kopie")
        druk(NEER, NEER, NEER)
        assertEquals("Alles naar standaard. Begin opnieuw", gekozen())
        druk(OK)
        assertEquals("Annuleren", gekozen())
        foto("6-standaard")
        druk(NEER, OK)
        assertEquals(Uiterlijk(), Opslag(context).uiterlijk)
        assertTrue(pakket("Disney+") in volgorde())
        druk(OP, OP)
        assertTrue(gekozen().startsWith("Zet de kopie terug"))
        druk(OK, NEER, OK)
        assertEquals(Uiterlijk(Tegels.HEEL_GROOT, ruimte = Ruimte.RUIM), Opslag(context).uiterlijk)
        assertEquals(eigen, volgorde())
        druk(TERUG, TERUG)
        foto("7-grote-tegels")
    }

    @Test fun `alles verborgen loopt niet vast`() {
        open()
        namen.forEach { okLang(); druk(NEER, OK) }
        assertEquals("Aanpassen", gekozen())
        assertTrue(staatEr("Er staan geen apps op het scherm"))
        druk(NEER, OK, OK)
        assertEquals("Disney+. Verborgen", gekozen())
    }

    @Test fun `knoppen openen Instellingen, app-info en het gewone startscherm`() {
        open()
        druk(OP, RECHTS, OK)
        assertEquals(Settings.ACTION_SETTINGS, shadowOf(tv).nextStartedActivity.action)
        druk(NEER); okLang(); druk(NEER, NEER, NEER, NEER, OK)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(tv).nextStartedActivity.action)
        druk(OP, LINKS, OK, *IntArray(12) { NEER })
        assertEquals("Gewoon startscherm. Open het scherm van Google", gekozen())
        druk(OK)
        val terug = shadowOf(tv).nextStartedActivity
        assertTrue(terug.categories.contains(Intent.CATEGORY_HOME))
        assertEquals("com.google.android.apps.tv.launcherx", terug.`package`)
    }

    private fun zetDienst(aan: Boolean) = Settings.Secure.putString(
        context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        if (aan) "com.ander/.Dienst:nl.thuis.app/nl.thuis.app.HomeDienst" else "com.ander/.Dienst",
    )

    @Test fun `Home-knop aanzetten, uitzetten, en melden als Android hem uitzet`() {
        open()
        druk(OP, OK, *IntArray(8) { NEER })
        assertEquals("Home en opstarten. Nog niet aangezet", gekozen())
        foto("11-aanpassen")
        druk(OK, OK)
        foto("11-home-vraag")
        assertEquals("Toegankelijkheid", gekozen())
        druk(OK)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(tv).nextStartedActivity.action)
        besturing.pause().stop()
        zetDienst(true)
        Opslag(context).homeGebruikt = true
        besturing.start().resume(); wacht()
        assertEquals("Thuis met de Home-knop. Opent Thuis, ook bij opstarten", gekozen())
        assertFalse(staatEr("opent Thuis niet meer"))
        druk(OK)
        assertEquals("Thuis met de Home-knop. Opent Google", gekozen())
        assertFalse(Opslag(context).homeAan)
        druk(OK)
        assertTrue(staatEr("De Home-knop opent nu Thuis"))
        foto("11-home-aan")

        // Home sluit alles en gaat naar het begin. Terug gaat nergens meer heen.
        besturing.newIntent(Intent(HomeDienst.HOME)); wacht()
        assertEquals("Disney+", gekozen())
        druk(RECHTS, TERUG)
        assertEquals("Disney+", gekozen())
        assertFalse(tv.isFinishing)

        besturing.pause().stop()
        zetDienst(false)
        besturing.start().resume(); wacht()
        assertTrue(staatEr("De Home-knop opent Thuis niet meer"))
    }

    @Test fun `de dienst doet alleen iets met de Home-knop en het startscherm van Google`() {
        val google = "com.google.android.apps.tv.launcherx"
        val pm = shadowOf(context.packageManager)
        val scherm = ComponentName(google, "$google.HomeActivity")
        pm.addActivityIfNotPresent(scherm)
        pm.addIntentFilterForActivity(scherm, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT)
        })
        HomeDienst.googleMag = false
        // Al lang geleden opgestart.
        android.os.SystemClock.setCurrentTimeMillis(60 * 60 * 1000)
        val dienst = Robolectric.buildService(HomeDienst::class.java).create().get()
        HomeDienst::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(dienst)
        val app = shadowOf(RuntimeEnvironment.getApplication())
        fun geopend() = app.nextStartedActivity?.let { it.action.takeIf { a -> a == HomeDienst.HOME } ?: it.`package` }
        fun toets(actie: Int, knop: Int = KeyEvent.KEYCODE_HOME) = dienst.onKeyEvent(KeyEvent(actie, knop))
        fun wachtEven(ms: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        fun venster(naam: String) = dienst.onAccessibilityEvent(
            android.view.accessibility.AccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
                .apply { packageName = google; className = naam },
        )
        assertNull(geopend())
        assertFalse(toets(KeyEvent.ACTION_DOWN, OK))
        assertTrue(toets(KeyEvent.ACTION_DOWN))
        assertNull(geopend())
        assertTrue(toets(KeyEvent.ACTION_UP))
        assertEquals(HomeDienst.HOME, geopend())

        // Google komt vanzelf vooraan: Thuis neemt het over. Zoeken met je stem niet.
        venster("$google.HomeActivity")
        assertEquals(HomeDienst.HOME, geopend())
        venster("$google.ZoekActivity")
        assertNull(geopend())

        // De vraag wie er kijkt hoort bij het startscherm.
        venster("$google.profile.ProfileChooserActivity")
        assertEquals(HomeDienst.HOME, geopend())

        // Lang Home: Google, en dan blijft Google ook staan.
        toets(KeyEvent.ACTION_DOWN); wachtEven(800)
        assertEquals(google, geopend())
        toets(KeyEvent.ACTION_UP)
        venster("$google.HomeActivity")
        assertNull(geopend())
        toets(KeyEvent.ACTION_DOWN); toets(KeyEvent.ACTION_UP)
        assertEquals(HomeDienst.HOME, geopend())

        // Heen en weer springen stopt vanzelf.
        repeat(8) { venster("$google.HomeActivity") }
        assertEquals(2, generateSequence { geopend() }.count())

        Opslag(context).homeAan = false
        assertFalse(toets(KeyEvent.ACTION_DOWN))
        HomeDienst.googleMag = false
        venster("$google.HomeActivity")
        assertNull(geopend())
    }

    private fun wachtMinuten(n: Long) = shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMinutes(n))
    private fun tegelsZichtbaar() = (tv.window.decorView.findFocus().parent.parent as View).alpha

    @Test fun `na vijf minuten rust, en elke toets maakt alleen wakker`() {
        open()
        druk(RECHTS)
        wachtMinuten(4)
        assertEquals(1f, tegelsZichtbaar())
        wachtMinuten(2)
        assertEquals(0f, tegelsZichtbaar())
        foto("13-rust")
        druk(OK)
        assertEquals(1f, tegelsZichtbaar())
        assertNull(shadowOf(tv).nextStartedActivity)
        assertEquals("Netflix", gekozen())
        druk(RECHTS)
        assertEquals("NPO Start", gekozen())
        // Met de instellingen open komt er geen rust.
        druk(OP, OK); wachtMinuten(30)
        assertEquals("Apps. Kies wat je ziet", gekozen())
        druk(TERUG)
        assertEquals(1f, tegelsZichtbaar())
        Opslag(context).uiterlijk = Uiterlijk(rust = Rust.UIT)
        besturing.pause().stop().destroy()
        open(); wachtMinuten(60)
        assertEquals(1f, tegelsZichtbaar())
    }

    @Test fun `een app die vanzelf start, en tegenhouden met een toets`() {
        zetDienst(true)
        open()
        druk(OP, OK, *IntArray(8) { NEER }, OK, NEER)
        assertEquals("App die vanzelf start. Geen app", gekozen())
        druk(OK)
        assertEquals("Geen app", gekozen())
        druk(NEER, NEER, OK)
        assertEquals(pakket("Netflix"), Opslag(context).startApp)
        foto("13-start-app")
        druk(TERUG)
        assertEquals("App die vanzelf start. Netflix", gekozen())
        val opgestart = Intent(HomeDienst.HOME).putExtra(HomeDienst.OPGESTART, true)

        besturing.newIntent(Intent(opgestart))
        assertTrue(staatEr("Netflix start zo vanzelf"))
        ShadowLooper.idleMainLooper()
        foto("13-start-zo")
        druk(OK)
        assertFalse(staatEr("start zo vanzelf"))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertNull(shadowOf(tv).nextStartedActivity)

        besturing.newIntent(Intent(opgestart))
        // Google kwam er nog even tussen. Dat houdt de app niet tegen.
        besturing.newIntent(Intent(HomeDienst.HOME))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertEquals(pakket("Netflix"), shadowOf(tv).nextStartedActivity.component?.packageName)
        // Gewoon Home start niets.
        besturing.newIntent(Intent(HomeDienst.HOME))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertNull(shadowOf(tv).nextStartedActivity)
    }

    @Test fun `verwijderde en nieuwe app worden gezien als je terugkomt`() {
        open()
        besturing.pause().stop()
        shadowOf(context.packageManager).deletePackage(pakket("Disney+"))
        zetApp("Arte", Color.RED)
        besturing.start().resume()
        wacht()
        assertEquals("Netflix", gekozen())
        druk(NEER, RECHTS, RECHTS, RECHTS)
        assertEquals("Arte", gekozen())
    }

    @Test fun `de vorige apps staan er meteen, ook met kapotte opslag`() {
        context.getSharedPreferences("thuis", 0).edit()
            .putString("apps", "onzin\n" + App(pakket("Plex"), "x", "Plex", true, 5).naarRegel())
            .putString("volgorde", pakket("Plex")).commit()
        besturing = Robolectric.buildActivity(MainActivity::class.java).create()
        assertTrue(alles().any { it.contentDescription == "Plex" })
        besturing.start().resume().visible()
        wacht()
        assertEquals("Plex", gekozen())
    }

    @Test fun `witte letters zijn op elke tegelkleur leesbaar`() {
        open()
        for (tint in 0 until 360 step 5) {
            val verschil = 1.05 / (Color.luminance(Kleur.rustig(tint.toFloat())) + .05)
            assertTrue("tint $tint: $verschil", verschil >= 6.0)
        }
    }

    private companion object {
        const val OK = KeyEvent.KEYCODE_DPAD_CENTER
        const val LINKS = KeyEvent.KEYCODE_DPAD_LEFT
        const val RECHTS = KeyEvent.KEYCODE_DPAD_RIGHT
        const val OP = KeyEvent.KEYCODE_DPAD_UP
        const val NEER = KeyEvent.KEYCODE_DPAD_DOWN
        const val TERUG = KeyEvent.KEYCODE_BACK
    }
}

/** Een verzonnen tv-plaatje, voor de foto's. */
private class NepPlaatje(private val naam: String, private val kleur: Int) : Drawable() {
    private val kwast = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun getIntrinsicWidth() = 320
    override fun getIntrinsicHeight() = 180
    override fun draw(canvas: Canvas) {
        val b = bounds
        kwast.color = kleur
        canvas.drawRect(b, kwast)
        kwast.color = Color.WHITE
        kwast.textAlign = Paint.Align.CENTER
        kwast.textSize = b.height() / 3f
        kwast.textSize *= minOf(1f, b.width() * .8f / kwast.measureText(naam))
        canvas.drawText(naam, b.exactCenterX(), b.exactCenterY() + kwast.textSize / 3, kwast)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Verplicht in Android") override fun getOpacity() = PixelFormat.OPAQUE
}
