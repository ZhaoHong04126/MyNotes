package com.example.mynotes.engine.ocr

/**
 * Post-processes raw LaTeX output from offline Math OCR models (TeXlet / UniMER / Pix2Text)
 * so it renders cleanly with JLatexMathDrawable and avoids common handwriting hallucinations.
 */
object MathLatexPostProcessor {
    private val leadingSuperscriptRegex = Regex("""^\^\s*\{\s*(.*?)\s*\}""")
    private val leadingSubscriptRegex = Regex("""^_\s*\{\s*(.*?)\s*\}""")

    // High-frequency handwriting OCR confusions:
    // - Cursive handwritten 'x' frequently gets misread as rare '\varkappa'
    private val varkappaRegex = Regex("""\\varkappa(?![a-zA-Z])""")
    // - Dot on 'i' in handwritten 'sin' / 'lim' occasionally hallucinates an invalid bare '^{-}'
    //   (preserves valid inverse functions like '\sin^{-1}' or '\cos^{-2}')
    private val strayFunctionSuperscriptMinusRegex = Regex(
        """\\(sin|cos|tan|cot|sec|csc|sinh|cosh|tanh|ln|log|exp)\s*\^\s*(?:\{\s*-\s*\}|-(?!\s*[0-9a-zA-Z]))""",
    )
    // - JLatexMath does not support certain TeXlet/UniMER layout-only commands; replace safely
    private val unsupportedMacroReplacements = listOf(
        Regex("""\\operatorname\s*\{\s*([a-zA-Z]+)\s*\}""") to """\\mathrm{$1}""",
        Regex("""\\textnormal\s*\{""") to """\\text{""",
        Regex("""\\textup\s*\{""") to """\\mathrm{""",
        Regex("""\\leqslant(?![a-zA-Z])""") to """\\leq""",
        Regex("""\\geqslant(?![a-zA-Z])""") to """\\geq""",
        Regex("""\\varnothing(?![a-zA-Z])""") to """\\emptyset""",
        Regex("""\\lVert(?![a-zA-Z])""") to """\\|""",
        Regex("""\\rVert(?![a-zA-Z])""") to """\\|""",
        Regex("""\\lvert(?![a-zA-Z])""") to """|""",
        Regex("""\\rvert(?![a-zA-Z])""") to """|""",
        Regex("""\\displaystyle(?![a-zA-Z])\s*""") to "",
        Regex("""\\textstyle(?![a-zA-Z])\s*""") to "",
        Regex("""\\limits(?![a-zA-Z])""") to "",
    )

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
        Regex("""\\mathrm\s*\{\s*\}"""),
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

    private val cmdFollowedByAlphaRegex = Regex("""\\([a-zA-Z]+)\s+(?=[a-zA-Z\\])""")
    private val cmdFollowedByNonAlphaSpaceRegex = Regex("""\\([a-zA-Z]+)\s+(?![a-zA-Z\\])""")
    private val openBraceSpaceRegex = Regex("""(\{)\s+""")
    private val closeBraceSpaceRegex = Regex("""\s+(\})""")
    private val adjacentBracesSpaceRegex = Regex("""\}\s+\{""")
    private val openParenSpaceRegex = Regex("""([(\[])\s+""")
    private val closeParenSpaceRegex = Regex("""\s+([)\],;])""")
    private val operatorSpaceRegex = Regex("""(?<=[^\\])\s*([+\-=])\s*""")
    private val scriptSpaceRegex = Regex("""\s*(\^|_)\s*""")
    private val multiSpaceRegex = Regex("""\s{2,}""")
    private val leftTokenRegex = Regex("""\\left(?![a-zA-Z])""")
    private val rightTokenRegex = Regex("""\\right(?![a-zA-Z])""")

    fun postProcess(rawLatex: String): String {
        var text = rawLatex.trim()
        if (text.isEmpty()) return ""

        text = removeRedundantLeadingScript(text)
        text = trailingLatexWhitespaceRegex.replace(text, "").trim()

        // Apply handwriting hallucination fixes
        text = varkappaRegex.replace(text, "x")
        text = strayFunctionSuperscriptMinusRegex.replace(text) { m -> "\\${m.groupValues[1]}" }

        for ((pattern, replacement) in unsupportedMacroReplacements) {
            text = pattern.replace(text, replacement)
        }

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
        text = fixUnbalancedLeftRight(text)
        text = fixUnbalancedBraces(text)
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
        result = openParenSpaceRegex.replace(result, "$1")
        result = closeParenSpaceRegex.replace(result, "$1")
        result = operatorSpaceRegex.replace(result, "$1")
        result = scriptSpaceRegex.replace(result, "$1")
        result = multiSpaceRegex.replace(result, " ")
        return result
    }

    private fun fixUnbalancedLeftRight(input: String): String {
        val leftCount = leftTokenRegex.findAll(input).count()
        val rightCount = rightTokenRegex.findAll(input).count()
        if (leftCount == rightCount) return input
        // Strip mismatched \left / \right sizing prefixes while keeping the underlying delimiter
        var result = leftTokenRegex.replace(input, "")
        result = rightTokenRegex.replace(result, "")
        return result.replace(Regex("""(?<=^|\s)\.(?=\s|$)"""), "").trim()
    }

    private fun fixUnbalancedBraces(input: String): String {
        var depth = 0
        val sb = StringBuilder(input.length + 4)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                sb.append(ch).append(input[i + 1])
                i += 2
                continue
            }
            when (ch) {
                '{' -> {
                    depth++
                    sb.append(ch)
                }
                '}' -> {
                    if (depth > 0) {
                        depth--
                        sb.append(ch)
                    }
                    // Drop stray unmatched closing braces
                }
                else -> sb.append(ch)
            }
            i++
        }
        repeat(depth) { sb.append('}') }
        return sb.toString()
    }
}
