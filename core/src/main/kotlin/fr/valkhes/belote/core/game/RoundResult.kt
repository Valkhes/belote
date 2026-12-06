package fr.valkhes.belote.core.game

import fr.valkhes.belote.core.model.Seat

/**
 * Points of a finished deal, per side (see [fr.valkhes.belote.core.model.Mode.side]).
 *
 * The taker's side must score at least as many points as each other side (belote included).
 * Otherwise it is "dedans": the taker's side only keeps its belote, and its card points go to the
 * others (all 162 points at four players, shared out at three). A side that wins every trick
 * ("capot") scores 250 instead of its card points. Belote is always worth 20 points to its holder.
 */
class RoundResult(
    val takerSide: Seat,
    /** Card points won, 10 points of the last trick included. */
    val cardPoints: Map<Seat, Int>,
    val beloteSide: Seat?,
    val capotSide: Seat?,
    val contractMade: Boolean,
    /** What each side adds to its score. */
    val scored: Map<Seat, Int>,
) {
    companion object {
        const val TOTAL = 162
        const val CAPOT = 250
        const val BELOTE = 20

        fun compute(round: Round): RoundResult {
            val mode = round.mode
            val sides = mode.sides
            val takerSide = mode.side(round.taker!!)
            val cards = sides.associateWith { round.pointsWon(it) }
            val beloteSide = round.beloteSeat?.let { mode.side(it) }
            val capotSide = sides.firstOrNull { round.tricksWon(it) == Round.TRICKS }
            fun belote(side: Seat) = if (beloteSide == side) BELOTE else 0
            fun base(side: Seat) = when (capotSide) {
                null -> cards.getValue(side)
                side -> CAPOT
                else -> 0
            }
            val totals = sides.associateWith { base(it) + belote(it) }
            val others = sides.filter { it != takerSide }
            val made = others.all { totals.getValue(takerSide) >= totals.getValue(it) }
            val scored = if (made) {
                totals
            } else {
                // The taker's card points (or a capot) are shared among the others.
                val lost = base(takerSide)
                sides.associateWith { side ->
                    if (side == takerSide) {
                        belote(side)
                    } else {
                        val share = lost / others.size + if (side == others.first()) lost % others.size else 0
                        totals.getValue(side) + share
                    }
                }
            }
            return RoundResult(takerSide, cards, beloteSide, capotSide, made, scored)
        }
    }
}
