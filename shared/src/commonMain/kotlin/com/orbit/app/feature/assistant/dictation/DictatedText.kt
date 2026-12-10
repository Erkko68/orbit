package com.orbit.app.feature.assistant.dictation

/**
 * The words of a field that can be typed or dictated (#73): what is heard goes after what was written when the
 * dictation began, or last edited by hand. The ViewModel that owns the field keeps its text in its state and asks this
 * what it becomes.
 */
class DictatedText {
    /** What was written when the current dictation began, or last edited by hand: what is heard goes after it. */
    private var before = ""

    /** Everything the current dictation has heard. The recogniser sends it all again with each new word. */
    private var heard = ""

    /** How many of the [heard] words were there at the last edit by hand: they are written, or deleted, already. */
    private var taken = 0

    /** The user typed or deleted, leaving [text]: while dictating, only what is heard after this goes after it. */
    fun typed(text: String) {
        before = text.trimEnd()
        taken = words(heard).size
    }

    /** A dictation began with [text] in the field. */
    fun start(text: String) {
        before = text.trimEnd()
        heard = ""
        taken = 0
    }

    /** The field's text once the recogniser has [heard] this much since the dictation began. */
    fun heard(heard: String): String {
        this.heard = heard
        val new = words(heard).drop(taken).joinToString(" ")
        return listOf(before, new).filter(String::isNotBlank).joinToString(" ")
    }

    private fun words(text: String) = text.split(' ').filter(String::isNotBlank)
}
