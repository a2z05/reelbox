package app.reelbox

/**
 * Works out how much video fits in a data budget.
 *
 * Kept free of Android and Compose types on purpose so it can be unit tested on the
 * JVM. Sizes use decimal megabytes (1 MB = 1,000,000 bytes), which is what phones and
 * carriers report.
 */
object Budget {
    const val MB = 1_000_000L

    /** Rough H.264 bitrates in bits per second. Real files vary; these are close enough to plan with. */
    val QUALITIES = listOf("480p" to 1_200_000, "720p" to 2_500_000, "1080p" to 5_000_000)

    fun bitrate(quality: String): Int = QUALITIES.firstOrNull { it.first == quality }?.second ?: 2_500_000

    fun bytesFor(seconds: Int, quality: String): Long =
        if (seconds <= 0) 0 else bitrate(quality).toLong() * seconds / 8

    data class Plan(
        val count: Int,
        val secondsEach: Int,
        val quality: String,
        val usedBytes: Long,
        val budgetBytes: Long,
        val note: String,
    ) {
        val usedMb: Double get() = usedBytes / 1e6
        val budgetMb: Double get() = budgetBytes / 1e6
        val trimmed: Boolean get() = count == 1 && secondsEach > 0
    }

    /**
     * What actually fits. Asking for more than the budget allows never overshoots: the
     * length is trimmed first, and only then the count. That is the whole point of the
     * feature, so it is a pure function with tests rather than UI logic.
     */
    fun plan(megabytes: Double, secondsEach: Int, quality: String, wanted: Int = 0): Plan {
        val budgetBytes = (megabytes.coerceAtLeast(0.0) * MB).toLong()
        val length = secondsEach.coerceAtLeast(1)
        val perSecond = (bitrate(quality).toLong() + 7) / 8
        val sizeEach = perSecond * length
        if (sizeEach <= 0) return Plan(0, length, quality, 0, budgetBytes, "Nothing fits")

        val maxCount = (budgetBytes / sizeEach).toInt()
        if (maxCount >= 1) {
            val count = if (wanted > 0) minOf(wanted, maxCount) else maxCount
            val used = sizeEach * count
            return Plan(count, length, quality, used, budgetBytes,
                if (wanted > 0 && wanted > maxCount) "You asked for $wanted. $maxCount fit at ${length}s of $quality"
                else "$count videos at ${length}s of $quality")
        }

        /* not even one full-length video fits, so shorten it instead of going over */
        val maxSeconds = (budgetBytes / perSecond).toInt()
        if (maxSeconds < 1) return Plan(0, 0, quality, 0, budgetBytes, "Not even 1s fits in ${fmt(megabytes)} MB at $quality")
        return Plan(1, maxSeconds, quality, perSecond * maxSeconds, budgetBytes,
            "One video of ${maxSeconds}s fits. Trimmed from ${length}s to stay under ${fmt(megabytes)} MB")
    }

    /**
     * Which of the given sizes fit the budget, keeping the caller's order (so newest
     * first stays newest first). Skips anything that would overshoot.
     */
    fun pickFitting(sizes: List<Long>, megabytes: Double): List<Int> {
        val budget = (megabytes.coerceAtLeast(0.0) * MB).toLong()
        var used = 0L
        val out = ArrayList<Int>()
        sizes.forEachIndexed { i, size ->
            if (size > 0 && used + size <= budget) { used += size; out.add(i) }
        }
        return out
    }

    fun fmt(megabytes: Double): String =
        if (megabytes >= 1000) String.format("%.1f GB", megabytes / 1000) else String.format("%.0f MB", megabytes)
}
