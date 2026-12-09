package com.github.pandeiro.tempore.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.media3.session.MediaBrowser
import com.eddyizm.tempus.R
import com.eddyizm.tempus.service.MediaManager
import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.ArtistID3
import com.eddyizm.tempus.subsonic.models.Child
import com.eddyizm.tempus.subsonic.models.Genre
import com.eddyizm.tempus.subsonic.models.Playlist
import com.eddyizm.tempus.ui.activity.MainActivity
import com.eddyizm.tempus.util.Constants
import com.eddyizm.tempus.util.MusicUtil
import com.eddyizm.tempus.util.Preferences
import com.eddyizm.tempus.viewmodel.HomeViewModel
import com.google.common.util.concurrent.ListenableFuture

/**
 * The fork-owned Home (music) tab (spec §9.3), swapped in at HomeFragment with a
 * one-line change. Fixed section order:
 * Jump back in · Continue listening · New in your library · Mixes · Rediscover ·
 * Pinned playlists. Radio and Podcasts stay as separate tabs; starred content
 * moves to Library → Liked in P5.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class HomeTabTemporeFragment : Fragment() {

    private val homeViewModel: HomeViewModel by lazy {
        ViewModelProvider(requireActivity()).get(HomeViewModel::class.java)
    }
    private val temporeHomeViewModel: TemporeHomeViewModel by lazy {
        ViewModelProvider(requireActivity()).get(TemporeHomeViewModel::class.java)
    }

    private var composeView: ComposeView? = null

    // Continue listening is not LiveData: it is read from preferences and refreshed
    // once the server bookmark sync lands.
    private var continueListening by mutableStateOf<List<Preferences.ResumePoint>>(emptyList())

    // One live observer per async play action, replaced on re-click so a fast
    // double tap cannot start two queues (same pattern as the player's Radio).
    private var mixObserver: androidx.lifecycle.Observer<List<Child>>? = null
    private var shuffleObserver: androidx.lifecycle.Observer<List<Child>>? = null
    private var mixMixLiveData: androidx.lifecycle.LiveData<List<Child>>? = null
    private var shuffleLiveData: androidx.lifecycle.LiveData<List<Child>>? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = ComposeView(requireContext()).also { composeView = it }
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        view.setContent { TemporeHomeContent() }
        return view
    }


    /**
     * Null-safe observeAsState: the upstream samples deliver onChanged(null) as their
     * first emission, which must not reach these non-null Kotlin lists (crash on
     * device 2026-12-08: List.size() on null during the first composition).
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

    @Composable
    private fun TemporeHomeContent() {
        val lifecycleOwner = LocalLifecycleOwner.current
        val activity = activity as? MainActivity

        // Upstream HomeViewModel samples start as new MutableLiveData<>(null), so their
        // first observer receives onChanged(null) (upstream observers treat null as
        // "hide"). observeAsState would hand that null straight into these non-null
        // Kotlin lists, hence the null-safe read.
        // Plain remember (not saveable): Home always opens at the top. The default
        // LazyColumn state is rememberSaveable and ComposeView restores it through
        // the fragment's saved-instance-state chain, which dropped the app back
        // mid-scroll on relaunch (device-reported 2026-12-09).
        val listState = androidx.compose.runtime.remember { androidx.compose.foundation.lazy.LazyListState() }
        val jumpLocal by temporeHomeViewModel.localRecentAlbums.observeAsState(emptyList())
        val serverRecent = homeViewModel.getRecentlyPlayedAlbumList(lifecycleOwner).observeAsStateSafe(emptyList())
        val mixSeeds by temporeHomeViewModel.mixSeeds.observeAsState(emptyList())
        val newestAlbums = homeViewModel.getMostRecentlyAddedAlbums(lifecycleOwner).observeAsStateSafe(emptyList())
        val rediscover = homeViewModel.getChronologySample(lifecycleOwner).observeAsStateSafe(emptyList())
        val pinnedPlaylists = homeViewModel.getPinnedPlaylists(lifecycleOwner).observeAsStateSafe(emptyList())
        val genreTiles by temporeHomeViewModel.genreTiles.observeAsState(emptyList())

        LaunchedEffect(serverRecent) {
            temporeHomeViewModel.setRecentAlbums(serverRecent)
        }

        val jumpBackIn = remember(jumpLocal, serverRecent) {
            mergeJumpBackIn(jumpLocal, serverRecent)
        }

        val callbacks = TemporeHomeCallbacks(
            onSeeAllRecent = { navigateToAlbumList(Constants.ALBUM_RECENTLY_PLAYED) },
            onSeeAllNewest = { navigateToAlbumList(Constants.ALBUM_RECENTLY_ADDED) },
            onAlbumClick = { tile -> openAlbum(tile) },
            onResumePointClick = { point ->
                temporeHomeViewModel.resume(activity?.getMediaBrowserListenableFuture(), point)
            },
            onMixClick = { seed -> startMix(seed) },
            onShuffleAll = { shuffleAll() },
            onRediscoverClick = { songs, index ->
                val queue: List<Child> = ArrayList<Child>(songs)
                MusicUtil.ratingFilter(queue)
                val future: ListenableFuture<MediaBrowser>? = activity?.getMediaBrowserListenableFuture()
                if (future != null && queue.isNotEmpty()) {
                    MediaManager.startQueue(future, queue, index)
                    activity?.setBottomSheetInPeek(true)
                }
            },
            onPlaylistClick = { playlist ->
                val bundle = Bundle().apply { putParcelable(Constants.PLAYLIST_OBJECT, playlist) }
                activity?.navController?.navigate(R.id.playlistPageFragment, bundle)
            },
            onGenreClick = { tile ->
                val genre = Genre(genre = tile.name, albumCount = tile.albumCount)
                val bundle = Bundle().apply {
                    putString(Constants.ALBUM_BY_GENRE, Constants.ALBUM_BY_GENRE)
                    putParcelable(Constants.GENRE_OBJECT, genre)
                }
                activity?.navController?.navigate(R.id.albumListPageFragment, bundle)
            },
            onSeeAllGenres = {
                activity?.navController?.navigate(R.id.genreCatalogueFragment)
            },
        )

        TemporeHomeScreen(
            listState = listState,
            jumpBackIn = jumpBackIn,
            continueListening = continueListening,
            newestAlbums = newestAlbums,
            mixSeeds = mixSeeds,
            rediscover = rediscover,
            rediscoverPeriodLabel = getString(R.string.home_title_last_week),
            genreTiles = genreTiles,
            pinnedPlaylists = pinnedPlaylists,
            callbacks = callbacks,
        )
    }

    override fun onStart() {
        super.onStart()
        temporeHomeViewModel.observeLocalHistory(viewLifecycleOwner)
        temporeHomeViewModel.observeGenreCatalog(viewLifecycleOwner)
        refreshContinueListening()
        // Sync from server bookmarks (async) so cross-device resume points appear too.
        com.eddyizm.tempus.repository.QueueRepository().syncBookmarksFromServer { refreshContinueListening() }
    }

    override fun onStop() {
        if (mixObserver != null) mixMixLiveData?.removeObserver(mixObserver!!)
        if (shuffleObserver != null) shuffleLiveData?.removeObserver(shuffleObserver!!)
        mixObserver = null
        shuffleObserver = null
        super.onStop()
    }

    private fun refreshContinueListening() {
        continueListening = Preferences.getContinueListening()
    }

    /** Local history first, then the server's `recent` list to fill up to 8 tiles. */
    private fun mergeJumpBackIn(
        local: List<TemporeHomeViewModel.Tile>,
        serverRecent: List<AlbumID3>,
    ): List<TemporeHomeViewModel.Tile> {
        val seen = HashSet<String>()
        val merged = ArrayList<TemporeHomeViewModel.Tile>()
        for (tile in local) {
            if (merged.size >= TemporeHomeViewModel.JUMP_BACK_IN_LOCAL_LIMIT) break
            if (seen.add(tile.id)) merged.add(tile)
        }
        for (album in serverRecent) {
            if (merged.size >= TemporeHomeViewModel.JUMP_BACK_IN_LOCAL_LIMIT) break
            val id = album.id ?: continue
            if (seen.add(id)) {
                merged.add(
                    TemporeHomeViewModel.Tile(
                        id = id,
                        title = album.name.orEmpty(),
                        subtitle = album.artist.orEmpty(),
                        coverArtId = album.coverArtId,
                        artistId = album.artistId,
                    )
                )
            }
        }
        return merged
    }

    private fun navigateToAlbumList(listKey: String) {
        val activity = activity as? MainActivity ?: return
        val bundle = Bundle().apply { putString(listKey, listKey) }
        activity.navController.navigate(R.id.action_homeFragment_to_albumListPageFragment, bundle)
    }

    /** Minimal album is enough: the page fetches the full album by id. */
    private fun openAlbum(tile: TemporeHomeViewModel.Tile) {
        val activity = activity as? MainActivity ?: return
        val album = AlbumID3(
            id = tile.id,
            name = tile.title,
            artist = tile.subtitle,
            artistId = tile.artistId,
            coverArtId = tile.coverArtId,
        )
        val bundle = Bundle().apply { putParcelable(Constants.ALBUM_OBJECT, album) }
        activity.navController.navigate(R.id.albumPageFragment, bundle)
    }

    /**
     * Mix from an artist seed, generated when tapped (spec §9.3 item 4): replace the
     * queue, like the track menu's instant mix.
     */
    private fun startMix(seed: TemporeHomeViewModel.Tile) {
        val activity = activity as? MainActivity ?: return
        val future = activity.getMediaBrowserListenableFuture()
        if (future == null) return
        Toast.makeText(requireContext(), R.string.tempore_home_generating_mix, Toast.LENGTH_SHORT).show()

        val artist = ArtistID3(id = seed.id, name = seed.title)
        val live = homeViewModel.getArtistInstantMix(viewLifecycleOwner, artist)
        if (mixObserver != null) mixMixLiveData?.removeObserver(mixObserver!!)
        mixMixLiveData = live
        mixObserver = androidx.lifecycle.Observer { songs ->
            if (songs.isEmpty()) return@Observer
            MusicUtil.ratingFilter(songs)
            MediaManager.startQueue(future, songs, 0)
            activity.setBottomSheetInPeek(true)
            live.removeObserver(mixObserver!!)
        }
        live.observe(viewLifecycleOwner, mixObserver!!)
    }

    /** Discovery's shuffle all: a random sample of the library as the queue. */
    private fun shuffleAll() {
        val activity = activity as? MainActivity ?: return
        val future = activity.getMediaBrowserListenableFuture()
        if (future == null) return
        val live = homeViewModel.getRandomShuffleSample()
        if (shuffleObserver != null) shuffleLiveData?.removeObserver(shuffleObserver!!)
        shuffleLiveData = live
        shuffleObserver = androidx.lifecycle.Observer { songs ->
            if (songs.isEmpty()) return@Observer
            MusicUtil.ratingFilter(songs)
            MediaManager.startQueue(future, songs, 0)
            activity.setBottomSheetInPeek(true)
        }
        live.observe(viewLifecycleOwner, shuffleObserver!!)
    }
}
