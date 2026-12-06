package fr.valkhes.belote.core.game

import fr.valkhes.belote.core.model.Card
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.model.Suit
import fr.valkhes.belote.core.rules.Trick

/** Saves a game as plain "key=value" lines, so it can resume after the app is closed. */
object MatchSerializer {

    fun write(match: Match): String {
        val round = match.round
        val lines = ArrayList<String>()
        fun line(key: String, value: Any?) = lines.add("$key=${value ?: ""}")
        fun cards(list: List<Card>) = list.joinToString(",") { it.id.toString() }
        fun trick(t: Trick) = "${t.leader.name}:${cards(t.cards)}"

        line("version", VERSION)
        line("mode", match.mode.name)
        line("target", match.target)
        match.sides.forEach { line("score.${it.name}", match.score(it)) }
        line("winner", match.winner?.name)
        line("rounds", match.roundsPlayed)
        line("scored", match.lastResult != null)
        line("dealer", round.dealer.name)
        line("turned", round.turnedCard.id)
        line("phase", round.phase.name)
        round.seats.forEach { line("hand.${it.name}", cards(round.hand(it))) }
        line("stock", cards(round.stock))
        line("bids", round.bids.joinToString(",") { "${it.seat.name}:${it.suit?.name ?: "-"}" })
        line("taker", round.taker?.name)
        line("trump", round.trump?.name)
        line("tricks", round.tricks.joinToString(";") { trick(it) })
        line("current", round.currentTrick?.let { trick(it) })
        line("belote", round.beloteSeat?.name)
        line("beloteCalls", round.beloteCalls)
        return lines.joinToString("\n")
    }

    /** Null when [text] is not a saved game this version understands. */
    fun read(text: String): Match? = try {
        parse(text)
    } catch (e: Exception) {
        null
    }

    private fun parse(text: String): Match? {
        val values = text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        if (values["version"] != VERSION.toString()) return null
        fun get(key: String) = values.getValue(key)
        fun optional(key: String) = values[key]?.takeIf { it.isNotEmpty() }
        fun cards(value: String): MutableList<Card> =
            if (value.isEmpty()) ArrayList() else value.split(",").map { Card.fromId(it.toInt()) }.toMutableList()

        val mode = Mode.valueOf(get("mode"))
        fun trick(value: String): Trick {
            val leader = Seat.valueOf(value.substringBefore(':'))
            return Trick(mode, leader, cards(value.substringAfter(':')))
        }

        val round = Round(
            mode = mode,
            dealer = Seat.valueOf(get("dealer")),
            hands = mode.seats.associateWith { cards(get("hand.${it.name}")) },
            stock = cards(get("stock")),
            turnedCard = Card.fromId(get("turned").toInt()),
            phase = Phase.valueOf(get("phase")),
            bidList = optional("bids")?.split(",")?.map {
                val suit = it.substringAfter(':')
                Bid(Seat.valueOf(it.substringBefore(':')), if (suit == "-") null else Suit.valueOf(suit))
            }?.toMutableList() ?: ArrayList(),
            taker = optional("taker")?.let { Seat.valueOf(it) },
            trump = optional("trump")?.let { Suit.valueOf(it) },
            trickList = optional("tricks")?.split(";")?.map { trick(it) }?.toMutableList() ?: ArrayList(),
            current = optional("current")?.let { trick(it) },
            beloteSeat = optional("belote")?.let { Seat.valueOf(it) },
            beloteCalls = get("beloteCalls").toInt(),
        )
        val scored = get("scored").toBoolean()
        return Match(
            mode = mode,
            target = get("target").toInt(),
            scoreMap = mode.sides.associateWith { get("score.${it.name}").toInt() }.toMutableMap(),
            round = round,
            lastResult = if (scored) round.result() else null,
            winner = optional("winner")?.let { Seat.valueOf(it) },
            roundsPlayed = get("rounds").toInt(),
        )
    }

    // 2: the game turns clockwise; a game saved turning the other way cannot resume.
    private const val VERSION = 2
}
