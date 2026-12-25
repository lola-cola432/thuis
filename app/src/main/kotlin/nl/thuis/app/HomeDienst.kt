package nl.thuis.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** Het startscherm van Google. Dat blijft altijd op de Chromecast staan. */
object Google {
    /** Google TV en het oudere Android TV. */
    private val PAKKETTEN = listOf("com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher")

    private fun home() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * De weg terug. We noemen het startscherm bij naam, want een ander startscherm kan de
     * Home-knop hebben overgenomen. Lukt dat niet, dan doen we hetzelfde als de Home-knop.
     */
    fun open(context: Context): Boolean {
        HomeDienst.googleMag = true
        return (PAKKETTEN.map { home().setPackage(it) } + home())
            .any { runCatching { context.startActivity(it) }.isSuccess }
    }

    /**
     * Is dit het hoofdscherm van Google, of de vraag wie er kijkt die daarvoor komt? Andere schermen van Google, zoals zoeken met je
     * stem, laten we met rust.
     */
    fun isStartscherm(context: Context, pakket: String, scherm: String) =
        pakket in PAKKETTEN && (scherm.endsWith(".ProfileChooserActivity") || context.packageManager.queryIntentActivities(home().setPackage(pakket), 0)
            .any { scherm == it.activityInfo.name || scherm == it.activityInfo.targetActivity })
}

/**
 * Laat de Home-knop Thuis openen, en zet Thuis in beeld als de Chromecast opstart.
 *
 * Android laat dat alleen toe aan een toegankelijkheidsdienst. Je zet hem zelf aan bij
 * Toegankelijkheid. Deze dienst doet alleen dit:
 * - hij kijkt of een toets de Home-knop is. Alle andere toetsen gaan meteen door;
 * - hij hoort het als het startscherm van Google opent. Wat erop staat, kan hij niet lezen.
 *
 * Er wordt niets bewaard en niets verstuurd.
 */
class HomeDienst : AccessibilityService() {
    private val klok = Handler(Looper.getMainLooper())
    private lateinit var opslag: Opslag
    private var luistert = false
    private var lang = false
    /** Wanneer Thuis het van Google overnam. Zo kan het nooit heen en weer blijven springen. */
    private val overnames = ArrayDeque<Long>()

    private val langIngedrukt = Runnable { lang = true; Google.open(this) }
    private val schermUit = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { googleMag = false }
    }

    override fun onServiceConnected() {
        opslag = Opslag(this)
        opslag.homeGebruikt = true
        nu = this
        pasToe()
        if (!luistert) registerReceiver(schermUit, IntentFilter(Intent.ACTION_SCREEN_OFF))
        luistert = true
        // Net opgestart: dan staat Google er misschien al, en horen we dat niet meer.
        val keer = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
        val eersteKeer = keer != opslag.laatsteStart
        opslag.laatsteStart = keer
        if (opslag.homeAan && SystemClock.elapsedRealtime() < NET_OPGESTART) openThuis(opgestart = eersteKeer)
    }

    /** Staat het uit in Thuis, dan krijgt de dienst ook geen toetsen meer. */
    private fun pasToe() {
        val aan = opslag.homeAan
        serviceInfo = serviceInfo?.apply {
            flags = if (aan) flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            else flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
        } ?: return
    }

    public override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME || !opslag.homeAan) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                lang = false
                klok.removeCallbacks(langIngedrukt)
                klok.postDelayed(langIngedrukt, LANG)
            }
            KeyEvent.ACTION_UP -> {
                klok.removeCallbacks(langIngedrukt)
                if (!lang && !event.isCanceled) openThuis()
            }
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!opslag.homeAan || googleMag || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pakket = event.packageName?.toString() ?: return
        if (!Google.isStartscherm(this, pakket, event.className?.toString().orEmpty())) return
        val nu = SystemClock.elapsedRealtime()
        while (overnames.isNotEmpty() && nu - overnames.first() > 10_000) overnames.removeFirst()
        // Wil een ander startscherm ook vooraan? Dan geven we het op, tot je op Home drukt.
        if (overnames.size >= 4) { googleMag = true; return }
        overnames.addLast(nu)
        openThuis()
    }

    private fun openThuis(opgestart: Boolean = false) {
        googleMag = false
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).setAction(HOME).putExtra(OPGESTART, opgestart)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        nu = null
        klok.removeCallbacksAndMessages(null)
        if (luistert) unregisterReceiver(schermUit)
        super.onDestroy()
    }

    companion object {
        /** Zo weet Thuis dat je op de Home-knop drukte. */
        const val HOME = "nl.thuis.app.HOME"
        /** De Chromecast is net opgestart. Dan mag er een app vanzelf starten. */
        const val OPGESTART = "opgestart"
        private const val LANG = 700L
        private const val NET_OPGESTART = 3 * 60 * 1000L

        private var nu: HomeDienst? = null

        /** Je koos zelf voor Google. Dan blijft het staan, tot je weer op Home drukt of de tv uitzet. */
        var googleMag = false

        /** Staat de dienst aan bij Toegankelijkheid? Na een update of herstart kan hij uit staan. */
        fun magWerken(context: Context): Boolean {
            val dienst = ComponentName(context, HomeDienst::class.java)
            val aan = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return aan.orEmpty().split(":").any { ComponentName.unflattenFromString(it) == dienst }
        }

        fun keuzeVeranderd() { nu?.pasToe() }
    }
}
