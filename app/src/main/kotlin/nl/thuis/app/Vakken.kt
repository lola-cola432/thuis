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

const val DONKER = 0xFF241A20.toInt()
const val GRIJS = 0xFFD9CBD1.toInt()
/** Een beetje doorzichtig. Zo past het bij elke achtergrond. */
const val VLAK = 0x22FFFFFF
const val VLAK_DICHT = 0xFF342D31.toInt()

/**
 * Een vak dat zichzelf tekent. Eén laag per tegel is licht voor de Chromecast.
 * Een gekozen vak ligt bovenop, zodat de rand nooit achter een ander vak valt.
 */
abstract class Vak(context: Context, protected val maat: Maat) : View(context) {
    protected val kwast = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val letters = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = maat.vet }
    protected val rand = RectF()

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        outlineProvider = null
    }

    protected abstract val groei: Float

    override fun onFocusChanged(gekozen: Boolean, richting: Int, vorige: android.graphics.Rect?) {
        super.onFocusChanged(gekozen, richting, vorige)
        val schaal = if (gekozen) groei else 1f
        scaleX = schaal
        scaleY = schaal
        translationZ = if (gekozen) 1f else 0f
        invalidate()
    }

    override fun hasOverlappingRendering() = false
}

/** Een app op het hoofdscherm: het tv-plaatje, met de naam eronder. */
class Tegel(context: Context, maat: Maat) : Vak(context, maat) {
    override val groei = 1.15f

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
    var verplaatst = false
        set(nieuw) { field = nieuw; invalidate() }

    private var naam: CharSequence? = null
    private val pijl = Path()
    private val plaatjeKwast = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun onSizeChanged(b: Int, h: Int, oudeB: Int, oudeH: Int) {
        naam = null
    }

    override fun onDraw(canvas: Canvas) {
        val app = app ?: return
        val hoog = beeldHoogte(width).toFloat()
        val beeld = plaatje

        rand.set(0f, 0f, width.toFloat(), hoog)
        kwast.style = Paint.Style.FILL
        kwast.color = if (beeld?.breed == true) VLAK_DICHT else app.kleur
        canvas.drawRoundRect(rand, maat.f(RONDING), maat.f(RONDING), kwast)
        if (beeld != null) {
            val b = if (beeld.breed) width.toFloat() else hoog * .6f
            val h = if (beeld.breed) hoog else hoog * .6f
            rand.set((width - b) / 2, (hoog - h) / 2, (width + b) / 2, (hoog + h) / 2)
            canvas.drawBitmap(beeld.beeld, null, rand, plaatjeKwast)
        } else {
            // Geen plaatje? Dan de eerste letter. Zo is een tegel nooit leeg.
            letters.color = Color.WHITE
            letters.textSize = hoog * .5f
            val letter = app.naam.take(1)
            canvas.drawText(letter, (width - letters.measureText(letter)) / 2, hoog * .68f, letters)
        }

        if (isFocused) {
            // Een zachte gloed in de kleur van de app, met een witte rand erop.
            // Drie lijnen zijn veel lichter voor de Chromecast dan een echte vervaging.
            kwast.style = Paint.Style.STROKE
            val gloed = Kleur.gloed(app.kleur)
            for ((dikte, sterkte) in GLOED) tekenRand(canvas, hoog, dikte, gloed and 0xFFFFFF or (sterkte shl 24))
            tekenRand(canvas, hoog, 5, Color.WHITE)
            kwast.style = Paint.Style.FILL
        }

        if (tekst > 0) tekenNaam(canvas, app, hoog)
        if (verplaatst) {
            tekenPijl(canvas, 0f, hoog / 2, -1)
            tekenPijl(canvas, width.toFloat(), hoog / 2, 1)
        }
    }

    private fun tekenNaam(canvas: Canvas, app: App, hoog: Float) {
        letters.textSize = maat.f(tekst)
        letters.color = if (isFocused) Color.WHITE else GRIJS
        // Een lange naam mag een stukje in de ruimte naast de tegel. Zo past hij vaker helemaal.
        val past = naam ?: TextUtils.ellipsize(app.naam, letters, width + maat.f(NAAM_EXTRA), TextUtils.TruncateAt.END).also { naam = it }
        val x = (width - letters.measureText(past, 0, past.length)) / 2
        canvas.drawText(past, 0, past.length, x, hoog + maat.f(tekst + 14), letters)
    }

    private fun tekenRand(canvas: Canvas, hoog: Float, dikte: Int, kleur: Int) {
        kwast.strokeWidth = maat.f(dikte)
        kwast.color = kleur
        val buiten = maat.f(dikte) / 2
        rand.set(-buiten, -buiten, width + buiten, hoog + buiten)
        canvas.drawRoundRect(rand, maat.f(RONDING) + buiten, maat.f(RONDING) + buiten, kwast)
    }

