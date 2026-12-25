package nl.thuis.app

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Het hele startscherm.
 *
 * Rechts kan een paneel met instellingen open. Het hoofdscherm blijft ernaast staan, zodat
 * je elke keuze meteen ziet. Daaroverheen kan een menu liggen.
 * De pijltjes van de afstandsbediening regelen we zelf in [pijltje]. Zo is altijd
 * voorspelbaar waar je uitkomt.
 */
class MainActivity : Activity() {
    private lateinit var maat: Maat
    private lateinit var opslag: Opslag
    private lateinit var zoeker: AppZoeker
    private lateinit var bijwerker: Bijwerker
    private lateinit var appInstalleren: AppInstalleren
    private lateinit var foto: Foto

    private val scherm = Handler(Looper.getMainLooper())
    /** Eén werker voor de apps en één voor internet. Traag internet houdt de apps dus niet op. */
    private lateinit var appWerker: ExecutorService
    private lateinit var netWerker: ExecutorService

    // Wat we weten
    private var apps: Map<String, App> = emptyMap()
    private var indeling = Indeling()
    private var gezocht = false
    private var uiterlijk = Uiterlijk()
    private val plaatjes = HashMap<String, Pair<Long, Plaatje?>>()

    // Waar je bent
    /** De lijsten in het paneel rechts. De laatste zie je. Leeg betekent: het paneel is dicht. */
    private val lijsten = ArrayList<Lijst>()
    private lateinit var instellingen: Instellingen
    private var opKnoppen = false
    private var inBeeld = false
    private var plek = 0
    private var menuOpen = false
    /** Dit gebeurt als het menu dichtgaat, hoe dan ook. */
    private var naMenu: () -> Unit = {}
    private var voorVerplaatsen: List<String>? = null
    private var teVerplaatsen: String? = null
    private var herstel: Pair<Indeling, String>? = null
    private var wachtendeApps: List<App>? = null
    private var okNogIngedrukt = false

    private var bezigMetBijwerken = false
    /** Wat we gaan doen als je Thuis toestemming hebt gegeven om te installeren. */
    private var naToestemming: (() -> Unit)? = null
    @Volatile private var ontvanger: Ontvanger? = null

    // Wat je ziet
    private lateinit var thuisLaag: FrameLayout
    private lateinit var paneel: FrameLayout
    private lateinit var klok: TextView
    private lateinit var datum: TextView
    private lateinit var alles: FrameLayout
    private lateinit var paneelTitel: TextView
    private lateinit var thuisRooster: Rooster
    private lateinit var paneelRooster: Rooster
    private lateinit var thuisVenster: FrameLayout
    private lateinit var thuisKnoppen: List<TextView>
    private lateinit var leeg: TextView
    private lateinit var hulp: TextView
    private lateinit var melding: TextView
    private lateinit var menu: FrameLayout
    private var menuKnoppen: List<TextView> = emptyList()
    /** Hier staat hoe ver een foto of app is die binnenkomt. */
    private var stuurStand: TextView? = null
    private val tegels = HashMap<String, Tegel>()
    private val koppen = HashMap<Groep, TextView>()
    private val rijen = ArrayList<Rij>()
    /** De achtergrond die er nu staat. */
    private var getekend: Achtergrond? = null

