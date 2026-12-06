package fr.valkhes.belote.ui

import android.os.Handler
import android.os.Looper
import fr.valkhes.belote.core.ai.Bot
import fr.valkhes.belote.core.ai.Difficulty
import fr.valkhes.belote.core.game.BeloteCall
import fr.valkhes.belote.core.game.Match
import fr.valkhes.belote.core.game.Phase
import fr.valkhes.belote.core.game.RoundResult
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.Trick
import fr.valkhes.belote.data.GameStorage
import kotlin.random.Random

/**
 * Runs the game: lets the computer players bid and play at a calm pace, waits for the human,
 * pauses on each finished trick, scores the deals and saves after every step.
 * Everything runs on the main thread: the computer decides instantly.
 */
class GameController(private val storage: GameStorage, private val listener: Listener) {

    interface Listener {
        /** Anything changed: redraw. */
        fun onStateChanged()

        fun onBid(seat: Seat, suit: Suit?)

        fun onCardPlayed(seat: Seat, card: Card, call: BeloteCall?)

        /** A trick is complete and stays on the table for a moment. */
        fun onTrickWon(winner: Seat)

        fun onAllPassed()

        /** A deal is over: show its result; the next deal starts with [nextDeal]. */
        fun onRoundOver(result: RoundResult)

        fun onMatchOver(match: Match)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val bot = Bot()

    lateinit var match: Match
        private set

    var difficulty: Difficulty = storage.difficulty
        set(value) {
            field = value
            storage.difficulty = value
        }

    /** The finished trick shown on the table during the pause, or null. */
    var pausedTrick: Trick? = null
        private set

    /** The computer player about to act, or null. */
    var thinkingSeat: Seat? = null
        private set

    private var roundOverShown = false

    /** Someone just took: the game waits while the trump is announced. */
    var announcingTrump = false
        private set

    val isHumanTurn: Boolean
        get() = pausedTrick == null && thinkingSeat == null && !announcingTrump && !match.isOver && match.round.currentSeat == Seat.SOUTH

    /** The trick to draw: the paused one, or the one being played. */
    val visibleTrick: Trick? get() = pausedTrick ?: match.round.currentTrick

    fun start() {
        match = storage.loadMatch() ?: newMatchFromSettings()
        proceed()
    }

    fun newGame(mode: Mode = storage.mode, target: Int = storage.target) {
        storage.mode = mode
        storage.target = target
        cancelPending()
        match = newMatchFromSettings()
        save()
        proceed()
    }

    private fun newMatchFromSettings(): Match {
        val mode = storage.mode
        return Match.newMatch(mode, storage.target, dealTries = difficulty.dealTries(mode, null), handValue = bot::dealValue)
    }

    fun save() = storage.saveMatch(match)

    fun release() = cancelPending()

    private fun cancelPending() {
        handler.removeCallbacksAndMessages(null)
        pausedTrick = null
        thinkingSeat = null
        roundOverShown = false
        announcingTrump = false
    }

    // ---------------------------------------------------------------- Human actions

    fun humanBid(suit: Suit?) {
        if (!isHumanTurn || !match.round.isBidding) return
        match.round.bid(Seat.SOUTH, suit)
        listener.onBid(Seat.SOUTH, suit)
        afterBid(suit)
    }

    fun humanPlay(card: Card) {
        if (!isHumanTurn || match.round.phase != Phase.PLAYING) return
        if (card !in match.round.legalCards(Seat.SOUTH)) return
        play(Seat.SOUTH, card)
    }

    /** The card a careful player would play now, for the "idea" button. */
    fun suggestedCard(): Card? =
        if (isHumanTurn && match.round.phase == Phase.PLAYING) bot.bestCard(match.round, Seat.SOUTH) else null

    /** The suit worth taking now, or null to pass. */
    fun suggestedBid(): Suit? = if (isHumanTurn && match.round.isBidding) bot.suggestedBid(match.round, Seat.SOUTH) else null

