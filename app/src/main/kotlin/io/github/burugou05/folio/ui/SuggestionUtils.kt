package io.github.burugou05.folio.ui

/**
 * Shared suggestion filtering across the full library (beyond top 8 frequency items).
 */
object SuggestionUtils {
    private val delimiters = charArrayOf(',', '、')

    fun extractActiveQuery(rawInput: String): String {
        if (rawInput.isBlank()) return ""
        val lastDelim = rawInput.lastIndexOfAny(delimiters)
        val segment = if (lastDelim >= 0) rawInput.substring(lastDelim + 1) else rawInput
        return segment.trim()
    }

    fun stripActiveQuery(rawInput: String): String {
        if (rawInput.isEmpty()) return ""
        val lastDelim = rawInput.lastIndexOfAny(delimiters)
        if (lastDelim < 0) return ""
        val prefix = rawInput.substring(0, lastDelim).trim()
        return if (prefix.isEmpty()) "" else "$prefix, "
    }

    fun filterSuggestions(
        candidates: List<String>,
        query: String,
        exclude: Set<String> = emptySet(),
        limit: Int = 8
    ): List<String> {
        if (limit <= 0) return emptyList()
        val trimmedQuery = query.trim()
        val seen = LinkedHashSet<String>()

        if (trimmedQuery.isEmpty()) {
            val top = ArrayList<String>(limit)
            for (raw in candidates) {
                if (raw.isBlank() || raw in exclude || !seen.add(raw)) continue
                top.add(raw)
                if (top.size >= limit) break
            }
            return top
        }

        val prefixMatches = ArrayList<String>()
        val containsMatches = ArrayList<String>()

        for (raw in candidates) {
            if (raw.isBlank() || raw in exclude || !seen.add(raw)) continue
            if (raw.startsWith(trimmedQuery, ignoreCase = true)) {
                prefixMatches.add(raw)
                if (prefixMatches.size >= limit) break
            } else if (raw.contains(trimmedQuery, ignoreCase = true)) {
                containsMatches.add(raw)
            }
        }

        if (prefixMatches.size >= limit) return prefixMatches.take(limit)
        val remaining = limit - prefixMatches.size
        prefixMatches.addAll(containsMatches.take(remaining))
        return prefixMatches
    }
}
