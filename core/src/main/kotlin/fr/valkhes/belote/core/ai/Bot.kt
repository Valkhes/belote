package fr.valkhes.belote.core.ai

import fr.valkhes.belote.core.game.Phase
import fr.valkhes.belote.core.game.Round
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Rank
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.Trick
import kotlin.random.Random

/**
 * A computer player. At full skill it bids on hand strength and plays with simple, classic habits
 * (pull trumps when taking, cash masters, load points on a partner's sure trick, win cheaply).
 * Lower skill replaces some decisions with random legal ones.
 */
class Bot(private val random: Random = Random.Default) {

    // ---------------------------------------------------------------- Bidding

    /** The suit [seat] names, or null to pass. */
    fun bid(round: Round, seat: Seat, skill: Double): Suit? {
        val best = bestBid(round, seat) ?: return null
        val strength = best.second
        if (strength >= TAKE_THRESHOLD) return best.first
        // A weak player sometimes takes on a poor hand, and usually goes down.
        val reckless = random.nextDouble() < (1 - skill) * RECKLESS_RATE
        return if (reckless && strength >= TAKE_THRESHOLD - RECKLESS_MARGIN) best.first else null
    }

    /** Whether a full-skill player would take, and with which suit: used for the human's hints. */
    fun suggestedBid(round: Round, seat: Seat): Suit? =
        bestBid(round, seat)?.takeIf { it.second >= TAKE_THRESHOLD }?.first

    private fun bestBid(round: Round, seat: Seat): Pair<Suit, Int>? {
        // The taker receives the turned card: count it in.
        val hand = round.hand(seat) + round.turnedCard
        return round.biddableSuits().map { it to handStrength(hand, it) }.maxByOrNull { it.second }
    }

    /** How promising five dealt cards are, whatever the trump: used to choose deals. */
    fun dealValue(hand: List<Card>, turned: Card): Int {
        val withTurned = hand + turned
        return Suit.values().maxOf { handStrength(if (it == turned.suit) withTurned else hand, it) }
    }

    /** Rough value of [hand] with [trump] as trump. */
    fun handStrength(hand: List<Card>, trump: Suit): Int {
        var strength = 0
        val trumps = hand.filter { it.suit == trump }
        for (card in trumps) {
            strength += when (card.rank) {
                Rank.JACK -> 10
                Rank.NINE -> 8
                Rank.ACE -> 6
                Rank.TEN -> 5
                Rank.KING, Rank.QUEEN -> 3
                else -> 2
            }
        }
        strength += maxOf(0, trumps.size - 2) * 2
        for (card in hand.filter { it.suit != trump }) {
            if (card.rank == Rank.ACE) strength += 5
            if (card.rank == Rank.TEN && hand.any { it.suit == card.suit && it.rank == Rank.ACE }) strength += 2
        }
        return strength
    }

    // ---------------------------------------------------------------- Playing

    fun play(round: Round, seat: Seat, skill: Double): Card {
        val legal = round.legalCards(seat)
        check(legal.isNotEmpty()) { "$seat cannot play" }
        if (legal.size == 1 || random.nextDouble() < skill) return bestCard(round, seat)
        // A weaker choice: often one that gives points away to the human's side, otherwise random.
        if (random.nextDouble() < GENEROUS_RATE) return generousCard(round, seat, legal)
        return legal[random.nextInt(legal.size)]
    }

    /**
     * A plausible-looking card that helps the human's side: points for a trick it is taking,
     * the smallest card instead of a winning one, an unprotected high card when leading.
     */
    private fun generousCard(round: Round, seat: Seat, legal: List<Card>): Card {
        val trump = round.trump!!
        val trick = round.currentTrick!!
        val view = TableView(round, seat)
        if (trick.isEmpty) {
            val exposed = legal.filter { !it.isTrump(trump) && !view.isMaster(it) }
            return (exposed.ifEmpty { legal }).maxByOrNull { it.points(trump) }!!
        }
        val humanTakes = round.mode.sameSide(trick.winner(trump)!!, Seat.SOUTH)
        return if (humanTakes) loadPoints(legal, trump) else lowest(legal, trump)
    }

    /** The card a careful player would choose. */
    fun bestCard(round: Round, seat: Seat): Card {
        check(round.phase == Phase.PLAYING)
        val legal = round.legalCards(seat)
        if (legal.size == 1) return legal[0]
        val view = TableView(round, seat)
        val trick = round.currentTrick!!
        return if (trick.isEmpty) lead(view, legal) else follow(view, trick, legal)
    }

    private fun lead(view: TableView, legal: List<Card>): Card {
        val trump = view.trump
        val myTrumps = legal.filter { it.isTrump(trump) }
        val ourContract = view.mode.sameSide(view.round.taker!!, view.seat)
        // Take the opponents' trumps away while ours are the strongest.
        if (ourContract && myTrumps.isNotEmpty() && view.trumpsOutstanding() > 0) {
            val masters = myTrumps.filter { view.isMaster(it) }
            if (masters.isNotEmpty()) return masters.maxByOrNull { it.order(trump) }!!
            if (view.seat == view.round.taker && myTrumps.size >= 3) return myTrumps.minByOrNull { it.order(trump) }!!
        }
        // Cash a sure winner in a plain suit nobody can trump.
        val safeMasters = legal.filter { !it.isTrump(trump) && view.isMaster(it) && !view.opponentMayRuff(it.suit, view.seat) }
        if (safeMasters.isNotEmpty()) return safeMasters.maxByOrNull { it.points(trump) }!!
        // Otherwise a small card from a short plain suit, keeping lone tens protected.
        val plain = legal.filter { !it.isTrump(trump) }
        if (plain.isEmpty()) return legal.minByOrNull { it.order(trump) }!!
        val hand = view.hand
        return plain.minWithOrNull(
            compareBy<Card>(
                { it.points(trump) },
                { if (it.rank == Rank.TEN || hand.count { c -> c.suit == it.suit } == 1) 1 else 0 },
                { hand.count { c -> c.suit == it.suit } },
                { it.order(trump) },
            )
        )!!
    }

