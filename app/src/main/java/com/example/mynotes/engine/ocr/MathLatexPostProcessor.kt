package com.example.mynotes.engine.ocr

/**
 * Post-processes raw LaTeX output from Pix2Text MFR 1.5 so it renders cleanly with JLatexMathDrawable.
 * Mirrors the core cleanup rules in `pix2text/latex_ocr.py`.
 */
object MathLatexPostProcessor {
    private val leadingSuperscriptRegex = Regex("""^\^\s*\{\s*(.*?)\s*\}""")
    private val leadingSubscriptRegex = Regex("""^_\s*\{\s*(.*?)\s*\}""")

    private val illegalSymbolReplacements = listOf(
        Regex("""\\\.""") to """\ .""",
        Regex("""\\=""") to """\ =""",
        Regex("""\\-""") to """\ -""",
        Regex("""\\~""") to """\ ~""",
    )

    private val emptyBlockPatterns = listOf(
        Regex("""\\hat\s*\{\s*\}"""),
        Regex("""\^\s*\{\s*\}"""),
        Regex("""_\s*\{\s*\}"""),
        Regex("""\\text\s*\{\s*\}"""),
        Regex("""\\tilde\s*\{\s*\}"""),
        Regex("""\\bar\s*\{\s*\}"""),
        Regex("""\\vec\s*\{\s*\}"""),
        Regex("""\\acute\s*\{\s*\}"""),
        Regex("""\\grave\s*\{\s*\}"""),
        Regex("""\\breve\s*\{\s*\}"""),
        Regex("""\\overline\s*\{\s*\}"""),
        Regex("""\\dot\s*\{\s*\}"""),
        Regex("""\\ddot\s*\{\s*\}"""),
        Regex("""\\widehat\s*\{\s*\}"""),
        Regex("""\\widetilde\s*\{\s*\}"""),
    )

    private val trailingLatexWhitespaceRegex = Regex(
        """(?:\\ +|\\quad\s*|\\qquad\s*|\\,\s*|\\:\s*|\\;\s*|\\enspace\s*|\\thinspace\s*|\\!\s*)+$""",
    )

    private val cmdFollowedByAlphaRegex = Regex("""\\([a-zA-Z]+) (?=[a-zA-Z])""")
    private val cmdFollowedByNonAlphaSpaceRegex = Regex("""\\([a-zA-Z]+)\s+(?![a-zA-Z])""")
    private val openBraceSpaceRegex = Regex("""(\{)\s+""")
    private val closeBraceSpaceRegex = Regex("""\s+(\})""")
    private val adjacentBracesSpaceRegex = Regex("""\}\s+\{""")
    private val operatorSpaceRegex = Regex("""(?<=[^\\])\s*([+\-=])\s*""")
    private val scriptSpaceRegex = Regex("""\s*(\^|_)\s*""")

    fun postProcess(rawLatex: String): String {
        var text = rawLatex.trim()
        if (text.isEmpty()) return ""

        text = removeRedundantLeadingScript(text)
        text = trailingLatexWhitespaceRegex.replace(text, "").trim()

        for ((pattern, replacement) in illegalSymbolReplacements) {
            text = pattern.replace(text, replacement)
        }

        repeat(10) {
            var updated = text
            for (pattern in emptyBlockPatterns) {
                updated = pattern.replace(updated, "")
            }
            updated = updated.trim()
            if (updated == text) return@repeat
            text = updated
        }

        text = removeUnnecessarySpaces(text)
        return text.trim()
    }

    private fun removeRedundantLeadingScript(input: String): String {
        var result = leadingSuperscriptRegex.replace(input, "$1")
        result = leadingSubscriptRegex.replace(result, "$1")
        return result.trim()
    }

    private fun removeUnnecessarySpaces(input: String): String {
        var result = cmdFollowedByAlphaRegex.replace(input) { m -> "\\${m.groupValues[1]} " }
        result = cmdFollowedByNonAlphaSpaceRegex.replace(result) { m -> "\\${m.groupValues[1]}" }
        result = openBraceSpaceRegex.replace(result, "$1")
        result = closeBraceSpaceRegex.replace(result, "$1")
        result = adjacentBracesSpaceRegex.replace(result, "}{")
        result = operatorSpaceRegex.replace(result, "$1")
        result = scriptSpaceRegex.replace(result, "$1")
        return result
    }
}
