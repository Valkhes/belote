package fr.valkhes.belote.ui.table

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Everything the table shows; built by the screen from the game state. */
class TableState(
    val mode: Mode,
    /** The human's cards, in display order. */
    val hand: List<Card>,
    /** Cards the human may play now; null when it is not their turn to play. */
    val playable: Set<Card>?,
    val handCounts: Map<Seat, Int>,
    /** Cards on the table, by who played them. */
    val trick: Map<Seat, Card>,
    /** Card to frame as taking the trick (during the pause after a trick), or null. */
    val winningSeat: Seat?,
    /** The turned-up card, shown in the middle while bidding; null otherwise. */
    val turnedCard: Card?,
    val trump: Suit?,
    val trumpLabel: String?,
    val takerLabel: String?,
    val names: Map<Seat, String>,
    val roles: Map<Seat, String?>,
    val bubbles: Map<Seat, String>,
    /** Whose turn it is, framed on the table. */
    val activeSeat: Seat?,
    val dealer: Seat,
    val dealerLabel: String,
    val turnedLabel: String,
)

/**
 * The card table: the other players around it, the cards played in the middle, and the human's
 * hand at the bottom. A card is played by touching it twice, or by dragging it onto the table:
 * while dragged over the table, it shows already laid in its place, faded.
 */
class TableView(context: Context) : View(context) {

    interface Listener {
        /** The player touched one of their cards (once). */
        fun onCardTapped(card: Card)

        /** The player dropped a card on the table, or touched the table with a card selected. */
        fun onCardDropped(card: Card)

        /** The player touched the table away from their cards. */
        fun onTableTapped()
    }

    var listener: Listener? = null
    var state: TableState? = null
        set(value) {
            field = value
            if (value?.hand?.contains(selectedCard) != true) selectedCard = null
            if (value?.playable == null) cancelDrag()
            invalidate()
        }

    /** The raised card (touched once, or suggested). */
    var selectedCard: Card? = null
        set(value) {
            field = value
            invalidate()
        }

    private val painter = CardPainter()
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private val isTablet = resources.configuration.smallestScreenWidthDp >= 600

    // Layout, computed in onSizeChanged.
    private var handCardW = 0f
    private var handCardH = 0f
    private var handStep = 0f
    private var handTop = 0f
    private var trickW = 0f
    private var trickH = 0f
    private var centerX = 0f
    private var centerY = 0f
    private var labelText = 0f

    // Touch.
    private var downX = 0f
    private var downY = 0f
    private var touchedCard: Card? = null
    private var dragging = false
    private var dragCard: Card? = null
    private var dragX = 0f
    private var dragY = 0f

    // ---------------------------------------------------------------- Layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val pad = 8 * density
        val availableWidth = w - 2 * pad
        labelText = (if (isTablet) 22f else 16f) * density
        // The hand: as big as possible, 8 overlapping cards across, at most ~30% of the height.
        handCardW = min(min(availableWidth / (1 + 7 * HAND_OVERLAP), h * 0.3f / CARD_RATIO), MAX_CARD_DP * density)
        handCardH = handCardW * CARD_RATIO
        handStep = min(handCardW * 1.06f, (availableWidth - handCardW) / 7)
        handTop = h - pad - handCardH

