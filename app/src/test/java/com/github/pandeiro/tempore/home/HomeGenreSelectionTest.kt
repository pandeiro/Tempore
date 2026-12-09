package com.github.pandeiro.tempore.home

import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.Genre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGenreSelectionTest {

    private val now = 1_800_000_000_000L

    private fun genre(name: String, albums: Int, songs: Int = albums * 10) =
        Genre(genre = name, albumCount = albums, songCount = songs)

    private fun album(genre: String, id: String = genre) = AlbumID3(id = id, genre = genre)

    @Test
    fun emptyGenresReturnEmpty() {
        assertTrue(HomeGenreSelection.select(emptyList(), emptyList(), 1L, emptyMap(), now).isEmpty())
    }

    @Test
    fun filtersBlankAndUnknownGenres() {
        val genres = listOf(genre("", 5), genre("  ", 5), genre("Unknown", 5), genre("Rock", 5))

        val tiles = HomeGenreSelection.select(genres, emptyList(), 1L, emptyMap(), now)

        assertEquals(listOf("Rock"), tiles.map { it.name })
    }

    @Test
    fun withoutRecentsTheLargestGenresLead() {
        val genres = (1..10).map { genre("g$it", it) }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 42L, emptyMap(), now)

        assertEquals(6, tiles.size)
        assertEquals(listOf("g10", "g9", "g8", "g7"), tiles.take(4).map { it.name })
    }

    @Test
    fun aRecentlyPlayedGenreLeadsEvenWhenSmall() {
        val genres = listOf(genre("Rock", 100), genre("Jazz", 1))

        val tiles = HomeGenreSelection.select(genres, listOf(album("Jazz")), 7L, emptyMap(), now)

        assertEquals("Jazz", tiles.first().name)
        assertTrue(tiles.any { it.name == "Rock" })
    }

    @Test
    fun sameSeedProducesTheSameRow() {
        val genres = (1..20).map { genre("g$it", 5) }

        val first = HomeGenreSelection.select(genres, emptyList(), 99L, emptyMap(), now)
        val second = HomeGenreSelection.select(genres, emptyList(), 99L, emptyMap(), now)

        assertEquals(first, second)
    }

    @Test
    fun neverRepeatsAGenre() {
        val genres = (1..12).map { genre("g$it", 5) }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 3L, emptyMap(), now)

        assertEquals(6, tiles.size)
        assertEquals(tiles.size, tiles.map { it.name }.toSet().size)
    }

    @Test
    fun randomSlotsSkipGenresShownRecently() {
        val genres = (1..4).map { genre("big$it", 100) } + (1..6).map { genre("small$it", 1) }
        val shown = (1..4).associate { "small$it" to now - 1000L }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 11L, shown, now)

        val names = tiles.map { it.name }
        assertTrue(names.take(4).all { it.startsWith("big") })
        for (i in 1..4) {
            assertFalse(names.contains("small$i"))
        }
    }

    @Test
    fun fallsBackToSongCountsWhenAlbumCountsAreZero() {
        val genres = (1..5).map { genre("g$it", albums = 0, songs = it) }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 5L, emptyMap(), now)

        assertEquals("g5", tiles.first().name)
        assertEquals(5, tiles.size)
    }

    @Test
    fun keepsEverythingWhenTheServerReportsNoCounts() {
        val genres = (1..8).map { genre("g$it", albums = 0, songs = 0) }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 5L, emptyMap(), now)

        assertEquals(6, tiles.size)
    }

    @Test
    fun rankReturnsEnoughCandidatesToBackfillTheRow() {
        val genres = (1..20).map { genre("g$it", 5) }

        val ranked = HomeGenreSelection.rank(genres, emptyList(), 3L, emptyMap(), now)

        assertEquals(20, ranked.size)
        assertTrue(ranked.size > HomeGenreSelection.PICK_COUNT)
    }

    @Test
    fun returnsWhatExistsWhenThereAreFewerThanSixGenres() {
        val genres = (1..3).map { genre("g$it", it) }

        val tiles = HomeGenreSelection.select(genres, emptyList(), 5L, emptyMap(), now)

        assertEquals(3, tiles.size)
    }

    @Test
    fun dedupesGenresIgnoringCaseAndKeepsTheLargerCount() {
        val genres = listOf(genre("Shoegaze", 2), genre("shoegaze", 9))

        val tiles = HomeGenreSelection.select(genres, emptyList(), 5L, emptyMap(), now)

        assertEquals(1, tiles.size)
        assertEquals("shoegaze", tiles[0].name)
        assertEquals(9, tiles[0].albumCount)
        assertTrue(tiles[0].accentIndex in 0 until HomeGenreSelection.ACCENT_COUNT)
    }
}
