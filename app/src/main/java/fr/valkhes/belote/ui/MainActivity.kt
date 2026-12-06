package fr.valkhes.belote.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout
import fr.valkhes.belote.R
import fr.valkhes.belote.core.game.BeloteCall
import fr.valkhes.belote.core.game.Match
import fr.valkhes.belote.core.game.Phase
import fr.valkhes.belote.core.game.RoundResult
import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.Constraint
import fr.valkhes.belote.core.rules.PlayRules
import fr.valkhes.belote.data.GameStorage
import fr.valkhes.belote.ui.dialogs.GameDialogs
import fr.valkhes.belote.ui.table.TableState
import fr.valkhes.belote.ui.table.TableView

/**
 * The single game screen, in full screen: the card table, the scores, one message line telling
 * what to do, and the buttons of the moment (take or pass while bidding).
 *
 * Landscape: the table on the left, the panel on the right. Portrait: panel above and below the table.
 */
class MainActivity : Activity(), GameController.Listener, TableView.Listener {

    private lateinit var table: TableView
    private lateinit var dialogs: GameDialogs
    private lateinit var texts: Texts
    private lateinit var controller: GameController

    /** Exposed for UI tests. */
    internal val gameController: GameController get() = controller
    internal val tableView: TableView get() = table

    private lateinit var scoreRow: LinearLayout
    private lateinit var targetText: TextView
    private lateinit var messageText: TextView
    private lateinit var actionArea: LinearLayout
    private lateinit var menuButton: Button
    private lateinit var banner: TurnBanner
    private lateinit var trumpBadge: TrumpBadge
    private var actionKey = ""
    private var announcedTurn = ""
    private var isTablet = false

    /** What just happened (a bid, a trick won...), shown above the instruction. */
    private var eventMessage = ""

