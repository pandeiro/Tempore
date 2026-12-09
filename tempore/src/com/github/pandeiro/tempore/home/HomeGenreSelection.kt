package com.github.pandeiro.tempore.home

import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.Genre
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/** One genre card on Home. [accentIndex] picks a theme color pair in the UI. */
data class GenreTile(
    val name: String,
    /** Verified album count, or -1 when the server cannot report one. */
    val albumCount: Int,
    val accentIndex: Int,
    /** True when the count hit the page cap ("500+"). */
    val capped: Boolean = false,
)

/**
 * Picks the six genres the Home tab surfaces (spec §9.3).
 *
 * Score combines three signals:
 *  - recency: recently played albums, rank-decayed, from the server's `recent` list
 *    (this app scrobbles, so its own plays are included);
 *  - relevance: how many albums the collection has for the genre (`getGenres`);
 *  - randomness: two slots drawn from the remainder with a day-stable seed, avoiding
 *    genres shown in the last week.
 *
 * Pure and deterministic for a given [seed], so it is unit-tested without Android.
 */
object HomeGenreSelection {
    const val PICK_COUNT = 6

    /** Number of color accents the UI provides. */
    const val ACCENT_COUNT = 8

    private const val SCORED_SLOTS = PICK_COUNT - 2
    private const val RANK_LIMIT = 24
    private const val RECENCY_WEIGHT = 0.6
    private const val RELEVANCE_WEIGHT = 0.4
    private const val RECENCY_HALF_LIFE_RANK = 15.0
    private const val SECONDARY_GENRE_WEIGHT = 0.5
    private const val RANDOM_FLOOR = 0.05
    private const val RECENT_EXCLUSION_MS = 7L * 24 * 60 * 60 * 1000

    fun select(
        genres: List<Genre>,
        recentAlbums: List<AlbumID3>,
        seed: Long,
        lastShown: Map<String, Long>,
        now: Long,
    ): List<GenreTile> =
        rank(genres, recentAlbums, seed, lastShown, now)
            .take(PICK_COUNT)
            .map { genre ->
                val name = genre.genre.orEmpty()
                GenreTile(name, genre.albumCount, accentIndex(name))
            }

    fun accentIndex(name: String): Int =
        Math.floorMod(name.lowercase().hashCode(), ACCENT_COUNT)

    /**
     * Ordered candidates for the row: the top scored genres first, then a
     * day-seeded weighted-random permutation of the rest. The caller walks this
     * list and keeps the first [PICK_COUNT] that the server actually has albums for.
     */
    fun rank(
        genres: List<Genre>,
        recentAlbums: List<AlbumID3>,
        seed: Long,
        lastShown: Map<String, Long>,
        now: Long,
        limit: Int = RANK_LIMIT,
    ): List<Genre> {
        val candidates = cleanCandidates(genres)
        if (candidates.isEmpty()) return emptyList()

        val hasAlbumCounts = candidates.any { it.albumCount > 0 }
        val hasSongCounts = candidates.any { it.songCount > 0 }

        fun relevance(genre: Genre): Double = when {
            hasAlbumCounts -> normalize(genre.albumCount, candidates.maxOf { it.albumCount })
            hasSongCounts -> normalize(genre.songCount, candidates.maxOf { it.songCount })
            else -> 0.5
        }

        val recencyByGenre = recencyWeights(recentAlbums)
        val maxRecency = candidates.maxOf { recencyByGenre[it.key()] ?: 0.0 }

        fun recency(genre: Genre): Double {
            if (maxRecency <= 0.0) return 0.0
            return (recencyByGenre[genre.key()] ?: 0.0) / maxRecency
        }

        val scored = candidates
            .map { genre ->
                ScoredGenre(
                    genre,
                    RECENCY_WEIGHT * recency(genre) + RELEVANCE_WEIGHT * relevance(genre),
                )
            }
            .sortedWith(
                compareByDescending<ScoredGenre> { it.score }
                    .thenBy { it.genre.genre?.lowercase().orEmpty() },
            )

        val ordered = scored.take(SCORED_SLOTS).map { it.genre }.toMutableList()
        val pickedNames = ordered.map { it.key() }.toHashSet()

        val remainder = scored.drop(SCORED_SLOTS)
            .map { it.genre }
            .filter { it.key() !in pickedNames }

        val notShownRecently = remainder.filter {
            val shownAt = lastShown[it.key()] ?: 0L
            shownAt < now - RECENT_EXCLUSION_MS
        }
        // Only honor the anti-repetition window when it leaves enough to fill the row.
        val pool = (if (notShownRecently.size >= PICK_COUNT - ordered.size) notShownRecently else remainder)
            .toMutableList()

        val random = Random(seed)
        while (ordered.size < limit && pool.isNotEmpty()) {
            val weights = pool.map { RANDOM_FLOOR + relevance(it) }
            var draw = random.nextDouble(weights.sum())
            var index = pool.lastIndex
            for (i in weights.indices) {
                draw -= weights[i]
                if (draw <= 0.0) {
                    index = i
                    break
                }
            }
            ordered.add(pool.removeAt(index))
        }

        return ordered
    }

    private fun cleanCandidates(genres: List<Genre>): List<Genre> {
        val byKey = LinkedHashMap<String, Genre>()
        for (genre in genres) {
            val name = genre.genre?.trim().orEmpty()
            if (name.isEmpty() || name.equals("unknown", ignoreCase = true)) continue
            val existing = byKey[genre.key()]
            if (existing == null || genre.albumCount > existing.albumCount) {
                byKey[genre.key()] = genre
            }
        }

        val hasAlbumCounts = byKey.values.any { it.albumCount > 0 }
        val hasSongCounts = byKey.values.any { it.songCount > 0 }
        return byKey.values.filter {
            when {
                hasAlbumCounts -> it.albumCount > 0
                hasSongCounts -> it.songCount > 0
                else -> true
            }
        }
    }

    /** genre key -> rank-decayed weight. */
    private fun recencyWeights(albums: List<AlbumID3>): Map<String, Double> {
        val weights = HashMap<String, Double>()
        albums.forEachIndexed { rank, album ->
            val decay = 0.5.pow(rank / RECENCY_HALF_LIFE_RANK)
            val primary = album.genre?.trim().orEmpty()
            if (primary.isNotEmpty()) {
                weights[primary.lowercase()] = (weights[primary.lowercase()] ?: 0.0) + decay
            }
            album.genres?.forEach { item ->
                val name = item.name?.trim().orEmpty()
                if (name.isNotEmpty() && !name.equals(primary, ignoreCase = true)) {
                    weights[name.lowercase()] =
                        (weights[name.lowercase()] ?: 0.0) + decay * SECONDARY_GENRE_WEIGHT
                }
            }
        }
        return weights
    }

    private fun normalize(value: Int, max: Int): Double =
        if (max <= 0) 0.0 else ln(1.0 + value) / ln(1.0 + max)

    private fun Genre.key(): String = genre?.trim()?.lowercase().orEmpty()

    private data class ScoredGenre(val genre: Genre, val score: Double)
}
