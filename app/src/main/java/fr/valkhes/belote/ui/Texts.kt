package fr.valkhes.belote.ui

import android.content.res.Resources
import fr.valkhes.belote.R
import fr.valkhes.belote.core.ai.Difficulty
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit

/** French names of players, suits and levels. */
class Texts(private val resources: Resources) {

    fun name(seat: Seat): String = resources.getString(
        when (seat) {
            Seat.SOUTH -> R.string.name_south
            Seat.NORTH -> R.string.name_north
            Seat.EAST -> R.string.name_east
            Seat.WEST -> R.string.name_west
        }
    )

    /** "partenaire" or "adversaire", shown under the name on the table; null for the human. */
    fun role(seat: Seat, mode: Mode): String? = when {
        seat == Seat.SOUTH -> null
        mode.sameSide(seat, Seat.SOUTH) -> resources.getString(R.string.role_partner)
        else -> resources.getString(R.string.role_opponent)
    }

    /** Name of a scoring side: "Nous"/"Eux" at four players, the player's name at three. */
    fun sideName(side: Seat, mode: Mode): String = when {
        mode == Mode.FOUR && side == Seat.SOUTH -> resources.getString(R.string.side_us)
        mode == Mode.FOUR -> resources.getString(R.string.side_them)
        else -> name(side)
    }

    fun suit(suit: Suit): String = resources.getString(
        when (suit) {
            Suit.SPADES -> R.string.suit_spades
            Suit.HEARTS -> R.string.suit_hearts
            Suit.DIAMONDS -> R.string.suit_diamonds
            Suit.CLUBS -> R.string.suit_clubs
        }
    )

    /** Lower-case suit name for sentences ("à cœur"). */
    fun suitInSentence(suit: Suit): String = suit(suit).lowercase()

    fun points(value: Int): String = resources.getQuantityString(R.plurals.points, value, value)

    fun level(difficulty: Difficulty): Int = when (difficulty) {
        Difficulty.ADAPTIVE -> R.string.level_adaptive
        Difficulty.EASY -> R.string.level_easy
        Difficulty.MEDIUM -> R.string.level_medium
        Difficulty.HARD -> R.string.level_hard
    }
}
