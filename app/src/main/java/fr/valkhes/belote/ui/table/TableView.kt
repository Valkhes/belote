package fr.valkhes.belote.ui.table

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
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
    val names: Map<Seat, String>,
    val roles: Map<Seat, String?>,
    val bubbles: Map<Seat, String>,
    /** Whose turn it is, framed on the table. */
    val activeSeat: Seat?,
    val dealer: Seat,
    val dealerLabel: String,
    val turnedLabel: String,
    /** The trump for the whole deal; null while bidding. */
    val trump: Suit? = null,
    /** Who took: the trump is drawn beside their name. */
    val taker: Seat? = null,
    /** The previous trick, in playing order, left beside whoever won it; empty if none. */
    val lastTrick: List<Card> = emptyList(),
    val lastWinner: Seat? = null,
    val lastWinningCard: Card? = null,
    val trumpLabel: String = "",
)

/**
 * The card table, in landscape: the other players hold their cards in a fan at the edges, the
 * cards played lie in the framed middle, and the human's hand is at the bottom. A card is played
 * by touching it twice, or by dragging it onto the table: while dragged over the table, it shows
 * already laid in its place, faded.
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
            animateChange(field, value)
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
    private val felt = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private val pileRect = RectF()
    private val isTablet = resources.configuration.smallestScreenWidthDp >= 600

    // Layout, computed in onSizeChanged.
    private var handCardW = 0f
    private var handCardH = 0f
    private var handStep = 0f
    private var handTop = 0f
    private var trickW = 0f
    private var trickH = 0f
    private var backW = 0f
    private var backH = 0f
    private var labelText = 0f
    private var plateW = 0f
    private var plateH = 0f
    /** The framed middle of the table, where the cards are played. */
    private val playArea = RectF()

    // Touch.
    private var downX = 0f
    private var downY = 0f
    private var touchedCard: Card? = null
    private var dragging = false
    private var dragCard: Card? = null
    private var dragX = 0f
    private var dragY = 0f

    // Animations, driven by the clock in onDraw.
    /** A card on its way from its player to the table. */
    private class Flight(val start: Long, val from: RectF)
    private val flights = HashMap<Seat, Flight>()
    /** The trick just won, sliding towards its winner. */
    private var collected: Map<Seat, Card> = emptyMap()
    private var collectedBy: Seat? = null
    private var collectStart = 0L
    private val ease = DecelerateInterpolator()
    private val glide = AccelerateDecelerateInterpolator()
    /** The card the player just dropped: it is already in place, no need to fly. */
    private var dropped: Card? = null

    // ---------------------------------------------------------------- Layout

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val pad = 8 * density
        labelText = (if (isTablet) 20f else 15f) * density
        plateW = labelText * 6f
        plateH = labelText * 3.2f

        // The hand: as big as possible, 8 overlapping cards across, at most ~30% of the height.
        val availableWidth = w - 2 * pad
        handCardW = min(min(availableWidth / (1 + 7 * HAND_OVERLAP), h * 0.3f / CARD_RATIO), MAX_CARD_DP * density)
        handCardH = handCardW * CARD_RATIO
        handStep = min(handCardW * 1.06f, (availableWidth - handCardW) / 7)
        handTop = h - pad - handCardH

        // The other players' cards: small backs in a fan, partly off the edge.
        backW = max(handCardW * 0.5f, 26 * density)
        backH = backW * CARD_RATIO
        val edge = max(fanDepth(), plateW) + 2 * pad
        playArea.set(edge, max(fanDepth(), plateH) + pad, w - edge, handTop - handCardH * RAISE - pad)

        trickH = min(handCardH * 0.95f, playArea.height() / 2.25f)
        trickW = min(trickH / CARD_RATIO, playArea.width() / 3.7f)
        trickH = trickW * CARD_RATIO
        felt.shader = RadialGradient(
            w / 2f, h * 0.45f, max(w, h) * 0.75f,
            intArrayOf(FELT_LIGHT, FELT_DARK), null, Shader.TileMode.CLAMP,
        )
    }

    /** How far a fan of backs reaches in from the edge of the screen. */
    private fun fanDepth(): Float = backH * 0.8f

    private fun handCardLeft(index: Int, count: Int): Float {
        val total = handCardW + handStep * (count - 1)
        return (width - total) / 2 + index * handStep
    }

    private fun handCardRect(index: Int, count: Int, card: Card, out: RectF) {
        val left = handCardLeft(index, count)
        val raise = if (card == selectedCard) handCardH * RAISE else 0f
        out.set(left, handTop - raise, left + handCardW, handTop - raise + handCardH)
    }

    /** Where the card played by [seat] lies on the table, and its slight tilt. */
    private fun trickSlot(seat: Seat, out: RectF): Float {
        val cx = playArea.centerX()
        val cy = playArea.centerY()
        val (x, y, tilt) = when (seat) {
            Seat.SOUTH -> Triple(cx, cy + trickH * 0.55f, -3f)
            Seat.NORTH -> Triple(cx, cy - trickH * 0.55f, 2f)
            Seat.WEST -> Triple(cx - trickW * 1.15f, cy, 5f)
            Seat.EAST -> Triple(cx + trickW * 1.15f, cy, -5f)
        }
        out.set(x - trickW / 2, y - trickH / 2, x + trickW / 2, y + trickH / 2)
        return tilt
    }

    // ---------------------------------------------------------------- Animations

    private fun now() = AnimationUtils.currentAnimationTimeMillis()

    /** Starts the flight of each newly played card, and the collection of a trick just won. */
    private fun animateChange(old: TableState?, new: TableState?) {
        if (old == null || new == null || width == 0) return
        for ((seat, card) in new.trick) {
            if (old.trick[seat] == card) continue
            if (seat == Seat.SOUTH && card == dropped) continue
            flights[seat] = Flight(now(), origin(old, seat, card))
        }
        dropped = null
        val winner = old.winningSeat
        if (winner != null && old.trick.isNotEmpty() && new.trick.none { (seat, card) -> old.trick[seat] == card }) {
            collected = old.trick
            collectedBy = winner
            collectStart = now()
        }
        invalidate()
    }

    /** Where a played card comes from: the player's place, or the card in the human's hand. */
    private fun origin(old: TableState, seat: Seat, card: Card): RectF {
        val out = RectF()
        if (seat == Seat.SOUTH) {
            val index = old.hand.indexOf(card)
            if (index >= 0) handCardRect(index, old.hand.size, card, out)
            else out.set(width / 2f - handCardW / 2, handTop, width / 2f + handCardW / 2, handTop + handCardH)
            return out
        }
        val (cx, cy) = seatPoint(seat)
        out.set(cx - backW / 2, cy - backH / 2, cx + backW / 2, cy + backH / 2)
        return out
    }

    /** The middle of a player's place at the edge of the table. */
    private fun seatPoint(seat: Seat): Pair<Float, Float> = when (seat) {
        Seat.NORTH -> width / 2f to fanDepth() / 2
        Seat.WEST -> fanDepth() / 2 to playArea.centerY()
        Seat.EAST -> width - fanDepth() / 2 to playArea.centerY()
        Seat.SOUTH -> width / 2f to handTop + handCardH / 2
    }

    /** Draws [card] between [from] (t = 0) and [to] (t = 1), turning by up to [tilt]. */
    private fun drawFlying(canvas: Canvas, card: Card, from: RectF, to: RectF, tilt: Float, t: Float, alpha: Int = 255) {
        val cx = from.centerX() + (to.centerX() - from.centerX()) * t
        val cy = from.centerY() + (to.centerY() - from.centerY()) * t
        val w = from.width() + (to.width() - from.width()) * t
        val h = from.height() + (to.height() - from.height()) * t
        val box = RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        val layer = if (alpha < 255) canvas.saveLayerAlpha(box.left - w, box.top - h, box.right + w, box.bottom + h, alpha) else canvas.save()
        canvas.rotate(tilt * t, cx, cy)
        painter.drawFace(canvas, card, box)
        canvas.restoreToCount(layer)
    }

    /** The trick just won slides beside its winner, where it stays until the next one. */
    private fun drawCollected(canvas: Canvas) {
        val winner = collectedBy ?: return
        val t = (now() - collectStart) / COLLECT_MS.toFloat()
        if (t >= 1f) {
            collected = emptyMap()
            collectedBy = null
            return
        }
        val k = glide.getInterpolation(t)
        var index = 0
        for ((seat, card) in collected) {
            val tilt = trickSlot(seat, rect)
            pileCardRect(winner, index++, pileRect)
            // Drawn from the pile back to the slot: the cards straighten as they leave.
            drawFlying(canvas, card, RectF(pileRect), RectF(rect), tilt, 1 - k)
        }
        postInvalidateOnAnimation()
    }

    // ---------------------------------------------------------------- Drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = state ?: return
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), felt)
        drawPlayArea(canvas, s)
        for (seat in s.mode.seats) if (seat != Seat.SOUTH) drawSeat(canvas, s, seat)
        drawMiddle(canvas, s)
        drawHand(canvas, s)
        drawDrag(canvas)
    }

    /** A darker framed zone with a double line, a suit in each corner, then only the trump. */
    private fun drawPlayArea(canvas: Canvas, s: TableState) {
        val radius = 18 * density
        fill.color = AREA
        canvas.drawRoundRect(playArea, radius, radius, fill)
        stroke.color = AREA_LINE
        stroke.strokeWidth = 2 * density
        canvas.drawRoundRect(playArea, radius, radius, stroke)
        rect.set(playArea)
        val inset = 6 * density
        rect.inset(inset, inset)
        stroke.strokeWidth = 1 * density
        canvas.drawRoundRect(rect, radius - inset, radius - inset, stroke)
        val size = labelText * 1.3f
        val margin = inset + size * 0.9f
        val corners = listOf(
            Suit.CLUBS to (playArea.left + margin to playArea.top + margin),
            Suit.DIAMONDS to (playArea.right - margin to playArea.top + margin),
            Suit.HEARTS to (playArea.left + margin to playArea.bottom - margin),
            Suit.SPADES to (playArea.right - margin to playArea.bottom - margin),
        )
        val trump = s.trump
        if (trump == null) {
            for ((suit, at) in corners) painter.drawSuit(canvas, suit, at.first, at.second, size, AREA_SUIT)
            return
        }
        // The trump is shown beside the name of whoever took (drawSeat); the human has no name
        // plate, so theirs sits in the bottom-right corner, just above their hand.
        if (s.taker != Seat.SOUTH) return
        trickSlot(Seat.EAST, rect)
        val room = (playArea.bottom - inset * 2 - (rect.bottom + trickW * 0.1f)) / 2
        val disc = max(min(plateH * 0.55f, room), labelText * 0.9f)
        val cx = playArea.right - inset * 2 - disc
        val cy = playArea.bottom - inset * 2 - disc
        drawTrump(canvas, trump, cx, cy, disc)
        textPaint.textAlign = Paint.Align.RIGHT
        text(canvas, s.trumpLabel, cx - disc - inset, cy, labelText * 1.1f, Color.WHITE)
        textPaint.textAlign = Paint.Align.CENTER
    }

    /** The trump suit in a white disc ringed in orange. */
    private fun drawTrump(canvas: Canvas, trump: Suit, cx: Float, cy: Float, radius: Float) {
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, radius, fill)
        stroke.color = ACTIVE
        stroke.strokeWidth = 3 * density
        canvas.drawCircle(cx, cy, radius, stroke)
        painter.drawSuit(canvas, trump, cx, cy, radius * 1.2f, if (trump.isRed) CardPainter.RED else CardPainter.BLACK)
    }

    private fun drawSeat(canvas: Canvas, s: TableState, seat: Seat) {
        val count = s.handCounts[seat] ?: 0
        val pad = 8 * density
        // The fan of backs, held from the edge, pointing to the middle.
        val (pivotX, pivotY, rotation) = when (seat) {
            Seat.NORTH -> Triple(width / 2f, -FAN_RADIUS * backH + fanDepth() - backH, 180f)
            Seat.WEST -> Triple(-FAN_RADIUS * backH + fanDepth() - backH, playArea.centerY(), 90f)
            else -> Triple(width + FAN_RADIUS * backH - fanDepth() + backH, playArea.centerY(), -90f)
        }
        canvas.save()
        canvas.translate(pivotX, pivotY)
        canvas.rotate(rotation)
        for (i in 0 until count) {
            canvas.save()
            canvas.rotate((i - (count - 1) / 2f) * FAN_STEP_DEGREES)
            val r = FAN_RADIUS * backH
            rect.set(-backW / 2, -r - backH, backW / 2, -r)
            painter.drawBack(canvas, rect)
            canvas.restore()
        }
        canvas.restore()

        // The name plate, over the base of the fan.
        plateRect(seat, rect)
        val active = s.activeSeat == seat
        val radius = plateH / 2
        fill.color = if (active) ACTIVE else PLATE
        canvas.drawRoundRect(rect, radius, radius, fill)
        stroke.color = if (active) Color.WHITE else PLATE_EDGE
        stroke.strokeWidth = (if (active) 3f else 1.5f) * density
        canvas.drawRoundRect(rect, radius, radius, stroke)
        val plate = RectF(rect)
        val trump = s.trump
        if (trump != null && s.taker == seat) {
            // The trump beside the taker's name: left of the top plate, above the side ones.
            val r = plateH * 0.55f
            val gap = 4 * density
            if (seat == Seat.NORTH) drawTrump(canvas, trump, plate.left - gap - r, plate.centerY(), r)
            else drawTrump(canvas, trump, plate.centerX(), plate.top - gap - r, r)
        }
        val role = s.roles[seat]
        val dealer = seat == s.dealer
        val nameY = plate.top + plateH * (if (role != null || dealer) 0.36f else 0.5f)
        text(canvas, s.names[seat] ?: "", plate.centerX(), nameY, labelText, Color.WHITE)
        val second = listOfNotNull(role, if (dealer) s.dealerLabel else null).joinToString(" · ")
        if (second.isNotEmpty()) text(canvas, second, plate.centerX(), plate.top + plateH * 0.72f, labelText * 0.68f, ROLE_TEXT)

        drawPile(canvas, s, seat)
        s.bubbles[seat]?.let { drawBubble(canvas, s, it, seat, plate) }
    }

    /** A speech bubble ("Passe", "Belote !") beside a player's name. */
    private fun drawBubble(canvas: Canvas, s: TableState, message: String, seat: Seat, plate: RectF) {
        val size = labelText * 1.05f
        textPaint.textSize = size
        val w = textPaint.measureText(message) + size * 1.2f
        val h = size * 1.9f
        val gap = 6 * density
        val (bx, by) = when (seat) {
            // Right of the name (and of the last trick won, if there).
            Seat.NORTH -> (if (s.lastWinner == seat) pileBounds(seat).right else plate.right) + gap to plate.centerY() - h / 2
            // Above the name, over the fan (the last trick won lies below the name).
            Seat.WEST -> plate.left to plate.top - gap - h - trumpRoom(s, seat)
            Seat.EAST -> plate.right - w to plate.top - gap - h - trumpRoom(s, seat)
            // Bottom-left of the play area, right of the last trick if the human won it.
            Seat.SOUTH -> (if (s.lastWinner == seat) pileBounds(seat).right else playArea.left + gap) + gap to playArea.bottom - h - gap * 2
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
            val cx = playArea.centerX()
            val cy = playArea.centerY() - labelText * 0.6f
            rect.set(cx - trickW * 0.6f, cy - trickH * 0.6f, cx + trickW * 0.6f, cy + trickH * 0.6f)
            painter.drawFace(canvas, turned, rect, highlight = true)
            text(canvas, s.turnedLabel, cx, rect.bottom + labelText * 1.0f, labelText, Color.WHITE)
        }
        drawCollected(canvas)
        for ((seat, card) in s.trick) {
            val tilt = trickSlot(seat, rect)
            val flight = flights[seat]
            if (flight != null) {
                val t = (now() - flight.start) / FLY_MS.toFloat()
                if (t < 1f) {
                    drawFlying(canvas, card, flight.from, RectF(rect), tilt, ease.getInterpolation(t))
                    postInvalidateOnAnimation()
                    continue
                }
                flights.remove(seat)
            }
            canvas.save()
            canvas.rotate(tilt, rect.centerX(), rect.centerY())
            painter.drawFace(canvas, card, rect, highlight = seat == s.winningSeat)
            canvas.restore()
        }
        drawPile(canvas, s, Seat.SOUTH)
        s.bubbles[Seat.SOUTH]?.let { drawBubble(canvas, s, it, Seat.SOUTH, rect) }
    }

    // ---------------------------------------------------------------- Last trick

    /** A player's name plate. */
    private fun plateRect(seat: Seat, out: RectF) {
        val pad = 8 * density
        val (cx, cy) = when (seat) {
            Seat.NORTH -> width / 2f to pad + plateH / 2
            Seat.WEST -> pad + plateW / 2 to playArea.centerY() + backH * 0.9f
            else -> width - pad - plateW / 2 to playArea.centerY() + backH * 0.9f
        }
        out.set(cx - plateW / 2, cy - plateH / 2, cx + plateW / 2, cy + plateH / 2)
    }

    /** Height taken above a side plate by the trump disc, when that player took. */
    private fun trumpRoom(s: TableState, seat: Seat): Float =
        if (s.trump != null && s.taker == seat) plateH * 1.1f + 4 * density else 0f

    /** Size of one card of the last trick, small enough for the room beside [seat]. */
    private fun pileCardHeight(seat: Seat): Float {
        val gap = 6 * density
        val wanted = trickH * 0.55f
        val room = when (seat) {
            Seat.NORTH -> playArea.top - 2 * gap
            Seat.WEST, Seat.EAST -> {
                plateRect(seat, pileRect)
                handTop - handCardH * RAISE - pileRect.bottom - 2 * gap
            }
            Seat.SOUTH -> {
                trickSlot(Seat.WEST, pileRect)
                playArea.bottom - pileRect.bottom - 3 * gap
            }
        }
        return max(min(wanted, room), labelText * 1.6f)
    }

    /** Where the last trick lies beside [seat]: right of the top name, under the side names. */
    private fun pileBounds(seat: Seat): RectF {
        val gap = 6 * density
        val h = pileCardHeight(seat)
        val w = h / CARD_RATIO
        val total = w + PILE_STEP * w * 3
        val out = RectF()
        plateRect(seat, out)
        when (seat) {
            Seat.NORTH -> out.set(out.right + gap, out.centerY() - h / 2, out.right + gap + total, out.centerY() + h / 2)
            Seat.WEST -> out.set(out.left, out.bottom + gap, out.left + total, out.bottom + gap + h)
            Seat.EAST -> out.set(out.right - total, out.bottom + gap, out.right, out.bottom + gap + h)
            Seat.SOUTH -> out.set(playArea.left + gap * 2, playArea.bottom - gap * 2 - h, playArea.left + gap * 2 + total, playArea.bottom - gap * 2)
        }
        return out
    }

    /** The [index]th card of the last trick beside [seat]. */
    private fun pileCardRect(seat: Seat, index: Int, out: RectF) {
        val bounds = pileBounds(seat)
        val w = bounds.height() / CARD_RATIO
        val left = bounds.left + index * PILE_STEP * w
        out.set(left, bounds.top, left + w, bounds.bottom)
    }

    /** The previous trick, small, beside whoever won it, the winning card framed. */
    private fun drawPile(canvas: Canvas, s: TableState, seat: Seat) {
        if (s.lastWinner != seat || collectedBy != null) return
        s.lastTrick.forEachIndexed { i, card ->
            pileCardRect(seat, i, pileRect)
            painter.drawFace(canvas, card, pileRect, highlight = card == s.lastWinningCard)
        }
    }

    private fun drawHand(canvas: Canvas, s: TableState) {
        val cards = s.hand.filter { it != dragCard }
        cards.forEachIndexed { i, card ->
            handCardRect(i, cards.size, card, rect)
            val dimmed = s.playable != null && card !in s.playable
            painter.drawFace(canvas, card, rect, dimmed = dimmed, highlight = card == selectedCard)
        }
    }

    private fun drawDrag(canvas: Canvas) {
        val card = dragCard ?: return
        if (isOverTable()) {
            // Shown already laid in its place on the table, faded, until released.
            val tilt = trickSlot(Seat.SOUTH, rect)
            val layer = canvas.saveLayerAlpha(rect.left - trickW, rect.top - trickW, rect.right + trickW, rect.bottom + trickW, GHOST_ALPHA)
            canvas.rotate(tilt, rect.centerX(), rect.centerY())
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
                    if (play && card != null) {
                        dropped = card
                        listener?.onCardDropped(card)
                    }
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

    /** A point on the human's card that is never covered by the next card, for UI tests. */
    internal fun handCardCenter(card: Card): Pair<Float, Float> {
        val cards = state!!.hand
        handCardRect(cards.indexOf(card), cards.size, card, rect)
        return rect.left + handStep.coerceAtMost(handCardW) * 0.4f to rect.top + handCardH * 0.4f
    }

    /**
     * Vertical centre for a banner of [bannerHeight] that covers no card already played:
     * below the side cards, over the empty South spot, without going under the hand.
     */
    fun yourTurnCenterY(bannerHeight: Float): Float {
        val sideCardsBottom = playArea.centerY() + trickH * 0.62f
        val ideal = sideCardsBottom + bannerHeight / 2
        return min(ideal, handTop - bannerHeight / 2)
    }

    internal fun tableCenter(): Pair<Float, Float> = playArea.centerX() to playArea.centerY()

    private companion object {
        const val CARD_RATIO = 1.45f
        /** Visible share of a card under the next one when the hand must overlap. */
        const val HAND_OVERLAP = 0.62f
        const val MAX_CARD_DP = 150f
        /** How far a selected card rises, relative to its height. */
        const val RAISE = 0.22f
        const val GHOST_ALPHA = 200
        /** A card travelling to the table. */
        const val FLY_MS = 650L
        /** A won trick sliding to its winner. */
        const val COLLECT_MS = 900L
        /** Visible share of each card of the last trick, beside its winner. */
        const val PILE_STEP = 0.45f
        /** Distance from a fan's pivot to its cards, in card heights. */
        const val FAN_RADIUS = 1.2f
        const val FAN_STEP_DEGREES = 7f
        val FELT_LIGHT = Color.parseColor("#3C9150")
        val FELT_DARK = Color.parseColor("#1E5A2C")
        val AREA = Color.parseColor("#33000000")
        val AREA_LINE = Color.parseColor("#80C8E6C9")
        val AREA_SUIT = Color.parseColor("#40C8E6C9")
        val PLATE = Color.parseColor("#E61B3A1D")
        val PLATE_EDGE = Color.parseColor("#80C8E6C9")
        val ACTIVE = Color.parseColor("#F57C00")
        val ROLE_TEXT = Color.parseColor("#C8E6C9")
        val BUBBLE = Color.parseColor("#FFFDE7")
        val BUBBLE_EDGE = Color.parseColor("#F9A825")
        val BUBBLE_TEXT = Color.parseColor("#3E2723")
    }
}