    /** Ends the pause on a finished trick right away (the player touched the table). */
    fun skipTrickPause() {
        if (pausedTrick == null) return
        handler.removeCallbacks(endTrickPause)
        endTrickPause.run()
    }

    /** Called when the player closes the result of a deal. */
    fun nextDeal() {
        if (match.isOver || match.lastResult == null) return
        roundOverShown = false
        match.nextRound(difficulty.dealTries(match.mode, match), bot::dealValue)
        save()
        proceed()
    }

    // ---------------------------------------------------------------- Game loop

    /** Schedules whatever comes next. */
    private fun proceed() {
        listener.onStateChanged()
        if (match.isOver) {
            listener.onMatchOver(match)
            return
        }
        val round = match.round
        when (round.phase) {
            Phase.BIDDING_FIRST, Phase.BIDDING_SECOND, Phase.PLAYING -> {
                val seat = round.currentSeat ?: return
                if (seat != Seat.SOUTH) scheduleComputer(seat)
            }
            Phase.FINISHED -> {
                val result = match.lastResult ?: match.scoreRound()
                save()
                if (!roundOverShown) {
                    roundOverShown = true
                    listener.onStateChanged()
                    if (match.isOver) listener.onMatchOver(match) else listener.onRoundOver(result)
                }
            }
            Phase.ALL_PASSED -> {
                listener.onAllPassed()
                handler.postDelayed({
                    match.nextRound(difficulty.dealTries(match.mode, match), bot::dealValue)
                    save()
                    proceed()
                }, REDEAL_DELAY_MS)
            }
        }
    }

    private fun scheduleComputer(seat: Seat) {
        thinkingSeat = seat
        listener.onStateChanged()
        // Like a person thinking: never instant, never the same time twice.
        val delay = (if (match.round.isBidding) BID_DELAY_MS else PLAY_DELAY_MS) + Random.nextLong(THINK_JITTER_MS)
        handler.postDelayed({
            thinkingSeat = null
            val round = match.round
            val skill = difficulty.skill(seat, match)
            if (round.isBidding) {
                val suit = bot.bid(round, seat, skill)
                round.bid(seat, suit)
                listener.onBid(seat, suit)
                afterBid(suit)
            } else {
                play(seat, bot.play(round, seat, skill))
            }
        }, delay)
    }

    private fun play(seat: Seat, card: Card) {
        val round = match.round
        val tricksBefore = round.tricks.size
        val call = round.play(seat, card)
        listener.onCardPlayed(seat, card, call)
        if (round.tricks.size > tricksBefore) {
            val trick = round.lastTrick!!
            pausedTrick = trick
            save()
            listener.onTrickWon(trick.winner(round.trump)!!)
            listener.onStateChanged()
            handler.postDelayed(endTrickPause, TRICK_PAUSE_MS)
        } else {
            afterAction()
        }
    }

    private val endTrickPause = Runnable {
        pausedTrick = null
        proceed()
    }

    /** After a bid: when someone took, leave time to read the trump before playing. */
    private fun afterBid(suit: Suit?) {
        if (suit == null) return afterAction()
        save()
        announcingTrump = true
        listener.onStateChanged()
        handler.postDelayed({
            announcingTrump = false
            proceed()
        }, TRUMP_ANNOUNCE_MS)
    }

    private fun afterAction() {
        save()
        proceed()
    }

    private companion object {
        // Slow on purpose: the player follows every card. The table animates each card laid
        // (TableView.FLY_MS) and the trick taken away (TableView.COLLECT_MS) within these times.
        const val BID_DELAY_MS = 1600L
        const val PLAY_DELAY_MS = 1700L
        const val THINK_JITTER_MS = 900L
        const val TRICK_PAUSE_MS = 4500L
        /** How long the trump announcement stays before the first card. */
        const val TRUMP_ANNOUNCE_MS = 3500L
        const val REDEAL_DELAY_MS = 2500L
    }
}
