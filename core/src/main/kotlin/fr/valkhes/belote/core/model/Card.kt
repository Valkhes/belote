package fr.valkhes.belote.core.model

enum class Suit {
    SPADES, HEARTS, DIAMONDS, CLUBS;

    val isRed: Boolean get() = this == HEARTS || this == DIAMONDS
}

/**
 * The eight ranks of a 32-card deck, with their order and value both as trump and as a plain suit.
 * Trump order: J 9 A 10 K Q 8 7. Plain order: A 10 K Q J 9 8 7.
 */
enum class Rank(
    private val trumpOrder: Int,
    private val plainOrder: Int,
    private val trumpPoints: Int,
    private val plainPoints: Int,
) {
    SEVEN(0, 0, 0, 0),
    EIGHT(1, 1, 0, 0),
    NINE(6, 2, 14, 0),
    TEN(4, 6, 10, 10),
    JACK(7, 3, 20, 2),
    QUEEN(2, 4, 3, 3),
    KING(3, 5, 4, 4),
    ACE(5, 7, 11, 11);

    fun order(isTrump: Boolean): Int = if (isTrump) trumpOrder else plainOrder

    fun points(isTrump: Boolean): Int = if (isTrump) trumpPoints else plainPoints
}

/** One of the 32 cards. Instances are shared: compare with ==. */
class Card private constructor(val suit: Suit, val rank: Rank) {

    /** Stable number 0..31, used to save games. */
    val id: Int get() = suit.ordinal * Rank.values().size + rank.ordinal

    fun isTrump(trump: Suit?): Boolean = suit == trump

    fun points(trump: Suit?): Int = rank.points(isTrump(trump))

    /** Strength within its own suit; trumps beat every plain card in [beats]. */
    fun order(trump: Suit?): Int = rank.order(isTrump(trump))

    /** Whether this card, played after [other], takes the lead from it. [led] is the suit asked. */
    fun beats(other: Card, led: Suit, trump: Suit?): Boolean = when {
        suit == other.suit -> order(trump) > other.order(trump)
        isTrump(trump) -> true
        other.isTrump(trump) -> false
        else -> suit == led && other.suit != led
    }

    override fun toString(): String = "${rank.name}-${suit.name}"

    companion object {
        val ALL: List<Card> = Suit.values().flatMap { suit -> Rank.values().map { Card(suit, it) } }

        fun of(suit: Suit, rank: Rank): Card = ALL[suit.ordinal * Rank.values().size + rank.ordinal]

        fun fromId(id: Int): Card = ALL[id]

        /** Total card points in a deal (without the 10 points of the last trick). */
        const val TOTAL_POINTS = 152
    }
}
