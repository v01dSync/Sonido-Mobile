package com.sonido.mobile.data

import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricWord
import uniffi.sonido_core.TrackInfo
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class CodeLang(val label: String, val ext: String, val displayLabel: String) {
    PYTHON("Python", "py", "Python (.py)"),
    TYPESCRIPT("TypeScript", "ts", "TypeScript (.ts)"),
    RUST("Rust", "rs", "Rust (.rs)");

    fun next(): CodeLang {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }
}

enum class CodeIdeMode(val label: String) {
    AUTO_FLIP("Auto Flip"),
    LIGHT("Light IDE"),
    DARK("Dark IDE");

    fun next(): CodeIdeMode {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }
}

enum class CodeTokenKind {
    KW, KW_ITALIC, FN, DECORATOR, VAR, TYPE, STR, PUNCT, COMMENT, ERROR_TARGET
}

data class CodeToken(
    val text: String,
    val kind: CodeTokenKind,
    val startMs: Long,
    val endMs: Long,
    val charStart: Int,
    val charEnd: Int
)

data class CodeLine(
    val lineNo: Int,
    val indent: Int,
    val tokens: List<CodeToken>,
    val totalChars: Int,
    val startMs: Long,
    val endMs: Long,
    val diagnostic: String?,
    val isComment: Boolean,
    val isSectionStart: Boolean
)

data class CodeIdeDocument(
    val fileName: String,
    val lang: CodeLang,
    val lines: List<CodeLine>,
    val darkFlipLineIdx: Int
)

private data class DraftToken(
    val text: String,
    val kind: CodeTokenKind,
    val startMs: Long,
    val endMs: Long
)

object CodeLyricsBuilder {

    private val stripEndRegex = Regex("[,!?;:.\"“”]+$")
    private val nonAlnumRegex = Regex("[^a-z0-9]+")
    private val parensRegex = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")
    private val negRegex = Regex("(don't|dont|not)\\s+(need|want|care|know|see)")
    private val missRegex = Regex("\\b(miss you|miss u|missin|missing|alone|all alone|empty|nobody)\\b")
    private val hurtRegex = Regex("\\b(broken|hurt|bleach|cry|pain|fade|lying|lie|apart|bleed)\\b")
    private val errRegex = Regex("\\b(hard to|can't|cant|never|stop|leave|lost)\\b")
    private val adlibRegex = Regex("^(and\\s+)?(oh+|ooh+|ah+|uh+|hmm+|yeah+|yea+|no+|la+|na+|mmm+|hey+|woah+|whoa+)(\\s+(oh+|no+|yeah+|ooh+|ah+))*$")

    private fun toIdent(raw: String, camel: Boolean = false): String {
        val cleaned = raw.lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(nonAlnumRegex, "_")
            .trim('_')
            .ifEmpty { "sonido" }
        val safe = if (cleaned.firstOrNull()?.isDigit() == true) "_$cleaned" else cleaned
        if (!camel) return safe
        return safe.split('_').mapIndexed { idx, part ->
            if (idx == 0 || part.isEmpty()) part
            else part.replaceFirstChar { it.uppercaseChar() }
        }.joinToString("")
    }

    private fun stripPunct(raw: String): String = raw.replace(stripEndRegex, "").trim()

    private fun hasNonLatin(text: String): Boolean {
        for (ch in text) {
            val code = ch.code
            if (code in 0x0900..0x097F || // Devanagari
                code in 0x3040..0x30FF || // Hiragana / Katakana
                code in 0x4E00..0x9FFF || // CJK
                code in 0xAC00..0xD7AF || // Hangul
                code in 0x0600..0x06FF || // Arabic
                code in 0x0400..0x04FF    // Cyrillic
            ) {
                return true
            }
        }
        return false
    }

    private fun splitWordsOrSynth(line: LyricLine, romanizeEnabled: Boolean): List<LyricWord> {
        val romText = line.romanized?.trim()?.takeIf { it.isNotEmpty() }
        val useRom = romanizeEnabled && (romText != null || line.words.any { !it.romanized.isNullOrBlank() })

        if (useRom) {
            val romWords = line.words.mapNotNull { w ->
                val txt = w.romanized?.trim()?.takeIf { it.isNotEmpty() }
                    ?: w.text.trim().takeIf { it.isNotEmpty() && !hasNonLatin(it) }
                txt?.let {
                    LyricWord(
                        text = it,
                        romanized = null,
                        startMs = w.startMs,
                        endMs = w.endMs
                    )
                }
            }
            if (romWords.isNotEmpty()) return romWords
            if (romText != null) {
                return synthesizeWordsFromText(romText, line.startMs.toLong(), line.endMs.toLong())
            }
        }

        if (line.words.isNotEmpty()) {
            return line.words.filter { it.text.isNotBlank() }
        }
        return synthesizeWordsFromText(line.text, line.startMs.toLong(), line.endMs.toLong())
    }