    private fun follow(view: TableView, trick: Trick, legal: List<Card>): Card {
        val trump = view.trump
        val led = trick.ledSuit!!
        val winningCard = trick.winningCard(trump)!!
        val winningSeat = trick.winner(trump)!!
        val after = (1 until view.mode.size - trick.cards.size).map { view.mode.after(view.seat, it) }
        val opponentsAfter = after.filter { !view.mode.sameSide(it, view.seat) }

        fun secure(card: Card): Boolean {
            if (opponentsAfter.isEmpty()) return true
            return if (card.isTrump(trump)) {
                view.isMaster(card)
            } else {
                card.suit == led && view.isMaster(card) && opponentsAfter.none { view.mayRuff(it, led) }
            }
        }

        if (winningSeat == view.mode.partner(view.seat)) {
            return if (secure(winningCard)) loadPoints(legal, trump) else lowest(legal, trump)
        }
        val winners = legal.filter { it.beats(winningCard, led, trump) }
        if (winners.isEmpty()) return lowest(legal, trump)
        if (opponentsAfter.isEmpty()) return cheapest(winners, trump)
        val sure = winners.filter { secure(it) }
        if (sure.isNotEmpty()) return cheapest(sure, trump)
        return if (trick.points(trump) >= 10 || winners.size == legal.size) cheapest(winners, trump) else lowest(legal, trump)
    }

    /** Most points, without spending a trump when another card will do. */
    private fun loadPoints(legal: List<Card>, trump: Suit): Card {
        val plain = legal.filter { !it.isTrump(trump) }
        return if (plain.isNotEmpty()) plain.maxWithOrNull(compareBy({ it.points(trump) }, { -it.order(trump) }))!!
        else legal.minByOrNull { it.order(trump) }!!
    }

    /** The card worth the least, plain cards before trumps. */
    private fun lowest(legal: List<Card>, trump: Suit): Card =
        legal.minWithOrNull(compareBy({ if (it.isTrump(trump)) 1 else 0 }, { it.points(trump) }, { it.order(trump) }))!!

    /** The winning card that costs least. */
    private fun cheapest(winners: List<Card>, trump: Suit): Card =
        winners.minWithOrNull(compareBy({ if (it.isTrump(trump)) 1 else 0 }, { it.order(trump) }))!!

    private companion object {
        const val TAKE_THRESHOLD = 21
        const val RECKLESS_RATE = 0.35
        const val RECKLESS_MARGIN = 7
        /** Share of the weaker choices that help the human instead of being random. */
        const val GENEROUS_RATE = 0.7
    }
}

/** What [seat] knows of the deal: its hand, the cards played, and who showed a void in a suit. */
internal class TableView(val round: Round, val seat: Seat) {
    val mode = round.mode
    val trump: Suit = round.trump!!
    val hand: List<Card> = round.hand(seat)
    private val unseen: List<Card>
    private val voids = HashMap<Seat, MutableSet<Suit>>()

    init {
        val played = round.playedCards().toSet()
        unseen = Card.ALL.filter { it !in played && it !in hand }
        val tricks = round.tricks + listOfNotNull(round.currentTrick)
        for (trick in tricks) {
            val led = trick.ledSuit ?: continue
            val partial = Trick(mode, trick.leader)
            for ((i, card) in trick.cards.withIndex()) {
                val player = trick.seatOf(i)
                if (i > 0 && card.suit != led) {
                    voids.getOrPut(player) { HashSet() }.add(led)
                    // Not trumping while the opponents led the trick means having no trump.
                    val partner = mode.partner(player)
                    val partnerLeads = partner != null && partial.winner(trump) == partner
                    if (!card.isTrump(trump) && !partnerLeads) voids.getValue(player).add(trump)
                }
                partial.add(card)
            }
        }
    }

    /** No card that could beat [card] in its suit is still out of sight. */
    fun isMaster(card: Card): Boolean =
        unseen.none { it.suit == card.suit && it.order(trump) > card.order(trump) }

    fun trumpsOutstanding(): Int = unseen.count { it.isTrump(trump) }

    private fun isVoid(player: Seat, suit: Suit): Boolean = voids[player]?.contains(suit) == true

    /** [player] may trump a trick in [suit]: known to lack the suit and not known to lack trumps. */
    fun mayRuff(player: Seat, suit: Suit): Boolean =
        isVoid(player, suit) && !isVoid(player, trump) && trumpsOutstanding() > 0

    fun opponentMayRuff(suit: Suit, me: Seat): Boolean =
        mode.seats.filter { !mode.sameSide(it, me) }.any { mayRuff(it, suit) }
}
