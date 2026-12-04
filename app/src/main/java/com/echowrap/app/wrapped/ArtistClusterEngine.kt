package com.echowrap.app.wrapped

import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.min

@Immutable
data class ArtistHierarchyNode(
    val canonicalKey: String,
    val displayName: String,
    val totalListenedMs: Long,
    val playCount: Int,
    val trackCount: Int,
    val variants: List<String>,
    val customPhotoPath: String?,
    val fallbackArtPath: String?
)

@Immutable
data class ArtistMergeSuggestion(
    val sourceVariant: String,
    val targetCanonical: String,
    val reason: String
)

data class ArtistTrackContribution(
    val trackKey: String,
    val rawArtistField: String,
    val playCount: Int,
    val totalListenedMs: Long,
    val artPath: String?
)

/**
 * 100% offline artist segregation and clustering engine.
 * 1. Splits multi-artist collaboration tags (",", "&", "feat.", "ft.", "/", ";").
 * 2. Normalizes initials, dots, and spacing ("G. V. Prakash" == "G.V. Prakash" == "GV Prakash").
 * 3. Clusters unambiguous variants ("G. V. Prakash" <-> "G. V. Prakash Kumar", "Thaman S" <-> "S. Thaman",
 *    "Anirudh" <-> "Anirudh Ravichander", high-similarity spellings).
 * 4. Applies user-confirmed alias overrides and surfaces uncertain pairs as merge suggestions.
 */
object ArtistClusterEngine {

    private val INDIVISIBLE_BANDS = setOf(
        "simon & garfunkel",
        "florence + the machine",
        "earth, wind & fire",
        "crosby, stills & nash",
        "hall & oates",
        "brooks & dunn",
        "mumford & sons",
        "marcus & martinus",
        "above & beyond",
        "of monsters and men"
    )

    private val COLLAB_REGEX = Regex(
        pattern = """\s*(?:,|;|/|&|\+|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b|\bx\b)\s*""",
        option = RegexOption.IGNORE_CASE
    )

    private val NOISE_SUFFIX_REGEX = Regex(
        pattern = """\s*(?:-\s*topic|\(official.*?\)|\[official.*?\])""",
        option = RegexOption.IGNORE_CASE
    )

    fun splitArtists(rawArtist: String): List<String> {
        val cleaned = rawArtist.replace(NOISE_SUFFIX_REGEX, "").trim()
        if (cleaned.isEmpty() || cleaned.equals("unknown artist", ignoreCase = true) ||
            cleaned.equals("<unknown>", ignoreCase = true)
        ) {
            return emptyList()
        }
        if (cleaned.lowercase() in INDIVISIBLE_BANDS) {
            return listOf(cleaned)
        }
        return cleaned.split(COLLAB_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("various artists", ignoreCase = true) }
            .distinctBy { it.lowercase() }
    }