    private fun synthesizeWordsFromText(rawText: String, start: Long, end: Long): List<LyricWord> {
        val parts = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        val totalDur = max(300L, end - start)
        val totalChars = max(1, parts.sumOf { it.length })
        var cur = start
        return parts.mapIndexed { idx, wordText ->
            val slice = (totalDur * wordText.length) / totalChars
            val wordEnd = if (idx == parts.lastIndex) max(cur + 60L, end) else cur + max(60L, slice)
            val w = LyricWord(
                text = wordText,
                romanized = null,
                startMs = cur.toULong(),
                endMs = wordEnd.toULong()
            )
            cur = wordEnd
            w
        }
    }

    private fun detectDiagnostic(text: String, idx: Int, lang: CodeLang): String? {
        val lower = text.lowercase()
        return when {
            negRegex.containsMatchIn(lower) -> when (lang) {
                CodeLang.RUST -> "panic!(\"assertion failed: false\")"
                CodeLang.TYPESCRIPT -> "AssertionError: false"
                CodeLang.PYTHON -> "AssertionError: False"
            }
            missRegex.containsMatchIn(lower) -> when (lang) {
                CodeLang.RUST -> "Err(NotFound(\"you\"))"
                else -> "ReferenceError: you is undefined"
            }
            hurtRegex.containsMatchIn(lower) -> when (lang) {
                CodeLang.RUST -> "warning: heart_overflow"
                else -> "RuntimeWarning: heart_overflow"
            }
            errRegex.containsMatchIn(lower) && idx % 2 == 1 -> when (lang) {
                CodeLang.TYPESCRIPT -> "TypeError: invalid state"
                else -> "ValueError: state_mismatch"
            }
            else -> null
        }
    }

    private fun isAdlibComment(text: String, words: List<LyricWord>, gapBefore: Long): Boolean {
        val cleaned = text.lowercase().replace(Regex("[^a-z0-9\\s]"), "").trim()
        if (cleaned.isEmpty()) return true
        if (adlibRegex.matches(cleaned)) return true
        return words.size <= 2 && cleaned.length <= 10 && gapBefore > 1800L
    }

    private fun finalizeTokens(drafts: List<DraftToken>): Pair<List<CodeToken>, Int> {
        var offset = 0
        val out = ArrayList<CodeToken>(drafts.size)
        for (d in drafts) {
            if (d.text.isEmpty()) continue
            out.add(
                CodeToken(
                    text = d.text,
                    kind = d.kind,
                    startMs = d.startMs,
                    endMs = max(d.startMs + 40L, d.endMs),
                    charStart = offset,
                    charEnd = offset + d.text.length
                )
            )
            offset += d.text.length
        }
        return out to offset
    }

    private fun pushQuotedWords(
        out: MutableList<DraftToken>,
        words: List<LyricWord>,
        quoteChar: String = "\""
    ) {
        if (words.isEmpty()) return
        val firstStart = words.first().startMs.toLong()
        out.add(DraftToken(quoteChar, CodeTokenKind.STR, firstStart, firstStart))
        words.forEachIndexed { idx, w ->
            val clean = w.text.trim().replace(Regex("[,;]+$"), "")
            if (clean.isNotEmpty()) {
                val trail = if (idx < words.lastIndex) " " else ""
                out.add(DraftToken("$clean$trail", CodeTokenKind.STR, w.startMs.toLong(), w.endMs.toLong()))
            }
        }
        val lastEnd = words.last().endMs.toLong()
        out.add(DraftToken(quoteChar, CodeTokenKind.STR, lastEnd, lastEnd))
    }

