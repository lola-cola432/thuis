package nl.thuis.app

import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.IOException

/** Een app die klaarstaat om te installeren. [herkomst] is de site, of null bij telefoon of computer. */
data class NieuweApp(
    val bestand: File, val pakket: String, val naam: String, val versie: String, val alAanwezig: Boolean, val herkomst: String?,
)

/**
 * Installeert een app die niet uit de Play Store komt. Thuis doet dat nooit stil:
 * Android vraagt het altijd nog een keer, en controleert zelf of de app klopt.
 */
class AppInstalleren(private val context: Context) {
    private val pm = context.packageManager
    private val plek = File(context.cacheDir, "nieuw.apk")

    /** Neemt het bestand over als het echt een app is. Anders null. */
    fun bekijk(binnen: File, herkomst: String?): NieuweApp? {
        val info = pm.getPackageArchiveInfo(binnen.path, 0) ?: return null
        val app = info.applicationInfo ?: return null
        app.sourceDir = binnen.path
        app.publicSourceDir = binnen.path
        val naam = runCatching { app.loadLabel(pm).toString() }.getOrDefault("").ifBlank { info.packageName }
        val alAanwezig = try {
            pm.getPackageInfo(info.packageName, 0); true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
        if (!binnen.renameTo(plek)) return null
        return NieuweApp(plek, info.packageName, naam.take(60), info.versionName.orEmpty().take(30), alAanwezig, herkomst)
    }

    /** Alleen op de achtergrond gebruiken. */
    fun installeer(app: NieuweApp) {
        val wensen = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        wensen.setAppPackageName(app.pakket)
        wensen.setSize(app.bestand.length())
        if (Build.VERSION.SDK_INT >= 31) {
            wensen.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        try {
            Installatie.doe(context, wensen, app.naam) { sessie ->
                sessie.openWrite("app.apk", 0, app.bestand.length()).use { uit ->
                    app.bestand.inputStream().use { it.copyTo(uit, 64 * 1024) }
                    sessie.fsync(uit)
                }
            }
        } finally {
            gooiWeg()
        }
    }

    /** Resten van een vorige keer, bijvoorbeeld als de stroom eraf ging. */
    fun ruimOp() {
        context.cacheDir.listFiles { bestand -> bestand == plek || bestand.name.startsWith(Ontvanger.BINNEN) }?.forEach { it.delete() }
    }

    fun gooiWeg() {
        if (plek.exists() && !plek.delete()) throw IOException()
    }
}
