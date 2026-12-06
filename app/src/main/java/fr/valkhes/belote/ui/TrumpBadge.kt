package fr.valkhes.belote.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.ui.table.CardPainter

/** "Atout" with the big suit symbol and who took, shown in the side panel during a deal. */
class TrumpBadge(context: Context) : View(context) {
    private val painter = CardPainter()
    private val density = resources.displayMetrics.density
    private val isTablet = resources.configuration.smallestScreenWidthDp >= 600
    private val textSize = (if (isTablet) 22f else 17f) * density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        color = Color.parseColor("#212121")
    }
    private var suit: Suit? = null
    private var title = ""
    private var detail = ""

    fun show(suit: Suit?, title: String, detail: String) {
        this.suit = suit
        this.title = title
        this.detail = detail
        visibility = if (suit == null) GONE else VISIBLE
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (textSize * 3.2f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val s = suit ?: return
        val h = height.toFloat()
        val radius = h * 0.42f
        val cx = 8 * density + radius
        fill.color = Color.WHITE
        canvas.drawCircle(cx, h / 2, radius, fill)
        fill.style = Paint.Style.STROKE
        fill.strokeWidth = 2 * density
        fill.color = Color.parseColor("#2E7D32")
        canvas.drawCircle(cx, h / 2, radius, fill)
        fill.style = Paint.Style.FILL
        painter.drawSuit(canvas, s, cx, h / 2, radius * 1.25f, if (s.isRed) CardPainter.RED else CardPainter.BLACK)
        val x = cx + radius + 12 * density
        text.textSize = textSize
        canvas.drawText(title, x, h * 0.45f, text)
        text.textSize = textSize * 0.75f
        text.color = Color.parseColor("#455A64")
        canvas.drawText(detail, x, h * 0.45f + textSize * 1.05f, text)
        text.color = Color.parseColor("#212121")
    }
}
