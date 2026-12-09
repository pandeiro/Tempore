package com.github.pandeiro.tempore.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.eddyizm.tempus.model.Chronology
import com.eddyizm.tempus.repository.AlbumRepository
import com.eddyizm.tempus.repository.ChronologyRepository
import com.eddyizm.tempus.service.MediaManager
import com.eddyizm.tempus.subsonic.models.Child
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

    private val _localRecentAlbums = MutableLiveData<List<Tile>>(emptyList())
    val localRecentAlbums: LiveData<List<Tile>> = _localRecentAlbums

    private val _mixSeeds = MutableLiveData<List<Tile>>(emptyList())
    val mixSeeds: LiveData<List<Tile>> = _mixSeeds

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
        const val JUMP_BACK_IN_LOCAL_LIMIT = 8
        const val MIX_SEED_LIMIT = 4
    }
}
