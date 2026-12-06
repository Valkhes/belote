package fr.valkhes.belote.ui.table

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Rank
import fr.valkhes.belote.core.model.Suit

/**
 * Draws large, high-contrast cards. Suit symbols are drawn as shapes (not font characters), so they
 * look the same on every device. The rank and suit sit big in the top-left corner, the part that
 * stays visible when cards overlap.
 */
class CardPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val rect = RectF()

    /**
     * Draws [card] face up in [bounds]. [dimmed] greys out a card that may not be played;
     * [highlight] frames it in orange (selected, suggested, or winning the trick).
     */
    fun drawFace(canvas: Canvas, card: Card, bounds: RectF, dimmed: Boolean = false, highlight: Boolean = false) {
        val w = bounds.width()
        val radius = w * 0.09f
        fill.color = Color.WHITE
        canvas.drawRoundRect(bounds, radius, radius, fill)

        val color = if (card.suit.isRed) RED else BLACK
        // Corner index: rank, then suit just below.
        text.color = color
        text.textSize = w * 0.36f
        val cx = bounds.left + w * 0.24f
        canvas.drawText(rankLabel(card.rank), cx, bounds.top + w * 0.36f, text)
        drawSuit(canvas, card.suit, cx, bounds.top + w * 0.58f, w * 0.30f, color)
        // Big symbol in the middle of the visible part.
        drawSuit(canvas, card.suit, bounds.left + w * 0.58f, bounds.top + bounds.height() * 0.66f, w * 0.52f, color)

        if (dimmed) {
            fill.color = DIM
            canvas.drawRoundRect(bounds, radius, radius, fill)
        }
        stroke.color = if (highlight) HIGHLIGHT else EDGE
        stroke.strokeWidth = if (highlight) w * 0.07f else w * 0.02f
        rect.set(bounds)
        rect.inset(stroke.strokeWidth / 2, stroke.strokeWidth / 2)
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    fun drawBack(canvas: Canvas, bounds: RectF) {
        val w = bounds.width()
        val radius = w * 0.09f
        fill.color = Color.WHITE
        canvas.drawRoundRect(bounds, radius, radius, fill)
        rect.set(bounds)
        rect.inset(w * 0.08f, w * 0.08f)
        fill.color = BACK
        canvas.drawRoundRect(rect, radius * 0.6f, radius * 0.6f, fill)
        // A simple diamond lattice inside a thin frame.
        canvas.save()
        canvas.clipRect(rect)
        stroke.color = BACK_LINES
        stroke.strokeWidth = w * 0.025f
        val step = w * 0.2f
        var d = -rect.height()
        while (d < rect.width() + rect.height()) {
            canvas.drawLine(rect.left + d, rect.top, rect.left + d + rect.height(), rect.bottom, stroke)
            canvas.drawLine(rect.left + d, rect.bottom, rect.left + d + rect.height(), rect.top, stroke)
            d += step
        }
        canvas.restore()
        stroke.color = Color.WHITE
        stroke.strokeWidth = w * 0.03f
        canvas.drawRoundRect(rect, radius * 0.6f, radius * 0.6f, stroke)
        stroke.color = EDGE
        stroke.strokeWidth = w * 0.02f
        canvas.drawRoundRect(bounds, radius, radius, stroke)
    }

    /** A suit symbol of height [size] centred on ([cx], [cy]). */
    fun drawSuit(canvas: Canvas, suit: Suit, cx: Float, cy: Float, size: Float, color: Int) {
        fill.color = color
        val x0 = cx - size / 2
        val y0 = cy - size / 2
        fun x(f: Float) = x0 + f * size
        fun y(f: Float) = y0 + f * size
        path.reset()
        when (suit) {
            Suit.DIAMONDS -> {
                path.moveTo(x(0.5f), y(0f))
                path.lineTo(x(0.88f), y(0.5f))
                path.lineTo(x(0.5f), y(1f))
                path.lineTo(x(0.12f), y(0.5f))
                path.close()
            }
            Suit.HEARTS -> {
                path.addCircle(x(0.28f), y(0.3f), size * 0.25f, Path.Direction.CW)
                path.addCircle(x(0.72f), y(0.3f), size * 0.25f, Path.Direction.CW)
                path.moveTo(x(0.04f), y(0.4f))
                path.lineTo(x(0.96f), y(0.4f))
                path.lineTo(x(0.5f), y(0.98f))
                path.close()
            }
            Suit.SPADES -> {
                path.addCircle(x(0.28f), y(0.56f), size * 0.23f, Path.Direction.CW)
                path.addCircle(x(0.72f), y(0.56f), size * 0.23f, Path.Direction.CW)
                path.moveTo(x(0.06f), y(0.5f))
                path.lineTo(x(0.5f), y(0.02f))
                path.lineTo(x(0.94f), y(0.5f))
                path.close()
                addStem()
            }
            Suit.CLUBS -> {
                path.addCircle(x(0.5f), y(0.26f), size * 0.21f, Path.Direction.CW)
                path.addCircle(x(0.27f), y(0.57f), size * 0.21f, Path.Direction.CW)
                path.addCircle(x(0.73f), y(0.57f), size * 0.21f, Path.Direction.CW)
                path.addCircle(x(0.5f), y(0.5f), size * 0.12f, Path.Direction.CW)
                addStem()
            }
        }
        canvas.drawPath(path, fill)
    }

    private fun addStem() {
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val size = bounds.width()
        val cx = bounds.centerX()
        val top = bounds.top + size * 0.5f
        val bottom = bounds.top + size * 1.0f
        path.moveTo(cx, top)
        path.lineTo(cx + size * 0.17f, bottom)
        path.lineTo(cx - size * 0.17f, bottom)
        path.close()
    }

    companion object {
        val RED = Color.parseColor("#D32F2F")
        val BLACK = Color.parseColor("#212121")
        val HIGHLIGHT = Color.parseColor("#F57C00")
        private val EDGE = Color.parseColor("#90A4AE")
        private val DIM = Color.parseColor("#99000000")
        private val BACK = Color.parseColor("#9B2335")
        private val BACK_LINES = Color.parseColor("#C75B6B")

        fun rankLabel(rank: Rank): String = when (rank) {
            Rank.SEVEN -> "7"
            Rank.EIGHT -> "8"
            Rank.NINE -> "9"
            Rank.TEN -> "10"
            Rank.JACK -> "V"
            Rank.QUEEN -> "D"
            Rank.KING -> "R"
            Rank.ACE -> "A"
        }
    }
}