        // The trick: four cards in a cross in the middle, below the top player's label.
        val top = labelBoxHeight() + pad
        val bottom = handTop - handCardH * RAISE - pad
        val sideLabel = labelBoxWidth() + pad
        trickH = min(handCardH * 0.95f, (bottom - top) / 2.2f)
        trickW = min(trickH / CARD_RATIO, (w - 2 * sideLabel) / 3.6f)
        trickH = trickW * CARD_RATIO
        centerX = w / 2f
        centerY = (top + bottom) / 2
    }

    private fun labelBoxHeight(): Float = labelText * 3.4f
    private fun labelBoxWidth(): Float = labelText * 6.2f

    private fun handCardLeft(index: Int, count: Int): Float {
        val total = handCardW + handStep * (count - 1)
        return (width - total) / 2 + index * handStep
    }

    private fun handCardRect(index: Int, count: Int, card: Card, out: RectF) {
        val left = handCardLeft(index, count)
        val raise = if (card == selectedCard) handCardH * RAISE else 0f
        out.set(left, handTop - raise, left + handCardW, handTop - raise + handCardH)
    }

    /** Where the card played by [seat] lies on the table. */
    private fun trickSlot(seat: Seat, out: RectF) {
        val (cx, cy) = when (seat) {
            Seat.SOUTH -> centerX to centerY + trickH * 0.55f
            Seat.NORTH -> centerX to centerY - trickH * 0.55f
            Seat.WEST -> centerX - trickW * 1.15f to centerY
            Seat.EAST -> centerX + trickW * 1.15f to centerY
        }
        out.set(cx - trickW / 2, cy - trickH / 2, cx + trickW / 2, cy + trickH / 2)
    }

    // ---------------------------------------------------------------- Drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = state ?: return
        canvas.drawColor(FELT)
        drawTrumpInfo(canvas, s)
        for (seat in s.mode.seats) if (seat != Seat.SOUTH) drawSeat(canvas, s, seat)
        drawMiddle(canvas, s)
        drawHand(canvas, s)
        drawDrag(canvas, s)
    }

    private fun drawTrumpInfo(canvas: Canvas, s: TableState) {
        val trump = s.trump ?: return
        val pad = 8 * density
        val radius = labelText * 1.15f
        val boxW = labelBoxWidth() * 0.95f
        rect.set(pad, pad, pad + boxW, pad + labelText * 5.4f)
        fill.color = PANEL
        canvas.drawRoundRect(rect, 12 * density, 12 * density, fill)
        text(canvas, s.trumpLabel ?: "", rect.centerX(), rect.top + labelText * 0.85f, labelText, Color.WHITE)
        fill.color = Color.WHITE
        val symbolY = rect.top + labelText * 2.75f
        canvas.drawCircle(rect.centerX(), symbolY, radius, fill)
        painter.drawSuit(canvas, trump, rect.centerX(), symbolY, radius * 1.3f, if (trump.isRed) CardPainter.RED else CardPainter.BLACK)
        s.takerLabel?.let { text(canvas, it, rect.centerX(), rect.bottom - labelText * 0.7f, labelText * 0.75f, Color.WHITE) }
    }

    private fun seatAnchor(seat: Seat): Pair<Float, Float> {
        val pad = 8 * density
        return when (seat) {
            Seat.NORTH -> centerX to pad + labelBoxHeight() / 2
            Seat.WEST -> pad + labelBoxWidth() / 2 to centerY
            Seat.EAST -> width - pad - labelBoxWidth() / 2 to centerY
            Seat.SOUTH -> centerX to handTop
        }
    }

    private fun drawSeat(canvas: Canvas, s: TableState, seat: Seat) {
        val (cx, cy) = seatAnchor(seat)
        val boxW = labelBoxWidth()
        val boxH = labelBoxHeight()
        rect.set(cx - boxW / 2, cy - boxH / 2, cx + boxW / 2, cy + boxH / 2)
        val active = s.activeSeat == seat
        fill.color = if (active) ACTIVE else PANEL
        canvas.drawRoundRect(rect, 12 * density, 12 * density, fill)
        if (active) {
            stroke.color = Color.WHITE
            stroke.strokeWidth = 3 * density
            canvas.drawRoundRect(rect, 12 * density, 12 * density, stroke)
        }
        val label = RectF(rect)
        text(canvas, s.names[seat] ?: "", label.centerX(), label.top + labelText * 1.15f, labelText, Color.WHITE)
        s.roles[seat]?.let { text(canvas, it, label.centerX(), label.top + labelText * 2.0f, labelText * 0.7f, ROLE_TEXT) }
        if (seat == s.dealer) text(canvas, s.dealerLabel, label.centerX(), label.bottom - labelText * 0.4f, labelText * 0.65f, DEALER_TEXT)

        // Their cards, face down, next to the label.
        val count = s.handCounts[seat] ?: 0
        val backW = labelText * 1.3f
        val backH = backW * CARD_RATIO
        val step = backW * 0.35f
        val fanW = backW + step * max(0, count - 1)
        val (fx, fy) = when (seat) {
            Seat.NORTH -> label.right + 8 * density to label.centerY() - backH / 2
            else -> label.centerX() - fanW / 2 to label.bottom + 6 * density
        }
        for (i in 0 until count) {
            rect.set(fx + i * step, fy, fx + i * step + backW, fy + backH)
            painter.drawBack(canvas, rect)
        }

        s.bubbles[seat]?.let { drawBubble(canvas, it, seat, label) }
    }

    /** A speech bubble ("Passe", "Belote !") beside a player's label. */
    private fun drawBubble(canvas: Canvas, message: String, seat: Seat, label: RectF) {
        val size = labelText * 1.05f
        textPaint.textSize = size
        val w = textPaint.measureText(message) + size * 1.2f
        val h = size * 1.9f
        val (bx, by) = when (seat) {
            Seat.NORTH -> label.left - 8 * density - w to label.centerY() - h / 2
            Seat.WEST -> label.left to label.top - h - 6 * density
            Seat.EAST -> label.right - w to label.top - h - 6 * density
            Seat.SOUTH -> centerX - w / 2 to handTop - h - 8 * density
        }
        rect.set(bx, by, bx + w, by + h)
        fill.color = BUBBLE
        canvas.drawRoundRect(rect, h / 2, h / 2, fill)
        stroke.color = BUBBLE_EDGE
        stroke.strokeWidth = 2 * density
        canvas.drawRoundRect(rect, h / 2, h / 2, stroke)
        text(canvas, message, rect.centerX(), rect.centerY(), size, BUBBLE_TEXT)
    }

    private fun drawMiddle(canvas: Canvas, s: TableState) {
        val turned = s.turnedCard
        if (turned != null) {
            rect.set(centerX - trickW * 0.6f, centerY - trickH * 0.6f, centerX + trickW * 0.6f, centerY + trickH * 0.6f)
            painter.drawFace(canvas, turned, rect, highlight = true)
            text(canvas, s.turnedLabel, centerX, rect.bottom + labelText * 1.2f, labelText, Color.WHITE)
        }
        for ((seat, card) in s.trick) {
            trickSlot(seat, rect)
            painter.drawFace(canvas, card, rect, highlight = seat == s.winningSeat)
        }
        s.bubbles[Seat.SOUTH]?.let { drawBubble(canvas, it, Seat.SOUTH, rect) }
    }

    private fun drawHand(canvas: Canvas, s: TableState) {
        val cards = s.hand.filter { it != dragCard }
        cards.forEachIndexed { i, card ->
            handCardRect(i, cards.size, card, rect)
            val dimmed = s.playable != null && card !in s.playable
            painter.drawFace(canvas, card, rect, dimmed = dimmed, highlight = card == selectedCard)
        }
    }

    private fun drawDrag(canvas: Canvas, s: TableState) {
        val card = dragCard ?: return
        if (isOverTable()) {
            // Shown already laid in its place on the table, faded, until released.
            trickSlot(Seat.SOUTH, rect)
            val layer = canvas.saveLayerAlpha(rect.left - 10, rect.top - 10, rect.right + 10, rect.bottom + 10, GHOST_ALPHA)
            painter.drawFace(canvas, card, rect, highlight = true)
            canvas.restoreToCount(layer)
            return
        }
        val cx = dragX
        val cy = dragCardCenterY()
        rect.set(cx - handCardW / 2, cy - handCardH / 2, cx + handCardW / 2, cy + handCardH / 2)
        painter.drawFace(canvas, card, rect, highlight = true)
    }

    private fun text(canvas: Canvas, value: String, cx: Float, cy: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        canvas.drawText(value, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2, textPaint)
    }

    // ---------------------------------------------------------------- Touch

    /** The dragged card floats above the finger so it stays visible. */
    private fun dragCardCenterY(): Float = dragY - handCardH * 0.6f

    /** The dragged card has left the hand: releasing it plays it. */
    private fun isOverTable(): Boolean = dragCardCenterY() + handCardH / 2 < handTop

    private fun cardAt(x: Float, y: Float): Card? {
        val s = state ?: return null
        val cards = s.hand
        // The rightmost card is on top.
        for (i in cards.indices.reversed()) {
            handCardRect(i, cards.size, cards[i], rect)
            if (rect.contains(x, y)) return cards[i]
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val s = state ?: return false
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                touchedCard = cardAt(x, y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val card = touchedCard
                val movedFar = abs(x - downX) > touchSlop || abs(y - downY) > touchSlop
                if (!dragging && card != null && movedFar && s.playable?.contains(card) == true) {
                    dragging = true
                    dragCard = card
                    selectedCard = null
                }
                if (dragging) {
                    dragX = x
                    dragY = y
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    val card = dragCard
                    dragX = x
                    dragY = y
                    val play = isOverTable()
                    cancelDrag()
                    if (play && card != null) listener?.onCardDropped(card)
                } else {
                    val card = touchedCard
                    when {
                        card != null -> listener?.onCardTapped(card)
                        y < handTop - handCardH * RAISE -> {
                            val selected = selectedCard
                            if (selected != null && s.playable?.contains(selected) == true) listener?.onCardDropped(selected)
                            else listener?.onTableTapped()
                        }
                    }
                }
                touchedCard = null
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelDrag()
                touchedCard = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun cancelDrag() {
        if (!dragging && dragCard == null) return
        dragging = false
        dragCard = null
        invalidate()
    }

    // ---------------------------------------------------------------- Test hooks

    /** Centre of the human's card on screen, for UI tests. */
    internal fun handCardCenter(card: Card): Pair<Float, Float> {
        val cards = state!!.hand
        handCardRect(cards.indexOf(card), cards.size, card, rect)
        // The left part of a card is always visible, even when cards overlap.
        return rect.left + handStep.coerceAtMost(handCardW) * 0.4f to rect.top + handCardH * 0.4f
    }

    internal fun tableCenter(): Pair<Float, Float> = centerX to centerY

    private companion object {
        const val CARD_RATIO = 1.45f
        /** Visible share of a card under the next one when the hand must overlap. */
        const val HAND_OVERLAP = 0.62f
        const val MAX_CARD_DP = 150f
        /** How far a selected card rises, relative to its height. */
        const val RAISE = 0.22f
        const val GHOST_ALPHA = 200
        val FELT = Color.parseColor("#2E7D32")
        val PANEL = Color.parseColor("#CC1B3A1D")
        val ACTIVE = Color.parseColor("#F57C00")
        val ROLE_TEXT = Color.parseColor("#C8E6C9")
        val DEALER_TEXT = Color.parseColor("#FFE082")
        val BUBBLE = Color.parseColor("#FFFDE7")
        val BUBBLE_EDGE = Color.parseColor("#F9A825")
        val BUBBLE_TEXT = Color.parseColor("#3E2723")
    }
}