    private fun tekenPijl(canvas: Canvas, x: Float, y: Float, kant: Int) {
        kwast.color = Color.WHITE
        canvas.drawCircle(x, y, maat.f(25), kwast)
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
        const val RONDING = 14
        private const val NAAM_EXTRA = 22
        private val GLOED = listOf(20 to 40, 15 to 70, 11 to 110)

        /** Tv-plaatjes zijn altijd 16 breed en 9 hoog, net als de tv zelf. */
        fun beeldHoogte(breedte: Int) = breedte * 9 / 16
    }
}

/** Een regel op het scherm Aanpassen, met een vinkje als hij aan staat. */
class Rij(context: Context, maat: Maat) : Vak(context, maat) {
    override val groei = 1.04f
    private val vinkje = Path()

    var naam = ""
        set(nieuw) { field = nieuw; beschrijf() }
    var staat = ""
        set(nieuw) { field = nieuw; beschrijf() }
    /** Null betekent: geen vinkje, want er zijn meer dan twee mogelijkheden. */
    var aan: Boolean? = true
        set(nieuw) { field = nieuw; invalidate() }

    private fun beschrijf() { contentDescription = "$naam. $staat"; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val voor = if (isFocused) DONKER else Color.WHITE
        val achter = if (isFocused) Color.WHITE else VLAK
        rand.set(0f, 0f, width.toFloat(), height.toFloat())
        if (aan != false || isFocused) {
            kwast.style = Paint.Style.FILL
            kwast.color = achter
        } else {
            rand.inset(maat.f(2), maat.f(2))
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(4)
            kwast.color = 0xFF8D7881.toInt()
        }
        canvas.drawRoundRect(rand, maat.f(18), maat.f(18), kwast)

        aan?.let { tekenVinkje(canvas, it, voor, achter) }
        val links = maat.f(if (aan == null) 28 else 92)
        val y = height / 2f
        letters.color = voor
        letters.typeface = maat.vet
        letters.textSize = maat.f(38)
        val past = TextUtils.ellipsize(naam, letters, width - links - maat.f(16), TextUtils.TruncateAt.END)
        canvas.drawText(past, 0, past.length, links, y - maat.f(4), letters)
        letters.typeface = maat.gewoon
        letters.textSize = maat.f(32)
        canvas.drawText(staat, links, y + maat.f(36), letters)
    }

    private fun tekenVinkje(canvas: Canvas, aan: Boolean, voor: Int, achter: Int) {
        val x = maat.f(50)
        val y = height / 2f
        val straal = maat.f(23)
        kwast.color = voor
        kwast.strokeWidth = maat.f(4)
        kwast.style = if (aan) Paint.Style.FILL else Paint.Style.STROKE
        canvas.drawCircle(x, y, straal, kwast)
        if (aan) {
            vinkje.rewind()
            vinkje.moveTo(x - straal * .45f, y + straal * .05f)
            vinkje.lineTo(x - straal * .12f, y + straal * .36f)
            vinkje.lineTo(x + straal * .45f, y - straal * .3f)
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(6)
            kwast.color = if (isFocused) achter else DONKER
            canvas.drawPath(vinkje, kwast)
        }
    }
}

/**
 * Zet vakken in rijen. Schuift mee, zodat het gekozen vak altijd in beeld is.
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
    var kolommen = 4
    var hoogte = 0
    var tussen = 0
    var rijenInBeeld = 2

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun vorm(kolommen: Int, hoogte: Int, tussen: Int, rijenInBeeld: Int) {
        this.kolommen = kolommen
        this.hoogte = hoogte
        this.tussen = tussen
        this.rijenInBeeld = rijenInBeeld
        requestLayout()
    }

    fun schuifNaar(plek: Int, meteen: Boolean) {
        val rijen = (vakken.size + kolommen - 1) / kolommen
        val eerste = (plek / kolommen - 1).coerceIn(0, (rijen - rijenInBeeld).coerceAtLeast(0))
        val y = -(eerste * (hoogte + tussen)).toFloat()
        animate().cancel()
        if (meteen) translationY = y else if (translationY != y) animate().translationY(y).setDuration(160).start()
    }

    private fun vakBreedte(breedte: Int) = (breedte - tussen * (kolommen - 1)) / kolommen

    override fun onMeasure(breedteSpec: Int, hoogteSpec: Int) {
        val breedte = MeasureSpec.getSize(breedteSpec)
        val rijen = (vakken.size + kolommen - 1) / kolommen
        val b = MeasureSpec.makeMeasureSpec(vakBreedte(breedte), MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec(hoogte, MeasureSpec.EXACTLY)
        vakken.forEach { it.measure(b, h) }
        setMeasuredDimension(breedte, (rijen * (hoogte + tussen) - tussen).coerceAtLeast(0))
    }

    override fun onLayout(veranderd: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val breedte = vakBreedte(r - l)
        vakken.forEachIndexed { i, vak ->
            val x = i % kolommen * (breedte + tussen)
            val y = i / kolommen * (hoogte + tussen)
            vak.layout(x, y, x + breedte, y + hoogte)
        }
    }
}
