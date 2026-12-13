package com.sonido.mobile.data

import uniffi.sonido_core.LyricLine
import uniffi.sonido_core.LyricWord
import uniffi.sonido_core.TrackInfo
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class CodeLang(val label: String, val ext: String) {
    PYTHON("Python", "py"),
    TYPESCRIPT("TypeScript", "ts"),
    RUST("Rust", "rs")
}

enum class CodeTokenKind {
    KW, FN, VAR, TYPE, STR, PUNCT, COMMENT, ERROR_TARGET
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
    private val negRegex = Regex("(don't|dont|not)\\s+(need|want|care|know)")
    private val missRegex = Regex("\\b(miss you|miss u|missin|missing|alone|empty)\\b")
    private val hurtRegex = Regex("\\b(broken|hurt|bleach|cry|pain|fade|lying|lie|apart)\\b")
    private val errRegex = Regex("\\b(hard to|can't|cant|never|stop|leave|lost)\\b")
    private val adlibRegex = Regex("^(and\\s+)?(oh+|ooh+|ah+|uh+|hmm+|yeah+|yea+|no+|la+|na+|mmm+|hey+|woah+|whoa+)(\\s+(oh+|no+|yeah+|ooh+|ah+))*$")

    private fun toIdent(raw: String, camel: Boolean = false): String {
        val cleaned = raw.lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace(nonAlnumRegex, "_")
            .trim('_')
            .ifEmpty { "sonido" }
        if (!camel) return cleaned
        return cleaned.split('_').mapIndexed { idx, part ->
            if (idx == 0 || part.isEmpty()) part
            else part.replaceFirstChar { it.uppercaseChar() }
        }.joinToString("")
    }

    private fun stripPunct(raw: String): String = raw.replace(stripEndRegex, "").trim()

