package fr.valkhes.belote.core

import fr.valkhes.belote.core.ai.Bot
import fr.valkhes.belote.core.ai.Difficulty
import fr.valkhes.belote.core.game.Match
import fr.valkhes.belote.core.game.MatchSerializer
import fr.valkhes.belote.core.game.Phase
import fr.valkhes.belote.core.game.RoundResult
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Plays whole games between computer players and checks the rules and the balance of the game. */
class MatchSimulationTest {

    private class Stats {
        var matches = 0
        var humanWins = 0
        var deals = 0
        var takes = 0
        var made = 0
    }

    /**
     * Plays a match where SOUTH (the human) plays at [humanSkill] and bids like the computer, and
     * checks every deal: each card played at most once, points shared out correctly.
     */
    private fun playMatch(
        mode: Mode,
        seed: Int,
        difficulty: Difficulty,
        humanSkill: Double,
        stats: Stats,
        roundTrip: Boolean = false,
    ) {
        val random = Random(seed)
        val bot = Bot(random)
        var match = Match.newMatch(mode, random = random, dealTries = difficulty.dealTries(mode, null), handValue = bot::dealValue)
        var steps = 0
        while (!match.isOver) {
            check(++steps < 10_000) { "Match does not end" }
            val round = match.round
            val seat = round.currentSeat
            val skill = if (seat == Seat.SOUTH) humanSkill else seat?.let { difficulty.skill(it, match) } ?: 0.0
            when (round.phase) {
                Phase.BIDDING_FIRST, Phase.BIDDING_SECOND -> round.bid(seat!!, bot.bid(round, seat, skill))
                Phase.PLAYING -> round.play(seat!!, bot.play(round, seat, skill))
                Phase.FINISHED -> {
                    val played = round.playedCards()
                    assertEquals(mode.size * 8, played.size)
                    assertEquals(played.size, played.toSet().size)
                    val cardPoints = played.sumOf { it.points(round.trump) } + 10
                    assertEquals(cardPoints, match.sides.sumOf { round.pointsWon(it) })
                    if (mode == Mode.FOUR) assertEquals(RoundResult.TOTAL, cardPoints)
                    val result = match.scoreRound()
                    stats.deals++
                    stats.takes++
                    if (result.contractMade) stats.made++
                    if (!match.isOver) match.nextRound(difficulty.dealTries(mode, match), bot::dealValue)
                }
                Phase.ALL_PASSED -> {
                    stats.deals++
                    match.nextRound(difficulty.dealTries(mode, match), bot::dealValue)
                }
            }
            if (roundTrip) {
                val saved = MatchSerializer.write(match)
                val restored = MatchSerializer.read(saved)!!
                assertEquals(saved, MatchSerializer.write(restored))
                restored.random = random
                match = restored
            }
        }
        stats.matches++
        if (match.winner == Seat.SOUTH) stats.humanWins++
    }

    private fun simulate(mode: Mode, difficulty: Difficulty, humanSkill: Double, matches: Int): Stats {
        val stats = Stats()
        repeat(matches) { playMatch(mode, it, difficulty, humanSkill, stats) }
        println(
            "$mode $difficulty, human skill $humanSkill: wins ${stats.humanWins}/${stats.matches}, " +
                "takes ${stats.takes}/${stats.deals} deals, made ${stats.made}/${stats.takes}",
        )
        return stats
    }

    private fun Stats.winRate() = humanWins.toDouble() / matches

    @Test
    fun savedGamesResumeIdentically() {
        playMatch(Mode.FOUR, 7, Difficulty.ADAPTIVE, 0.5, Stats(), roundTrip = true)
        playMatch(Mode.THREE, 8, Difficulty.ADAPTIVE, 0.5, Stats(), roundTrip = true)
    }

    @Test
    fun fullSkillBotsMostlyMakeTheirContract() {
        for (mode in Mode.values()) {
            val stats = simulate(mode, Difficulty.HARD, 1.0, 100)
            assertTrue("$mode: takes too rare", stats.takes * 2 > stats.deals)
            assertTrue("$mode: contracts fail too often", stats.made * 100 > stats.takes * 65)
        }
    }

    @Test
    fun adaptiveOpponentsLetACasualPlayerWinMostGames() {
        for (mode in Mode.values()) {
            val rate = simulate(mode, Difficulty.ADAPTIVE, 0.4, 300).winRate()
            assertTrue("$mode: human wins too rarely: $rate", rate >= 0.6)
            assertTrue("$mode: human wins too easily: $rate", rate <= 0.85)
        }
    }

    @Test
    fun levelsAreOrdered() {
        for (mode in Mode.values()) {
            val easy = simulate(mode, Difficulty.EASY, 0.4, 200).winRate()
            val medium = simulate(mode, Difficulty.MEDIUM, 0.4, 200).winRate()
            val hard = simulate(mode, Difficulty.HARD, 0.4, 200).winRate()
            assertTrue("$mode: $easy $medium $hard", easy > medium && medium > hard)
        }
    }
}
