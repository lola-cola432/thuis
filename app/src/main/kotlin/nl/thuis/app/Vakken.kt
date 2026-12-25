package nl.thuis.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup

/** Alles is getekend op een scherm van 1920 breed. [px] rekent dat om naar het echte scherm. */
class Maat(context: Context) {
    private val factor = context.resources.displayMetrics.widthPixels / 1920f
    val gewoon: Typeface = context.resources.getFont(R.font.atkinson_regular)
    val vet: Typeface = context.resources.getFont(R.font.atkinson_bold)
    fun px(maat: Int): Int = Math.round(maat * factor)
    fun f(maat: Int): Float = maat * factor
}

const val DONKER = 0xFF17141A.toInt()
const val GRIJS = 0xFFCFC9D2.toInt()
/** Een beetje doorzichtig. Zo past het bij elke achtergrond. */
const val VLAK = 0x1FFFFFFF
const val VLAK_DICHT = 0xFF2B272E.toInt()
const val PANEEL_KLEUR = 0xFF1F1C22.toInt()
/** Eén ronding voor alle knoppen en regels. */
const val RONDING_KNOP = 16

/**
 * Een vak dat zichzelf tekent. Eén laag per tegel is licht voor de Chromecast.
 * Een gekozen vak ligt bovenop, zodat de rand nooit achter een ander vak valt.
 */
abstract class Vak(context: Context, protected val maat: Maat) : View(context) {
    protected val kwast = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val letters = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = maat.vet }
    protected val rand = RectF()

    /**
     * Zoveel ruimte heeft het vak rondom nodig als het gekozen is. Een vak tekent nooit
     * buiten zijn eigen ruimte. Anders tekent Android bij elke stap het hele scherm opnieuw,
     * en dat houdt de Chromecast niet bij.
     */
    open val uitsteek = 0

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        outlineProvider = null
    }

    override fun onFocusChanged(gekozen: Boolean, richting: Int, vorige: android.graphics.Rect?) {
        super.onFocusChanged(gekozen, richting, vorige)
        translationZ = if (gekozen) 1f else 0f
        invalidate()
    }

    override fun hasOverlappingRendering() = false
}

/** Een app op het hoofdscherm: het tv-plaatje, met de naam eronder. */
class Tegel(context: Context, maat: Maat) : Vak(context, maat) {
    override val uitsteek = maat.px(UITSTEEK)

    var app: App? = null
        set(nieuw) {
            if (field == nieuw) return
            field = nieuw
            contentDescription = nieuw?.naam
            naam = null
            invalidate()
        }
    var plaatje: Plaatje? = null
        set(nieuw) { if (field !== nieuw) { field = nieuw; invalidate() } }
    /** Grootte van de naam. Bij 0 staat er geen naam onder. */
    var tekst = 36
        set(nieuw) { if (field != nieuw) { field = nieuw; naam = null; invalidate() } }
    /** Hoe rond de hoeken zijn. In het plaatje zitten ze er al in, dit is voor de rand. */
    var hoek = 14
        set(nieuw) { if (field != nieuw) { field = nieuw; invalidate() } }
    var verplaatst = false
        set(nieuw) { field = nieuw; invalidate() }

    private var naam: CharSequence? = null
    private var naamGrootte = 0f
    private val pijl = Path()
    private val plaatjeKwast = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun onSizeChanged(b: Int, h: Int, oudeB: Int, oudeH: Int) {
        naam = null
    }

    override fun onDraw(canvas: Canvas) {
        val app = app ?: return
        val breed = (width - 2 * uitsteek).toFloat()
        val hoog = beeldHoogte(breed.toInt()).toFloat()
        canvas.translate(uitsteek.toFloat(), uitsteek.toFloat())

        // Alleen het plaatje groeit. De naam blijft even groot, en dus scherp.
        val erbij = if (isFocused) (GROEI - 1) / 2 else 0f
        rand.set(-breed * erbij, -hoog * erbij, breed * (1 + erbij), hoog * (1 + erbij))
        val beeld = plaatje
        if (beeld != null) {
            canvas.drawBitmap(beeld.beeld, null, rand, plaatjeKwast)
        } else {
            // Nog geen plaatje? Dan de eerste letter. Zo is een tegel nooit leeg.
            kwast.color = app.kleur
            canvas.drawRoundRect(rand, maat.f(hoek), maat.f(hoek), kwast)
            letters.typeface = maat.vet
            letters.color = Color.WHITE
            letters.textSize = hoog * .5f
            val letter = app.naam.take(1)
            canvas.drawText(letter, (breed - letters.measureText(letter)) / 2, hoog * .68f, letters)
        }
        if (isFocused) tekenRand(canvas)
        if (tekst > 0) tekenNaam(canvas, app, breed, hoog * (1 + erbij))
        if (verplaatst) {
            tekenPijl(canvas, -breed * erbij, hoog / 2, -1)
            tekenPijl(canvas, breed * (1 + erbij), hoog / 2, 1)
        }
    }

