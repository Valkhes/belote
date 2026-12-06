package fr.valkhes.belote.data

import android.content.Context
import fr.valkhes.belote.core.ai.Difficulty
import fr.valkhes.belote.core.game.Match
import fr.valkhes.belote.core.game.MatchSerializer
import fr.valkhes.belote.core.model.Mode

/** Persists the current game and the player's settings. */
class GameStorage(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadMatch(): Match? = prefs.getString(KEY_MATCH, null)?.let { MatchSerializer.read(it) }

    fun saveMatch(match: Match) {
        prefs.edit().putString(KEY_MATCH, MatchSerializer.write(match)).apply()
    }

    var difficulty: Difficulty
        get() = prefs.getString(KEY_DIFFICULTY, null)
            ?.let { name -> Difficulty.values().firstOrNull { it.name == name } }
            ?: Difficulty.ADAPTIVE
        set(value) {
            prefs.edit().putString(KEY_DIFFICULTY, value.name).apply()
        }

    var mode: Mode
        get() = prefs.getString(KEY_MODE, null)?.let { name -> Mode.values().firstOrNull { it.name == name } } ?: Mode.FOUR
        set(value) {
            prefs.edit().putString(KEY_MODE, value.name).apply()
        }

    var target: Int
        get() = prefs.getInt(KEY_TARGET, Match.DEFAULT_TARGET)
        set(value) {
            prefs.edit().putInt(KEY_TARGET, value).apply()
        }

    private companion object {
        const val PREFS_NAME = "belote"
        const val KEY_MATCH = "current_match"
        const val KEY_DIFFICULTY = "difficulty"
        const val KEY_MODE = "mode"
        const val KEY_TARGET = "target"
    }
}
