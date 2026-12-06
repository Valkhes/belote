package fr.valkhes.belote.core.model

/** The four places around the table. The human always sits SOUTH. */
enum class Seat { SOUTH, EAST, NORTH, WEST }

/**
 * Who plays, in playing order (the game turns to the right, as in France), and who plays with whom.
 *
 * Scores are kept per "side": a team of two partners at four players, each player at three.
 * A side is named after one of its seats (SOUTH for the human's side).
 */
enum class Mode(val seats: List<Seat>) {
    /** Classic belote: two teams, SOUTH and NORTH against EAST and WEST. */
    FOUR(listOf(Seat.SOUTH, Seat.EAST, Seat.NORTH, Seat.WEST)),

    /** Three players, each for themselves, sitting SOUTH, EAST and WEST. 8 cards stay aside. */
    THREE(listOf(Seat.SOUTH, Seat.EAST, Seat.WEST));

    val size: Int get() = seats.size

    fun after(seat: Seat, steps: Int): Seat = seats[(seats.indexOf(seat) + steps) % size]

    fun next(seat: Seat): Seat = after(seat, 1)

    fun partner(seat: Seat): Seat? = if (this == FOUR) after(seat, 2) else null

    /** The side [seat] scores for. */
    fun side(seat: Seat): Seat = if (this == FOUR && (seat == Seat.NORTH || seat == Seat.WEST)) after(seat, 2) else seat

    val sides: List<Seat> get() = if (this == FOUR) listOf(Seat.SOUTH, Seat.EAST) else seats

    fun sameSide(a: Seat, b: Seat): Boolean = side(a) == side(b)
}
