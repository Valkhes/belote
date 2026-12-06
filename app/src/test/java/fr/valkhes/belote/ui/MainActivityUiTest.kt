package fr.valkhes.belote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import fr.valkhes.belote.core.game.Phase
import fr.valkhes.belote.core.model.Mode
import fr.valkhes.belote.core.model.Seat
import fr.valkhes.belote.core.rules.PlayRules
import fr.valkhes.belote.data.GameStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Drives the real game screen on the JVM: bids, plays cards by touching twice and by dragging,
 * checks a rule reminder, finishes a deal, and saves screenshots to build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityUiTest {

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletLandscapeFourPlayers() = playOneDeal("tablet-4", Mode.FOUR)

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun smallPhoneLandscapeFourPlayers() = playOneDeal("small-phone-4", Mode.FOUR)

    @Test
    @Config(qualifiers = "w1024dp-h600dp-land-mdpi")
    fun smallTabletThreePlayers() = playOneDeal("small-tablet-3", Mode.THREE)

    @Test
    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscapeThreePlayers() = playOneDeal("phone-landscape-3", Mode.THREE)

    private fun playOneDeal(device: String, mode: Mode) {
        GameStorage(org.robolectric.RuntimeEnvironment.getApplication()).mode = mode
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val controller = activity.gameController
        assertEquals(mode, controller.match.mode)
        val table = activity.tableView
        var shotBid = false
        var shotPlay = false
        var shotDrag = false
        var shotRule = false
        var steps = 0

        while (true) {
            check(++steps < 400) { "Deal does not end" }
            advance(400)
            val dialog = ShadowDialog.getLatestDialog()
            if (dialog != null && dialog.isShowing) {
                screenshotWindow(dialog.window!!.decorView, "$device-9-deal-over")
                val next = findButton(dialog.window!!.decorView, "Donne suivante") ?: findButton(dialog.window!!.decorView, "Nouvelle partie")
                next!!.performClick()
                idle()
                break
            }
            if (!controller.isHumanTurn) continue
            val round = controller.match.round
            when (round.phase) {
                Phase.BIDDING_FIRST -> {
                    if (!shotBid) screenshot(activity, "$device-1-bidding").also { shotBid = true }
                    click(activity, "Je prends")
                }
                Phase.BIDDING_SECOND -> click(activity, "Je passe")
                Phase.PLAYING -> {
                    val hand = round.hand(Seat.SOUTH)
                    val legal = round.legalCards(Seat.SOUTH)
                    val illegal = hand.firstOrNull { it !in legal }
                    if (illegal != null && !shotRule) {
                        tapCard(table, illegal)
                        val message = activity.findViewTexts().joinToString(" ")
                        assertTrue("Rule reminder expected: $message", message.contains("devez"))
                        screenshot(activity, "$device-3-rule-reminder")
                        shotRule = true
                    }
                    val card = legal.first()
                    val before = hand.size
                    if (!shotDrag && shotPlay) {
                        drag(table, card) { screenshot(activity, "$device-4-dragging") }
                        shotDrag = true
                    } else {
                        tapCard(table, card)
                        if (!shotPlay) screenshot(activity, "$device-2-card-selected")
                        tapCard(table, card)
                        shotPlay = true
                    }
                    assertEquals("Card should be played", before - 1, round.hand(Seat.SOUTH).size)
                    if (round.currentTrick?.isEmpty != false) screenshot(activity, "$device-5-trick")
                }
                else -> Unit
            }
        }
        assertTrue(shotPlay && shotDrag)
        assertTrue(controller.match.roundsPlayed >= 1)
        screenshot(activity, "$device-10-next-deal")
    }

    private fun MainActivity.findViewTexts(): List<String> {
        val out = ArrayList<String>()
        fun walk(view: View) {
            if (view is TextView && view !is Button) out.add(view.text.toString())
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(window.decorView)
        return out
    }

    private fun advance(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun tapCard(table: View, card: fr.valkhes.belote.core.model.Card) {
        val (x, y) = (table as fr.valkhes.belote.ui.table.TableView).handCardCenter(card)
        table.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        table.dispatchTouchEvent(MotionEvent.obtain(0, 50, MotionEvent.ACTION_UP, x, y, 0))
        idle()
    }

    /** Drags [card] from the hand up to the table; [whileOverTable] runs before releasing it. */
    private fun drag(table: View, card: fr.valkhes.belote.core.model.Card, whileOverTable: () -> Unit) {
        val tableView = table as fr.valkhes.belote.ui.table.TableView
        val (x, y) = tableView.handCardCenter(card)
        val (_, cy) = tableView.tableCenter()
        table.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0))
        val steps = 6
        for (i in 1..steps) {
            val yi = y + (cy - y) * i / steps
            table.dispatchTouchEvent(MotionEvent.obtain(0, 10L * i, MotionEvent.ACTION_MOVE, x, yi, 0))
        }
        idle()
        whileOverTable()
        table.dispatchTouchEvent(MotionEvent.obtain(0, 100, MotionEvent.ACTION_UP, x, cy, 0))
        idle()
    }

    private fun click(activity: MainActivity, label: String) {
        val button = findButton(activity.window.decorView, label) ?: error("No button '$label'")
        assertTrue("Button '$label' is disabled", button.isEnabled)
        button.performClick()
        idle()
    }

    private fun findButton(view: View, label: String): Button? {
        if (view is Button && view.text.toString().startsWith(label)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findButton(view.getChildAt(i), label)?.let { return it }
        }
        return null
    }

    private fun screenshot(activity: MainActivity, name: String) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        screenshotWindow(activity.window.decorView, name)
    }

    private fun screenshotWindow(root: View, name: String) {
        if (root.width == 0 || root.height == 0) {
            val width = 700
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            root.layout(0, 0, width, root.measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        root.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
