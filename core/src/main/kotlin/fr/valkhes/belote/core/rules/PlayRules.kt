package fr.valkhes.belote.core.rules

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Suit

/** Why a card may not be played now. */
enum class Constraint {
    /** The player holds the suit asked and must play it. */
    FOLLOW_SUIT,

    /** The player cannot follow, the opponents lead the trick, and the player has trumps. */
    MUST_TRUMP,

    /** A higher trump than the ones on the table must be played when the player has one. */
    MUST_OVERTRUMP,
}

/**
 * Which cards may be played, under the usual French rules:
 *  - follow the suit asked when possible;
 *  - when trump is asked, play a higher trump than those on the table if possible;
 *  - unable to follow: trump (higher than any trump already played, if possible),
 *    unless the partner currently leads the trick, which leaves the choice free (four players only).
 */
object PlayRules {

    fun legalCards(hand: List<Card>, trick: Trick, trump: Suit): List<Card> {
        val led = trick.ledSuit ?: return hand
        val highest = trick.highestTrump(trump)
        val following = hand.filter { it.suit == led }
        if (following.isNotEmpty()) {
            if (led != trump || highest == null) return following
            return following.filter { it.order(trump) > highest.order(trump) }.ifEmpty { following }
        }
        val trumps = hand.filter { it.isTrump(trump) }
        if (trumps.isEmpty()) return hand
        val partner = trick.mode.partner(trick.nextSeat)
        if (partner != null && trick.winner(trump) == partner) return hand
        if (highest == null) return trumps
        return trumps.filter { it.order(trump) > highest.order(trump) }.ifEmpty { trumps }
    }

    /** Why [card] may not be played, or null when it may. */
    fun constraint(card: Card, hand: List<Card>, trick: Trick, trump: Suit): Constraint? {
        val legal = legalCards(hand, trick, trump)
        if (card in legal) return null
        val led = trick.ledSuit ?: return null
        return when {
            card.suit != led && legal.any { it.suit == led } -> Constraint.FOLLOW_SUIT
            card.isTrump(trump) -> Constraint.MUST_OVERTRUMP
            else -> Constraint.MUST_TRUMP
        }
    }
}
