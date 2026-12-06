package fr.valkhes.belote.core.game

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import kotlin.random.Random

/** A whole game: deals follow one another until a side reaches [target] points. */
class Match internal constructor(
    val mode: Mode,
    val target: Int,
    internal val scoreMap: MutableMap<Seat, Int>,
    round: Round,
    lastResult: RoundResult?,
    winner: Seat?,
    /** Deals played to the end (redeals after everyone passed are not counted). */
    roundsPlayed: Int,
) {
    var random: Random = Random.Default

    var round: Round = round
        private set

    /** Result of the last finished deal, until the next one is dealt. */
    var lastResult: RoundResult? = lastResult
        private set

    /** The winning side, once the game is over. */
    var winner: Seat? = winner
        private set

    var roundsPlayed: Int = roundsPlayed
        private set

    val isOver: Boolean get() = winner != null

    val sides: List<Seat> get() = mode.sides

    fun score(side: Seat): Int = scoreMap.getValue(mode.side(side))

    /** Best score among the sides other than the human's. */
    val bestOpponentScore: Int get() = sides.filter { it != Seat.SOUTH }.maxOf { score(it) }

    /** Adds the points of the finished deal; returns its result. Called once per deal. */
    fun scoreRound(): RoundResult {
        check(round.phase == Phase.FINISHED && lastResult == null) { "Nothing to score" }
        val result = round.result()
        result.scored.forEach { (side, points) -> scoreMap[side] = scoreMap.getValue(side) + points }
        lastResult = result
        roundsPlayed++
        // Over when a side reaches the target alone at the top.
        val ranked = sides.sortedByDescending { score(it) }
        if (score(ranked[0]) >= target && score(ranked[0]) > score(ranked[1])) winner = ranked[0]
        return result
    }

    /**
     * Deals again with the next dealer, after a scored deal or when everyone passed.
     * [dealTries] and [handValue]: see [Round.deal] (used to give the human better cards).
     */
    fun nextRound(dealTries: Int = 1, handValue: ((List<Card>, Card) -> Int)? = null) {
        check(!isOver) { "Game over" }
        check(round.phase == Phase.ALL_PASSED || lastResult != null) { "Deal still in progress" }
        lastResult = null
        round = Round.deal(mode, mode.next(round.dealer), random, dealTries, Seat.SOUTH, handValue)
    }

    companion object {
        const val DEFAULT_TARGET = 501

        fun newMatch(
            mode: Mode = Mode.FOUR,
            target: Int = DEFAULT_TARGET,
            random: Random = Random.Default,
            dealer: Seat? = null,
            dealTries: Int = 1,
            handValue: ((List<Card>, Card) -> Int)? = null,
        ): Match {
            val firstDealer = dealer ?: mode.seats[random.nextInt(mode.size)]
            val match = Match(
                mode = mode,
                target = target,
                scoreMap = mode.sides.associateWith { 0 }.toMutableMap(),
                round = Round.deal(mode, firstDealer, random, dealTries, Seat.SOUTH, handValue),
                lastResult = null,
                winner = null,
                roundsPlayed = 0,
            )
            match.random = random
            return match
        }
    }
}