    fun normalizeTokens(name: String): List<String> {
        val spaced = name
            .replace(Regex("""([A-Za-z])\.([A-Za-z])"""), "$1 $2")
            .replace(".", " ")
            .replace("'", "")
            .replace("-", " ")
            .lowercase()
            .trim()
        return spaced.split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    fun compactKey(name: String): String =
        normalizeTokens(name).joinToString("")

    fun buildHierarchy(
        contributions: List<ArtistTrackContribution>,
        userAliases: Map<String, String> = emptyMap(),
        artistPhotos: Map<String, String> = emptyMap()
    ): Pair<List<ArtistHierarchyNode>, List<ArtistMergeSuggestion>> {
        if (contributions.isEmpty()) return emptyList<ArtistHierarchyNode>() to emptyList()

        // First collect raw individual artist names with their aggregate stats
        data class RawBucket(
            val displaySamples: MutableMap<String, Long> = mutableMapOf(),
            var totalMs: Long = 0L,
            var plays: Int = 0,
            val trackKeys: MutableSet<String> = mutableSetOf(),
            var bestArtPath: String? = null,
            var bestArtMs: Long = -1L
        )

        val rawBuckets = linkedMapOf<String, RawBucket>()

        for (item in contributions) {
            val parts = splitArtists(item.rawArtistField)
            for (part in parts) {
                val aliasedTarget = userAliases[part.lowercase()]
                val resolvedName = aliasedTarget?.takeIf { it.isNotBlank() } ?: part
                val normKey = resolvedName.lowercase()
                val bucket = rawBuckets.getOrPut(normKey) { RawBucket() }
                bucket.displaySamples[resolvedName] =
                    (bucket.displaySamples[resolvedName] ?: 0L) + item.totalListenedMs
                bucket.totalMs += item.totalListenedMs
                bucket.plays += item.playCount
                bucket.trackKeys.add(item.trackKey)
                if (item.artPath != null && item.totalListenedMs > bucket.bestArtMs) {
                    bucket.bestArtPath = item.artPath
                    bucket.bestArtMs = item.totalListenedMs
                }
            }
        }

        // Sort raw names longest/most-played first so full canonical names become cluster heads
        val sortedKeys = rawBuckets.keys.sortedWith(
            compareByDescending<String> { normalizeTokens(it).size }
                .thenByDescending { it.length }
                .thenByDescending { rawBuckets[it]?.totalMs ?: 0L }
        )

        data class Cluster(
            var canonicalDisplay: String,
            val memberKeys: MutableList<String> = mutableListOf(),
            var totalMs: Long = 0L,
            var plays: Int = 0,
            val trackKeys: MutableSet<String> = mutableSetOf(),
            var bestArtPath: String? = null,
            var bestArtMs: Long = -1L
        )

        val clusters = mutableListOf<Cluster>()
        val suggestions = mutableListOf<ArtistMergeSuggestion>()
        val seenSuggestionPairs = mutableSetOf<String>()

        for (rawKey in sortedKeys) {
            val bucket = rawBuckets.getValue(rawKey)
            val bestSample = bucket.displaySamples.maxByOrNull { it.key.length }?.key ?: rawKey

            // Find an automatic matching cluster
            var matchedCluster: Cluster? = null
            for (cluster in clusters) {
                val match = matchConfidence(rawKey, cluster.canonicalDisplay.lowercase())
                if (match == MatchConfidence.HIGH) {
                    matchedCluster = cluster
                    break
                } else if (match == MatchConfidence.SUGGEST) {
                    val pairKey = listOf(rawKey, cluster.canonicalDisplay.lowercase()).sorted().joinToString("|")
                    if (seenSuggestionPairs.add(pairKey)) {
                        suggestions.add(
                            ArtistMergeSuggestion(
                                sourceVariant = bestSample,
                                targetCanonical = cluster.canonicalDisplay,
                                reason = "Similar name or initials"
                            )
                        )
                    }
                }
            }

            if (matchedCluster != null) {
                matchedCluster.memberKeys.add(bestSample)
                matchedCluster.totalMs += bucket.totalMs
                matchedCluster.plays += bucket.plays
                matchedCluster.trackKeys.addAll(bucket.trackKeys)
                if (bucket.bestArtPath != null && bucket.bestArtMs > matchedCluster.bestArtMs) {
                    matchedCluster.bestArtPath = bucket.bestArtPath
                    matchedCluster.bestArtMs = bucket.bestArtMs
                }
            } else {
                clusters.add(
                    Cluster(
                        canonicalDisplay = bestSample,
                        memberKeys = mutableListOf(bestSample),
                        totalMs = bucket.totalMs,
                        plays = bucket.plays,
                        trackKeys = bucket.trackKeys.toMutableSet(),
                        bestArtPath = bucket.bestArtPath,
                        bestArtMs = bucket.bestArtMs
                    )
                )
            }
        }

        val hierarchy = clusters.map { cluster ->
            val canonKey = cluster.canonicalDisplay.trim().lowercase()
            val customPhoto = artistPhotos[canonKey]
                ?: cluster.memberKeys.firstNotNullOfOrNull { artistPhotos[it.trim().lowercase()] }
            ArtistHierarchyNode(
                canonicalKey = canonKey,
                displayName = cluster.canonicalDisplay,
                totalListenedMs = cluster.totalMs,
                playCount = cluster.plays,
                trackCount = cluster.trackKeys.size,
                variants = cluster.memberKeys.distinct(),
                customPhotoPath = customPhoto,
                fallbackArtPath = cluster.bestArtPath
            )
        }.sortedWith(
            compareByDescending<ArtistHierarchyNode> { it.totalListenedMs }
                .thenByDescending { it.playCount }
        )

        return hierarchy to suggestions.take(8)
    }

    private enum class MatchConfidence {
        NONE,
        SUGGEST,
        HIGH
    }

    private fun matchConfidence(aRaw: String, bRaw: String): MatchConfidence {
        if (aRaw == bRaw) return MatchConfidence.HIGH
        val compactA = compactKey(aRaw)
        val compactB = compactKey(bRaw)
        if (compactA == compactB && compactA.isNotEmpty()) return MatchConfidence.HIGH

        val tokensA = normalizeTokens(aRaw)
        val tokensB = normalizeTokens(bRaw)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return MatchConfidence.NONE

        // Same tokens in any order (e.g., "Thaman S" vs "S. Thaman")
        if (tokensA.sorted() == tokensB.sorted()) {
            return MatchConfidence.HIGH
        }

        // Collapse leading single-letter initials: ["g", "v", "prakash"] -> ["gv", "prakash"]
        val collapsedA = collapseInitialRuns(tokensA)
        val collapsedB = collapseInitialRuns(tokensB)
        if (collapsedA == collapsedB || collapsedA.sorted() == collapsedB.sorted()) {
            return MatchConfidence.HIGH
        }

        // Subset / expansion check ("G. V. Prakash" vs "G. V. Prakash Kumar", "Anirudh" vs "Anirudh Ravichander")
        val (shorter, longer) = if (collapsedA.size <= collapsedB.size) {
            collapsedA to collapsedB
        } else {
            collapsedB to collapsedA
        }

        val isContiguousSublist = isSublist(shorter, longer)
        if (isContiguousSublist) {
            if (shorter.size >= 2) return MatchConfidence.HIGH
            if (shorter.size == 1 && shorter[0].length >= 7) return MatchConfidence.HIGH
            if (shorter.size == 1 && shorter[0].length >= 4) return MatchConfidence.SUGGEST
        }

        // Spelling variation / typo check on longer names (e.g. "Balasubrahmanyam" vs "Balasubramanyam")
        if (compactA.length >= 8 && compactB.length >= 8) {
            val sim = normalizedSimilarity(compactA, compactB)
            if (sim >= 0.89) return MatchConfidence.HIGH
            if (sim >= 0.78) return MatchConfidence.SUGGEST
        }

        return MatchConfidence.NONE
    }

    private fun collapseInitialRuns(tokens: List<String>): List<String> {
        val out = mutableListOf<String>()
        val initials = StringBuilder()
        for (t in tokens) {
            if (t.length == 1 && t[0].isLetter()) {
                initials.append(t)
            } else {
                if (initials.isNotEmpty()) {
                    out.add(initials.toString())
                    initials.clear()
                }
                out.add(t)
            }
        }
        if (initials.isNotEmpty()) {
            out.add(initials.toString())
        }
        return out
    }

    private fun isSublist(shorter: List<String>, longer: List<String>): Boolean {
        if (shorter.isEmpty() || shorter.size > longer.size) return false
        for (start in 0..(longer.size - shorter.size)) {
            var allMatch = true
            for (i in shorter.indices) {
                if (longer[start + i] != shorter[i]) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) return true
        }
        return false
    }

    private fun normalizedSimilarity(s1: String, s2: String): Double {
        val maxLen = max(s1.length, s2.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(s1, s2)
        return 1.0 - (dist.toDouble() / maxLen.toDouble())
    }

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            for (j in prev.indices) prev[j] = curr[j]
        }
        return prev[b.length]
    }
}