    /** A short-lived message replacing the instruction (a rule reminder, a hint). */
    private var noteMessage: String? = null
    private val bubbles = HashMap<Seat, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        texts = Texts(resources)
        dialogs = GameDialogs(this)
        table = TableView(this).also { it.listener = this }
        controller = GameController(GameStorage(this), this)
        buildLayout()
        controller.start()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullScreen()
    }

    /** Hides the status and navigation bars; a swipe from the edge shows them for a moment. */
    @Suppress("DEPRECATION")
    private fun enterFullScreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildLayout()
        render()
    }

    override fun onPause() {
        super.onPause()
        controller.save()
    }

    override fun onDestroy() {
        controller.release()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- Layout

    private fun dp(value: Float) = Widgets.dp(this, value)

    /** The screen is always in landscape (see the manifest): table on the left, panel on the right. */
    private fun buildLayout() {
        isTablet = resources.configuration.smallestScreenWidthDp >= 600
        actionKey = ""

        (table.parent as? ViewGroup)?.removeView(table)
        banner = TurnBanner(this)
        val tableFrame = FrameLayout(this)
        tableFrame.addView(table, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Announces the trump (middle of the empty table) and the player's turn (just above her hand).
        tableFrame.addView(banner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        scoreRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        targetText = Widgets.text(this, Widgets.TEXT_SMALL_SP, color = Color.parseColor("#455A64")).apply { gravity = Gravity.CENTER }
        messageText = Widgets.text(this, if (isTablet) Widgets.TEXT_LARGE_SP else Widgets.TEXT_NORMAL_SP).apply {
            val pad = dp(10f)
            setPadding(pad, pad / 2, pad, pad / 2)
            minLines = if (isTablet) 4 else 3
            setLineSpacing(0f, 1.05f)
            Widgets.setBackground(this, Widgets.rounded(this@MainActivity, Color.WHITE))
        }
        trumpBadge = TrumpBadge(this)
        actionArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        menuButton = Widgets.button(this, getString(R.string.action_menu), textSizeSp = buttonTextSize()) { onMenu() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#ECE7DC"))
        }
        val panel = verticalPanel()
        panel.addView(scoreRow)
        panel.addView(targetText)
        panel.addView(trumpBadge, margins(matchWrap()))
        panel.addView(messageText, margins(matchWrap()))
        panel.addView(actionArea, matchWrap())
        panel.addView(menuButton, margins(matchWrap()))
        val scroll = ScrollView(this).apply { addView(panel) }
        val panelWidth = dp(if (isTablet) 340f else 280f)
        root.addView(tableFrame, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        root.addView(scroll, LinearLayout.LayoutParams(panelWidth, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
    }

    private fun buttonTextSize() = if (isTablet) Widgets.TEXT_LARGE_SP else Widgets.TEXT_NORMAL_SP

    private fun verticalPanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(4f)
        setPadding(pad, pad, pad, pad)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun margins(params: LinearLayout.LayoutParams): LinearLayout.LayoutParams = params.apply {
        val m = dp(4f)
        setMargins(m, m, m, m)
    }

    // ---------------------------------------------------------------- Rendering

    private fun render() {
        val match = controller.match
        val round = match.round
        renderScores(match)
        targetText.text = getString(R.string.target_line, match.target)
        val trump = round.trump
        trumpBadge.show(
            trump,
            trump?.let { getString(R.string.banner_trump, texts.suit(it)) } ?: "",
            round.taker?.let { getString(R.string.table_taken_by, texts.name(it)) } ?: "",
        )
        table.state = tableState(match)
        renderActions(match)
        messageText.text = message(match)
        styleMessage()
        announceTurnIfNeeded(match)
    }

    private fun renderScores(match: Match) {
        scoreRow.removeAllViews()
        val scoreSize = if (isTablet) 32f else 24f
        for (side in match.sides) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val pad = dp(4f)
                setPadding(pad, pad, pad, pad)
                val mine = side == Seat.SOUTH
                Widgets.setBackground(
                    this,
                    Widgets.rounded(
                        this@MainActivity,
                        if (mine) Color.parseColor("#C8E6C9") else Color.WHITE,
                        if (mine) Color.parseColor("#2E7D32") else Color.parseColor("#B0BEC5"),
                    ),
                )
            }
            card.addView(Widgets.text(this, if (isTablet) Widgets.TEXT_NORMAL_SP else Widgets.TEXT_SMALL_SP, bold = true).apply {
                text = texts.sideName(side, match.mode)
                gravity = Gravity.CENTER
                maxLines = 1
            })
            card.addView(Widgets.text(this, scoreSize, bold = true).apply {
                text = match.score(side).toString()
                gravity = Gravity.CENTER
            })
            scoreRow.addView(card, margins(LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)))
        }
    }

    private fun tableState(match: Match): TableState {
        val round = match.round
        val mode = match.mode
        val trump = round.trump
        val trick = controller.visibleTrick
        val humanPlays = controller.isHumanTurn && round.phase == Phase.PLAYING
        // The trick before the one on the table: it stays beside its winner.
        val previous = round.tricks.getOrNull(round.tricks.size - if (controller.pausedTrick != null) 2 else 1)
        val shownBubbles = HashMap(bubbles)
        controller.thinkingSeat?.let { shownBubbles[it] = getString(R.string.bubble_thinking) }
        return TableState(
            mode = mode,
            hand = sortHand(round.hand(Seat.SOUTH), trump),
            playable = if (humanPlays) round.legalCards(Seat.SOUTH).toSet() else null,
            handCounts = mode.seats.associateWith { round.hand(it).size },
            trick = trick?.let { t -> t.cards.indices.associate { t.seatOf(it) to t.cards[it] } } ?: emptyMap(),
            winningSeat = controller.pausedTrick?.winner(trump),
            turnedCard = if (round.isBidding) round.turnedCard else null,
            names = mode.seats.associateWith { texts.name(it) },
            roles = mode.seats.associateWith { texts.role(it, mode) },
            bubbles = shownBubbles,
            activeSeat = if (controller.pausedTrick == null && !match.isOver) round.currentSeat else null,
            dealer = round.dealer,
            dealerLabel = getString(R.string.dealer_chip),
            turnedLabel = getString(R.string.turned_card),
            trump = trump,
            taker = round.taker,
            lastTrick = previous?.cards ?: emptyList(),
            lastWinner = previous?.winner(trump),
            lastWinningCard = previous?.winningCard(trump),
            trumpLabel = getString(R.string.table_trump),
        )
    }

    /** Groups the cards by suit, trump first, alternating red and black; strongest first. */
    private fun sortHand(hand: List<Card>, trump: Suit?): List<Card> {
        val present = hand.map { it.suit }.distinct()
        val orders = permutations(present).filter { trump == null || trump !in present || it.first() == trump }
        val best = orders.maxByOrNull { order -> order.zipWithNext().count { (a, b) -> a.isRed != b.isRed } } ?: present
        return hand.sortedWith(compareBy<Card>({ best.indexOf(it.suit) }, { -it.order(trump) }))
    }

    private fun <T> permutations(items: List<T>): List<List<T>> =
        if (items.size <= 1) listOf(items)
        else items.flatMap { item -> permutations(items - item).map { listOf(item) + it } }

    /** The buttons of the moment; rebuilt only when they change, so a press is never lost. */
    private fun renderActions(match: Match) {
        val round = match.round
        val bidding = controller.isHumanTurn && round.isBidding
        val key = when {
            bidding -> "bid-${round.phase}"
            else -> "hint-${controller.isHumanTurn}"
        }
        if (key == actionKey) return
        actionKey = key
        actionArea.removeAllViews()
        val size = buttonTextSize()
        val buttons = ArrayList<Button>()
        if (bidding) {
            if (round.phase == Phase.BIDDING_FIRST) {
                val suit = round.turnedCard.suit
                buttons.add(Widgets.button(this, getString(R.string.action_take, texts.suitInSentence(suit)), ButtonStyle.PRIMARY, size) { onBid(suit) })
            } else {
                round.biddableSuits().forEach { suit ->
                    buttons.add(Widgets.button(this, getString(R.string.action_take_suit, texts.suit(suit)), ButtonStyle.PRIMARY, size) { onBid(suit) })
                }
            }
            buttons.add(Widgets.button(this, getString(R.string.action_pass), ButtonStyle.NORMAL, size) { onBid(null) })
        }
        val hint = Widgets.button(this, getString(R.string.action_hint), ButtonStyle.ACCENT, size) { onHint() }
        hint.isEnabled = controller.isHumanTurn
        buttons.add(hint)

        buttons.forEach { actionArea.addView(it, margins(matchWrap())) }
    }

    private fun message(match: Match): String {
        if (match.isOver) return getString(R.string.msg_game_over)
        val round = match.round
        val thinking = controller.thinkingSeat
        val instruction = when {
            controller.pausedTrick != null -> ""
            thinking != null ->
                getString(if (round.isBidding) R.string.msg_waiting_bid else R.string.msg_waiting_play, texts.name(thinking))
            !controller.isHumanTurn -> ""
            noteMessage != null -> noteMessage!!
            round.phase == Phase.BIDDING_FIRST -> getString(R.string.msg_bid_first, texts.suitInSentence(round.turnedCard.suit))
            round.phase == Phase.BIDDING_SECOND -> getString(R.string.msg_bid_second)
            round.currentTrick?.isEmpty == true -> getString(R.string.msg_your_turn_lead)
            else -> getString(R.string.msg_your_turn_play)
        }
        return listOf(eventMessage, instruction).filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** The message box turns green while the player has something to do. */
    private fun styleMessage() {
        val yourTurn = controller.isHumanTurn
        Widgets.setBackground(
            messageText,
            Widgets.rounded(
                this,
                if (yourTurn) YOUR_TURN_BACKGROUND else Color.WHITE,
                if (yourTurn) GOOD else Color.parseColor("#78909C"),
            ),
        )
    }

    /** Pops "À vous !" once per turn, on the empty spot where her card will go. */
    private fun announceTurnIfNeeded(match: Match) {
        if (!controller.isHumanTurn) return
        val round = match.round
        val key = "${match.roundsPlayed}-${round.dealer}-${round.bids.size}-${round.tricks.size}-${round.phase}"
        if (key == announcedTurn) return
        announcedTurn = key
        banner.show(getString(R.string.banner_your_turn_short), BANNER_HUMAN)
        // After layout, so the table knows its size even on the very first turn.
        table.post { placeBanner() }
    }

    /** Centres the banner just under the side cards, where nothing lies yet on her turn. */
    private fun placeBanner() {
        banner.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        banner.translationY = table.yourTurnCenterY(banner.measuredHeight.toFloat()) - table.height / 2f
    }

    // ---------------------------------------------------------------- Player actions

    private fun onBid(suit: Suit?) {
        noteMessage = null
        controller.humanBid(suit)
    }

    private fun onHint() {
        val round = controller.match.round
        if (round.isBidding) {
            val suit = controller.suggestedBid()
            noteMessage = if (suit != null) getString(R.string.msg_hint_take, texts.suitInSentence(suit)) else getString(R.string.msg_hint_pass)
        } else {
            val card = controller.suggestedCard() ?: return
            table.selectedCard = card
            noteMessage = getString(R.string.msg_hint_card)
        }
        render()
    }

    private fun onMenu() {
        val options = ArrayList<Pair<String, () -> Unit>>()
        options.add(getString(R.string.menu_new_game) to {
            if (controller.match.isOver) startNewGame() else dialogs.confirm(getString(R.string.new_game_confirm)) { startNewGame() }
        })
        options.add(getString(R.string.menu_players) to { choosePlayers() })
        options.add(getString(R.string.menu_level) to { chooseLevel() })
        options.add(getString(R.string.menu_length) to { chooseLength() })
        options.add(getString(R.string.menu_rules) to { dialogs.rules(controller.match.mode) })
        dialogs.choices(getString(R.string.menu_title), options)
    }

    private fun choosePlayers() {
        val modes = listOf(Mode.FOUR to R.string.players_four, Mode.THREE to R.string.players_three)
        dialogs.choices(
            getString(R.string.players_title),
            modes.map { (mode, label) ->
                getString(label) to {
                    if (mode != controller.match.mode) restartAfterConfirm { controller.newGame(mode = mode) }
                }
            },
            highlighted = modes.indexOfFirst { it.first == controller.match.mode },
        )
    }

    private fun chooseLength() {
        val targets = listOf(301, 501, 1001)
        dialogs.choices(
            getString(R.string.length_title),
            targets.map { target ->
                getString(R.string.length_option, target) to {
                    if (target != controller.match.target) restartAfterConfirm { controller.newGame(target = target) }
                }
            },
            highlighted = targets.indexOf(controller.match.target),
        )
    }

    private fun chooseLevel() {
        val levels = fr.valkhes.belote.core.ai.Difficulty.values().toList()
        dialogs.choices(
            getString(R.string.level_title),
            levels.map { level -> getString(texts.level(level)) to { controller.difficulty = level } },
            highlighted = levels.indexOf(controller.difficulty),
        )
    }

    /** Settings that change the table start a new game: ask first unless the game is over. */
    private fun restartAfterConfirm(action: () -> Unit) {
        val run = {
            resetMessages()
            action()
        }
        if (controller.match.isOver || controller.match.roundsPlayed == 0 && controller.match.round.isBidding) run()
        else dialogs.confirm(getString(R.string.change_restarts)) { run() }
    }

    private fun startNewGame() {
        resetMessages()
        controller.newGame()
    }

    private fun resetMessages() {
        eventMessage = ""
        noteMessage = null
        bubbles.clear()
        announcedTurn = ""
    }

    // ---------------------------------------------------------------- TableView.Listener

    override fun onCardTapped(card: Card) {
        val round = controller.match.round
        if (!controller.isHumanTurn || round.phase != Phase.PLAYING) {
            if (controller.pausedTrick != null) controller.skipTrickPause()
            else if (!round.isBidding) showNote(getString(R.string.msg_not_your_turn))
            return
        }
        val trick = round.currentTrick!!
        val constraint = PlayRules.constraint(card, round.hand(Seat.SOUTH), trick, round.trump!!)
        if (constraint != null) {
            table.selectedCard = null
            showNote(constraintMessage(constraint, trick.ledSuit!!, round.trump!!))
            return
        }
        if (table.selectedCard == card) {
            playCard(card)
        } else {
            table.selectedCard = card
            showNote(getString(R.string.msg_selected))
        }
    }

    override fun onCardDropped(card: Card) {
        if (card in controller.match.round.legalCards(Seat.SOUTH)) playCard(card)
    }

    override fun onTableTapped() {
        controller.skipTrickPause()
    }

    private fun playCard(card: Card) {
        noteMessage = null
        table.selectedCard = null
        controller.humanPlay(card)
    }

    private fun showNote(note: String) {
        noteMessage = note
        render()
    }

    private fun constraintMessage(constraint: Constraint, led: Suit, trump: Suit): String = when (constraint) {
        Constraint.FOLLOW_SUIT -> getString(R.string.msg_must_follow, texts.suitInSentence(led))
        Constraint.MUST_TRUMP -> getString(R.string.msg_must_trump, texts.suitInSentence(led), texts.suitInSentence(trump))
        Constraint.MUST_OVERTRUMP -> getString(R.string.msg_must_overtrump)
    }

    // ---------------------------------------------------------------- GameController.Listener

    override fun onStateChanged() = render()

    override fun onBid(seat: Seat, suit: Suit?) {
        val round = controller.match.round
        if (round.bids.size == 1 || round.phase == Phase.BIDDING_SECOND && round.bids.size == round.seats.size + 1) {
            // A new bidding round: forget the previous answers.
            bubbles.clear()
        }
        if (suit == null) {
            bubbles[seat] = getString(R.string.bubble_pass)
            eventMessage = if (seat == Seat.SOUTH) "" else getString(R.string.msg_passed, texts.name(seat))
        } else {
            bubbles.clear()
            bubbles[seat] = if (round.bids.size > round.seats.size) {
                getString(R.string.bubble_take_suit, texts.suit(suit))
            } else {
                getString(R.string.bubble_take)
            }
            eventMessage = if (seat == Seat.SOUTH) {
                getString(R.string.msg_you_take, texts.suitInSentence(suit))
            } else {
                getString(R.string.msg_takes, texts.name(seat), texts.suitInSentence(suit))
            }
            banner.translationY = 0f
            val announce = if (seat == Seat.SOUTH) getString(R.string.banner_take_you, texts.suit(suit)) else getString(R.string.banner_take, texts.name(seat), texts.suit(suit))
            banner.show(announce, BANNER_TRUMP, TRUMP_HOLD_MS)
        }
        noteMessage = null
    }

    override fun onCardPlayed(seat: Seat, card: Card, call: BeloteCall?) {
        val trick = controller.match.round.currentTrick
        // First card of a trick: clear the previous speech bubbles and message.
        if (trick != null && trick.cards.size == 1) {
            bubbles.clear()
            eventMessage = ""
        }
        if (call != null) {
            val word = getString(if (call == BeloteCall.BELOTE) R.string.bubble_belote else R.string.bubble_rebelote)
            bubbles[seat] = word
            eventMessage = if (seat == Seat.SOUTH) getString(R.string.msg_belote_you, word) else getString(R.string.msg_belote, texts.name(seat), word)
        }
    }

    override fun onTrickWon(winner: Seat) {
        val mode = controller.match.mode
        eventMessage = when {
            winner == Seat.SOUTH -> getString(R.string.msg_trick_you)
            mode.sameSide(winner, Seat.SOUTH) -> getString(R.string.msg_trick_partner, texts.name(winner))
            else -> getString(R.string.msg_trick_other, texts.name(winner))
        }
    }

    override fun onAllPassed() {
        bubbles.clear()
        eventMessage = getString(R.string.msg_all_passed)
        render()
    }

    override fun onRoundOver(result: RoundResult) {
        val match = controller.match
        dialogs.summary(
            roundHeadline(result, match.mode),
            if (match.mode.sameSide(result.takerSide, Seat.SOUTH) == result.contractMade) GOOD else Color.parseColor("#C62828"),
            roundLines(result, match),
            getString(R.string.action_next_deal),
        ) {
            resetMessages()
            controller.nextDeal()
        }
    }

    private fun roundHeadline(result: RoundResult, mode: Mode): String {
        val taker = result.takerSide
        return when {
            taker == Seat.SOUTH && mode == Mode.THREE ->
                getString(if (result.contractMade) R.string.deal_made_you else R.string.deal_failed_you)
            taker == Seat.SOUTH -> getString(if (result.contractMade) R.string.deal_made_us else R.string.deal_failed_us)
            else -> {
                val name = if (mode == Mode.FOUR) getString(R.string.side_them) else texts.name(taker)
                getString(if (result.contractMade) R.string.deal_made_other else R.string.deal_failed_other, name)
            }
        }
    }

    private fun roundLines(result: RoundResult, match: Match): List<String> {
        val mode = match.mode
        val lines = ArrayList<String>()
        for (side in match.sides) {
            lines.add(getString(R.string.deal_points_line, texts.sideName(side, mode), texts.points(result.scored.getValue(side)), match.score(side)))
        }
        result.beloteSide?.let { lines.add(getString(R.string.deal_belote, texts.sideName(it, mode))) }
        result.capotSide?.let { lines.add(getString(R.string.deal_capot, texts.sideName(it, mode))) }
        return lines
    }

    override fun onMatchOver(match: Match) {
        val winner = match.winner ?: return
        val won = winner == Seat.SOUTH
        val headline = when {
            won && match.mode == Mode.FOUR -> getString(R.string.game_won_team)
            won -> getString(R.string.game_won)
            match.mode == Mode.FOUR -> getString(R.string.game_lost_team)
            else -> getString(R.string.game_lost, texts.name(winner))
        }
        val lines = match.sides.map { "${texts.sideName(it, match.mode)} : ${texts.points(match.score(it))}" }
        dialogs.summary(headline, if (won) GOOD else Color.parseColor("#455A64"), lines, getString(R.string.menu_new_game)) {
            startNewGame()
        }
    }

    private companion object {
        val YOUR_TURN_BACKGROUND = Color.parseColor("#E8F5E9")
        val BANNER_HUMAN = Color.parseColor("#E62E7D32")
        val BANNER_TRUMP = Color.parseColor("#E6F57C00")
        /** Matches the pause of the game while the trump is announced (GameController). */
        const val TRUMP_HOLD_MS = 3000L
        val GOOD = Color.parseColor("#2E7D32")
    }
}
