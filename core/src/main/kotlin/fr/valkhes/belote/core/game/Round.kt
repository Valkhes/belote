package fr.valkhes.belote.core.game

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Rank
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.PlayRules
import fr.valkhes.belote.core.rules.Trick
import kotlin.random.Random

enum class Phase {
    /** Each player in turn takes the turned-up card's suit as trump, or passes. */
    BIDDING_FIRST,

    /** Everyone passed: each player in turn may name another suit, or pass. */
    BIDDING_SECOND,
    PLAYING,
    FINISHED,

    /** Everyone passed twice: the cards are dealt again. */
    ALL_PASSED,
}

/** A player's answer while bidding: [suit] null means "pass". */
class Bid(val seat: Seat, val suit: Suit?) {
    val isTake: Boolean get() = suit != null
}

/** "Belote" (first of trump king and queen) or "Rebelote" (second one). */
enum class BeloteCall { BELOTE, REBELOTE }

/**
 * One deal ("donne"): 5 cards each and a card turned up, two rounds of bidding, the rest of the
 * cards dealt (8 each), then 8 tricks. At three players, 8 cards stay aside unseen.
 */
class Round internal constructor(
    val mode: Mode,
    val dealer: Seat,
    internal val hands: Map<Seat, MutableList<Card>>,
    internal val stock: MutableList<Card>,
    val turnedCard: Card,
    phase: Phase,
    internal val bidList: MutableList<Bid>,
    taker: Seat?,
    trump: Suit?,
    internal val trickList: MutableList<Trick>,
    current: Trick?,
    beloteSeat: Seat?,
    beloteCalls: Int,
) {
    var phase: Phase = phase
        private set
    var taker: Seat? = taker
        private set
    var trump: Suit? = trump
        private set
    var currentTrick: Trick? = current
        private set

    /** Who holds both the king and queen of trump, once all cards are dealt. */
    var beloteSeat: Seat? = beloteSeat
        private set
    internal var beloteCalls: Int = beloteCalls
        private set

    val seats: List<Seat> get() = mode.seats
    val bids: List<Bid> get() = bidList
    val tricks: List<Trick> get() = trickList
    val lastTrick: Trick? get() = trickList.lastOrNull()
    val isBidding: Boolean get() = phase == Phase.BIDDING_FIRST || phase == Phase.BIDDING_SECOND

    fun hand(seat: Seat): List<Card> = hands[seat] ?: emptyList()

    /** Whose turn it is to bid or play; null when the deal is over. */
    val currentSeat: Seat?
        get() = when (phase) {
            Phase.BIDDING_FIRST, Phase.BIDDING_SECOND -> mode.after(dealer, 1 + bidList.size % mode.size)
            Phase.PLAYING -> currentTrick?.nextSeat
            else -> null
        }

    /** The last answer of [seat] in the bidding, if it has spoken. */
    fun lastBid(seat: Seat): Bid? = bidList.lastOrNull { it.seat == seat }

    /** The suits that may be named in the current bidding round. */
    fun biddableSuits(): List<Suit> = when (phase) {
        Phase.BIDDING_FIRST -> listOf(turnedCard.suit)
        Phase.BIDDING_SECOND -> Suit.values().filter { it != turnedCard.suit }
        else -> emptyList()
    }

    fun bid(seat: Seat, suit: Suit?) {
        check(isBidding && seat == currentSeat) { "Not $seat's turn to bid" }
        require(suit == null || suit in biddableSuits()) { "Cannot name $suit now" }
        bidList.add(Bid(seat, suit))
        if (suit != null) {
            taker = seat
            trump = suit
            completeDeal(seat)
            return
        }
        if (bidList.size == mode.size) phase = Phase.BIDDING_SECOND
        if (bidList.size == 2 * mode.size) phase = Phase.ALL_PASSED
    }

    /** The taker gets the turned card and two more, the others three each. */
    private fun completeDeal(taker: Seat) {
        hands.getValue(taker).add(turnedCard)
        for (i in 1..mode.size) {
            val seat = mode.after(dealer, i)
            repeat(if (seat == taker) 2 else 3) { hands.getValue(seat).add(stock.removeAt(0)) }
        }
        val trumpSuit = trump!!
        beloteSeat = seats.firstOrNull { seat ->
            val hand = hands.getValue(seat)
            hand.contains(Card.of(trumpSuit, Rank.KING)) && hand.contains(Card.of(trumpSuit, Rank.QUEEN))
        }
        phase = Phase.PLAYING
        currentTrick = Trick(mode, mode.next(dealer))
    }

    fun legalCards(seat: Seat): List<Card> {
        val trick = currentTrick
        if (phase != Phase.PLAYING || trick == null || seat != trick.nextSeat) return emptyList()
        return PlayRules.legalCards(hand(seat), trick, trump!!)
    }

    /** Plays [card]; returns the belote call it triggers, if any. */
    fun play(seat: Seat, card: Card): BeloteCall? {
        check(phase == Phase.PLAYING && seat == currentSeat) { "Not $seat's turn to play" }
        require(card in legalCards(seat)) { "$card may not be played now" }
        val trick = currentTrick!!
        hands.getValue(seat).remove(card)
        trick.add(card)
        val call = if (seat == beloteSeat && card.isTrump(trump) && (card.rank == Rank.KING || card.rank == Rank.QUEEN)) {
            beloteCalls++
            if (beloteCalls == 1) BeloteCall.BELOTE else BeloteCall.REBELOTE
        } else {
            null
        }
        if (trick.isComplete) {
            trickList.add(trick)
            if (trickList.size == TRICKS) {
                phase = Phase.FINISHED
                currentTrick = null
            } else {
                currentTrick = Trick(mode, trick.winner(trump)!!)
            }
        }
        return call
    }

    /** Every card already played in this deal, including the trick on the table. */
    fun playedCards(): List<Card> = trickList.flatMap { it.cards } + (currentTrick?.cards ?: emptyList())

    /** Tricks won so far by [side] (see [Mode.side]). */
    fun tricksWon(side: Seat): Int = trickList.count { mode.side(it.winner(trump)!!) == side }

    /** Card points won so far by [side], with the 10 points of the last trick once it is played. */
    fun pointsWon(side: Seat): Int {
        val t = trump
        var points = trickList.filter { mode.side(it.winner(t)!!) == side }.sumOf { it.points(t) }
        if (trickList.size == TRICKS && mode.side(trickList.last().winner(t)!!) == side) points += LAST_TRICK_BONUS
        return points
    }

    fun result(): RoundResult {
        check(phase == Phase.FINISHED) { "Deal not finished" }
        return RoundResult.compute(this)
    }

    companion object {
        const val TRICKS = 8
        const val LAST_TRICK_BONUS = 10

        /**
         * Shuffles and deals. With [tries] > 1, several shuffles are drawn and the one whose first
         * five cards (plus the turned card) are best for [favored]'s side, by [handValue], is kept.
         */
        fun deal(
            mode: Mode,
            dealer: Seat,
            random: Random = Random.Default,
            tries: Int = 1,
            favored: Seat = Seat.SOUTH,
            handValue: ((hand: List<Card>, turned: Card) -> Int)? = null,
        ): Round {
            var best: Round? = null
            var bestValue = Int.MIN_VALUE
            repeat(if (handValue == null) 1 else tries.coerceAtLeast(1)) {
                val round = dealOnce(mode, dealer, random)
                val value = handValue?.let { value ->
                    mode.seats.filter { mode.sameSide(it, favored) }.maxOf { value(round.hand(it), round.turnedCard) }
                } ?: 0
                if (value > bestValue) {
                    best = round
                    bestValue = value
                }
            }
            return best!!
        }

        private fun dealOnce(mode: Mode, dealer: Seat, random: Random): Round {
            val deck = Card.ALL.toMutableList()
            deck.shuffle(random)
            val hands = mode.seats.associateWith { ArrayList<Card>(8) as MutableList<Card> }
            // 3 cards each, then 2, starting with the player after the dealer.
            for (count in listOf(3, 2)) {
                for (i in 1..mode.size) repeat(count) { hands.getValue(mode.after(dealer, i)).add(deck.removeAt(0)) }
            }
            val turned = deck.removeAt(0)
            return Round(
                mode = mode,
                dealer = dealer,
                hands = hands,
                stock = deck,
                turnedCard = turned,
                phase = Phase.BIDDING_FIRST,
                bidList = ArrayList(),
                taker = null,
                trump = null,
                trickList = ArrayList(),
                current = null,
                beloteSeat = null,
                beloteCalls = 0,
            )
        }
    }
}
