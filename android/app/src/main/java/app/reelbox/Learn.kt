package app.reelbox

/*
 * Turns Right / Wrong / Never taps into weights for the tag suggester.
 * Stored in settings as tag:count pairs joined with '|', so no new file or schema.
 */
object Learn {
    const val WRONG_LIMIT = 3
    const val BOOST = 0.15f
    const val PENALTY = 0.2f
    const val INHERITED = 0.9f

    fun decode(raw: String): Map<String, Int> {
        val out = HashMap<String, Int>()
        raw.split('|').forEach { part ->
            val i = part.lastIndexOf(':')
            if (i > 0) {
                val n = part.substring(i + 1).toIntOrNull()
                val tag = cleanTag(part.substring(0, i))
                if (n != null && n > 0 && tag.isNotEmpty()) out[tag] = (out[tag] ?: 0) + n
            }
        }
        return out
    }

    fun encode(map: Map<String, Int>): String =
        map.filterValues { it > 0 }.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .joinToString("|") { "${it.key}:${it.value}" }

    fun bump(raw: String, tag: String, by: Int = 1): String {
        val t = cleanTag(tag)
        if (t.isEmpty() || by == 0) return raw
        val map = decode(raw).toMutableMap()
        val next = (map[t] ?: 0) + by
        if (next <= 0) map.remove(t) else map[t] = next
        return encode(map)
    }

    data class Choice(val tag: String, val score: Float)

    /**
     * Scores labels from the model and tags inherited from near-identical videos, then
     * adjusts them with what the user tapped before. A label rejected WRONG_LIMIT times
     * is retired. Never, denied and existing tags are dropped outright.
     */
    fun rank(
        zero: List<Pair<String, Float>>,
        inherited: List<String>,
        accepted: Map<String, Int>,
        rejected: Map<String, Int>,
        never: Set<String>,
        denied: Set<String>,
        existing: Set<String>,
    ): List<Choice> {
        val scored = LinkedHashMap<String, Float>()
        inherited.forEach { t -> scored[t] = maxOf(scored[t] ?: 0f, INHERITED) }
        zero.forEach { (t, p) ->
            val adjusted = p + (accepted[t] ?: 0) * BOOST - (rejected[t] ?: 0) * PENALTY
            scored[t] = maxOf(scored[t] ?: 0f, adjusted)
        }
        val blocked = never + denied + existing
        return scored.entries
            .filter { it.key.isNotEmpty() && it.key !in blocked && (rejected[it.key] ?: 0) < WRONG_LIMIT && it.value > 0.05f }
            .sortedWith(compareByDescending<Map.Entry<String, Float>> { it.value }.thenBy { it.key })
            .map { Choice(it.key, it.value) }
    }

    fun pick(
        zero: List<Pair<String, Float>>,
        inherited: List<String>,
        accepted: Map<String, Int>,
        rejected: Map<String, Int>,
        never: Set<String>,
        denied: Set<String>,
        existing: Set<String>,
        limit: Int = 3,
    ): List<String> = rank(zero, inherited, accepted, rejected, never, denied, existing).take(limit).map { it.tag }
}
