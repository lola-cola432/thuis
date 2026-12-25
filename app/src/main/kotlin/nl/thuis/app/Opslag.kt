package nl.thuis.app

import android.content.Context

/** Bewaart je keuzes op de Chromecast zelf. */
class Opslag(context: Context) {
    private val la = context.getSharedPreferences("thuis", Context.MODE_PRIVATE)

    var indeling: Indeling
        get() = Indeling(
            regels("volgorde"), regels("verborgen").toSet(),
            Indeling.leesGroepen(la.getString("groepen", null).orEmpty()),
            Indeling.leesRangorde(la.getString("rangorde", null).orEmpty()),
        )
        set(nieuw) = la.edit()
            .putString("volgorde", nieuw.volgorde.joinToString("\n"))
            .putString("verborgen", nieuw.verborgen.joinToString("\n"))
            .putString("groepen", nieuw.groepenTekst())
            .putString("rangorde", nieuw.rangordeTekst())
            .apply()

    var uiterlijk: Uiterlijk
        get() = Uiterlijk.uitTekst(la.getString("uiterlijk", null).orEmpty())
        set(nieuw) = la.edit().putString("uiterlijk", nieuw.naarTekst()).apply()

    /** De apps van de vorige keer. Zo staat het scherm er meteen. */
    var apps: List<App>
        get() = regels("apps").mapNotNull(App::uitRegel)
        set(nieuw) = la.edit().putString("apps", nieuw.joinToString("\n") { it.naarRegel() }).apply()

    /** Wanneer is er voor het laatst stil naar een nieuwe versie gekeken? */
    var laatstGekeken: Long
        get() = la.getLong("gekeken", 0)
        set(nieuw) = la.edit().putLong("gekeken", nieuw).apply()

    var nieuwsteVersie: Long
        get() = la.getLong("nieuwste", 0)
        set(nieuw) = la.edit().putLong("nieuwste", nieuw).apply()

    /** Mag de Home-knop Thuis openen? */
    var homeAan: Boolean
        get() = la.getBoolean("home", true)
        set(nieuw) = la.edit().putBoolean("home", nieuw).apply()

    /** Heeft de Home-knop ooit gewerkt? Alleen dan melden we dat hij uit staat. */
    var homeGebruikt: Boolean
        get() = la.getBoolean("home_gebruikt", false)
        set(nieuw) = la.edit().putBoolean("home_gebruikt", nieuw).apply()

    /** De app die vanzelf start als de Chromecast opstart. Leeg betekent: geen. */
    var startApp: String
        get() = la.getString("start_app", null).orEmpty()
        set(nieuw) = la.edit().putString("start_app", nieuw).apply()

    /** Android telt hoe vaak hij is opgestart. Zo start de app maar één keer. */
    var laatsteStart: Int
        get() = la.getInt("laatste_start", -1)
        set(nieuw) = la.edit().putInt("laatste_start", nieuw).apply()

    /** De laatste reservekopie, en wanneer die gemaakt is. */
    var kopie: Kopie?
        get() = Kopie.uitTekst(la.getString("kopie", null).orEmpty())
        set(nieuw) = la.edit().putString("kopie", nieuw?.naarTekst()).putLong("kopie_tijd", System.currentTimeMillis()).apply()

    val kopieTijd: Long get() = la.getLong("kopie_tijd", 0)

    private fun regels(naam: String) =
        la.getString(naam, null).orEmpty().split("\n").filter { it.isNotEmpty() }
}
