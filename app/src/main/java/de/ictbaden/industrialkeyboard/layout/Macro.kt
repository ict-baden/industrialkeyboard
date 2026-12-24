package de.ictbaden.industrialkeyboard.layout

import android.view.KeyEvent
import de.ictbaden.industrialkeyboard.config.QuickToggle

/** One step of a key macro. */
sealed interface MacroStep {
    data class Text(val text: String) : MacroStep
    /** A key press; [meta] holds modifiers such as `KeyEvent.META_SHIFT_ON`. */
    data class Key(val keyCode: Int, val meta: Int = 0) : MacroStep
    data class Command(val command: KeyCommand) : MacroStep
    data class ShowTab(val tab: String) : MacroStep
    /** `{TOGGLE:glove}`: switches a quick toggle, as far as `quickToggles.allowed` lets users. */
    data class Toggle(val toggle: QuickToggle) : MacroStep
}

/**
 * An invalid key macro. [message] quotes the macro, for the editor it is typed in. [brief] does not:
 * a macro may type a password, so logs and stored errors get only the kind and the position, or the
 * name of the token if it looks like one.
 */
class MacroException(message: String, val brief: String) : IllegalArgumentException(message)

enum class KeyCommand { SCAN, HIDE, SETTINGS, NEXT_KEYBOARD, TEXT_EDIT }

/**
 * Key macros: plain text plus tokens in braces, case-insensitive, e.g. `OK{ENTER}`, `{F1}`,
 * `{U+00E4}`, `{SCAN}`, `{EDIT}`, `{SHOW:numeric}`, `{TOGGLE:glove}`. Unknown tokens are rejected so typos surface on import.
 *
 * Key combinations join modifiers and one key with `+`: `{CTRL+C}`, `{ALT+F4}`, `{WIN+R}`,
 * `{CTRL+ALT+END}`. `{CTRL}`, `{ALT}` and `{WIN}` alone press that key; a key whose whole macro is
 * one of them becomes a sticky modifier key. `{LCTRL}`, `{RCTRL}` and `{ALTGR}` never do: terminal
 * emulators use them like any other key (right Ctrl sends the screen).
 */
object Macro {

    private val KEYS: Map<String, Int> = buildMap {
        put("TAB", KeyEvent.KEYCODE_TAB)
        put("ENTER", KeyEvent.KEYCODE_ENTER)
        put("ESC", KeyEvent.KEYCODE_ESCAPE)
        put("BS", KeyEvent.KEYCODE_DEL)
        put("BACKSPACE", KeyEvent.KEYCODE_DEL)
        put("DEL", KeyEvent.KEYCODE_FORWARD_DEL)
        put("DELETE", KeyEvent.KEYCODE_FORWARD_DEL)
        put("INS", KeyEvent.KEYCODE_INSERT)
        put("INSERT", KeyEvent.KEYCODE_INSERT)
        put("HOME", KeyEvent.KEYCODE_MOVE_HOME)
        put("END", KeyEvent.KEYCODE_MOVE_END)
        put("PGUP", KeyEvent.KEYCODE_PAGE_UP)
        put("PAGE-UP", KeyEvent.KEYCODE_PAGE_UP)
        put("PGDN", KeyEvent.KEYCODE_PAGE_DOWN)
        put("PAGE-DOWN", KeyEvent.KEYCODE_PAGE_DOWN)
        put("UP", KeyEvent.KEYCODE_DPAD_UP)
        put("DOWN", KeyEvent.KEYCODE_DPAD_DOWN)
        put("LEFT", KeyEvent.KEYCODE_DPAD_LEFT)
        put("RIGHT", KeyEvent.KEYCODE_DPAD_RIGHT)
        for (n in 1..12) put("F$n", KeyEvent.KEYCODE_F1 + n - 1)
        put("CTRL", KeyEvent.KEYCODE_CTRL_LEFT)
        put("CONTROL", KeyEvent.KEYCODE_CTRL_LEFT)
        put("ALT", KeyEvent.KEYCODE_ALT_LEFT)
        put("WIN", KeyEvent.KEYCODE_META_LEFT)
        put("META", KeyEvent.KEYCODE_META_LEFT)
        put("PRINT", KeyEvent.KEYCODE_SYSRQ)
        put("PAUSE", KeyEvent.KEYCODE_BREAK)
        put("MENU", KeyEvent.KEYCODE_MENU)
        put("SCROLL-LOCK", KeyEvent.KEYCODE_SCROLL_LOCK)
        put("NUM-LOCK", KeyEvent.KEYCODE_NUM_LOCK)
        // No digits of the number pad: without the Num Lock state of a real keyboard Android takes them for arrows.
        put("NUM-ENTER", KeyEvent.KEYCODE_NUMPAD_ENTER)
        put("NUM-PLUS", KeyEvent.KEYCODE_NUMPAD_ADD)
        put("NUM-MINUS", KeyEvent.KEYCODE_NUMPAD_SUBTRACT)
    }