    /** Een witte rand met een klein kiertje. Zo zie je hem ook om een wit plaatje. */
    private fun tekenRand(canvas: Canvas) {
        val buiten = maat.f(KIER) + maat.f(DIKTE) / 2
        rand.inset(-buiten, -buiten)
        val ronding = if (hoek == 0) maat.f(4) else maat.f(hoek) * GROEI + buiten
        kwast.style = Paint.Style.STROKE
        kwast.strokeWidth = maat.f(DIKTE)
        kwast.color = Color.WHITE
        canvas.drawRoundRect(rand, ronding, ronding, kwast)
        kwast.style = Paint.Style.FILL
    }

    private fun tekenNaam(canvas: Canvas, app: App, breed: Float, onder: Float) {
        // Een lange naam mag een stukje in de ruimte naast de tegel, en wordt iets kleiner.
        // Past hij dan nog niet, dan pas komen er puntjes.
        val past = naam ?: run {
            val ruimte = breed + maat.f(NAAM_EXTRA)
            letters.typeface = maat.vet
            letters.textSize = maat.f(tekst)
            val nodig = letters.measureText(app.naam)
            naamGrootte = maat.f(tekst) * (ruimte / nodig).coerceIn(NAAM_KLEINST, 1f)
            letters.textSize = naamGrootte
            TextUtils.ellipsize(app.naam, letters, ruimte + 1, TextUtils.TruncateAt.END).also { naam = it }
        }
        letters.typeface = if (isFocused) maat.vet else maat.gewoon
        letters.textSize = naamGrootte
        letters.color = if (isFocused) Color.WHITE else GRIJS
        val x = (breed - letters.measureText(past, 0, past.length)) / 2
        canvas.drawText(past, 0, past.length, x, onder + maat.f(tekst + 13), letters)
    }

    private fun tekenPijl(canvas: Canvas, x: Float, y: Float, kant: Int) {
        kwast.color = Color.WHITE
        canvas.drawCircle(x, y, maat.f(24), kwast)
        val s = maat.f(8)
        pijl.rewind()
        pijl.moveTo(x - s * kant * 0.5f, y - s)
        pijl.lineTo(x + s * kant * 0.5f, y)
        pijl.lineTo(x - s * kant * 0.5f, y + s)
        kwast.style = Paint.Style.STROKE
        kwast.strokeWidth = maat.f(5)
        kwast.color = DONKER
        canvas.drawPath(pijl, kwast)
        kwast.style = Paint.Style.FILL
    }

    companion object {
        /** Zoveel groter is een gekozen tegel. De plaatjes zijn hierop gemaakt, en dus altijd scherp. */
        const val GROEI = 1.12f
        const val UITSTEEK = 52
        private const val KIER = 5
        private const val DIKTE = 5
        private const val NAAM_EXTRA = 22
        private const val NAAM_KLEINST = .84f

        /** Tv-plaatjes zijn altijd 16 breed en 9 hoog, net als de tv zelf. */
        fun beeldHoogte(breedte: Int) = breedte * 9 / 16
    }
}

/** Een regel in het paneel rechts, met een vinkje of een pijltje erachter. */
class Rij(context: Context, maat: Maat) : Vak(context, maat) {
    private val lijn = Path()

