package com.example.mynotes.engine.ocr

import java.io.ByteArrayOutputStream

/**
 * Lightweight, dependency-free decoder for HuggingFace ByteLevel BPE `tokenizer.json`
 * (used by Pix2Text MFR 1.5 `XLMRobertaTokenizerFast` / `TrOCRProcessor`).
 *
 * Only decoding (token IDs -> UTF-8 LaTeX string) is required on-device for autoregressive
 * VisionEncoderDecoder inference.
 */
class ByteLevelBpeTokenizer(
    private val idToToken: Map<Int, String>,
    val specialTokenIds: Set<Int>,
    val padTokenId: Int = DEFAULT_PAD_TOKEN_ID,
    val bosTokenId: Int = DEFAULT_BOS_TOKEN_ID,
    val eosTokenId: Int = DEFAULT_EOS_TOKEN_ID,
) {
    val vocabSize: Int = (idToToken.keys.maxOrNull() ?: -1) + 1

    /**
     * Decodes a sequence of generated token IDs into a UTF-8 string using GPT-2 ByteLevel decoding.
     */
    fun decode(tokenIds: List<Int>, skipSpecialTokens: Boolean = true): String {
        val rawBuilder = StringBuilder(tokenIds.size * 4)
        for (id in tokenIds) {
            if (skipSpecialTokens && id in specialTokenIds) continue
            val token = idToToken[id] ?: continue
            rawBuilder.append(token)
        }
        return decodeByteLevelString(rawBuilder.toString())
    }

    private fun decodeByteLevelString(encoded: String): String {
        val bytes = ByteArrayOutputStream(encoded.length)
        for (ch in encoded) {
            val mappedByte = UNICODE_TO_BYTE[ch]
            if (mappedByte != null) {
                bytes.write(mappedByte.toInt() and 0xFF)
            } else {
                val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                bytes.write(utf8, 0, utf8.size)
            }
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val DEFAULT_PAD_TOKEN_ID = 0
        const val DEFAULT_BOS_TOKEN_ID = 1
        const val DEFAULT_EOS_TOKEN_ID = 2
        const val DEFAULT_UNK_TOKEN_ID = 3
        const val DEFAULT_MASK_TOKEN_ID = 4

        /**
         * Inverse of GPT-2 / HuggingFace `bytes_to_unicode()` mapping.
         */
        private val UNICODE_TO_BYTE: Map<Char, Byte> = buildUnicodeToByteMap()

        private fun buildUnicodeToByteMap(): Map<Char, Byte> {
            val printableBytes = mutableListOf<Int>()
            for (b in '!'.code..'~'.code) printableBytes.add(b)
            for (b in '¡'.code..'¬'.code) printableBytes.add(b)
            for (b in '®'.code..'ÿ'.code) printableBytes.add(b)

            val byteSet = printableBytes.toHashSet()
            val unicodeCodePoints = printableBytes.toMutableList()
            var nextOffset = 0
            for (b in 0..255) {
                if (b !in byteSet) {
                    printableBytes.add(b)
                    unicodeCodePoints.add(256 + nextOffset)
                    nextOffset++
                }
            }

            val map = HashMap<Char, Byte>(256)
            for (i in printableBytes.indices) {
                map[unicodeCodePoints[i].toChar()] = printableBytes[i].toByte()
            }
            return map
        }

        /**
         * Parses a HuggingFace `tokenizer.json` string and extracts `model.vocab` and `added_tokens`.
         */
        fun fromTokenizerJson(jsonText: String): ByteLevelBpeTokenizer {
            val root = SimpleJsonParser(jsonText).parseObject()
            val idToToken = HashMap<Int, String>(2048)
            val specialIds = HashSet<Int>()

            var padId = DEFAULT_PAD_TOKEN_ID
            var bosId = DEFAULT_BOS_TOKEN_ID
            var eosId = DEFAULT_EOS_TOKEN_ID

            val modelObj = root["model"] as? Map<*, *>
            val vocabObj = modelObj?.get("vocab") as? Map<*, *>
            if (vocabObj != null) {
                for ((tokenAny, idAny) in vocabObj) {
                    val token = tokenAny as? String ?: continue
                    val id = (idAny as? Number)?.toInt() ?: continue
                    idToToken[id] = token
                }
            }

            val addedTokens = root["added_tokens"] as? List<*>
            if (addedTokens != null) {
                for (entry in addedTokens) {
                    val obj = entry as? Map<*, *> ?: continue
                    val id = (obj["id"] as? Number)?.toInt() ?: continue
                    val content = obj["content"] as? String ?: continue
                    val isSpecial = obj["special"] as? Boolean ?: false
                    idToToken[id] = content
                    if (isSpecial) {
                        specialIds.add(id)
                    }
                    when (content) {
                        "<pad>" -> padId = id
                        "<s>" -> bosId = id
                        "</s>" -> eosId = id
                    }
                }
            }

            if (specialIds.isEmpty()) {
                specialIds.addAll(
                    listOf(
                        DEFAULT_PAD_TOKEN_ID,
                        DEFAULT_BOS_TOKEN_ID,
                        DEFAULT_EOS_TOKEN_ID,
                        DEFAULT_UNK_TOKEN_ID,
                        DEFAULT_MASK_TOKEN_ID,
                    ),
                )
            }

            return ByteLevelBpeTokenizer(
                idToToken = idToToken,
                specialTokenIds = specialIds,
                padTokenId = padId,
                bosTokenId = bosId,
                eosTokenId = eosId,
            )
        }
    }
}

/**
 * Minimal RFC 8259 JSON parser in pure Kotlin so tokenizer & config loading work identically on
 * Android devices and local JVM unit tests without external JSON library dependencies.
 */
internal class SimpleJsonParser(private val input: String) {
    private var pos = 0

    fun parseObject(): Map<String, Any?> {
        skipWhitespace()
        return readObject()
    }

    private fun readValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) error("Unexpected end of JSON")
        return when (val c = input[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> {
                expect("true")
                true
            }
            'f' -> {
                expect("false")
                false
            }
            'n' -> {
                expect("null")
                null
            }
            '-', in '0'..'9' -> readNumber()
            else -> error("Unexpected character '$c' at index $pos")
        }
    }

    private fun readObject(): Map<String, Any?> {
        expectChar('{')
        val result = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return result
        }
        while (true) {
            skipWhitespace()
            val key = readString()
            skipWhitespace()
            expectChar(':')
            val value = readValue()
            result[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return result
                }
                else -> error("Expected ',' or '}' at index $pos")
            }
        }
    }

    private fun readArray(): List<Any?> {
        expectChar('[')
        val result = ArrayList<Any?>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return result
        }
        while (true) {
            result.add(readValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return result
                }
                else -> error("Expected ',' or ']' at index $pos")
            }
        }
    }

    private fun readString(): String {
        expectChar('"')
        val sb = StringBuilder()
        while (pos < input.length) {
            val c = input[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) error("Unterminated escape sequence")
                    when (val esc = input[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = input.substring(pos, pos + 4)
                            pos += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> error("Invalid JSON escape '\\$esc' at index $pos")
                    }
                }
                else -> sb.append(c)
            }
        }
        error("Unterminated JSON string")
    }

    private fun readNumber(): Number {
        val start = pos
        if (peek() == '-') pos++
        while (pos < input.length && input[pos] in '0'..'9') pos++
        var isFloat = false
        if (pos < input.length && input[pos] == '.') {
            isFloat = true
            pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        val token = input.substring(start, pos)
        return if (isFloat) {
            token.toDouble()
        } else {
            token.toLongOrNull() ?: token.toDouble()
        }
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) pos++
    }

    private fun peek(): Char = if (pos < input.length) input[pos] else '\u0000'

    private fun expectChar(expected: Char) {
        if (pos >= input.length || input[pos] != expected) {
            error("Expected '$expected' at index $pos")
        }
        pos++
    }

    private fun expect(literal: String) {
        if (!input.startsWith(literal, pos)) {
            error("Expected '$literal' at index $pos")
        }
        pos += literal.length
    }
}
