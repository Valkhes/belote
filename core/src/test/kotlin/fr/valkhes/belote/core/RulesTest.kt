package fr.valkhes.belote.core

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Rank
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.Constraint
import fr.valkhes.belote.core.rules.PlayRules
import fr.valkhes.belote.core.rules.Trick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RulesTest {
    private val trump = Suit.HEARTS

    private fun c(rank: Rank, suit: Suit) = Card.of(suit, rank)

    /** A trick holding [cards], with SOUTH to play next. */
    private fun trick(vararg cards: Card) = Trick(Mode.FOUR, Mode.FOUR.after(Seat.SOUTH, 4 - cards.size), cards.toList())

    @Test
    fun noPartnerAtThreePlayers() {
        val hand = listOf(c(Rank.ACE, Suit.SPADES), c(Rank.SEVEN, trump))
        // WEST leads, EAST wins: at three players SOUTH must still trump.
        val t = Trick(Mode.THREE, Seat.WEST, listOf(c(Rank.SEVEN, Suit.CLUBS), c(Rank.ACE, Suit.CLUBS)))
        assertEquals(Seat.SOUTH, t.nextSeat)
        assertEquals(listOf(c(Rank.SEVEN, trump)), PlayRules.legalCards(hand, t, trump))
    }

    @Test
    fun playTurnsClockwise() {
        // Bottom, left, top, right.
        assertEquals(listOf(Seat.SOUTH, Seat.WEST, Seat.NORTH, Seat.EAST), (0..3).map { Mode.FOUR.after(Seat.SOUTH, it) })
        assertEquals(Seat.NORTH, Mode.FOUR.partner(Seat.SOUTH))
        assertEquals(Seat.EAST, Mode.FOUR.side(Seat.WEST))
    }

    @Test
    fun cardPointsAddUpTo152() {
        assertEquals(152, Card.ALL.sumOf { it.points(trump) })
    }

    @Test
    fun trumpOrderIsJackNineAce() {
        val order = Card.ALL.filter { it.suit == trump }.sortedByDescending { it.order(trump) }.map { it.rank }
        assertEquals(listOf(Rank.JACK, Rank.NINE, Rank.ACE, Rank.TEN, Rank.KING, Rank.QUEEN, Rank.EIGHT, Rank.SEVEN), order)
    }

    @Test
    fun mustFollowSuit() {
        val hand = listOf(c(Rank.ACE, Suit.SPADES), c(Rank.SEVEN, Suit.CLUBS), c(Rank.JACK, trump))
        val t = trick(c(Rank.KING, Suit.CLUBS))
        assertEquals(listOf(c(Rank.SEVEN, Suit.CLUBS)), PlayRules.legalCards(hand, t, trump))
        assertEquals(Constraint.FOLLOW_SUIT, PlayRules.constraint(c(Rank.JACK, trump), hand, t, trump))
    }

    @Test
    fun mustTrumpWhenOpponentLeads() {
        val hand = listOf(c(Rank.ACE, Suit.SPADES), c(Rank.SEVEN, trump))
        // Led by the player before SOUTH, an opponent.
        val t = Trick(Mode.FOUR, Seat.EAST, listOf(c(Rank.KING, Suit.CLUBS)))
        assertEquals(listOf(c(Rank.SEVEN, trump)), PlayRules.legalCards(hand, t, trump))
        assertEquals(Constraint.MUST_TRUMP, PlayRules.constraint(c(Rank.ACE, Suit.SPADES), hand, t, trump))
    }

    @Test
    fun freeChoiceWhenPartnerLeads() {
        val hand = listOf(c(Rank.ACE, Suit.SPADES), c(Rank.SEVEN, trump))
        // NORTH (partner) leads with an ace, EAST follows low: SOUTH may discard.
        val t = Trick(Mode.FOUR, Seat.NORTH, listOf(c(Rank.ACE, Suit.CLUBS), c(Rank.SEVEN, Suit.CLUBS)))
        assertEquals(hand, PlayRules.legalCards(hand, t, trump))
    }

    @Test
    fun mustOvertrumpWhenPossible() {
        val hand = listOf(c(Rank.SEVEN, trump), c(Rank.NINE, trump), c(Rank.ACE, Suit.SPADES))
        // WEST leads clubs, NORTH follows, EAST (an opponent) trumps with the ace.
        val t = Trick(Mode.FOUR, Seat.WEST, listOf(c(Rank.KING, Suit.CLUBS), c(Rank.EIGHT, Suit.CLUBS), c(Rank.ACE, trump)))
        assertEquals(Seat.SOUTH, t.nextSeat)
        assertEquals(listOf(c(Rank.NINE, trump)), PlayRules.legalCards(hand, t, trump))
        assertEquals(Constraint.MUST_OVERTRUMP, PlayRules.constraint(c(Rank.SEVEN, trump), hand, t, trump))
    }

    @Test
    fun undertrumpWhenUnableToOvertrump() {
        val hand = listOf(c(Rank.SEVEN, trump), c(Rank.ACE, Suit.SPADES))
        val t = Trick(Mode.FOUR, Seat.WEST, listOf(c(Rank.KING, Suit.CLUBS), c(Rank.EIGHT, Suit.CLUBS), c(Rank.JACK, trump)))
        assertEquals(listOf(c(Rank.SEVEN, trump)), PlayRules.legalCards(hand, t, trump))
    }

    @Test
    fun mustGoHigherWhenTrumpIsLed() {
        val hand = listOf(c(Rank.SEVEN, trump), c(Rank.JACK, trump))
        val t = trick(c(Rank.NINE, trump))
        assertEquals(listOf(c(Rank.JACK, trump)), PlayRules.legalCards(hand, t, trump))
    }

    @Test
    fun mustGoHigherOnTrumpEvenOverThePartner() {
        val hand = listOf(c(Rank.SEVEN, trump), c(Rank.JACK, trump), c(Rank.ACE, Suit.SPADES))
        // NORTH (partner) leads the nine of trump, EAST plays the eight: SOUTH must still go higher.
        val t = Trick(Mode.FOUR, Seat.NORTH, listOf(c(Rank.NINE, trump), c(Rank.EIGHT, trump)))
        assertEquals(listOf(c(Rank.JACK, trump)), PlayRules.legalCards(hand, t, trump))
        assertEquals(Constraint.MUST_OVERTRUMP, PlayRules.constraint(c(Rank.SEVEN, trump), hand, t, trump))
    }

    @Test
    fun followTrumpWhenUnableToGoHigher() {
        val hand = listOf(c(Rank.SEVEN, trump), c(Rank.ACE, Suit.SPADES))
        val t = trick(c(Rank.JACK, trump))
        assertEquals(listOf(c(Rank.SEVEN, trump)), PlayRules.legalCards(hand, t, trump))
    }

    @Test
    fun trumpBeatsHigherPlainCard() {
        val t = trick(c(Rank.ACE, Suit.CLUBS), c(Rank.SEVEN, trump), c(Rank.TEN, Suit.CLUBS))
        assertEquals(1, t.winningIndex(trump))
        assertNull(Trick(Mode.FOUR, Seat.SOUTH).winner(trump))
    }

    @Test
    fun discardDoesNotWin() {
        val t = trick(c(Rank.SEVEN, Suit.CLUBS), c(Rank.ACE, Suit.SPADES))
        assertEquals(0, t.winningIndex(trump))
    }
}
