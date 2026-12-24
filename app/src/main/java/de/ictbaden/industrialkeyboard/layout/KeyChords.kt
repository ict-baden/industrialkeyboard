package de.ictbaden.industrialkeyboard.layout

import android.view.KeyEvent

/** The PC modifier keys. Win is Android's Meta key, which remote desktop apps send as the Windows key. */
enum class ModifierKey(val label: String, val keyCode: Int, val meta: Int) {
    CTRL("Ctrl", KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON),
    WIN("Win", KeyEvent.KEYCODE_META_LEFT, KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON),
    ALT("Alt", KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON),
    ;

    companion object {
        fun byKeyCode(code: Int): ModifierKey? = entries.firstOrNull { it.keyCode == code }
    }
}

/**
 * The keys that are held for the bits of a meta state: of Ctrl and Alt also the right ones, which
 * terminal emulators (right Ctrl = Enter) and Windows (AltGr) tell apart from the left ones. They are
 * not in [ModifierKey], whose entries are the sticky keys of the Ctrl, Win and Alt row.
 */
enum class HeldKey(val label: String, val keyCode: Int, val meta: Int, private val side: Int) {
    CTRL(ModifierKey.CTRL, KeyEvent.META_CTRL_LEFT_ON),
    RIGHT_CTRL("R Ctrl", KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_RIGHT_ON, KeyEvent.META_CTRL_RIGHT_ON),
    WIN(ModifierKey.WIN, KeyEvent.META_META_LEFT_ON),
    ALT(ModifierKey.ALT, KeyEvent.META_ALT_LEFT_ON),
    ALT_GR("AltGr", KeyEvent.KEYCODE_ALT_RIGHT, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON, KeyEvent.META_ALT_RIGHT_ON),
    ;

    constructor(key: ModifierKey, side: Int) : this(key.label, key.keyCode, key.meta, side)

    companion object {
        /** Told by the bits of the side: `META_CTRL_ON` alone, which both Ctrl keys set, names none. */
        fun of(meta: Int): List<HeldKey> = entries.filter { meta and it.side != 0 }
    }
}

/** One key event of a chord. */
data class ChordEvent(val down: Boolean, val keyCode: Int, val meta: Int)

/**
 * Key combinations as a physical keyboard sends them: Ctrl, Win and Alt (or AltGr) go down first, then the key
 * with the full meta state, then the modifiers come up in reverse. Remote desktop clients watch the
 * modifier keys themselves, a meta state alone is not enough for them.
 */
object KeyChords {

    private const val PUNCTUATION = "-=[]\\;',./`"
    private val PUNCTUATION_CODES = intArrayOf(
        KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET,
        KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_SEMICOLON, KeyEvent.KEYCODE_APOSTROPHE, KeyEvent.KEYCODE_COMMA,
        KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_GRAVE,
    )

    /**
     * The key that types [c] on a US keyboard (A–Z with Shift), or `null` when there is none (ä, €
     * …). Used to send Ctrl+C and the like as a key press instead of text.
     */
    fun keyFor(c: Char): MacroStep.Key? = when (c) {
        in 'a'..'z' -> MacroStep.Key(KeyEvent.KEYCODE_A + (c - 'a'))
        in 'A'..'Z' -> MacroStep.Key(KeyEvent.KEYCODE_A + (c - 'A'), KeyEvent.META_SHIFT_ON)
        in '0'..'9' -> MacroStep.Key(KeyEvent.KEYCODE_0 + (c - '0'))
        ' ' -> MacroStep.Key(KeyEvent.KEYCODE_SPACE)
        else -> PUNCTUATION.indexOf(c).takeIf { it >= 0 }?.let { MacroStep.Key(PUNCTUATION_CODES[it]) }
    }

    /** Meta state of the left Shift key held down. */
    const val SHIFT_LEFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON

    fun meta(modifiers: Collection<ModifierKey>): Int = modifiers.fold(0) { acc, m -> acc or m.meta }

    /**
     * Meta state the keyboard adds to every key of a macro: the armed or locked Ctrl, Win and Alt
     * and a Shift tapped by hand ([manualShift]). None for a [snippet]: its `{TAB}` and `{ENTER}`
     * stay plain keys (no Shift+Tab or Ctrl+Enter), and chords only come from its own `{CTRL+…}`.
     */
    fun heldMeta(modifiers: Collection<ModifierKey>, manualShift: Boolean, snippet: Boolean): Int =
        if (snippet) 0 else meta(modifiers) or (if (manualShift) KeyEvent.META_SHIFT_ON else 0)

    /**
     * Events for [keyCode] pressed with [meta]; Ctrl, Win and Alt in [meta] are pressed around it.
     * [pressShift]: Shift is pressed as a key too (inside Ctrl, Win and Alt), not only sent as meta
     * state – TextView extends a selection only when the Shift key itself went down. Otherwise Shift
     * stays a meta state, as F13–F24 and remote desktop apps expect.
     */
    fun events(keyCode: Int, meta: Int, pressShift: Boolean = false): List<ChordEvent> {
        val (own, held) = HeldKey.of(meta).partition { it.keyCode == keyCode }
        val shiftKey = pressShift && keyCode != KeyEvent.KEYCODE_SHIFT_LEFT
        val events = mutableListOf<ChordEvent>()
        val pressed = (own + held).fold(0) { acc, m -> acc or m.meta } or if (shiftKey) KeyEvent.META_SHIFT_MASK else 0
        val always = meta and pressed.inv()
        /** While the first [n] of [held] are down: both Ctrl keys set the same `META_CTRL_ON`. */
        fun state(n: Int) = held.take(n).fold(always) { acc, m -> acc or m.meta }
        held.forEachIndexed { i, m -> events += ChordEvent(true, m.keyCode, state(i + 1)) }
        if (shiftKey) events += ChordEvent(true, KeyEvent.KEYCODE_SHIFT_LEFT, state(held.size) or SHIFT_LEFT)
        events += ChordEvent(true, keyCode, meta)
        events += ChordEvent(false, keyCode, meta)
        if (shiftKey) events += ChordEvent(false, KeyEvent.KEYCODE_SHIFT_LEFT, state(held.size))
        for (i in held.indices.reversed()) events += ChordEvent(false, held[i].keyCode, state(i))
        return events
    }
}
