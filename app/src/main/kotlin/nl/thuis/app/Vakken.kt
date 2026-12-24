package nl.thuis.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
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
const val VLAK = 0xFF43333B.toInt()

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

/** Een app op het hoofdscherm. */
class Tegel(context: Context, maat: Maat) : Vak(context, maat) {
    override val groei = 1.05f

    var app: App? = null
        set(nieuw) {
            if (field == nieuw) return
            field = nieuw
            contentDescription = nieuw?.naam
            tekst = null
            invalidate()
        }
    var plaatje: Bitmap? = null
        set(nieuw) { field = nieuw; invalidate() }
    var groot = false
        set(nieuw) { if (field != nieuw) { field = nieuw; tekst = null; invalidate() } }
    var verplaatst = false
        set(nieuw) { field = nieuw; invalidate() }

    private var tekst: StaticLayout? = null
    private val pijl = Path()
    private val plaatjeKwast = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun onSizeChanged(b: Int, h: Int, oudeB: Int, oudeH: Int) { tekst = null }

    /** Een lange naam wordt eerst iets kleiner, en komt dan pas op twee regels. */
    private fun naam(): StaticLayout {
        tekst?.let { return it }
        val naam = app?.naam.orEmpty()
        val ruimte = (width - maat.px(32)).coerceAtLeast(1)
        var grootte = if (groot) 76 else 62
        letters.textSize = maat.f(grootte)
        while (grootte > 50 && letters.measureText(naam) > ruimte) {
            grootte -= 2
            letters.textSize = maat.f(grootte)
        }
        if (letters.measureText(naam) > ruimte) letters.textSize = maat.f(if (groot) 54 else 46)
        return StaticLayout.Builder.obtain(naam, 0, naam.length, letters, ruimte)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build().also { tekst = it }
    }

    override fun onDraw(canvas: Canvas) {
        val app = app ?: return
        rand.set(0f, 0f, width.toFloat(), height.toFloat())
        kwast.style = Paint.Style.FILL
        kwast.color = app.kleur
        canvas.drawRoundRect(rand, maat.f(20), maat.f(20), kwast)
        if (isFocused) {
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(10)
            kwast.color = Color.WHITE
            val buiten = maat.f(12)
            rand.inset(-buiten, -buiten)
            canvas.drawRoundRect(rand, maat.f(32), maat.f(32), kwast)
            kwast.style = Paint.Style.FILL
        }

        letters.color = Color.WHITE
        val naam = naam()
        val vak = maat.f(if (groot) 104 else 84)
        val tussen = maat.f(14)
        val boven = (height - vak - tussen - naam.height) / 2
        val links = (width - vak) / 2
        rand.set(links, boven, links + vak, boven + vak)
        val beeld = plaatje
        if (beeld != null) canvas.drawBitmap(beeld, null, rand, plaatjeKwast)
        else {
            // Geen plaatje? Dan de eerste letter. Zo is een tegel nooit leeg.
            kwast.color = Color.WHITE
            canvas.drawRoundRect(rand, maat.f(20), maat.f(20), kwast)
            val vorige = letters.textSize
            letters.color = app.kleur
            letters.textSize = vak * 0.7f
            val letter = app.naam.take(1)
            canvas.drawText(letter, (width - letters.measureText(letter)) / 2, rand.centerY() + vak * 0.25f, letters)
            letters.textSize = vorige
            letters.color = Color.WHITE
        }
        canvas.save()
        canvas.translate((width - naam.width) / 2f, boven + vak + tussen)
        naam.draw(canvas)
        canvas.restore()

        if (verplaatst) {
            tekenPijl(canvas, 0f, -1)
            tekenPijl(canvas, width.toFloat(), 1)
        }
    }

    private fun tekenPijl(canvas: Canvas, x: Float, kant: Int) {
        val y = height / 2f
        kwast.color = Color.WHITE
        canvas.drawCircle(x, y, maat.f(31), kwast)
        val s = maat.f(10)
        pijl.rewind()
        pijl.moveTo(x - s * kant * 0.5f, y - s)
        pijl.lineTo(x + s * kant * 0.5f, y)
        pijl.lineTo(x - s * kant * 0.5f, y + s)
        kwast.style = Paint.Style.STROKE
        kwast.strokeWidth = maat.f(6)
        kwast.color = DONKER
        canvas.drawPath(pijl, kwast)
        kwast.style = Paint.Style.FILL
    }
}

/** Een app op het scherm Aanpassen, met een vinkje als hij zichtbaar is. */
class Rij(context: Context, maat: Maat) : Vak(context, maat) {
    override val groei = 1.04f
    private val vinkje = Path()

    var naam = ""
        set(nieuw) { field = nieuw; beschrijf() }
    var aan = true
        set(nieuw) { field = nieuw; beschrijf() }

    private fun staat() = context.getString(if (aan) R.string.op_scherm else R.string.verborgen)
    private fun beschrijf() { contentDescription = "$naam. ${staat()}"; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val voor = if (isFocused) DONKER else Color.WHITE
        val achter = if (isFocused) Color.WHITE else VLAK
        rand.set(0f, 0f, width.toFloat(), height.toFloat())
        if (aan || isFocused) {
            kwast.style = Paint.Style.FILL
            kwast.color = achter
        } else {
            rand.inset(maat.f(2), maat.f(2))
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(4)
            kwast.color = 0xFF8D7881.toInt()
        }
        canvas.drawRoundRect(rand, maat.f(18), maat.f(18), kwast)

        val x = maat.f(32 + 35)
        val y = height / 2f
        val straal = maat.f(32)
        kwast.color = voor
        kwast.strokeWidth = maat.f(6)
        kwast.style = if (aan) Paint.Style.FILL else Paint.Style.STROKE
        canvas.drawCircle(x, y, straal, kwast)
        if (aan) {
            vinkje.rewind()
            vinkje.moveTo(x - straal * .45f, y + straal * .05f)
            vinkje.lineTo(x - straal * .12f, y + straal * .36f)
            vinkje.lineTo(x + straal * .45f, y - straal * .3f)
            kwast.style = Paint.Style.STROKE
            kwast.strokeWidth = maat.f(8)
            kwast.color = achter
            canvas.drawPath(vinkje, kwast)
        }

        val links = maat.f(130)
        letters.color = voor
        letters.typeface = maat.vet
        letters.textSize = maat.f(54)
        val past = TextUtils.ellipsize(naam, letters, width - links - maat.f(24), TextUtils.TruncateAt.END)
        canvas.drawText(past, 0, past.length, links, y - maat.f(4), letters)
        letters.typeface = maat.gewoon
        letters.textSize = maat.f(44)
        canvas.drawText(staat(), links, y + maat.f(50), letters)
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