    /** Ctrl and Alt by side, pressed alone: with their own meta state, as [KeyChords.events] sends them. */
    private val SIDE_KEYS: Map<String, MacroStep.Key> =
        mapOf("LCTRL" to HeldKey.CTRL, "RCTRL" to HeldKey.RIGHT_CTRL, "ALTGR" to HeldKey.ALT_GR).mapValues { (_, key) -> MacroStep.Key(key.keyCode, key.meta) }

    /** The key [step] presses alone if it is `{LCTRL}`, `{RCTRL}` or `{ALTGR}`. */
    fun sideKey(step: MacroStep.Key): HeldKey? = if (step in SIDE_KEYS.values) HeldKey.entries.first { it.keyCode == step.keyCode } else null

    /** Modifiers allowed before `+` in a key combination. */
    private val COMBO_MODIFIERS: Map<String, Int> = mapOf(
        "CTRL" to ModifierKey.CTRL.meta,
        "CONTROL" to ModifierKey.CTRL.meta,
        "ALT" to ModifierKey.ALT.meta,
        "WIN" to ModifierKey.WIN.meta,
        "META" to ModifierKey.WIN.meta,
        "SHIFT" to KeyEvent.META_SHIFT_ON,
    ) + SIDE_KEYS.mapValues { (_, key) -> key.meta }

    /**
     * Android has key codes for F13–F24 only from Android 16 on, so F13–F24 are sent as Shift + F1…F12 on
     * every Android version – the mapping 5250 terminal emulators use.
     */
    private val SHIFTED_F_KEYS: Map<String, Int> = (13..24).associate { "F$it" to KeyEvent.KEYCODE_F1 + it - 13 }

    private val TEXT: Map<String, String> = mapOf(
        "SPACE" to " ",
        "LBRACE" to "{",
        "RBRACE" to "}",
        "OPEN-BRACE" to "{",
        "CLOSE-BRACE" to "}",
    )

    private val COMMANDS: Map<String, KeyCommand> = mapOf(
        "SCAN" to KeyCommand.SCAN,
        "HIDE" to KeyCommand.HIDE,
        "SETTINGS" to KeyCommand.SETTINGS,
        "NEXT-KEYBOARD" to KeyCommand.NEXT_KEYBOARD,
        "EDIT" to KeyCommand.TEXT_EDIT,
    )

    /** Display names of keys and commands, used for key labels. */
    private val NAMES: Map<Int, String> = (1..12).associate { (KeyEvent.KEYCODE_F1 + it - 1) to "F$it" } + mapOf(
        KeyEvent.KEYCODE_TAB to "Tab",
        KeyEvent.KEYCODE_ENTER to "Enter",
        KeyEvent.KEYCODE_ESCAPE to "Esc",
        KeyEvent.KEYCODE_DEL to "⌫",
        KeyEvent.KEYCODE_FORWARD_DEL to "Del",
        KeyEvent.KEYCODE_INSERT to "Ins",
        KeyEvent.KEYCODE_MOVE_HOME to "Home",
        KeyEvent.KEYCODE_MOVE_END to "End",
        KeyEvent.KEYCODE_PAGE_UP to "PgUp",
        KeyEvent.KEYCODE_PAGE_DOWN to "PgDn",
        KeyEvent.KEYCODE_DPAD_UP to "↑",
        KeyEvent.KEYCODE_DPAD_DOWN to "↓",
        KeyEvent.KEYCODE_DPAD_LEFT to "←",
        KeyEvent.KEYCODE_DPAD_RIGHT to "→",
        KeyEvent.KEYCODE_SPACE to "Space",
        KeyEvent.KEYCODE_SYSRQ to "Print",
        KeyEvent.KEYCODE_BREAK to "Pause",
        KeyEvent.KEYCODE_MENU to "Menu",
        KeyEvent.KEYCODE_SCROLL_LOCK to "ScrLk",
        KeyEvent.KEYCODE_NUM_LOCK to "NumLk",
        KeyEvent.KEYCODE_NUMPAD_ENTER to "Num Enter",
        KeyEvent.KEYCODE_NUMPAD_ADD to "Num +",
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT to "Num −",
    ) + HeldKey.entries.associate { it.keyCode to it.label } +
        ('A'..'Z').associate { (KeyEvent.KEYCODE_A + (it - 'A')) to it.toString() } +
        ('0'..'9').associate { (KeyEvent.KEYCODE_0 + (it - '0')) to it.toString() }

