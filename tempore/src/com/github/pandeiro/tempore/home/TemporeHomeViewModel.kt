package com.github.pandeiro.tempore.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.eddyizm.tempus.model.Chronology
import com.eddyizm.tempus.repository.AlbumRepository
import com.eddyizm.tempus.repository.ChronologyRepository
import com.eddyizm.tempus.repository.GenreRepository
import com.eddyizm.tempus.service.MediaManager
import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.Child
import com.eddyizm.tempus.subsonic.models.Genre
import com.eddyizm.tempus.util.Preferences
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.session.MediaBrowser

/**
 * Local-play-history derived content for the fork-owned Home tab (spec §9.3):
 * the "Jump back in" tiles and the "Mixes" seed artists both come from the
 * Room chronology table (one row per played track, written by the service),
 * the same store that powers upstream's Flashback.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TemporeHomeViewModel(application: Application) : AndroidViewModel(application) {

    /** One tile: an album (Jump back in) or an artist (Mixes seed). */
    data class Tile(
        val id: String,
        val title: String,
        val subtitle: String,
        val coverArtId: String?,
        val artistId: String? = null,
    )

    private val chronologyDao =
        com.eddyizm.tempus.database.AppDatabase.getInstance().chronologyDao()
    private val albumRepository = AlbumRepository()
    private val genreRepository = GenreRepository()

    private val _localRecentAlbums = MutableLiveData<List<Tile>>(emptyList())
    val localRecentAlbums: LiveData<List<Tile>> = _localRecentAlbums

    private val _mixSeeds = MutableLiveData<List<Tile>>(emptyList())
    val mixSeeds: LiveData<List<Tile>> = _mixSeeds

    private val _genreTiles = MutableLiveData<List<GenreTile>>(emptyList())
    val genreTiles: LiveData<List<GenreTile>> = _genreTiles

    private var genreCatalog: List<Genre>? = null
    private var recentAlbums: List<AlbumID3> = emptyList()
    private var genreCatalogObserved = false
    private var genreSelectionGeneration = 0

    /** Genres for the Home row, sorted by the server. Recomputed once per load. */
    fun observeGenreCatalog(owner: LifecycleOwner) {
        if (genreCatalogObserved) return
        genreCatalogObserved = true
        genreRepository.getGenres(false, -1).observe(owner) { genres ->
            genreCatalog = genres.orEmpty()
            recomputeGenreTiles()
        }
    }

    /** The server's recently played albums, already fetched for Jump back in. */
    fun setRecentAlbums(albums: List<AlbumID3>) {
        if (albums.map { it.id } == recentAlbums.map { it.id }) return
        recentAlbums = albums
        recomputeGenreTiles()
    }

    private fun recomputeGenreTiles() {
        val genres = genreCatalog ?: return
        val now = System.currentTimeMillis()
        val dayKey = TemporeHomePrefs.dayKey(now)
        val serverId = Preferences.getServerId()
        val picksKey = TemporeHomePrefs.picksKey(dayKey, serverId)
        val context = getApplication<Application>()
        val generation = ++genreSelectionGeneration

        // The recent list can arrive empty while its fetch is in flight. Only freeze
        // the day's picks once there is real recency data, otherwise keep recomputing.
        if (recentAlbums.isNotEmpty()) {
            val cached = TemporeHomePrefs.loadPicks(context, picksKey)
            if (cached != null) {
                _genreTiles.value = cached
                return
            }
        }

        val lastShown = TemporeHomePrefs.loadLastShown(context)
        val seed = (dayKey + (serverId ?: "")).hashCode().toLong()
        val ranked = HomeGenreSelection.rank(genres, recentAlbums, seed, lastShown, now)
        validateGenres(ranked, 0, ArrayList(), generation, now, context, picksKey)
    }

    /**
     * Walk the ranked candidates and keep the first six the server really has albums
     * for. getGenres' albumCount is tag-aggregated (a song's genre can inflate it), so
     * the byGenre probe is the only count that matches what the detail page will list.
     */
    private fun validateGenres(
        ranked: List<Genre>,
        index: Int,
        accepted: MutableList<GenreTile>,
        generation: Int,
        now: Long,
        context: Context,
        picksKey: String,
    ) {
        if (generation != genreSelectionGeneration) return
        if (accepted.size >= HomeGenreSelection.PICK_COUNT || index >= ranked.size) {
            _genreTiles.value = accepted
            if (accepted.isNotEmpty() && recentAlbums.isNotEmpty()) {
                TemporeHomePrefs.savePicks(context, picksKey, accepted)
                val updated = TemporeHomePrefs.loadLastShown(context)
                accepted.forEach { updated[it.name.lowercase()] = now }
                TemporeHomePrefs.saveLastShown(context, updated)
            }
            return
        }

        val name = ranked[index].genre.orEmpty()
        albumRepository.getAlbumsByGenreCheck(name) { check ->
            if (generation != genreSelectionGeneration) return@getAlbumsByGenreCheck
            if (check == null) {
                // Network/API failure: keep what we have rather than claim anything.
                _genreTiles.value = accepted
                return@getAlbumsByGenreCheck
            }
            if (check.hasAlbums) {
                val total = check.total
                accepted.add(
                    GenreTile(
                        name = name,
                        albumCount = if (total >= 0) minOf(total, ALBUM_PAGE_LIMIT) else -1,
                        accentIndex = HomeGenreSelection.accentIndex(name),
                        capped = total >= ALBUM_PAGE_LIMIT,
                    )
                )
            }
            validateGenres(ranked, index + 1, accepted, generation, now, context, picksKey)
        }
    }

    /** Newest-first local history of this server, deduped per album and per artist. */
    fun observeLocalHistory(owner: LifecycleOwner) {
        chronologyDao.getLastPlayed(Preferences.getServerId(), HISTORY_LOOKBACK)
            .observe(owner) { plays -> recompute(plays) }
    }

    private fun recompute(plays: List<Chronology>?) {
        val recentPlays = plays.orEmpty()
        val albums = LinkedHashMap<String, Tile>()
        val artists = LinkedHashMap<String, Tile>()
        for (play in recentPlays) {
            val albumId = play.albumId
            if (!albumId.isNullOrEmpty() && !albums.containsKey(albumId)) {
                albums[albumId] = Tile(
                    id = albumId,
                    title = play.album.orEmpty(),
                    subtitle = play.albumArtist ?: play.artist.orEmpty(),
                    coverArtId = play.coverArtId,
                    artistId = play.artistId,
                )
            }
            val artistId = play.artistId
            if (!artistId.isNullOrEmpty() && !artists.containsKey(artistId)) {
                artists[artistId] = Tile(
                    id = artistId,
                    title = play.albumArtist ?: play.artist.orEmpty(),
                    subtitle = "",
                    coverArtId = play.coverArtId,
                )
            }
        }
        _localRecentAlbums.value = albums.values.take(JUMP_BACK_IN_LOCAL_LIMIT)
        _mixSeeds.value = artists.values.take(MIX_SEED_LIMIT)
    }

    /**
     * Resume a continue-listening card, DSub-style: fetch the album/audiobook's
     * tracks, start at the saved track with the saved position, and let the queue
     * run on. A point without an album id (radio, single track) resumes alone.
     */
    fun resume(mediaBrowserListenableFuture: ListenableFuture<MediaBrowser>?, resumePoint: Preferences.ResumePoint) {
        if (mediaBrowserListenableFuture == null) return
        val albumId = resumePoint.albumId
        if (albumId == null) {
            playSingle(mediaBrowserListenableFuture, resumePoint)
            return
        }
        albumRepository.getAlbumTracks(albumId) { tracks ->
            if (tracks.isNullOrEmpty()) {
                playSingle(mediaBrowserListenableFuture, resumePoint)
                return@getAlbumTracks
            }
            var index = 0
            var position = 0L
            for (i in tracks.indices) {
                if (resumePoint.id == tracks[i].id) {
                    index = i
                    position = resumePoint.position
                    tracks[i].type = resumePoint.type
                    break
                }
            }
            MediaManager.startQueue(mediaBrowserListenableFuture, tracks, index, position)
        }
    }

    private fun playSingle(mediaBrowserListenableFuture: ListenableFuture<MediaBrowser>, resumePoint: Preferences.ResumePoint) {
        // A minimal Child with just the id is enough to stream; pass the saved
        // position explicitly so only an explicit resume seeks, never a normal
        // queue start (same contract as ContinueListeningAdapter).
        val child = Child(resumePoint.id)
        child.title = resumePoint.title
        child.album = resumePoint.album
        child.artist = resumePoint.artist
        child.albumId = resumePoint.albumId
        child.coverArtId = resumePoint.coverArtId
        child.type = resumePoint.type
        MediaManager.startQueue(mediaBrowserListenableFuture, listOf(child), 0, resumePoint.position)
    }

    companion object {
        private const val HISTORY_LOOKBACK = 60
        private const val ALBUM_PAGE_LIMIT = 500
        const val JUMP_BACK_IN_LOCAL_LIMIT = 8
        const val MIX_SEED_LIMIT = 4
    }
}
