package com.github.pandeiro.tempore.library

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.util.UnstableApi
import com.eddyizm.tempus.R
import com.eddyizm.tempus.repository.AlbumRepository
import com.eddyizm.tempus.repository.ArtistRepository
import com.eddyizm.tempus.repository.PlaylistRepository
import com.eddyizm.tempus.repository.SongRepository
import com.eddyizm.tempus.service.MediaManager
import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.ArtistID3
import com.eddyizm.tempus.subsonic.models.Child
import com.eddyizm.tempus.subsonic.models.Playlist
import com.eddyizm.tempus.ui.activity.MainActivity
import com.eddyizm.tempus.util.Constants
import com.eddyizm.tempus.util.MusicUtil
import com.eddyizm.tempus.util.Preferences

/**
 * The fork-owned Library screen (spec §9.6), hooked in by swapping the destination
 * class in the S6 nav graph. Chips: Playlists · Albums · Artists · Liked ·
 * Downloaded; Folders and Genres stay on their existing catalogue destinations.
 * Sort and grid/list layout are remembered per chip.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class TemporeLibraryFragment : Fragment() {

    private val albumRepository = AlbumRepository()
    private val artistRepository = ArtistRepository()
    private val playlistRepository = PlaylistRepository()
    private val songRepository = SongRepository()

    private var composeView: ComposeView? = null

    private var selectedChip by mutableStateOf(TemporeLibraryChip.PLAYLISTS)
    private var sort by mutableStateOf(TemporeLibrarySort.AZ)
    private var isGrid by mutableStateOf(true)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        selectedChip = TemporeLibraryChip.PLAYLISTS
        val context = requireContext()
        sort = TemporeLibraryPrefs.loadSort(context, selectedChip)
        isGrid = TemporeLibraryPrefs.loadGrid(context, selectedChip)

        val view = ComposeView(requireContext()).also { composeView = it }
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        view.setContent { TemporeLibraryContent() }
        return view
    }


    /**
     * Null-safe observeAsState (see HomeTabTemporeFragment): a null emission from an
     * upstream sample must not reach these non-null Kotlin lists.
     */
    @androidx.compose.runtime.Composable
    private fun <T> androidx.lifecycle.LiveData<T>.observeAsStateSafe(default: T): T {
        val state = observeAsState(default)
        return state.value ?: default
    }

    override fun onDestroyView() {
        composeView = null
        super.onDestroyView()
    }

    @androidx.compose.runtime.Composable
    private fun TemporeLibraryContent() {
        val activity = activity as? MainActivity
        val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current

        // Null-safe reads: some upstream repository LiveData start as new
        // MutableLiveData<>(null) and would deliver onChanged(null) to the first
        // observer, leaking through into these non-null Kotlin lists.
        // remember() pins each repository LiveData to this composition: these
        // repository methods return a FRESH LiveData (and fire a fresh request)
        // on every call, so calling them inline recomposed forever, always
        // observing a still-empty instance (Library -> Albums stayed empty).
        val playlists = remember { playlistRepository.getPlaylists(false, 0) }.observeAsStateSafe(emptyList())
        val albums = remember(sort) { albumRepository.getAlbums(albumType(sort), ALBUM_FETCH, null, null) }
            .observeAsStateSafe(emptyList())
        val artists = remember { artistRepository.getArtists(false, 0) }.observeAsStateSafe(emptyList())
        val starredAlbums = remember { albumRepository.getStarredAlbums(false, 0) }.observeAsStateSafe(emptyList())
        val starredArtists = remember { artistRepository.getStarredArtists(false, 0) }.observeAsStateSafe(emptyList())
        val starredSongs = remember { songRepository.getStarredSongs(false, 0) }.observeAsStateSafe(emptyList())

        val sortedPlaylists = remember(playlists, sort) { sortPlaylists(playlists, sort) }
        val sortedArtists = remember(artists, sort) { sortArtists(artists, sort) }

        TemporeLibraryScreen(
            selectedChip = selectedChip,
            playlists = sortedPlaylists,
            albums = albums,
            artists = sortedArtists,
            starredAlbums = starredAlbums,
            starredArtists = starredArtists,
            likedSongsCount = starredSongs.size,
            sort = sort,
            isGrid = isGrid,
            callbacks = TemporeLibraryCallbacks(
                onChipSelected = { chip ->
                    selectedChip = chip
                    sort = TemporeLibraryPrefs.loadSort(requireContext(), chip)
                    isGrid = TemporeLibraryPrefs.loadGrid(requireContext(), chip)
                    if (chip == TemporeLibraryChip.DOWNLOADED) {
                        // Nothing inline: the chip opens the existing Downloads screen,
                        // where all of its actions live (spec §9.5).
                        activity?.navController?.navigate(R.id.downloadFragment)
                        selectedChip = TemporeLibraryChip.LIKED
                        sort = TemporeLibraryPrefs.loadSort(requireContext(), TemporeLibraryChip.LIKED)
                        isGrid = TemporeLibraryPrefs.loadGrid(requireContext(), TemporeLibraryChip.LIKED)
                    }
                },
                onSortSelected = { chip, next ->
                    sort = next
                    TemporeLibraryPrefs.saveSort(requireContext(), chip, next)
                },
                onLayoutToggled = { chip ->
                    isGrid = !isGrid
                    TemporeLibraryPrefs.saveGrid(requireContext(), chip, isGrid)
                },
                onFolders = {
                    activity?.navController?.navigate(R.id.indexFragment)
                },
                onGenres = {
                    activity?.navController?.navigate(R.id.action_libraryFragment_to_genreCatalogueFragment)
                },
                onPlaylistClick = { playlist ->
                    val bundle = Bundle().apply { putParcelable(Constants.PLAYLIST_OBJECT, playlist) }
                    activity?.navController?.navigate(R.id.playlistPageFragment, bundle)
                },
                onAlbumClick = { album ->
                    val bundle = Bundle().apply { putParcelable(Constants.ALBUM_OBJECT, album) }
                    activity?.navController?.navigate(R.id.albumPageFragment, bundle)
                },
                onArtistClick = { artist ->
                    val bundle = Bundle().apply { putParcelable(Constants.ARTIST_OBJECT, artist.strippedForNav()) }
                    activity?.navController?.navigate(R.id.artistPageFragment, bundle)
                },
                onLikedSongsPlay = {
                    val future = activity?.getMediaBrowserListenableFuture()
                    val queue: List<Child> = ArrayList<Child>(starredSongs)
                    if (future != null && queue.isNotEmpty()) {
                        MusicUtil.ratingFilter(queue)
                        MediaManager.startQueue(future, queue, 0)
                        activity?.setBottomSheetInPeek(true)
                    }
                },
            ),
        )
    }

    private fun albumType(sort: TemporeLibrarySort): String = when (sort) {
        TemporeLibrarySort.AZ -> "alphabeticalByName"
        TemporeLibrarySort.RECENTLY_ADDED -> "newest"
        TemporeLibrarySort.RECENTLY_PLAYED -> "recent"
    }

    private fun sortPlaylists(playlists: List<Playlist>, sort: TemporeLibrarySort): List<Playlist> {
        return when (sort) {
            TemporeLibrarySort.AZ -> playlists.sortedBy { it.name?.lowercase() ?: "" }
            TemporeLibrarySort.RECENTLY_ADDED -> playlists.sortedByDescending { it.changed?.time ?: it.created?.time ?: 0L }
            TemporeLibrarySort.RECENTLY_PLAYED -> playlists.sortedByDescending { it.lastPlayed ?: 0L }
        }
    }

    private fun sortArtists(artists: List<ArtistID3>, sort: TemporeLibrarySort): List<ArtistID3> {
        // ArtistID3 carries no play/add dates: only A–Z is meaningful (noted in PLAN).
        return artists.sortedBy { it.name?.lowercase() ?: "" }
    }

    companion object {
        private const val ALBUM_FETCH = 500
    }
}