    /** A `{…}` token as it is written, and where it starts. */
    private class Token(val original: String, val start: Int) {
        val name = original.substring(1, original.length - 1).trim().uppercase()

        /** [detail] and the token itself only for the editor, see [MacroException]. */
        fun error(problem: String, detail: String = problem, hint: String = "") = MacroException(
            "$detail $original$hint",
            (if (TOKEN_NAME.matches(original)) "$problem $original" else "$problem at character ${start + 1}") + hint,
        )
    }

    /** What may be quoted in logs: `{TABB}`, `{CTRL+ALT+X}`, `{TOGGLE:torch}` – not `{Secret 1}`. */
    private val TOKEN_NAME = Regex("\\{([A-Z][A-Z0-9+:-]{0,23}|TOGGLE:[a-z]{1,16})\\}")

    /** What is wrong with [macro] in words that may be logged and stored ([MacroException.brief]); `null` = valid. */
    fun problem(macro: String): String? = try {
        parse(macro)
        null
    } catch (e: MacroException) {
        e.brief
    }

    /** Parses [macro]; throws [MacroException] for the first invalid token. */
    fun parse(macro: String): List<MacroStep> {
        val steps = mutableListOf<MacroStep>()
        val text = StringBuilder()
        fun flush() {
            if (text.isNotEmpty()) {
                steps += MacroStep.Text(text.toString())
                text.clear()
            }
        }
        var i = 0
        while (i < macro.length) {
            val c = macro[i]
            if (c != '{') {
                text.append(c)
                i++
                continue
            }
            val end = macro.indexOf('}', i + 1)
            if (end < 0) throw MacroException("missing } after \"${macro.substring(i)}\"", "missing } at character ${i + 1}")
            val written = Token(macro.substring(i, end + 1), i)
            val token = written.name
            when {
                token in TEXT -> text.append(TEXT.getValue(token))
                token.startsWith("U+") || token.startsWith("HEX:") -> text.appendCodePoint(codePoint(written))
                else -> {
                    flush()
                    steps += when {
                        token in KEYS -> MacroStep.Key(KEYS.getValue(token))
                        token in SIDE_KEYS -> SIDE_KEYS.getValue(token)
                        token in SHIFTED_F_KEYS -> MacroStep.Key(SHIFTED_F_KEYS.getValue(token), KeyEvent.META_SHIFT_ON)
                        token in COMMANDS -> MacroStep.Command(COMMANDS.getValue(token))
                        '+' in token -> combo(written)
                        token.startsWith("SHOW:") && token.length > 5 ->
                            MacroStep.ShowTab(macro.substring(i + 1, end).trim().substringAfter(':').trim())
                        token.startsWith("TOGGLE:") -> MacroStep.Toggle(
                            QuickToggle.byKey(token.substringAfter(':'))
                                ?: throw written.error("unknown quick toggle", hint = " (${QuickToggle.entries.joinToString { it.key }})"),
                        )
                        else -> throw written.error("unknown token")
                    }
                }
            }
            i = end + 1
        }
        flush()
        return steps
    }

    fun isValid(macro: String): Boolean = runCatching { parse(macro) }.isSuccess

    /**
     * True when text is typed after step [index]. A key reaches the app later than text from the
     * keyboard: "Line 1{ENTER}Line 2" arrived as "Line 1Line 2⏎" on the HC20 (Android 15) in a
     * multi-line field, so such an Enter is typed as a line break instead (see KeyboardService.runMacro).
     */
    fun textFollows(steps: List<MacroStep>, index: Int): Boolean =
        steps.subList((index + 1).coerceAtMost(steps.size), steps.size).any { it is MacroStep.Text }

    /** Short label for a key that runs [steps]: its text, otherwise the name of the first key or command. */
    fun label(steps: List<MacroStep>): String {
        val text = steps.filterIsInstance<MacroStep.Text>().joinToString("") { it.text }.trim()
        if (text.isNotEmpty()) return text
        return when (val first = steps.firstOrNull()) {
            is MacroStep.Key -> keyName(first)
            is MacroStep.Command -> if (first.command == KeyCommand.TEXT_EDIT) "Edit" else first.command.name.lowercase().replaceFirstChar { it.uppercase() }.replace('_', ' ')
            is MacroStep.ShowTab -> first.tab.uppercase()
            is MacroStep.Toggle -> first.toggle.key.replaceFirstChar { it.uppercase() }
            is MacroStep.Text -> first.text
            null -> ""
        }
    }

