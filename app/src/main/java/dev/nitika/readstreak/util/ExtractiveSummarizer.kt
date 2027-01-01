package dev.nitika.readstreak.util

import kotlin.math.sqrt

/**
 * Pure on-device extractive summarizer.
 * TF-weighted sentence scoring with position bias, no network, no models.
 */
object ExtractiveSummarizer {

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "but", "of", "to", "in", "on", "at", "by",
        "for", "with", "as", "from", "is", "are", "was", "were", "be", "been", "being",
        "have", "has", "had", "do", "does", "did", "will", "would", "shall", "should",
        "can", "could", "may", "might", "must", "this", "that", "these", "those",
        "it", "its", "he", "she", "they", "them", "him", "her", "we", "us", "you",
        "i", "me", "my", "your", "his", "our", "their", "not", "no", "so", "if",
        "then", "than", "when", "while", "where", "why", "how", "what", "which",
        "who", "whom", "whose", "also", "just", "only", "very", "more", "most",
        "some", "any", "all", "each", "every", "other", "another", "such", "about",
        "into", "through", "during", "before", "after", "above", "below", "between",
        "under", "over", "again", "further", "once", "here", "there", "both", "few",
        "one", "two", "three", "out", "up", "down", "off", "now", "even", "still"
    )

    private val WORD_REGEX = Regex("[A-Za-z]+")
    private val SENTENCE_SPLIT = Regex("(?<=[.!?])\\s+")

    fun summarize(text: String, maxSentences: Int = 5): List<String> {
        if (text.isBlank()) return emptyList()

        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        val sentences = cleaned.split(SENTENCE_SPLIT)
            .map { it.trim() }
            .filter { it.length in 30..400 }

        if (sentences.isEmpty()) return emptyList()
        if (sentences.size <= maxSentences) return sentences

        val tokenized = sentences.map { s ->
            WORD_REGEX.findAll(s.lowercase())
                .map { it.value }
                .filter { it.length >= 3 && it !in STOPWORDS }
                .toList()
        }

        // Term frequency across all sentences
        val freq = mutableMapOf<String, Int>()
        tokenized.forEach { ws -> ws.forEach { w -> freq[w] = (freq[w] ?: 0) + 1 } }
        val maxFreq = (freq.values.maxOrNull() ?: 1).coerceAtLeast(1)
        val tf = freq.mapValues { (_, v) -> v.toDouble() / maxFreq }

        // Score each sentence
        val scores = tokenized.mapIndexed { i, ws ->
            val base = ws.sumOf { tf[it] ?: 0.0 }
            val norm = base / sqrt(ws.size.coerceAtLeast(1).toDouble())
            val posBias = when {
                i < sentences.size * 0.15 -> 1.15
                i > sentences.size * 0.85 -> 0.90
                else -> 1.0
            }
            norm * posBias
        }

        val topIndices = scores.indices
            .sortedByDescending { scores[it] }
            .take(maxSentences)
            .sorted()

        return topIndices.map { sentences[it] }
    }
}