    private val tijdOntvanger = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = toonTijd()
    }
    private val meldingWeg = Runnable { verbergMelding() }
    private var inRust = false
    private val gaRusten = Runnable { rust() }
    private val startApp = Runnable { startNuDeApp() }
    private var appStartZo = false
    /** Deze toets maakte het scherm wakker. Hij doet verder niets, tot je hem loslaat. */
    private var wekToets = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        maat = Maat(this)
        opslag = Opslag(this)
        zoeker = AppZoeker(applicationContext)
        bijwerker = Bijwerker(applicationContext)
        appInstalleren = AppInstalleren(applicationContext)
        foto = Foto(applicationContext)
        instellingen = Instellingen(bediening)
        appWerker = Executors.newSingleThreadExecutor()
        netWerker = Executors.newSingleThreadExecutor()
        indeling = opslag.indeling
        uiterlijk = opslag.uiterlijk
        apps = opslag.apps.associateBy { it.pakket }
        appWerker.execute { appInstalleren.ruimOp() }
        setContentView(bouwScherm())
        // Thuis tekent zelf een achtergrond. Twee over elkaar kost onnodig tijd.
        window.setBackgroundDrawable(null)
        tekenAlles()
        kies(0, meteen = true)
        if (savedInstanceState == null) bijOpstarten(intent)
    }

    override fun onStart() {
        super.onStart()
        inBeeld = true
        wekUitRust()
        HomeDienst.googleMag = false
        val tijd = IntentFilter(Intent.ACTION_TIME_TICK)
        tijd.addAction(Intent.ACTION_TIME_CHANGED)
        tijd.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        registerReceiver(tijdOntvanger, tijd)
        toonTijd()
        InstallatieOntvanger.luisteraar = { tekst, naam ->
            bezigMetBijwerken = false
            meld(getString(tekst, naam))
            if (naam != null) zoekApps()
        }
        zoekApps()
        tekenPaneel()
        kijkNaarHomeKnop()
        val verder = naToestemming
        if (verder != null) {
            naToestemming = null
            if (bijwerker.magInstalleren()) verder()
        } else kijkStilNaarNieuweVersie()
    }

    override fun onStop() {
        inBeeld = false
        scherm.removeCallbacks(gaRusten)
        unregisterReceiver(tijdOntvanger)
        // Ga je weg, dan gaat ook de pagina voor je telefoon dicht.
        if (ontvanger != null) sluitMenu()
        super.onStop()
    }

    override fun onDestroy() {
        InstallatieOntvanger.luisteraar = null
        scherm.removeCallbacksAndMessages(null)
        appWerker.shutdownNow()
        netWerker.shutdownNow()
        super.onDestroy()
    }

    private fun opScherm(werk: () -> Unit) {
        scherm.post { if (!isDestroyed) werk() }
    }

    // ---------------------------------------------------------------- Apps zoeken

    private fun zoekApps() {
        val bekend = apps.values.toList()
        val breed = Math.round(tegelBreedte() * Tegel.GROEI)
        val hoeken = uiterlijk.hoeken
        val ronding = maat.f(hoeken.maat) * Tegel.GROEI
        val alGehaald = HashMap(plaatjes)
        appWerker.execute {
            val gevonden = zoeker.zoek(bekend)
            opScherm { nieuweApps(gevonden) }
            var metKleur = gevonden
            for (app in gevonden) {
                if (Thread.interrupted()) return@execute
                if (alGehaald[app.pakket]?.first == app.stempel) continue
                val plaatje = zoeker.plaatje(app, breed, Tegel.beeldHoogte(breed), ronding)
                val gekleurd = app.copy(kleur = plaatje?.kleur ?: Kleur.NEUTRAAL)
                metKleur = metKleur.map { if (it.pakket == app.pakket) gekleurd else it }
                opScherm { if (breed == Math.round(tegelBreedte() * Tegel.GROEI) && hoeken == uiterlijk.hoeken) toonPlaatje(gekleurd, plaatje) }
            }
            opslag.apps = metKleur
        }
    }

    private fun toonPlaatje(app: App, plaatje: Plaatje?) {
        plaatjes[app.pakket] = app.stempel to plaatje
        if (app.pakket !in apps) return
        apps = apps + (app.pakket to app)
        tegels[app.pakket]?.let { it.app = app; it.plaatje = plaatje }
    }

    private fun nieuweApps(gevonden: List<App>) {
        // Ben je net aan het verplaatsen of in het menu? Dan wachten we even.
        if (voorVerplaatsen != null || menuOpen) { wachtendeApps = gevonden; return }
        // De allereerste keer stond er nog niets. Dan gaat de keuze nu naar de eerste app.
        val eersteApps = apps.isEmpty()
        gezocht = true
        val gekozen = gekozenApp()
        // De kleur kan intussen al bekend zijn van het plaatje.
        apps = gevonden.associate { app ->
            val oud = apps[app.pakket]
            app.pakket to if (oud?.stempel == app.stempel) app.copy(kleur = oud.kleur) else app
        }
        plaatjes.keys.retainAll(apps.keys)
        val nieuw = indeling.metNieuwe(gevonden.map { it.pakket })
        if (nieuw != indeling) { indeling = nieuw; opslag.indeling = nieuw }
        tekenAlles()
        kiesRegel(lijsten.lastOrNull()?.plek ?: 0)
        if (eersteApps) kies(0, meteen = true)
        else if (!opKnoppen || aantal() == 0) {
            val nog = zichtbaar().indexOf(gekozen)
            kies(if (nog >= 0) nog else plek, meteen = true)
        }
    }

    private fun verwerkWachtendeApps() {
        wachtendeApps?.let { wachtendeApps = null; nieuweApps(it) }
    }

    // ---------------------------------------------------------------- Lijsten en kiezen

    private fun zichtbaar() = indeling.zichtbaar(apps.keys)
    private fun blokken() = indeling.blokken(apps.keys)
    private fun aantal() = zichtbaar().size
    private fun gekozenApp() = if (opKnoppen) null else zichtbaar().getOrNull(plek)
    private fun kolommen() = uiterlijk.tegels.opRij
    private fun groottes() = blokken().map { it.second.size }

    /** Zet de keuze op een app. Zijn er geen apps, dan gaat hij naar de knoppen. */
    private fun kies(nieuw: Int, meteen: Boolean = false) {
        val n = aantal()
        if (n == 0) return kiesKnop(0)
        opKnoppen = false
        plek = nieuw.coerceIn(0, n - 1)
        thuisRooster.schuifNaar(plek, meteen)
        // Is het paneel open, dan blijft de keuze daar.
        if (lijsten.isEmpty()) thuisRooster.vakken[plek].requestFocus()
    }

    private fun kiesKnop(nieuw: Int) {
        opKnoppen = true
        plek = nieuw.coerceIn(0, thuisKnoppen.size - 1)
        thuisRooster.schuifNaar(0, meteen = false)
        if (lijsten.isEmpty()) thuisKnoppen[plek].requestFocus()
    }

    private fun pijltje(richting: Richting) {
        if (menuOpen) {
            val nu = menuKnoppen.indexOfFirst { it.isFocused }
            val stap = when (richting) { Richting.OP -> -1; Richting.NEER -> 1; else -> 0 }
            menuKnoppen[(nu + stap).coerceIn(0, menuKnoppen.size - 1)].requestFocus()
            return
        }
        lijsten.lastOrNull()?.let { lijst ->
            when (richting) {
                Richting.OP -> kiesRegel(lijst.plek - 1)
                Richting.NEER -> kiesRegel(lijst.plek + 1)
                Richting.LINKS -> if (lijsten.size > 1) sluitLijst()
                Richting.RECHTS -> if (lijst.regels()[lijst.plek].meer) lijst.regels()[lijst.plek].doe()
            }
            return
        }
        if (opKnoppen) {
            when (richting) {
                Richting.LINKS -> kiesKnop(plek - 1)
                Richting.RECHTS -> kiesKnop(plek + 1)
                Richting.OP -> Unit
                Richting.NEER -> if (aantal() > 0) {
                    // Rechtsboven zit boven het eind van de eerste rij.
                    kies(if (plek == 0) 0 else Navigatie.rijen(kolommen(), groottes()).first().last)
                }
            }
            return
        }
        val doel = Navigatie.stap(plek, richting, kolommen(), groottes(), voorVerplaatsen != null)
        when {
            doel == plek -> Unit
            doel == Navigatie.NAAR_BOVEN -> kiesKnop(plek % kolommen() * thuisKnoppen.size / kolommen())
            voorVerplaatsen != null -> verplaatsNaar(doel)
            else -> kies(doel)
        }
    }

    // ---------------------------------------------------------------- Knoppen van de afstandsbediening

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val gewekt = inRust || appStartZo
        if (gewekt && event.action == KeyEvent.ACTION_DOWN) wekToets = event.keyCode
        wekUitRust()
        stopStartApp()
        if (event.keyCode == wekToets) {
            if (event.action == KeyEvent.ACTION_UP) wekToets = 0
            return true
        }
        val richting = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Richting.LINKS
            KeyEvent.KEYCODE_DPAD_RIGHT -> Richting.RECHTS
            KeyEvent.KEYCODE_DPAD_UP -> Richting.OP
            KeyEvent.KEYCODE_DPAD_DOWN -> Richting.NEER
            else -> null
        }
        if (richting != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val eerst = currentFocus
                pijltje(richting)
                if (currentFocus !== eerst) window.decorView.playSoundEffect(SoundEffectConstants.CLICK)
            }
            return true
        }
        // Na lang drukken is OK nog ingedrukt. Dat mag niet meteen iets kiezen in het menu.
        if (okNogIngedrukt && event.keyCode in OK_KNOPPEN) {
            if (event.action == KeyEvent.ACTION_UP || event.repeatCount == 0) okNogIngedrukt = false
            if (event.action == KeyEvent.ACTION_UP || event.repeatCount > 0) return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Werkt op elke Android-versie van de Chromecast")
    override fun onBackPressed() {
        val terug = herstel
        when {
            menuOpen -> sluitMenu()
            lijsten.isNotEmpty() -> sluitLijst()
            voorVerplaatsen != null -> stopVerplaatsen(bewaren = false)
            terug != null -> {
                verander(terug.first)
                kies(zichtbaar().indexOf(terug.second).coerceAtLeast(0))
                meld(getString(R.string.staat_weer, naam(terug.second)))
            }
            // Ben je al op je startscherm, dan is er niets om naar terug te gaan.
            homeWerkt() -> kies(0)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- Rustscherm

    private fun drukBezig() = menuOpen || lijsten.isNotEmpty() || voorVerplaatsen != null || bezigMetBijwerken || appStartZo

    /** Na een tijdje niets doen zie je alleen nog de achtergrond en de klok. */
    private fun rust() {
        if (drukBezig()) return wekUitRust()
        inRust = true
        verbergMelding()
        // Doorzichtig, niet weg. Zo blijft de keuze staan waar hij stond.
        rustVakken().forEach { it.animate().alpha(0f).setDuration(1200).start() }
    }

    /** Alles weer in beeld, en opnieuw beginnen met tellen. */
    private fun wekUitRust() {
        scherm.removeCallbacks(gaRusten)
        val minuten = uiterlijk.rust.minuten
        if (minuten > 0 && inBeeld) scherm.postDelayed(gaRusten, minuten * 60_000L)
        if (!inRust) return
        inRust = false
        rustVakken().forEach { it.animate().alpha(1f).setDuration(200).start() }
    }

    private fun rustVakken() = thuisKnoppen + thuisVenster + hulp

    // ---------------------------------------------------------------- Een app die vanzelf start

    /** Je ziet eerst even wat er gaat gebeuren. Met elke toets hou je het tegen. */
    private fun bijOpstarten(intent: Intent) {
        if (!intent.getBooleanExtra(HomeDienst.OPGESTART, false)) return
        intent.removeExtra(HomeDienst.OPGESTART)
        val app = apps[opslag.startApp] ?: return
        appStartZo = true
        meld(getString(R.string.start_zo, app.naam), blijf = true)
        scherm.postDelayed(startApp, 7000)
    }

    private fun startNuDeApp() {
        if (!appStartZo) return
        stopStartApp()
        val app = apps[opslag.startApp] ?: return
        // Ben je intussen ergens anders, dan laten we je met rust.
        if (inBeeld) ga(app.openen(), app.naam)
    }

    private fun stopStartApp() {
        if (!appStartZo) return
        appStartZo = false
        scherm.removeCallbacks(startApp)
        verbergMelding()
    }

    // ---------------------------------------------------------------- Wat je met een app kunt doen

    private fun naam(pakket: String) = apps[pakket]?.naam.orEmpty()

    private fun tikOpTegel(pakket: String) {
        if (voorVerplaatsen != null) return stopVerplaatsen(bewaren = true)
        val app = apps[pakket] ?: return
        plek = zichtbaar().indexOf(pakket)
        opKnoppen = false
        verbergMelding()
        ga(app.openen(), app.naam)
    }

    private fun houdTegelVast(pakket: String): Boolean {
        if (voorVerplaatsen != null) return false
        val app = apps[pakket] ?: return false
        plek = zichtbaar().indexOf(pakket)
        opKnoppen = false
        verbergMelding()
        okNogIngedrukt = true
        val pagina = UpdatePlek.inPlayStore(this, pakket)
        openMenu(
            app.naam,
            listOf(
                Optie(R.string.verplaatsen, R.drawable.ic_verplaatsen) { if (pakket in zichtbaar()) begintVerplaatsen(app) },
                Optie(R.string.verbergen, R.drawable.ic_verbergen) { if (pakket in zichtbaar()) verberg(app) },
                Optie(if (pagina != null) R.string.bijwerken else R.string.bijwerken_in_app, R.drawable.ic_bijwerken) {
                    ga(pagina ?: app.openen(), app.naam)
                },
                Optie(R.string.groep_kiezen, R.drawable.ic_groep) {
                    if (pakket in zichtbaar()) openLijst(instellingen.kiesGroep(pakket, app.naam))
                },
                Optie(R.string.info, R.drawable.ic_info) {
                    ga(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pakket, null)), app.naam)
                },
                Optie(R.string.annuleren, R.drawable.ic_annuleren) {},
            ),
        )
        return true
    }

    /** Eén knop in een menu. Het menu gaat altijd eerst dicht. Daarna gebeurt [doe]. */
    private class Optie(val naam: Int, val plaatje: Int, val doe: () -> Unit)

    private fun openMenu(titel: String, opties: List<Optie>, inhoud: View? = null, breed: Int = 680) {
        menuOpen = true
        menuKnoppen = opties.map { optie ->
            knop(optie.naam, optie.plaatje, grootte = 36) { sluitMenu(); optie.doe() }
        }
        val blad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = vlak(VLAK_DICHT, 28)
            val rand = maat.px(36)
            setPadding(rand, rand, rand, rand)
            val kop = tekst(46, vet = true).apply { setPadding(0, 0, 0, maat.px(16)); maxLines = 2; text = titel }
            addView(kop, MATCH_PARENT, WRAP_CONTENT)
            inhoud?.let { addView(it, MATCH_PARENT, WRAP_CONTENT) }
            menuKnoppen.forEach { knop ->
                addView(knop, LinearLayout.LayoutParams(MATCH_PARENT, maat.px(84)).apply { topMargin = maat.px(12) })
            }
        }
        menu.removeAllViews()
        menu.addView(blad, FrameLayout.LayoutParams(maat.px(breed), WRAP_CONTENT, Gravity.CENTER))
        menu.visibility = View.VISIBLE
        menuKnoppen[0].requestFocus()
    }

    private fun sluitMenu() {
        menuOpen = false
        lijsten.lastOrNull()?.let { kiesRegel(it.plek) } ?: if (opKnoppen) kiesKnop(plek) else kies(plek)
        menu.visibility = View.GONE
        menu.removeAllViews()
        naMenu.also { naMenu = {} }()
        verwerkWachtendeApps()
    }

    private fun uitlegVak(uitleg: String) = tekst(32).apply {
        text = uitleg
        setTextColor(GRIJS)
        setLineSpacing(maat.f(8), 1f)
        setPadding(0, 0, 0, maat.px(24))
    }

    private fun verberg(app: App) {
        val eerst = indeling
        verander(indeling.verberg(app.pakket))
        kies(plek)
        meld(getString(R.string.is_verborgen, app.naam))
        herstel = eerst to app.pakket
    }

    private fun verander(nieuw: Indeling) {
        indeling = nieuw
        opslag.indeling = nieuw
        tekenAlles()
    }

    private fun begintVerplaatsen(app: App) {
        voorVerplaatsen = zichtbaar()
        teVerplaatsen = app.pakket
        toonVerplaatsen()
    }

    private fun verplaatsNaar(doel: Int) {
        val volgorde = zichtbaar().toMutableList()
        volgorde.add(doel, volgorde.removeAt(plek))
        indeling = indeling.herschik(volgorde)
        tekenAlles()
        kies(doel)
    }

    private fun stopVerplaatsen(bewaren: Boolean) {
        val eerst = voorVerplaatsen ?: return
        val pakket = teVerplaatsen.orEmpty()
        voorVerplaatsen = null
        teVerplaatsen = null
        if (!bewaren) indeling = indeling.herschik(eerst)
        verander(indeling)
        toonVerplaatsen()
        kies(zichtbaar().indexOf(pakket).coerceAtLeast(0))
        if (bewaren) meld(getString(R.string.staat_hier, naam(pakket)))
        verwerkWachtendeApps()
    }

    private fun toonVerplaatsen() {
        val bezig = voorVerplaatsen != null
        tegels.forEach { (pakket, tegel) ->
            tegel.verplaatst = bezig && pakket == teVerplaatsen
            tegel.alpha = if (bezig && pakket != teVerplaatsen) .45f else 1f
        }
        toonHulp()
    }

    /** Opent een ander scherm. Lukt dat niet, dan zeggen we dat, en gebeurt er verder niets. */
    private fun ga(waarheen: Intent, naam: String) {
        try {
            startActivity(waarheen)
        } catch (e: RuntimeException) {
            meld(getString(R.string.opent_niet, naam))
        }
    }

    private fun naarGewoonStartscherm() {
        if (!Google.open(this)) meld(getString(R.string.opent_niet, getString(R.string.gewoon_startscherm)))
    }

    // ---------------------------------------------------------------- De Home-knop

    /** De Home-knop, terwijl Thuis al open is of net weer in beeld komt. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action != HomeDienst.HOME) return
        wekUitRust()
        val stondVoor = inBeeld
        if (menuOpen) sluitMenu()
        if (voorVerplaatsen != null) stopVerplaatsen(bewaren = false)
        while (lijsten.isNotEmpty()) sluitLijst()
        // Was je al in Thuis, dan ga je naar het begin. Kom je uit een app, dan blijf je bij die app.
        if (stondVoor) kies(0)
        bijOpstarten(intent)
    }

    private fun homeWerkt() = opslag.homeAan && HomeDienst.magWerken(this)

    /** Android kan de dienst uitzetten, bijvoorbeeld na een update. Dan vertellen we dat rustig. */
    private fun kijkNaarHomeKnop() {
        if (opslag.homeAan && opslag.homeGebruikt && !HomeDienst.magWerken(this) && !menuOpen) meld(getString(R.string.home_gestopt))
    }

    private fun kiesHomeKnop() {
        verbergMelding()
        if (HomeDienst.magWerken(this)) {
            opslag.homeAan = !opslag.homeAan
            HomeDienst.keuzeVeranderd()
            tekenPaneel()
            return meld(getString(if (opslag.homeAan) R.string.home_nu_thuis else R.string.home_nu_google))
        }
        openMenu(
            getString(R.string.home_vraag),
            listOf(
                Optie(R.string.home_open, R.drawable.ic_instellingen) {
                    opslag.homeAan = true
                    val gelukt = listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)
                        .any { runCatching { startActivity(Intent(it)) }.isSuccess }
                    if (!gelukt) meld(getString(R.string.opent_niet, getString(R.string.instellingen)))
                },
                Optie(R.string.annuleren, R.drawable.ic_annuleren) {},
            ),
            uitlegVak(getString(R.string.home_uitleg)),
            breed = 960,
        )
    }

    // ---------------------------------------------------------------- Aanpassen

    /** Opent een lijst in het paneel. Terug gaat steeds één lijst terug, naar dezelfde plek. */
    private fun openLijst(lijst: Lijst) {
        verbergMelding()
        lijsten += lijst
        tekenPaneel()
        paneelRooster.schuifNaar(0, meteen = true)
        kiesRegel(lijst.plek, meteen = true)
        toonHulp()
    }

    private fun sluitLijst() {
        verbergMelding()
        lijsten.removeAt(lijsten.size - 1)
        val lijst = lijsten.lastOrNull()
        if (lijst == null) {
            // Eerst de keuze terugzetten, dan pas het paneel weg. Anders kiest Android zelf iets.
            // Kwam je van een app, dan ga je terug naar die app.
            if (opKnoppen) kiesKnop(plek) else kies(plek)
            paneel.visibility = View.GONE
            toonHulp()
        } else {
            tekenPaneel()
            kiesRegel(lijst.plek, meteen = true)
        }
    }

    private fun kiesRegel(nieuw: Int, meteen: Boolean = false) {
        val lijst = lijsten.lastOrNull() ?: return
        if (paneelRooster.vakken.isEmpty()) return
        lijst.plek = nieuw.coerceIn(0, paneelRooster.vakken.size - 1)
        paneelRooster.schuifNaar(lijst.plek, meteen)
        paneelRooster.vakken[lijst.plek].requestFocus()
    }

    private fun tekenPaneel() {
        val lijst = lijsten.lastOrNull() ?: return
        val regels = lijst.regels()
        while (rijen.size < regels.size) {
            val i = rijen.size
            rijen += Rij(this, maat).apply {
                setOnClickListener {
                    lijsten.lastOrNull()?.plek = i
                    regel?.doe?.invoke()
                }
            }
        }
        regels.forEachIndexed { i, regel -> rijen[i].regel = regel }
        paneelRooster.vakken = rijen.take(regels.size)
        paneelTitel.text = lijst.titel
        paneel.visibility = View.VISIBLE
    }

    private val bediening = object : Bediening {
        override val uiterlijk get() = this@MainActivity.uiterlijk
        override val heeftEigenFoto get() = foto.heeftEigen
        override fun tekst(id: Int, vararg extra: Any) = getString(id, *extra)
        override fun keuzes(id: Int) = resources.getStringArray(id).toList()
        override fun open(lijst: Lijst) = openLijst(lijst)
        override fun kies(nieuw: Uiterlijk) = kiesUiterlijk(nieuw)
        override fun apps() = this@MainActivity.apps.values.map { Triple(it.pakket, it.naam, it.pakket !in indeling.verborgen) }
        override fun toonOfVerberg(pakket: String) {
            verbergMelding()
            verander(if (pakket in indeling.verborgen) indeling.toon(pakket) else indeling.verberg(pakket))
        }
        override fun groep(pakket: String) = indeling.groep(pakket)
        override fun groepen(): List<Pair<Groep, Int>> {
            val gebruikt = blokken().map { it.first to it.second.size }
            return gebruikt + (Groep.entries - gebruikt.map { it.first }.toSet()).map { it to 0 }
        }
        override fun zetInGroep(pakket: String, groep: Groep) {
            verbergMelding()
            val gekozen = gekozenApp()
            verander(indeling.zetIn(pakket, groep))
            blijfBij(gekozen)
        }
        override fun verschuifGroep(groep: Groep, stap: Int) {
            verbergMelding()
            val gekozen = gekozenApp()
            verander(indeling.verschuif(groep, stap, blokken().map { it.first }))
            blijfBij(gekozen)
        }
        override fun terug() = sluitLijst()
        override fun erIsEenNieuweVersie() = erIsEenNieuwe()
        override fun werkBij() = this@MainActivity.werkBij()
        override fun nieuweApps() = toonNieuweApps()
        override fun eigenFoto() = toonSturen()
        override fun gewoonStartscherm() = naarGewoonStartscherm()
        override fun homeKnop() = if (HomeDienst.magWerken(this@MainActivity)) opslag.homeAan else null
        override fun startApp() = opslag.startApp.ifEmpty { null }
        override fun kiesStartApp(pakket: String?) {
            verbergMelding()
            opslag.startApp = pakket.orEmpty()
            tekenPaneel()
        }
        override fun kiesHomeKnop() = this@MainActivity.kiesHomeKnop()
        override fun kopieVan() = opslag.kopieTijd.takeIf { it > 0 }?.let {
            getString(R.string.kopie_van, SimpleDateFormat("d MMMM, HH:mm", NL).format(Date(it)))
        }
        override fun maakKopie() {
            opslag.kopie = Kopie(indeling, uiterlijk)
            tekenPaneel()
            meld(getString(R.string.kopie_gemaakt))
        }
        override fun zetKopieTerug() {
            val kopie = opslag.kopie ?: return
            vraag(R.string.kopie_vraag, R.string.kopie_vraag_uitleg, R.string.kopie_ja) { zetTerug(kopie, R.string.kopie_teruggezet) }
        }
        override fun kopieNaarTelefoon() = toonSturen()
        override fun naarStandaard() =
            vraag(R.string.standaard_vraag, R.string.standaard_uitleg, R.string.standaard_ja) {
                zetTerug(Kopie(Indeling(), Uiterlijk()), R.string.standaard_klaar)
            }
    }

    /** Een app kan opschuiven als er een groep verandert. De keuze gaat dan mee. */
    private fun blijfBij(pakket: String?) {
        if (pakket != null) kies(zichtbaar().indexOf(pakket).coerceAtLeast(0))
    }

    private fun vraag(titel: Int, uitleg: Int, ja: Int, doe: () -> Unit) = openMenu(
        getString(titel),
        listOf(Optie(R.string.annuleren, R.drawable.ic_annuleren) {}, Optie(ja, R.drawable.ic_vink, doe)),
        uitlegVak(getString(uitleg)),
        breed = 860,
    )

    private fun zetTerug(kopie: Kopie, gelukt: Int) {
        indeling = kopie.indeling.metNieuwe(apps.keys.toList())
        opslag.indeling = indeling
        kiesUiterlijk(if (kopie.uiterlijk.achtergrond == Achtergrond.EIGEN && !foto.heeftEigen) kopie.uiterlijk.copy(achtergrond = Achtergrond.PAARS) else kopie.uiterlijk)
        meld(getString(gelukt))
    }

    private fun kiesUiterlijk(nieuw: Uiterlijk) {
        verbergMelding()
        val eerst = uiterlijk
        uiterlijk = nieuw
        opslag.uiterlijk = nieuw
        pasUiterlijkToe()
        if (nieuw.tegels != eerst.tegels || nieuw.ruimte != eerst.ruimte || nieuw.hoeken != eerst.hoeken) {
            // Elk plaatje is precies op maat. Andere tegels hebben dus nieuwe plaatjes nodig.
            plaatjes.clear()
            zoekApps()
        }
        tekenAlles()
    }

    private fun pasUiterlijkToe() {
        val kleuren = uiterlijk.achtergrond
        if (kleuren != getekend) {
            getekend = kleuren
            val midden = Kleur.meng(kleuren.onder, kleuren.boven, .2f)
            alles.background = GradientDrawable(
                GradientDrawable.Orientation.BL_TR, intArrayOf(kleuren.onder, midden, kleuren.boven),
            )
            laadAchtergrond(kleuren)
        }
        datum.visibility = if (uiterlijk.datum) View.VISIBLE else View.INVISIBLE
        datum.setTextSize(TypedValue.COMPLEX_UNIT_PX, maat.f(32) * uiterlijk.letters.keer.coerceAtMost(1.2f))
        hulp.setTextSize(TypedValue.COMPLEX_UNIT_PX, maat.f(30) * uiterlijk.letters.keer)
        vormRooster()
    }

    /** Het plaatje komt in plaats van het verloop. Er ligt dus nooit meer dan één laag. */
    private fun laadAchtergrond(achtergrond: Achtergrond) {
        val beeld = resources.displayMetrics
        appWerker.execute {
            val gelezen = foto.laad(achtergrond, beeld.widthPixels, beeld.heightPixels)
            opScherm { if (getekend == achtergrond) alles.background = BitmapDrawable(resources, gelezen) }
        }
    }

    // ---------------------------------------------------------------- Nieuwe apps, en sturen van telefoon of computer

    private fun toonNieuweApps() {
        verbergMelding()
        openMenu(
            getString(R.string.nieuwe_apps),
            listOf(
                Optie(R.string.play_store, R.drawable.ic_winkel) { openPlayStore() },
                Optie(R.string.van_telefoon, R.drawable.ic_telefoon) {
                    // Dit vragen we vooraf. Android kan Thuis herstarten als je het aanzet.
                    if (bijwerker.magInstalleren()) toonSturen() else openToestemming(R.string.app_mag_niet, ::toonSturen)
                },
                Optie(R.string.annuleren, R.drawable.ic_annuleren) {},
            ),
            uitlegVak(getString(R.string.nieuwe_apps_uitleg)),
        )
    }

    /** Google TV verstopt de Play Store in zijn eigen startscherm, maar openen kan gewoon. */
    private fun openPlayStore() {
        val winkel = packageManager.getLeanbackLaunchIntentForPackage(UpdatePlek.PLAY_STORE)
            ?: packageManager.getLaunchIntentForPackage(UpdatePlek.PLAY_STORE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=")).setPackage(UpdatePlek.PLAY_STORE)
        ga(winkel, getString(R.string.play_store))
    }

    /** Laat de code zien waarmee je telefoon of computer iets kan sturen. */
    private fun toonSturen() {
        verbergMelding()
        val adres = Ontvanger.zoekAdres() ?: return meld(getString(R.string.stuur_geen_wifi))
        val nieuw = try {
            val pagina = resources.openRawResource(R.raw.stuur).use { it.readBytes().toString(Charsets.UTF_8) }
            Ontvanger(cacheDir, pagina, bijOntvangen)
        } catch (e: IOException) {
            return meld(getString(R.string.stuur_geen_wifi))
        }
        val basis = "$adres:${nieuw.poort}"
        val stand = uitlegVak(getString(R.string.stuur_wacht))
        val uitleg = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(uitlegVak(getString(R.string.stuur_scan)))
            addView(uitlegVak(getString(R.string.stuur_typ, basis, nieuw.code.chunked(3).joinToString(" "))))
            addView(stand)
        }
        val inhoud = LinearLayout(this).apply {
            addView(QrVak(context, "http://$basis/${nieuw.code}"), LinearLayout.LayoutParams(maat.px(444), maat.px(444)).apply { bottomMargin = maat.px(24) })
            addView(uitleg, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = maat.px(40) })
        }
        openMenu(getString(R.string.van_telefoon), listOf(Optie(R.string.klaar, 0) {}), inhoud, breed = 1200)
        ontvanger = nieuw
        stuurStand = stand
        // Anders gaat de schermbeveiliging aan terwijl je op je telefoon zoekt.
        alles.keepScreenOn = true
        naMenu = {
            nieuw.stop()
            ontvanger = null
            stuurStand = null
            alles.keepScreenOn = false
        }
        nieuw.start()
    }

    private val bijOntvangen = object : Ontvanger.Gebeurt {
        override fun voortgang(procent: Int) = opScherm { stuurStand?.text = getString(R.string.stuur_bezig, procent) }

        override fun teVaakFout() = opScherm {
            if (ontvanger != null) sluitMenu()
            meld(getString(R.string.stuur_dicht))
        }

        override fun foto(bestand: File): String? {
            val beeld = resources.displayMetrics
            val gelukt = foto.bewaar(bestand, beeld.widthPixels, beeld.heightPixels)
            opScherm {
                if (gelukt) {
                    if (ontvanger != null) sluitMenu()
                    getekend = null
                    kiesUiterlijk(uiterlijk.copy(achtergrond = Achtergrond.EIGEN))
                    meld(getString(R.string.foto_staat_er))
                } else stuurStand?.setText(R.string.foto_kapot)
            }
            return if (gelukt) null else getString(R.string.foto_kapot)
        }

        override fun kopie() = Kopie(indeling, uiterlijk).naarTekst()

        override fun kopieTerug(tekst: String): String? {
            val kopie = Kopie.uitTekst(tekst) ?: return getString(R.string.kopie_kapot)
            opScherm {
                if (ontvanger != null) sluitMenu()
                zetTerug(kopie, R.string.kopie_teruggezet)
            }
            return null
        }

        override fun app(bestand: File, herkomst: String?): String? {
            // Heb je het scherm al dichtgedaan? Dan installeren we ook niets meer.
            if (ontvanger == null) return getString(R.string.stuur_wacht)
            val app = appInstalleren.bekijk(bestand, herkomst)
            opScherm { if (app != null) vraagInstalleren(app) else stuurStand?.setText(R.string.app_kapot) }
            return if (app != null) null else getString(R.string.app_kapot)
        }
    }

    /** Eerst zie je welke app het is en waar hij vandaan komt. Daarna vraagt Android het zelf ook nog. */
    private fun vraagInstalleren(app: NieuweApp) {
        if (ontvanger == null) return appInstalleren.gooiWeg()
        sluitMenu()
        val van = if (app.herkomst != null) getString(R.string.app_van_link, app.herkomst) else getString(R.string.app_van_wifi)
        val mb = (app.bestand.length() / (1024 * 1024)).toInt().coerceAtLeast(1)
        var doorgaan = false
        openMenu(
            getString(if (app.alAanwezig) R.string.app_vraag_update else R.string.app_vraag, app.naam),
            listOf(
                Optie(R.string.installeren, R.drawable.ic_bijwerken) { doorgaan = true; installeer(app) },
                Optie(R.string.annuleren, R.drawable.ic_annuleren) {},
            ),
            uitlegVak(getString(R.string.app_uitleg, app.versie, mb, van)),
            breed = 900,
        )
        // Zeg je nee, dan hoeft het bestand niet op je Chromecast te blijven.
        naMenu = { scherm.post { if (!doorgaan) appInstalleren.gooiWeg() } }
    }

    private fun installeer(app: NieuweApp) {
        if (!bijwerker.magInstalleren()) return openToestemming(R.string.app_mag_niet) { installeer(app) }
        meld(getString(R.string.app_bezig, app.naam), blijf = true)
        opNet {
            try {
                appInstalleren.installeer(app)
                opScherm(::verbergMelding)
            } catch (e: Exception) {
                opScherm { meld(getString(R.string.app_mislukt, app.naam)) }
            }
        }
    }

    // ---------------------------------------------------------------- Bijwerken

    /** Kijkt hooguit één keer per dag. Geen internet? Dan merk je er niets van. */
    private fun kijkStilNaarNieuweVersie() {
        val nu = System.currentTimeMillis()
        if (nu - opslag.laatstGekeken in 0 until 24 * 60 * 60 * 1000L) return
        opNet {
            val uitgave = try { bijwerker.nieuwste() } catch (e: Exception) { return@opNet }
            opslag.laatstGekeken = nu
            opslag.nieuwsteVersie = uitgave.nummer
            opScherm {
                tekenAlles()
                val rustig = !menuOpen && voorVerplaatsen == null && herstel == null && !bezigMetBijwerken && !appStartZo
                if (erIsEenNieuwe() && rustig) meld(getString(R.string.versie_er_is))
            }
        }
    }

    private fun erIsEenNieuwe() = opslag.nieuwsteVersie > BuildConfig.VERSION_CODE

    private fun werkBij() {
        if (bezigMetBijwerken) return
        bezigMetBijwerken = true
        meld(getString(R.string.versie_kijken), blijf = true)
        opNet {
            try {
                val uitgave = bijwerker.nieuwste()
                opslag.laatstGekeken = System.currentTimeMillis()
                opslag.nieuwsteVersie = uitgave.nummer
                when {
                    uitgave.nummer <= BuildConfig.VERSION_CODE ->
                        klaarMetBijwerken(getString(R.string.versie_nieuwste, BuildConfig.VERSION_NAME))
                    !bijwerker.magInstalleren() -> opScherm(::vraagToestemming)
                    else -> {
                        bijwerker.installeer(uitgave) { procent ->
                            opScherm { meld(getString(R.string.versie_ophalen, procent), blijf = true) }
                        }
                        opScherm { if (bezigMetBijwerken) meld(getString(R.string.versie_bijna), blijf = true) }
                        // Komt er geen antwoord van Android, dan mag je het gewoon opnieuw proberen.
                        scherm.postDelayed({ bezigMetBijwerken = false; verbergMelding() }, 60_000)
                    }
                }
            } catch (e: Bijwerker.GeenUitgave) {
                klaarMetBijwerken(getString(R.string.versie_geen_uitgave))
            } catch (e: Bijwerker.Kapot) {
                klaarMetBijwerken(getString(R.string.versie_kapot))
            } catch (e: IOException) {
                klaarMetBijwerken(getString(R.string.versie_geen_internet))
            } catch (e: Exception) {
                klaarMetBijwerken(getString(R.string.versie_mislukt))
            }
        }
    }

    private fun klaarMetBijwerken(tekst: String) = opScherm {
        bezigMetBijwerken = false
        tekenAlles()
        meld(tekst)
    }

    private fun vraagToestemming() {
        bezigMetBijwerken = false
        openToestemming(R.string.versie_mag_niet, ::werkBij)
    }

    private fun openToestemming(uitleg: Int, daarna: () -> Unit) {
        val open = bijwerker.vraagToestemming()
        naToestemming = daarna.takeIf { open }
        meld(getString(if (open) uitleg else R.string.versie_geen_scherm), blijf = true)
    }

    private fun opNet(werk: () -> Unit) {
        try { netWerker.execute(werk) } catch (e: RejectedExecutionException) { /* Thuis sluit net. */ }
    }

    // ---------------------------------------------------------------- Tekst op het scherm

    private fun toonTijd() {
        val nu = Date()
        klok.text = SimpleDateFormat("HH:mm", NL).format(nu)
        datum.text = SimpleDateFormat("EEEE d MMMM", NL).format(nu)
    }

    private fun meld(tekst: String, blijf: Boolean = false) {
        herstel = null
        scherm.removeCallbacks(meldingWeg)
        melding.text = tekst
        melding.visibility = View.VISIBLE
        hulp.visibility = View.INVISIBLE
        if (!blijf) scherm.postDelayed(meldingWeg, 6000)
    }

    private fun verbergMelding() {
        herstel = null
        scherm.removeCallbacks(meldingWeg)
        melding.visibility = View.GONE
        toonHulp()
    }

    private fun toonHulp() {
        val tekst = when {
            voorVerplaatsen != null -> R.string.hulp_verplaatsen
            lijsten.isNotEmpty() -> R.string.hulp_paneel
            else -> R.string.hulp_thuis
        }
        hulp.text = getText(tekst)
        // Bij verplaatsen en instellen blijft de uitleg altijd staan.
        val nodig = uiterlijk.uitleg || lijsten.isNotEmpty() || voorVerplaatsen != null
        hulp.visibility = if (!nodig || aantal() == 0 && lijsten.isEmpty() || melding.visibility == View.VISIBLE) View.INVISIBLE else View.VISIBLE
    }

    /** Zet alle vakken goed. Bestaande vakken worden opnieuw gebruikt. */
    private fun tekenAlles() {
        tegels.keys.retainAll(apps.keys)
        thuisRooster.vakken = zichtbaar().map { pakket ->
            tegels.getOrPut(pakket) {
                Tegel(this, maat).apply {
                    setOnClickListener { tikOpTegel(pakket) }
                    setOnLongClickListener { houdTegelVast(pakket) }
                }
            }.apply {
                app = apps[pakket]
                plaatje = plaatjes[pakket]?.second
                tekst = naamGrootte()
                hoek = uiterlijk.hoeken.maat
            }
        }
        zetKoppen()
        tekenPaneel()
        leeg.text = getString(if (gezocht) R.string.leeg else R.string.zoeken)
        leeg.visibility = if (thuisRooster.vakken.isEmpty()) View.VISIBLE else View.GONE
        toonHulp()
    }

    /** Zolang je geen groepen maakt, staan er ook geen kopjes. */
    private fun zetKoppen() {
        val blokken = blokken()
        val metKoppen = blokken.any { it.first != Groep.OVERIG }
        val namen = resources.getStringArray(R.array.groepen)
        thuisRooster.zetGroepen(blokken.map { it.second.size }, if (!metKoppen) emptyList() else blokken.map { (groep, _) ->
            koppen.getOrPut(groep) {
                tekst(KOP, vet = true).apply { text = namen[groep.ordinal]; gravity = Gravity.TOP; maxLines = 1 }
            }.apply { setTextSize(TypedValue.COMPLEX_UNIT_PX, maat.f(KOP) * uiterlijk.letters.keer) }
        })
    }

    // ---------------------------------------------------------------- Het scherm opbouwen

    private fun vormRooster() {
        val tegels = uiterlijk.tegels
        val hoogte = Tegel.beeldHoogte(tegelBreedte()) + if (uiterlijk.namen) maat.px(naamGrootte() + 26) else 0
        val tussen = maat.px(uiterlijk.ruimte.maat)
        thuisRooster.kopHoogte = Math.round(maat.f(KOP) * uiterlijk.letters.keer) + maat.px(32)
        // Wat niet past, komt in beeld door omlaag te gaan.
        thuisRooster.vorm(tegels.opRij, hoogte, tussen, maat.px(ONDER - BOVEN))
    }

    private fun tegelBreedte(): Int {
        val n = uiterlijk.tegels.opRij
        return (maat.px(1920) - 2 * maat.px(ZIJKANT) - (n - 1) * maat.px(uiterlijk.ruimte.maat)) / n
    }

    /** Nul betekent: geen namen onder de tegels. */
    private fun naamGrootte() = if (uiterlijk.namen) Math.round(uiterlijk.tegels.tekst * uiterlijk.letters.keer) else 0

    private fun bouwScherm(): View {
        alles = FrameLayout(this)

        thuisLaag = FrameLayout(this)
        klok = tekst(64, vet = true).apply { fontFeatureSettings = "tnum" }
        datum = tekst(32).apply { setTextColor(GRIJS); setPadding(maat.px(24), maat.px(20), 0, 0) }
        thuisKnoppen = listOf(
            knop(R.string.aanpassen, R.drawable.ic_aanpassen) { openLijst(instellingen.begin()) },
            knop(R.string.instellingen, R.drawable.ic_instellingen) {
                ga(Intent(Settings.ACTION_SETTINGS), getString(R.string.instellingen))
            },
        )
        thuisLaag.addView(bovenbalk(listOf(klok, datum), thuisKnoppen), balkPlek())
        thuisRooster = Rooster(this)
        thuisVenster = venster(thuisLaag, thuisRooster, Tegel.UITSTEEK)
        leeg = tekst(52).apply { gravity = Gravity.CENTER }
        thuisLaag.addView(leeg, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))

        hulp = tekst(30).apply { setTextColor(GRIJS) }
        val onder = FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM)
        onder.setMargins(maat.px(ZIJKANT), 0, maat.px(ZIJKANT), maat.px(54))

        melding = tekst(34).apply {
            setTextColor(DONKER)
            background = vlak(Color.WHITE, RONDING_KNOP)
            setPadding(maat.px(28), maat.px(20), maat.px(28), maat.px(20))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
            elevation = 0f
            // Een melding komt nooit onder het paneel.
            maxWidth = maat.px(1920 - PANEEL - ZIJKANT - 40)
        }
        val meldingPlek = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM)
        meldingPlek.setMargins(maat.px(ZIJKANT), 0, maat.px(ZIJKANT), maat.px(40))

        alles.addView(thuisLaag, MATCH_PARENT, MATCH_PARENT)
        alles.addView(bouwPaneel(), FrameLayout.LayoutParams(maat.px(PANEEL), MATCH_PARENT, Gravity.END))
        alles.addView(hulp, onder)
        alles.addView(melding, meldingPlek)
        alles.addView(bouwMenu(), MATCH_PARENT, MATCH_PARENT)
        pasUiterlijkToe()
        return alles
    }

    private fun bouwPaneel(): View {
        val rand = maat.px(40)
        val boven = maat.px(132)
        paneelTitel = tekst(46, vet = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        paneelRooster = Rooster(this).apply {
            val hoogte = resources.displayMetrics.heightPixels - boven - maat.px(40)
            vorm(1, maat.px(REGEL), maat.px(REGEL_TUSSEN), hoogte)
        }
        paneel = FrameLayout(this).apply {
            setBackgroundColor(PANEEL_KLEUR)
            visibility = View.GONE
            isClickable = true
            isFocusable = false
            addView(paneelTitel, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(rand, maat.px(56), rand, 0) })
            val raam = FrameLayout(context).apply { addView(paneelRooster, MATCH_PARENT, WRAP_CONTENT) }
            addView(raam, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { setMargins(rand, boven, rand, 0) })
        }
        return paneel
    }

    private fun bouwMenu(): View {
        menu = FrameLayout(this).apply {
            setBackgroundColor(0xB80D0A0C.toInt())
            isClickable = true
            isFocusable = false
            visibility = View.GONE
        }
        return menu
    }

    private fun balkPlek() = FrameLayout.LayoutParams(MATCH_PARENT, maat.px(100)).apply {
        topMargin = maat.px(54)
    }

    private fun bovenbalk(links: List<View>, rechts: List<View>) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(maat.px(ZIJKANT), 0, maat.px(ZIJKANT), 0)
        links.forEachIndexed { i, view ->
            val laatste = i == links.size - 1
            addView(view, LinearLayout.LayoutParams(if (laatste) 0 else WRAP_CONTENT, WRAP_CONTENT, if (laatste) 1f else 0f))
        }
        rechts.forEach { view ->
            addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, maat.px(68)).apply { leftMargin = maat.px(16) })
        }
    }

    /**
     * Een raam op het rooster. Wat erbuiten valt, zie je niet. De ruimte voor een gekozen
     * vak zit in het rooster zelf, dus het raam begint zoveel eerder.
     */
    private fun venster(laag: FrameLayout, rooster: Rooster, uitsteek: Int) = FrameLayout(this).apply {
        val zij = maat.px(ZIJKANT) - maat.px(uitsteek)
        setPadding(zij, 0, zij, 0)
        addView(rooster, MATCH_PARENT, WRAP_CONTENT)
        val plek = FrameLayout.LayoutParams(MATCH_PARENT, maat.px(ONDER) - maat.px(BOVEN) + maat.px(uitsteek))
        plek.topMargin = maat.px(BOVEN) - maat.px(uitsteek)
        laag.addView(this, plek)
    }

    private fun tekst(grootte: Int, vet: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, maat.f(grootte))
        typeface = if (vet) maat.vet else maat.gewoon
        setTextColor(Color.WHITE)
        includeFontPadding = false
    }

    private fun knop(
        naam: Int, plaatje: Int = 0, grootte: Int = 32, bijOk: () -> Unit,
    ) = tekst(grootte).apply {
        val gekozen = intArrayOf(android.R.attr.state_focused)
        val kleuren = ColorStateList(arrayOf(gekozen, intArrayOf()), intArrayOf(DONKER, Color.WHITE))
        setText(naam)
        setTextColor(kleuren)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(maat.px(24), 0, maat.px(24), 0)
        background = StateListDrawable().apply {
            addState(gekozen, vlak(Color.WHITE, RONDING_KNOP))
            addState(intArrayOf(), vlak(VLAK, RONDING_KNOP))
        }
        if (plaatje != 0) {
            val beeld = getDrawable(plaatje)!!.mutate()
            beeld.setTintList(kleuren)
            beeld.setBounds(0, 0, maat.px(grootte), maat.px(grootte))
            setCompoundDrawables(beeld, null, null, null)
            compoundDrawablePadding = maat.px(14)
        }
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { bijOk() }
    }

    private fun vlak(kleur: Int, ronding: Int) = GradientDrawable().apply {
        setColor(kleur)
        cornerRadius = maat.f(ronding)
    }

    private companion object {
        val NL: Locale = Locale.forLanguageTag("nl-NL")
        val OK_KNOPPEN = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
        /** Hoe breed het paneel met instellingen is. */
        const val PANEEL = 640
        const val REGEL = 82
        const val REGEL_TUSSEN = 9
        /** Zo groot zijn de letters van een kopje boven een groep. */
        const val KOP = 34
        /** Links en rechts blijft altijd evenveel vrij. */
        const val ZIJKANT = 96
        /** Hier begint de eerste rij, en hier houdt het deel met de tegels op. */
        const val BOVEN = 205
        const val ONDER = 950
    }
}