    private fun pushArrayWords(out: MutableList<DraftToken>, words: List<LyricWord>) {
        if (words.isEmpty()) return
        out.add(DraftToken("[", CodeTokenKind.PUNCT, words.first().startMs.toLong(), words.first().startMs.toLong()))
        words.forEachIndexed { idx, w ->
            val clean = stripPunct(w.text)
            if (clean.isNotEmpty()) {
                val ws = w.startMs.toLong()
                val we = w.endMs.toLong()
                out.add(DraftToken("\"$clean\"", CodeTokenKind.STR, ws, we))
                if (idx < words.lastIndex) {
                    out.add(DraftToken(", ", CodeTokenKind.PUNCT, we, we))
                }
            }
        }
        val lastEnd = words.last().endMs.toLong()
        out.add(DraftToken("]", CodeTokenKind.PUNCT, lastEnd, lastEnd))
    }

    private fun buildRichCodeLine(
        drafts: MutableList<DraftToken>,
        words: List<LyricWord>,
        lineIdx: Int,
        lineEnd: Long,
        lang: CodeLang,
        hasNegError: Boolean
    ) {
        val w0 = words[0]
        val ws0 = w0.startMs.toLong()
        val we0 = w0.endMs.toLong()
        val firstClean = stripPunct(w0.text).lowercase()
        val isCamel = lang == CodeLang.TYPESCRIPT
        val semi = if (lang == CodeLang.PYTHON) "" else ";"

        // 1-word punchy call: shine()
        if (words.size == 1) {
            val fn = toIdent(w0.text, camel = isCamel)
            if (lang == CodeLang.RUST) {
                drafts.add(DraftToken("println!(", CodeTokenKind.FN, ws0, ws0))
                pushQuotedWords(drafts, words)
                drafts.add(DraftToken(");", CodeTokenKind.PUNCT, lineEnd, lineEnd))
            } else {
                drafts.add(DraftToken(fn, CodeTokenKind.FN, ws0, we0))
                drafts.add(DraftToken("()$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
            }
            return
        }

        // Negation error pattern: i.dont_need("no light to see you"); with red wavy underline!
        if (hasNegError && words.size >= 4) {
            val negIdx = words.indexOfFirst {
                val lw = stripPunct(it.text).lowercase()
                lw in listOf("don't", "dont", "not", "can't", "cant")
            }
            if (negIdx in 0..2) {
                val obj = if (negIdx > 0) toIdent(words[0].text, camel = isCamel) else "self"
                val objEnd = if (negIdx > 0) words[0].endMs.toLong() else ws0
                val pairCount = if (negIdx + 1 < words.lastIndex) 2 else 1
                val methodWords = words.subList(negIdx, min(words.size, negIdx + pairCount))
                val methodIdent = toIdent(methodWords.joinToString(" ") { it.text }, camel = isCamel)
                val rest = words.drop(negIdx + pairCount)

                drafts.add(DraftToken(obj, CodeTokenKind.VAR, ws0, objEnd))
                drafts.add(DraftToken(".", CodeTokenKind.PUNCT, methodWords.first().startMs.toLong(), methodWords.first().startMs.toLong()))
                drafts.add(
                    DraftToken(
                        methodIdent,
                        CodeTokenKind.ERROR_TARGET,
                        methodWords.first().startMs.toLong(),
                        methodWords.last().endMs.toLong()
                    )
                )
                drafts.add(DraftToken("(", CodeTokenKind.PUNCT, methodWords.last().endMs.toLong(), methodWords.last().endMs.toLong()))
                if (rest.isNotEmpty()) {
                    pushQuotedWords(drafts, rest)
                }
                drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                return
            }
        }

        // Conditional: if / when
        if (firstClean in listOf("if", "when", "whenever") && words.size >= 3) {
            val kw = if (lang == CodeLang.PYTHON) "if " else "if ("
            drafts.add(DraftToken(kw, CodeTokenKind.KW, ws0, we0))
            val condWords = words.drop(1).take(3)
            val condIdent = toIdent(condWords.joinToString(" ") { it.text }, camel = isCamel)
            drafts.add(DraftToken(condIdent, CodeTokenKind.VAR, condWords.first().startMs.toLong(), condWords.last().endMs.toLong()))
            val rest = words.drop(1 + condWords.size)
            if (rest.isNotEmpty()) {
                drafts.add(DraftToken("(", CodeTokenKind.PUNCT, rest.first().startMs.toLong(), rest.first().startMs.toLong()))
                pushQuotedWords(drafts, rest)
                drafts.add(DraftToken(")", CodeTokenKind.PUNCT, rest.last().endMs.toLong(), rest.last().endMs.toLong()))
            }
            drafts.add(
                DraftToken(
                    text = if (lang == CodeLang.PYTHON) ":" else ") {",
                    kind = CodeTokenKind.PUNCT,
                    startMs = lineEnd,
                    endMs = lineEnd
                )
            )
            return
        }

        // Varied cinematic code patterns matched to the reference video
        when (lineIdx % 9) {
            0 -> {
                // Array literal: it = ["just", "two", "lovers"]
                val lhs = toIdent(w0.text, camel = isCamel)
                if (lang == CodeLang.TYPESCRIPT) drafts.add(DraftToken("const ", CodeTokenKind.KW, ws0, ws0))
                if (lang == CodeLang.RUST) drafts.add(DraftToken("let ", CodeTokenKind.KW, ws0, ws0))
                drafts.add(DraftToken(lhs, CodeTokenKind.VAR, ws0, we0))
                drafts.add(DraftToken(" = ", CodeTokenKind.PUNCT, we0, we0))
                if (lang == CodeLang.RUST) drafts.add(DraftToken("vec!", CodeTokenKind.DECORATOR, we0, we0))
                pushArrayWords(drafts, words.drop(1).take(4))
                if (semi.isNotEmpty()) drafts.add(DraftToken(semi, CodeTokenKind.PUNCT, lineEnd, lineEnd))
            }
            1 -> {
                // Lambda / arrow / closure: sittin = lambda you: "..."
                val lhs = toIdent(w0.text, camel = isCamel)
                when (lang) {
                    CodeLang.PYTHON -> {
                        drafts.add(DraftToken(lhs, CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(" = ", CodeTokenKind.PUNCT, we0, we0))
                        drafts.add(DraftToken("lambda", CodeTokenKind.KW_ITALIC, we0, we0))
                        drafts.add(DraftToken(" you", CodeTokenKind.VAR, we0, we0))
                        drafts.add(DraftToken(": ", CodeTokenKind.PUNCT, we0, we0))
                        pushQuotedWords(drafts, words.drop(1))
                    }
                    CodeLang.TYPESCRIPT -> {
                        drafts.add(DraftToken("const ", CodeTokenKind.KW, ws0, ws0))
                        drafts.add(DraftToken(lhs, CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(" = (you) => ", CodeTokenKind.PUNCT, we0, we0))
                        pushQuotedWords(drafts, words.drop(1))
                        drafts.add(DraftToken(";", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    CodeLang.RUST -> {
                        drafts.add(DraftToken("let ", CodeTokenKind.KW, ws0, ws0))
                        drafts.add(DraftToken(lhs, CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(" = |you| ", CodeTokenKind.PUNCT, we0, we0))
                        pushQuotedWords(drafts, words.drop(1))
                        drafts.add(DraftToken(";", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                }
            }
            2 -> {
                // await fn("...")
                val fnWords = words.take(min(2, max(1, words.size - 1)))
                val fnName = toIdent(fnWords.joinToString(" ") { it.text }, camel = isCamel)
                val rest = words.drop(fnWords.size)
                when (lang) {
                    CodeLang.RUST -> {
                        drafts.add(DraftToken(fnName, CodeTokenKind.FN, fnWords.first().startMs.toLong(), fnWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, fnWords.last().endMs.toLong(), fnWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, rest)
                        drafts.add(DraftToken(").", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                        drafts.add(DraftToken("await", CodeTokenKind.KW, lineEnd, lineEnd))
                        drafts.add(DraftToken(";", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    else -> {
                        drafts.add(DraftToken("await ", CodeTokenKind.KW, ws0, ws0))
                        drafts.add(DraftToken(fnName, CodeTokenKind.FN, fnWords.first().startMs.toLong(), fnWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, fnWords.last().endMs.toLong(), fnWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, rest)
                        drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                }
            }
            3 -> {
                // Method chain: missed.call().from("my mother")
                if (words.size >= 4) {
                    val obj = toIdent(words[0].text, camel = isCamel)
                    val m1 = toIdent(words[1].text, camel = isCamel)
                    val m2 = toIdent(words[2].text, camel = isCamel)
                    drafts.add(DraftToken(obj, CodeTokenKind.VAR, ws0, we0))
                    drafts.add(DraftToken(".", CodeTokenKind.PUNCT, we0, we0))
                    drafts.add(DraftToken(m1, CodeTokenKind.FN, words[1].startMs.toLong(), words[1].endMs.toLong()))
                    drafts.add(DraftToken("().", CodeTokenKind.PUNCT, words[1].endMs.toLong(), words[1].endMs.toLong()))
                    drafts.add(DraftToken(m2, CodeTokenKind.FN, words[2].startMs.toLong(), words[2].endMs.toLong()))
                    drafts.add(DraftToken("(", CodeTokenKind.PUNCT, words[2].endMs.toLong(), words[2].endMs.toLong()))
                    pushQuotedWords(drafts, words.drop(3))
                    drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                } else {
                    val obj = toIdent(words[0].text, camel = isCamel)
                    val m1 = toIdent(words[1].text, camel = isCamel)
                    drafts.add(DraftToken(obj, CodeTokenKind.VAR, ws0, we0))
                    drafts.add(DraftToken(".", CodeTokenKind.PUNCT, we0, we0))
                    drafts.add(DraftToken(m1, CodeTokenKind.FN, words[1].startMs.toLong(), words[1].endMs.toLong()))
                    drafts.add(DraftToken("(", CodeTokenKind.PUNCT, words[1].endMs.toLong(), words[1].endMs.toLong()))
                    pushQuotedWords(drafts, words.drop(2))
                    drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                }
            }
            4 -> {
                // print / console.log / println!
                val logFn = when (lang) {
                    CodeLang.PYTHON -> "print"
                    CodeLang.TYPESCRIPT -> "console.log"
                    CodeLang.RUST -> "println!"
                }
                drafts.add(DraftToken(logFn, CodeTokenKind.FN, ws0, ws0))
                drafts.add(DraftToken("(", CodeTokenKind.PUNCT, ws0, ws0))
                pushQuotedWords(drafts, words)
                drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
            }
            5 -> {
                // Chained property call: got.no_alibi().i("was all alone")
                if (words.size >= 4) {
                    val obj = toIdent(words[0].text, camel = isCamel)
                    val mid = toIdent("${words[1].text} ${words[2].text}", camel = isCamel)
                    val rest = words.drop(3)
                    drafts.add(DraftToken(obj, CodeTokenKind.VAR, ws0, we0))
                    drafts.add(DraftToken(".", CodeTokenKind.PUNCT, we0, we0))
                    drafts.add(DraftToken(mid, CodeTokenKind.FN, words[1].startMs.toLong(), words[2].endMs.toLong()))
                    drafts.add(DraftToken("(", CodeTokenKind.PUNCT, words[2].endMs.toLong(), words[2].endMs.toLong()))
                    pushQuotedWords(drafts, rest)
                    drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                } else {
                    val fn = toIdent(words[0].text, camel = isCamel)
                    drafts.add(DraftToken(fn, CodeTokenKind.FN, ws0, we0))
                    drafts.add(DraftToken("(", CodeTokenKind.PUNCT, we0, we0))
                    pushQuotedWords(drafts, words.drop(1))
                    drafts.add(DraftToken(")$semi", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                }
            }
            6 -> {
                // Context block: with the_love_of("my life"):
                val ctxWords = words.drop(1).take(min(3, max(1, words.size - 2)))
                val rest = words.drop(1 + ctxWords.size)
                when (lang) {
                    CodeLang.PYTHON -> {
                        drafts.add(DraftToken("with ", CodeTokenKind.KW, ws0, we0))
                        val ctxIdent = toIdent(ctxWords.joinToString(" ") { it.text }, camel = false)
                        drafts.add(DraftToken(ctxIdent, CodeTokenKind.FN, ctxWords.first().startMs.toLong(), ctxWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, ctxWords.last().endMs.toLong(), ctxWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, if (rest.isNotEmpty()) rest else ctxWords)
                        drafts.add(DraftToken("):", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    CodeLang.RUST -> {
                        drafts.add(DraftToken("let ", CodeTokenKind.KW, ws0, ws0))
                        drafts.add(DraftToken(toIdent(words[0].text), CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(" = [you] ", CodeTokenKind.PUNCT, we0, we0))
                        pushQuotedWords(drafts, words.drop(1))
                        drafts.add(DraftToken(";", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    CodeLang.TYPESCRIPT -> {
                        drafts.add(DraftToken("using ", CodeTokenKind.KW, ws0, we0))
                        val ctxIdent = toIdent(ctxWords.joinToString(" ") { it.text }, camel = true)
                        drafts.add(DraftToken(ctxIdent, CodeTokenKind.FN, ctxWords.first().startMs.toLong(), ctxWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, ctxWords.last().endMs.toLong(), ctxWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, if (rest.isNotEmpty()) rest else ctxWords)
                        drafts.add(DraftToken(");", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                }
            }
            7 -> {
                // Decorator / macro: @shes_got("glitter for skin") / assert!(...)
                val decWords = words.take(min(2, max(1, words.size - 1)))
                val decIdent = toIdent(decWords.joinToString(" ") { it.text }, camel = isCamel)
                val rest = words.drop(decWords.size)
                when (lang) {
                    CodeLang.PYTHON -> {
                        drafts.add(DraftToken("@$decIdent", CodeTokenKind.DECORATOR, decWords.first().startMs.toLong(), decWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, decWords.last().endMs.toLong(), decWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, rest)
                        drafts.add(DraftToken(")", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    CodeLang.RUST -> {
                        drafts.add(DraftToken("assert!", CodeTokenKind.DECORATOR, ws0, ws0))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, ws0, ws0))
                        drafts.add(DraftToken(toIdent(words[0].text), CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(" == ", CodeTokenKind.PUNCT, we0, we0))
                        pushQuotedWords(drafts, words.drop(1))
                        drafts.add(DraftToken(");", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                    CodeLang.TYPESCRIPT -> {
                        drafts.add(DraftToken("@$decIdent", CodeTokenKind.DECORATOR, decWords.first().startMs.toLong(), decWords.last().endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, decWords.last().endMs.toLong(), decWords.last().endMs.toLong()))
                        pushQuotedWords(drafts, rest)
                        drafts.add(DraftToken(");", CodeTokenKind.PUNCT, lineEnd, lineEnd))
                    }
                }
            }
            else -> {
                // Clean string assignment: it = "your ..."
                val lhs = toIdent(w0.text, camel = isCamel)
                if (lang == CodeLang.TYPESCRIPT) drafts.add(DraftToken("const ", CodeTokenKind.KW, ws0, ws0))
                if (lang == CodeLang.RUST) drafts.add(DraftToken("let ", CodeTokenKind.KW, ws0, ws0))
                drafts.add(DraftToken(lhs, CodeTokenKind.VAR, ws0, we0))
                drafts.add(DraftToken(" = ", CodeTokenKind.PUNCT, we0, we0))
                pushQuotedWords(drafts, words.drop(1))
                if (semi.isNotEmpty()) drafts.add(DraftToken(semi, CodeTokenKind.PUNCT, lineEnd, lineEnd))
            }
        }
    }

    fun buildDocument(
        track: TrackInfo?,
        lyricsLines: List<LyricLine>,
        lang: CodeLang = CodeLang.PYTHON,
        romanizeEnabled: Boolean = false
    ): CodeIdeDocument {
        val rawTitle = (track?.title ?: "sonido_track").trim()
        val slug = rawTitle.replace(parensRegex, "").lowercase()
            .replace(nonAlnumRegex, "_").trim('_').ifEmpty { "listen_now" }
        val camelFn = toIdent(slug, camel = true)
        val fileName = "$slug.${lang.ext}"

        val lines = ArrayList<CodeLine>(lyricsLines.size + 2)

        val headerDrafts = when (lang) {
            CodeLang.TYPESCRIPT -> listOf(
                DraftToken("export async function ", CodeTokenKind.KW, 0, 0),
                DraftToken(camelFn, CodeTokenKind.FN, 0, 0),
                DraftToken("(", CodeTokenKind.PUNCT, 0, 0),
                DraftToken("you", CodeTokenKind.VAR, 0, 0),
                DraftToken(": ", CodeTokenKind.PUNCT, 0, 0),
                DraftToken("Heart", CodeTokenKind.TYPE, 0, 0),
                DraftToken(") {", CodeTokenKind.PUNCT, 0, 0)
            )
            CodeLang.RUST -> listOf(
                DraftToken("pub async fn ", CodeTokenKind.KW, 0, 0),
                DraftToken(slug, CodeTokenKind.FN, 0, 0),
                DraftToken("(", CodeTokenKind.PUNCT, 0, 0),
                DraftToken("you", CodeTokenKind.VAR, 0, 0),
                DraftToken(": ", CodeTokenKind.PUNCT, 0, 0),
                DraftToken("&Heart", CodeTokenKind.TYPE, 0, 0),
                DraftToken(") {", CodeTokenKind.PUNCT, 0, 0)
            )
            CodeLang.PYTHON -> listOf(
                DraftToken("async def ", CodeTokenKind.KW, 0, 0),
                DraftToken(slug, CodeTokenKind.FN, 0, 0),
                DraftToken("(", CodeTokenKind.PUNCT, 0, 0),
                DraftToken("you", CodeTokenKind.VAR, 0, 0),
                DraftToken("):", CodeTokenKind.PUNCT, 0, 0)
            )
        }
        val (hTokens, hChars) = finalizeTokens(headerDrafts)
        lines.add(
            CodeLine(
                lineNo = 1,
                indent = 0,
                tokens = hTokens,
                totalChars = hChars,
                startMs = 0L,
                endMs = 0L,
                diagnostic = null,
                isComment = false,
                isSectionStart = true
            )
        )

        var prevEnd = 0L
        var darkFlipIdx = max(5, min(11, lyricsLines.size / 2))
        var foundFlip = false
        var codeLineCounter = 0

        lyricsLines.forEachIndexed { idx, line ->
            val words = splitWordsOrSynth(line, romanizeEnabled)
            if (words.isEmpty()) return@forEachIndexed
            val lineStart = line.startMs.toLong()
            val lineEnd = max(lineStart + 240L, line.endMs.toLong())
            val gap = lineStart - prevEnd
            prevEnd = lineEnd

            val textForMatch = words.joinToString(" ") { it.text }
            val hasNegError = negRegex.containsMatchIn(textForMatch.lowercase())

            if (!foundFlip && idx >= 4 && (gap > 1400L || hasNegError)) {
                darkFlipIdx = lines.size
                foundFlip = true
            }

            val drafts = ArrayList<DraftToken>()
            val isComment = isAdlibComment(textForMatch, words, gap)
            val diagnostic = detectDiagnostic(textForMatch, idx, lang)

            if (isComment) {
                val prefix = if (lang == CodeLang.PYTHON) "# " else "// "
                drafts.add(DraftToken(prefix, CodeTokenKind.COMMENT, lineStart, lineStart))
                words.forEachIndexed { wi, w ->
                    val trail = if (wi < words.lastIndex) " " else ""
                    drafts.add(DraftToken("${w.text.trim()}$trail", CodeTokenKind.COMMENT, w.startMs.toLong(), w.endMs.toLong()))
                }
            } else {
                buildRichCodeLine(
                    drafts = drafts,
                    words = words,
                    lineIdx = codeLineCounter++,
                    lineEnd = lineEnd,
                    lang = lang,
                    hasNegError = hasNegError
                )
            }

            val (tokens, totalChars) = finalizeTokens(drafts)
            lines.add(
                CodeLine(
                    lineNo = lines.size + 1,
                    indent = 1,
                    tokens = tokens,
                    totalChars = totalChars,
                    startMs = lineStart,
                    endMs = lineEnd,
                    diagnostic = diagnostic,
                    isComment = isComment,
                    isSectionStart = gap > 1500L
                )
            )
        }

        if (lang != CodeLang.PYTHON) {
            val (closeTokens, closeChars) = finalizeTokens(listOf(DraftToken("}", CodeTokenKind.PUNCT, prevEnd, prevEnd)))
            lines.add(
                CodeLine(
                    lineNo = lines.size + 1,
                    indent = 0,
                    tokens = closeTokens,
                    totalChars = closeChars,
                    startMs = prevEnd,
                    endMs = prevEnd,
                    diagnostic = null,
                    isComment = false,
                    isSectionStart = false
                )
            )
        }

        return CodeIdeDocument(
            fileName = fileName,
            lang = lang,
            lines = lines,
            darkFlipLineIdx = darkFlipIdx
        )
    }

    fun visibleCharsAt(line: CodeLine, posMs: Long): Int {
        if (posMs <= line.startMs) return 0
        if (posMs >= line.endMs) return line.totalChars
        var visible = 0
        for (tok in line.tokens) {
            if (posMs >= tok.endMs) {
                visible = tok.charEnd
            } else if (posMs > tok.startMs) {
                val span = max(40L, tok.endMs - tok.startMs)
                val frac = ((posMs - tok.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                visible = tok.charStart + ceil(tok.text.length * frac).toInt()
                break
            } else {
                break
            }
        }
        return min(line.totalChars, visible)
    }
}