    var regel: Regel? = null
        set(nieuw) {
            field = nieuw
            contentDescription = if (nieuw?.staat.isNullOrEmpty()) nieuw?.naam else "${nieuw?.naam}. ${nieuw?.staat}"
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val regel = regel ?: return
        val voor = if (isFocused) DONKER else Color.WHITE
        rand.set(0f, 0f, width.toFloat(), height.toFloat())
        kwast.style = Paint.Style.FILL
        kwast.color = if (isFocused) Color.WHITE else VLAK
        canvas.drawRoundRect(rand, maat.f(RONDING_KNOP), maat.f(RONDING_KNOP), kwast)

        regel.aan?.let { tekenVinkje(canvas, it, voor, if (isFocused) Color.WHITE else DONKER) }
        if (regel.meer) tekenPijltje(canvas, voor)
        val links = maat.f(28)
        val ruimte = width - links - maat.f(if (regel.aan == null && !regel.meer) 20 else 84)
        val y = height / 2f
        val alleen = regel.staat.isEmpty()
        letters.color = voor
        letters.typeface = maat.vet
        letters.textSize = maat.f(33)
        val naam = TextUtils.ellipsize(regel.naam, letters, ruimte, TextUtils.TruncateAt.END)
        canvas.drawText(naam, 0, naam.length, links, if (alleen) y + maat.f(12) else y - maat.f(5), letters)
        if (alleen) return
        letters.typeface = maat.gewoon
        letters.textSize = maat.f(27)
        letters.color = if (isFocused) DONKER else GRIJS
        val staat = TextUtils.ellipsize(regel.staat, letters, ruimte, TextUtils.TruncateAt.END)
        canvas.drawText(staat, 0, staat.length, links, y + maat.f(27), letters)
    }

    private fun tekenPijltje(canvas: Canvas, voor: Int) {
        val x = width - maat.f(44)
        val s = maat.f(10)
        lijn.rewind()
        lijn.moveTo(x - s / 2, height / 2f - s)
        lijn.lineTo(x + s / 2, height / 2f)
        lijn.lineTo(x - s / 2, height / 2f + s)
        kwast.style = Paint.Style.STROKE
        kwast.strokeWidth = maat.f(4)
        kwast.color = voor
        canvas.drawPath(lijn, kwast)
    }

    private fun tekenVinkje(canvas: Canvas, aan: Boolean, voor: Int, achter: Int) {
        val x = width - maat.f(48)
        val y = height / 2f
        val straal = maat.f(20)
        kwast.color = voor
        kwast.strokeWidth = maat.f(4)
        kwast.style = if (aan) Paint.Style.FILL else Paint.Style.STROKE
        canvas.drawCircle(x, y, straal, kwast)
        if (aan) {
            lijn.rewind()
            lijn.moveTo(x - straal * .45f, y + straal * .05f)
            lijn.lineTo(x - straal * .12f, y + straal * .36f)
            lijn.lineTo(x + straal * .45f, y - straal * .3f)
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(6)
            kwast.color = achter
            canvas.drawPath(lijn, kwast)
        }
    }
}

/**
 * Zet vakken in rijen, met rondom de ruimte die een gekozen vak nodig heeft ([Vak.uitsteek]).
 * De vakken kunnen in groepen staan, met een kopje erboven.
 * Schuift mee, zodat het gekozen vak altijd in beeld is.
 * [vakken] is de volgorde op het scherm.
 */
class Rooster(context: Context) : ViewGroup(context) {
    var vakken: List<Vak> = emptyList()
        set(nieuw) {
            if (field == nieuw) return
            (field - nieuw.toSet()).forEach(::removeView)
            nieuw.forEach { if (it.parent == null) addView(it) }
            field = nieuw
            requestLayout()
        }
    /** Hoeveel vakken er in elke groep zitten. Leeg betekent: alles is één groep. */
    private var groepen: List<Int> = emptyList()
    /** Voor elke groep een kopje, of helemaal geen kopjes. */
    private var koppen: List<View> = emptyList()
    var kopHoogte = 0
    var kolommen = 4
    var hoogte = 0
    var tussen = 0
    /** Zo hoog is het stuk dat je ziet. */
    var inBeeld = 0

    fun vorm(kolommen: Int, hoogte: Int, tussen: Int, inBeeld: Int) {
        this.kolommen = kolommen
        this.hoogte = hoogte
        this.tussen = tussen
        this.inBeeld = inBeeld
        requestLayout()
    }

