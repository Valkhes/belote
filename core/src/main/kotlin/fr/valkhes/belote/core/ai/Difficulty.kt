package fr.valkhes.belote.core.ai

import fr.valkhes.belote.core.game.Match
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat

enum class Difficulty {
    /** The opponents play better when the human leads, worse when they trail. */
    ADAPTIVE,
    EASY,
    MEDIUM,
    HARD;

    /**
     * How well the computer at [seat] plays, from 0 (random legal cards) to 1 (its best).
     * The human's partner always plays its best: it is there to help.
     */
    fun skill(seat: Seat, match: Match): Double {
        if (match.mode.sameSide(seat, Seat.SOUTH)) return 1.0
        return when (this) {
            EASY -> 0.15
            MEDIUM -> 0.6
            HARD -> 1.0
            ADAPTIVE -> {
                // Rubber band on the match score: level when even, weaker as the opponents pull ahead.
                val lead = match.bestOpponentScore - match.score(Seat.SOUTH)
                (ADAPTIVE_BASE - lead / ADAPTIVE_SPAN).coerceIn(ADAPTIVE_MIN, ADAPTIVE_MAX)
            }
        }
    }

    /**
     * How many shuffles to draw for the next deal, keeping the one that gives the human's side the
     * best cards (see [fr.valkhes.belote.core.game.Round.deal]). 1 means a plain shuffle.
     * [match] is null for the first deal of a game.
     */
    fun dealTries(mode: Mode, match: Match?): Int = when (this) {
        EASY -> 4
        MEDIUM, HARD -> 1
        ADAPTIVE -> {
            val lead = match?.let { it.bestOpponentScore - it.score(Seat.SOUTH) } ?: 0
            // Alone against two at three players: a little more help from the start.
            val even = if (mode == Mode.THREE) DEAL_TRIES_EVEN + 1 else DEAL_TRIES_EVEN
            (even + lead / DEAL_TRIES_SPAN).coerceIn(1, DEAL_TRIES_MAX)
        }
    }

    private companion object {
        const val DEAL_TRIES_EVEN = 3
        /** Points the opponents must lead by for one more shuffle to choose from. */
        const val DEAL_TRIES_SPAN = 60
        const val DEAL_TRIES_MAX = 8

        const val ADAPTIVE_BASE = 0.3
        /** Points of lead that move the skill by 1. */
        const val ADAPTIVE_SPAN = 200.0
        const val ADAPTIVE_MIN = 0.05
        const val ADAPTIVE_MAX = 0.75
    }
}