    /** Icon for single-step macros that have one ({TAB}, {ENTER}, {SCAN} …). */
    fun icon(steps: List<MacroStep>): KeyIcon? {
        val step = steps.singleOrNull() ?: return null
        return when (step) {
            is MacroStep.Key -> if (step.meta != 0) null else when (step.keyCode) {
                KeyEvent.KEYCODE_TAB -> KeyIcon.TAB
                KeyEvent.KEYCODE_ENTER -> KeyIcon.ENTER
                KeyEvent.KEYCODE_DEL -> KeyIcon.BACKSPACE
                KeyEvent.KEYCODE_DPAD_LEFT -> KeyIcon.LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> KeyIcon.RIGHT
                KeyEvent.KEYCODE_DPAD_UP -> KeyIcon.UP
                KeyEvent.KEYCODE_DPAD_DOWN -> KeyIcon.DOWN
                else -> null
            }
            is MacroStep.Command -> when (step.command) {
                KeyCommand.SCAN -> KeyIcon.SCAN
                KeyCommand.HIDE -> KeyIcon.HIDE
                KeyCommand.SETTINGS -> KeyIcon.SETTINGS
                KeyCommand.NEXT_KEYBOARD -> null
                KeyCommand.TEXT_EDIT -> KeyIcon.TEXT_EDIT
            }
            // The generated label ("Glove") is English; the tile icon reads in every language.
            is MacroStep.Toggle -> when (step.toggle) {
                QuickToggle.GLOVE -> KeyIcon.GLOVE
                QuickToggle.CONTRAST -> KeyIcon.CONTRAST
                QuickToggle.SCANNER -> KeyIcon.SCANNER_TOGGLE
                QuickToggle.SOUND -> KeyIcon.SOUND
            }
            else -> null
        }
    }

    /** "Ctrl+Alt+End", "AltGr+Q", "F13", "Tab" … */
    fun keyName(step: MacroStep.Key): String {
        // Not "Ctrl": that is the sticky key of {CTRL}.
        if (sideKey(step) == HeldKey.CTRL) return "L Ctrl"
        functionKeyName(step)?.let { name ->
            val others = step.meta and KeyEvent.META_SHIFT_ON.inv()
            return (HeldKey.of(others).map { it.label } + name).joinToString("+")
        }
        val modifiers = HeldKey.of(step.meta).filter { it.keyCode != step.keyCode }.map { it.label } +
            listOfNotNull("Shift".takeIf { step.meta and KeyEvent.META_SHIFT_ON != 0 })
        return (modifiers + (NAMES[step.keyCode] ?: "Key ${step.keyCode}")).joinToString("+")
    }

    /** `CTRL+ALT+DEL`: modifiers, then one key (a name such as `F4`, or a letter, digit or `SPACE`). */
    private fun combo(token: Token): MacroStep.Key {
        val parts = token.name.split('+').map { it.trim() }
        if (parts.any { it.isEmpty() }) throw token.error("invalid key combination")
        var meta = 0
        for (part in parts.dropLast(1)) {
            meta = meta or (COMBO_MODIFIERS[part] ?: throw token.error("unknown modifier in", "unknown modifier $part in"))
        }
        val last = parts.last()
        val key = when {
            last in KEYS -> MacroStep.Key(KEYS.getValue(last))
            last in SIDE_KEYS -> SIDE_KEYS.getValue(last)
            last in SHIFTED_F_KEYS -> MacroStep.Key(SHIFTED_F_KEYS.getValue(last), KeyEvent.META_SHIFT_ON)
            last == "SPACE" -> MacroStep.Key(KeyEvent.KEYCODE_SPACE)
            last.length == 1 && (last[0] in 'A'..'Z' || last[0] in '0'..'9') -> KeyChords.keyFor(last[0].lowercaseChar())!!
            else -> throw token.error("unknown key in", "unknown key $last in")
        }
        return MacroStep.Key(key.keyCode, key.meta or meta)
    }

    /** "F1"–"F24" for function keys (with Shift: F13–F24). */
    fun functionKeyName(step: MacroStep.Key): String? {
        val n = step.keyCode - KeyEvent.KEYCODE_F1 + 1
        if (n !in 1..12) return null
        return if (step.meta and KeyEvent.META_SHIFT_ON != 0) "F${n + 12}" else "F$n"
    }

    private fun codePoint(token: Token): Int {
        val hex = token.name.substringAfter(if (token.name.startsWith("U+")) "U+" else "HEX:")
        val value = hex.toIntOrNull(16)
        if (value == null || value !in 1..0x10FFFF || value in 0xD800..0xDFFF) throw token.error("invalid code point")
        return value
    }
}