    private fun splitWordsOrSynth(line: LyricLine): List<LyricWord> {
        if (line.words.isNotEmpty()) return line.words
        val parts = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        val start = line.startMs.toLong()
        val end = line.endMs.toLong()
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
        return words.size <= 2 && cleaned.length <= 10 && gapBefore > 1300L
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
            val clean = stripPunct(w.text)
            if (clean.isNotEmpty()) {
                val trail = if (idx < words.lastIndex) " " else ""
                val ws = w.startMs.toLong()
                val we = w.endMs.toLong()
                val lower = clean.lowercase()
                if ((lower == "you" || lower == "me") && idx > 0) {
                    out.add(DraftToken("{", CodeTokenKind.PUNCT, ws, ws))
                    out.add(DraftToken(lower, CodeTokenKind.VAR, ws, we))
                    out.add(DraftToken("}$trail", CodeTokenKind.PUNCT, we, we))
                } else {
                    out.add(DraftToken("$clean$trail", CodeTokenKind.STR, ws, we))
                }
            }
        }
        val lastEnd = words.last().endMs.toLong()
        out.add(DraftToken(quoteChar, CodeTokenKind.STR, lastEnd, lastEnd))
    }

    fun buildDocument(
        track: TrackInfo?,
        lyricsLines: List<LyricLine>,
        lang: CodeLang = CodeLang.PYTHON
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
                DraftToken("def ", CodeTokenKind.KW, 0, 0),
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
        var darkFlipIdx = max(4, lyricsLines.size / 2)
        var foundFlip = false

        lyricsLines.forEachIndexed { idx, line ->
            val words = splitWordsOrSynth(line)
            if (words.isEmpty()) return@forEachIndexed
            val lineStart = line.startMs.toLong()
            val lineEnd = max(lineStart + 240L, line.endMs.toLong())
            val gap = lineStart - prevEnd
            prevEnd = lineEnd

            if (!foundFlip && idx >= 4 && gap > 1400L) {
                darkFlipIdx = lines.size
                foundFlip = true
            }

            val drafts = ArrayList<DraftToken>()
            val isComment = isAdlibComment(line.text, words, gap)
            val diagnostic = detectDiagnostic(line.text, idx, lang)

            if (isComment) {
                val prefix = if (lang == CodeLang.PYTHON) "# " else "// "
                drafts.add(DraftToken(prefix, CodeTokenKind.COMMENT, lineStart, lineStart))
                words.forEachIndexed { wi, w ->
                    val trail = if (wi < words.lastIndex) " " else ""
                    drafts.add(DraftToken("${w.text.trim()}$trail", CodeTokenKind.COMMENT, w.startMs.toLong(), w.endMs.toLong()))
                }
            } else {
                val firstWord = stripPunct(words[0].text).lowercase()
                val ws0 = words[0].startMs.toLong()
                val we0 = words[0].endMs.toLong()

                when {
                    firstWord in listOf("if", "when", "whenever") && words.size >= 3 -> {
                        val kw = if (lang == CodeLang.PYTHON) "if " else "if ("
                        drafts.add(DraftToken(kw, CodeTokenKind.KW, ws0, we0))
                        val expr = words.drop(1)
                        val varName = toIdent(expr.take(2).joinToString(" ") { it.text }, camel = lang == CodeLang.TYPESCRIPT)
                        drafts.add(DraftToken(varName, CodeTokenKind.VAR, expr[0].startMs.toLong(), expr.last().endMs.toLong()))
                        drafts.add(
                            DraftToken(
                                text = when (lang) {
                                    CodeLang.PYTHON -> ":"
                                    else -> ") {"
                                },
                                kind = CodeTokenKind.PUNCT,
                                startMs = lineEnd,
                                endMs = lineEnd
                            )
                        )
                    }
                    (firstWord == "i" || firstWord == "we" || firstWord == "you") && words.size >= 3 -> {
                        val verb = toIdent(words[1].text, camel = lang == CodeLang.TYPESCRIPT)
                        val letPrefix = when (lang) {
                            CodeLang.TYPESCRIPT -> "const "
                            CodeLang.RUST -> "let "
                            CodeLang.PYTHON -> ""
                        }
                        if (letPrefix.isNotEmpty()) {
                            drafts.add(DraftToken(letPrefix, CodeTokenKind.KW, ws0, ws0))
                        }
                        drafts.add(DraftToken(firstWord, CodeTokenKind.VAR, ws0, we0))
                        drafts.add(DraftToken(".", CodeTokenKind.PUNCT, ws0, we0))
                        drafts.add(DraftToken(verb, CodeTokenKind.FN, words[1].startMs.toLong(), words[1].endMs.toLong()))
                        drafts.add(DraftToken("(", CodeTokenKind.PUNCT, words[1].endMs.toLong(), words[1].endMs.toLong()))
                        pushQuotedWords(drafts, words.drop(2))
                        drafts.add(
                            DraftToken(
                                text = if (lang == CodeLang.PYTHON) ")" else ");",
                                kind = CodeTokenKind.PUNCT,
                                startMs = lineEnd,
                                endMs = lineEnd
                            )
                        )
                    }
                    else -> {
                        val fnVerb = when (lang) {
                            CodeLang.RUST -> "emit!"
                            CodeLang.TYPESCRIPT -> "console.log"
                            CodeLang.PYTHON -> "sing"
                        }
                        drafts.add(DraftToken("$fnVerb(", CodeTokenKind.FN, ws0, ws0))
                        pushQuotedWords(drafts, words)
                        drafts.add(
                            DraftToken(
                                text = if (lang == CodeLang.PYTHON) ")" else ");",
                                kind = CodeTokenKind.PUNCT,
                                startMs = lineEnd,
                                endMs = lineEnd
                            )
                        )
                    }
                }
            }

            val (tokens, totalChars) = finalizeTokens(drafts)
            lines.add(
                CodeLine(
                    lineNo = lines.size + 1,
                    indent = if (gap > 1400L && lines.size > 2) 1 else 1,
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