    fun schuifNaar(plek: Int, meteen: Boolean) {
        val rijen = rijen()
        val gekozen = rijen.indexOfFirst { plek in it.vakken }
        // Als het kan zie je ook de rij erboven. Onderaan blijft er geen lege ruimte over.
        val eerste = (0..gekozen).firstOrNull { i ->
            val onder = rijen[i].boven + inBeeld
            rijen[gekozen].y + hoogte <= onder && (i >= gekozen - 1 || rijen.last().y + hoogte <= onder)
        } ?: gekozen
        val y = -(rijen.getOrNull(eerste)?.boven ?: 0).toFloat()
        animate().cancel()
        // Wat terugkomt is er meteen. Wat weggaat verdwijnt pas als het schuiven klaar is.
        verstopRijen(minOf(eerste, eersteRij))
        eersteRij = eerste
        if (meteen || translationY == y) {
            translationY = y
            verstopRijen(eerste)
        } else animate().translationY(y).setDuration(160).withEndAction { verstopRijen(eersteRij) }.start()
    }

    /** De bovenste rij die je ziet. */
    private var eersteRij = 0

    /** Zonder dit piept er boven de eerste rij nog een half stukje van een naam uit. */
    private fun verstopRijen(tot: Int) = rijen().forEachIndexed { i, rij ->
        val zien = if (i < tot) INVISIBLE else VISIBLE
        rij.kop?.visibility = zien
        for (plek in rij.vakken) vakken[plek].visibility = zien
    }

    fun zetGroepen(groepen: List<Int>, koppen: List<View>) {
        if (groepen == this.groepen && koppen == this.koppen) return
        (this.koppen - koppen.toSet()).forEach(::removeView)
        koppen.forEach { if (it.parent == null) addView(it) }
        this.groepen = groepen
        this.koppen = koppen
        requestLayout()
    }

    /** [boven] is waar de rij begint, met het kopje erbij. [y] is waar de vakken beginnen. */
    private class Plek(val vakken: IntRange, val boven: Int, val y: Int, val kop: View?)

    private fun rijen(): List<Plek> {
        val groepen = groepen.ifEmpty { listOf(vakken.size) }
        val begin = groepen.runningFold(0, Int::plus)
        var boven = 0
        return Navigatie.rijen(kolommen, groepen).map { rij ->
            val kop = koppen.getOrNull(begin.indexOf(rij.first))
            val y = boven + if (kop != null) kopHoogte else 0
            Plek(rij, boven, y, kop).also { boven = y + hoogte + tussen }
        }
    }

    private fun uitsteek() = vakken.firstOrNull()?.uitsteek ?: 0

    private fun vakBreedte(breedte: Int) = (breedte - 2 * uitsteek() - tussen * (kolommen - 1)) / kolommen

    override fun onMeasure(breedteSpec: Int, hoogteSpec: Int) {
        val breedte = MeasureSpec.getSize(breedteSpec)
        val extra = 2 * uitsteek()
        val b = MeasureSpec.makeMeasureSpec(vakBreedte(breedte) + extra, MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec(hoogte + extra, MeasureSpec.EXACTLY)
        vakken.forEach { it.measure(b, h) }
        val kopBreed = MeasureSpec.makeMeasureSpec(breedte - extra, MeasureSpec.EXACTLY)
        val kopHoog = MeasureSpec.makeMeasureSpec(kopHoogte, MeasureSpec.EXACTLY)
        koppen.forEach { it.measure(kopBreed, kopHoog) }
        setMeasuredDimension(breedte, (rijen().lastOrNull()?.let { it.y + hoogte } ?: 0) + extra)
    }

    override fun onLayout(veranderd: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val breedte = vakBreedte(r - l)
        val extra = 2 * uitsteek()
        for (rij in rijen()) {
            rij.kop?.layout(extra / 2, rij.boven + extra / 2, r - l - extra / 2, rij.y + extra / 2)
            for (i in rij.vakken) {
                // Zo komt de laatste kolom precies tegen de rechterkant uit.
                val x = (i - rij.vakken.first) * (r - l - extra + tussen) / kolommen
                vakken[i].layout(x, rij.y, x + breedte + extra, rij.y + hoogte + extra)
            }
        }
    }
}
