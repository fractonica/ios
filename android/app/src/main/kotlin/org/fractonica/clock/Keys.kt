package org.fractonica.clock

import android.view.KeyEvent
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.selectStampField
import org.fractonica.clock.model.stepStamp

/**
 * A keyboard, as the iPad has it: ← → turn the limb, Ctrl+1 to 9 and Ctrl+comma choose a screen, Ctrl+E switches between pure
 * and Earth, Ctrl+0 returns to now, Ctrl+N writes an entry where the journal is shown, Ctrl+Return focuses the instrument on the rung the ladder or the lens is turned to; ↑ ↓ too
 * turn a wheel, and on the wave they step the selected tumbler of the stamp (↑: the value above), where Alt+← Alt+→ select the
 * one beside it. Return opens the lens on the ladder's rung. Any key ends the screen saver. Escape is the system's Back ([MainActivity]).
 */
object Keys {
    /**
     * A key has gone down.
     *
     * @param isSystems it is one of the system's own: the volume's, Back.
     * @return whether it was one of these: else it is the system's, or the text's that is being typed.
     */
    fun press(model: AppModel, key: Int, isCtrl: Boolean = false, isAlt: Boolean = false, isSystems: Boolean = false): Boolean {
        // A call and the hub's page have the keys to themselves, and so have an entry that is written and a story that is filmed.
        if (model.isInterrupted) return false
        // The first key ends the screen saver and does nothing else; the volume's and the like are the system's.
        if (model.saver.isUp) {
            if (isSystems) return false
            model.saver.end()
            return true
        }
        if (model.journal.isComposing) return false
        return if (isCtrl) command(model, key) else !model.isTyping && plain(model, key, isAlt)
    }

    private fun command(model: AppModel, key: Int): Boolean {
        when (key) {
            KeyEvent.KEYCODE_E -> model.toggleMode()
            KeyEvent.KEYCODE_0 -> model.returnToNow()
            KeyEvent.KEYCODE_N -> {
                if (model.screen != Screen.Journal || model.watched != null) return false
                model.journal.isAsked = true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (model.isTyping || model.screen !in rungs || !model.canFocusOnRung) return false
                model.focusOnRung()
            }
            else -> {
                val screen = Screen.entries.find { it.key != null && it.key == character(key) } ?: return false
                if (screen == Screen.Boards && !model.fleet.showsTab) return false
                model.screen = screen
            }
        }
        return true
    }

    /** The screens that are turned to a rung, or show one. */
    private val rungs = setOf(Screen.Ladder, Screen.Lens, Screen.Sequence, Screen.Nuclide)

    private fun character(key: Int): Char? = when (key) {
        in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> '1' + (key - KeyEvent.KEYCODE_1)
        KeyEvent.KEYCODE_COMMA -> ','
        else -> null
    }

    private fun plain(model: AppModel, key: Int, isAlt: Boolean): Boolean {
        if (model.watched != null || model.watch.isFull) return false
        val isWave = model.screen == Screen.Wave
        when (key) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val step = if (key == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (isWave && isAlt) model.selectStampField(step) else model.step(step)
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                val step = if (key == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                if (isWave) model.stepStamp(step) else model.step(step)
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (model.screen != Screen.Ladder) return false
                model.openLens(model.lensLevel)
            }
            else -> return false
        }
        return true
    }
}
