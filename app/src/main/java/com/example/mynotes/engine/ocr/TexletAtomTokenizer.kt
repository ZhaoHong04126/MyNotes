package com.example.mynotes.engine.ocr

/**
 * Dependency-free decoder for TeXlet's 732-token LaTeX atom vocabulary (`tokenizer_meta.json`).
 *
 * Unlike BPE tokenizers that can stitch arbitrary character fragments into malformed LaTeX,
 * every TeXlet token is a complete LaTeX atom (character, digit, operator, or `\command`).
 */
class TexletAtomTokenizer(
    private val vocab: List<String>,
    val bosTokenId: Int = DEFAULT_BOS_TOKEN_ID,
    val padTokenId: Int = DEFAULT_PAD_TOKEN_ID,
    val eosTokenId: Int = DEFAULT_EOS_TOKEN_ID,
    val unkTokenId: Int = DEFAULT_UNK_TOKEN_ID,
) {
    val vocabSize: Int = vocab.size
    val specialTokenIds: Set<Int> = setOf(bosTokenId, padTokenId, eosTokenId, unkTokenId)

    /**
     * Decodes a sequence of atom token IDs into a UniMER-style space-separated LaTeX string.
     */
    fun decode(tokenIds: List<Int>, skipSpecialTokens: Boolean = true): String {
        val tokens = ArrayList<String>(tokenIds.size)
        for (id in tokenIds) {
            if (skipSpecialTokens && id in specialTokenIds) continue
            val token = vocab.getOrNull(id) ?: continue
            if (token.isNotEmpty()) {
                tokens.add(token)
            }
        }
        return tokens.joinToString(" ")
    }

    fun tokenForId(id: Int): String? = vocab.getOrNull(id)

    companion object {
        const val DEFAULT_BOS_TOKEN_ID = 0
        const val DEFAULT_PAD_TOKEN_ID = 1
        const val DEFAULT_EOS_TOKEN_ID = 2
        const val DEFAULT_UNK_TOKEN_ID = 3

        /**
         * Parses TeXlet's `tokenizer_meta.json` (`{"type":"latex_atoms","vocab":[...]}`).
         */
        fun fromTokenizerMetaJson(jsonText: String): TexletAtomTokenizer {
            val root = SimpleJsonParser(jsonText).parseObject()
            val rawVocab = root["vocab"] as? List<*>
                ?: error("Missing 'vocab' array in tokenizer_meta.json")
            val vocab = ArrayList<String>(rawVocab.size)
            var bosId = DEFAULT_BOS_TOKEN_ID
            var padId = DEFAULT_PAD_TOKEN_ID
            var eosId = DEFAULT_EOS_TOKEN_ID
            var unkId = DEFAULT_UNK_TOKEN_ID

            for (i in rawVocab.indices) {
                val token = rawVocab[i] as? String ?: ""
                vocab.add(token)
                when (token) {
                    "<s>" -> bosId = i
                    "<pad>" -> padId = i
                    "</s>" -> eosId = i
                    "<unk>" -> unkId = i
                }
            }

            return TexletAtomTokenizer(
                vocab = vocab,
                bosTokenId = bosId,
                padTokenId = padId,
                eosTokenId = eosId,
                unkTokenId = unkId,
            )
        }
    }
}
