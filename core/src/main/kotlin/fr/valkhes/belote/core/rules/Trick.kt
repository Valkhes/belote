package fr.valkhes.belote.core.rules

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit

/** One trick: one card per player, played in turn from [leader]. */
class Trick(val mode: Mode, val leader: Seat, cards: List<Card> = emptyList()) {
    private val played = ArrayList(cards)

    val cards: List<Card> get() = played
    val isEmpty: Boolean get() = played.isEmpty()
    val isComplete: Boolean get() = played.size == mode.size
    val ledSuit: Suit? get() = played.firstOrNull()?.suit

    /** Whose turn it is in this trick. */
    val nextSeat: Seat get() = mode.after(leader, played.size)

    fun seatOf(index: Int): Seat = mode.after(leader, index)

    fun cardOf(seat: Seat): Card? {
        val index = (mode.seats.indexOf(seat) - mode.seats.indexOf(leader) + mode.size) % mode.size
        return played.getOrNull(index)
    }

    fun add(card: Card) {
        check(!isComplete) { "Trick already complete" }
        played.add(card)
    }

    /** Index of the card currently taking the trick, or -1 when empty. */
    fun winningIndex(trump: Suit?): Int {
        val led = ledSuit ?: return -1
        var best = 0
        for (i in 1 until played.size) {
            if (played[i].beats(played[best], led, trump)) best = i
        }
        return best
    }

    fun winner(trump: Suit?): Seat? = winningIndex(trump).takeIf { it >= 0 }?.let { seatOf(it) }

    fun winningCard(trump: Suit?): Card? = winningIndex(trump).takeIf { it >= 0 }?.let { played[it] }

    fun points(trump: Suit?): Int = played.sumOf { it.points(trump) }

    /** Highest trump already in the trick, or null. */
    fun highestTrump(trump: Suit?): Card? =
        played.filter { it.isTrump(trump) }.maxByOrNull { it.order(trump) }
}
