package com.eddyizm.tempus.ui.fragment;

import android.content.ComponentName;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.eddyizm.tempus.R;
import com.eddyizm.tempus.databinding.FragmentSearchBinding;
import com.eddyizm.tempus.helper.recyclerview.CustomLinearSnapHelper;
import com.eddyizm.tempus.interfaces.ClickCallback;
import com.eddyizm.tempus.service.MediaManager;
import com.eddyizm.tempus.service.MediaService;
import com.eddyizm.tempus.subsonic.models.Playlist;
import com.eddyizm.tempus.subsonic.models.AlbumID3;
import com.eddyizm.tempus.subsonic.models.ArtistID3;
import com.eddyizm.tempus.subsonic.models.Child;
import com.github.pandeiro.tempore.slsk.ui.SlskSeams;
import com.eddyizm.tempus.ui.activity.MainActivity;
import com.eddyizm.tempus.ui.adapter.AlbumAdapter;
import com.eddyizm.tempus.ui.adapter.ArtistAdapter;
import com.eddyizm.tempus.ui.adapter.SongHorizontalAdapter;
import com.eddyizm.tempus.ui.adapter.PlaylistHorizontalAdapter;
import com.eddyizm.tempus.util.Constants;
import com.eddyizm.tempus.viewmodel.PlaybackViewModel;
import com.eddyizm.tempus.viewmodel.SearchViewModel;
import com.eddyizm.tempus.subsonic.models.PlaylistWithSongs;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

@UnstableApi
public class SearchFragment extends Fragment implements ClickCallback {
    private static final String TAG = "SearchFragment";

    private FragmentSearchBinding bind;
    private MainActivity activity;
    private SearchViewModel searchViewModel;
    private PlaybackViewModel playbackViewModel;

    private ArtistAdapter artistAdapter;
    private AlbumAdapter albumAdapter;
    private SongHorizontalAdapter songHorizontalAdapter;
    private PlaylistHorizontalAdapter playlistHorizontalAdapter;
    private PlaylistHorizontalAdapter playlistResultsAdapter;

    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    // Filter chips + expandable sections (spec §9.4). currentFilter: all|songs|
    // albums|artists|playlists. Each section keeps the full accumulated list and
    // its fetch offset; collapsed it shows the first page horizontally.
    private static final int PAGE_SIZE = 20;
    private static final int FILTER_ALL = 0, FILTER_SONGS = 1, FILTER_ALBUMS = 2, FILTER_ARTISTS = 3, FILTER_PLAYLISTS = 4;
    private int currentFilter = FILTER_ALL;

    private String currentQuery = "";
    private String currentSearchToken = ""; // ignored pages from an older query are dropped

    private final List<ArtistID3> artistResults = new ArrayList<>();
    private final List<AlbumID3> albumResults = new ArrayList<>();
    private final List<Child> songResults = new ArrayList<>();
    private int artistOffset;
    private int albumOffset;
    private int songOffset;
    private boolean artistsExpanded;
    private boolean albumsExpanded;
    private boolean songsExpanded;
    private boolean artistLoading;
    private boolean albumLoading;
    private boolean songLoading;
    private boolean artistHasMore = true;
    private boolean albumHasMore = true;
    private boolean songHasMore = true;
    private boolean playlistsMatched = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = FragmentSearchBinding.inflate(inflater, container, false);
        View view = bind.getRoot();
        searchViewModel = new ViewModelProvider(requireActivity()).get(SearchViewModel.class);
        playbackViewModel = new ViewModelProvider(requireActivity()).get(PlaybackViewModel.class);

        initSearchResultView();
        initFilterChips();
        initSearchView();
        SlskSeams.attachSearchScreen(this, bind.searchBar, bind.searchView, bind.searchViewSuggestionContainer, bind.emptyResponseContainer, this::search);
        if (SlskSeams.shouldAutoShow(this)) inputFocus();

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        initializeMediaBrowser();

        MediaManager.registerPlaybackObserver(mediaBrowserListenableFuture, playbackViewModel);
        observePlayback();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (songHorizontalAdapter != null) setMediaBrowserListenableFuture();
    }

    @Override
    public void onStop() {
        releaseMediaBrowser();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void initSearchResultView() {
        // Artists
        bind.searchResultArtistRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        bind.searchResultArtistRecyclerView.setHasFixedSize(true);

        artistAdapter = new ArtistAdapter(this, false, false);
        bind.searchResultArtistRecyclerView.setAdapter(artistAdapter);

        CustomLinearSnapHelper artistSnapHelper = new CustomLinearSnapHelper();
        artistSnapHelper.attachToRecyclerView(bind.searchResultArtistRecyclerView);

        // Albums
        bind.searchResultAlbumRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        bind.searchResultAlbumRecyclerView.setHasFixedSize(true);

        albumAdapter = new AlbumAdapter(this);
        bind.searchResultAlbumRecyclerView.setAdapter(albumAdapter);

        CustomLinearSnapHelper albumSnapHelper = new CustomLinearSnapHelper();
        albumSnapHelper.attachToRecyclerView(bind.searchResultAlbumRecyclerView);

        // Songs
        bind.searchResultTracksRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));

        songHorizontalAdapter = new SongHorizontalAdapter(getViewLifecycleOwner(), this, true, false, null);
        setMediaBrowserListenableFuture();
        reapplyPlayback();

        bind.searchResultTracksRecyclerView.setAdapter(songHorizontalAdapter);

        bind.allsongsview.setLayoutManager(new LinearLayoutManager(requireContext()));
        bind.allsongsview.setHasFixedSize(true);

        playlistHorizontalAdapter = new PlaylistHorizontalAdapter(this);
        bind.allsongsview.setAdapter(playlistHorizontalAdapter);

        // Playlists matched on the device (spec §9.4)
        bind.searchResultPlaylistRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        bind.searchResultPlaylistRecyclerView.setHasFixedSize(true);
        bind.searchResultPlaylistRecyclerView.setNestedScrollingEnabled(false);
        playlistResultsAdapter = new PlaylistHorizontalAdapter(this);
        bind.searchResultPlaylistRecyclerView.setAdapter(playlistResultsAdapter);

        // Load more when an expanded section reaches its end
        bind.searchResultArtistRecyclerView.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull androidx.recyclerview.widget.RecyclerView recyclerView, int dx, int dy) {
                maybeLoadMoreArtists(recyclerView);
            }
        });
        bind.searchResultAlbumRecyclerView.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull androidx.recyclerview.widget.RecyclerView recyclerView, int dx, int dy) {
                maybeLoadMoreAlbums(recyclerView);
            }
        });
        bind.searchResultTracksRecyclerView.addOnScrollListener(new androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull androidx.recyclerview.widget.RecyclerView recyclerView, int dx, int dy) {
                maybeLoadMoreSongs(recyclerView);
            }
        });

        bind.searchArtistsSeeAll.setOnClickListener(v -> toggleSection(true));
        bind.searchAlbumsSeeAll.setOnClickListener(v -> toggleSection(false));
        bind.searchSongsSeeAll.setOnClickListener(v -> toggleSection(null));
    }

    /** Filter chips (spec §9.4): All · Songs · Albums · Artists · Playlists. */
    private void initFilterChips() {
        bind.searchFilterChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.filter_chip_all) currentFilter = FILTER_ALL;
            else if (id == R.id.filter_chip_songs) currentFilter = FILTER_SONGS;
            else if (id == R.id.filter_chip_albums) currentFilter = FILTER_ALBUMS;
            else if (id == R.id.filter_chip_artists) currentFilter = FILTER_ARTISTS;
            else if (id == R.id.filter_chip_playlists) currentFilter = FILTER_PLAYLISTS;
            applyFilter();
        });
    }

    private boolean filterShowsArtists() {
        return currentFilter == FILTER_ALL || currentFilter == FILTER_ARTISTS;
    }

    private boolean filterShowsAlbums() {
        return currentFilter == FILTER_ALL || currentFilter == FILTER_ALBUMS;
    }

    private boolean filterShowsSongs() {
        return currentFilter == FILTER_ALL || currentFilter == FILTER_SONGS;
    }

    private boolean filterShowsPlaylists() {
        return currentFilter == FILTER_ALL || currentFilter == FILTER_PLAYLISTS;
    }

    private void applyFilter() {
        if (bind == null) return;
        bind.searchArtistSector.setVisibility(filterShowsArtists() && !artistResults.isEmpty() ? View.VISIBLE : View.GONE);
        bind.searchAlbumSector.setVisibility(filterShowsAlbums() && !albumResults.isEmpty() ? View.VISIBLE : View.GONE);
        bind.searchSongSector.setVisibility(filterShowsSongs() && !songResults.isEmpty() ? View.VISIBLE : View.GONE);
        bind.searchPlaylistSector.setVisibility(filterShowsPlaylists() && playlistsMatched ? View.VISIBLE : View.GONE);
        updateTopResultVisibility();
    }

    private void updateTopResultVisibility() {
        if (bind == null) return;
        bind.searchTopResultSector.getRoot().setVisibility(
                currentFilter == FILTER_ALL && bind.searchTopResultSector.getRoot().getTag() != null
                        ? View.VISIBLE : View.GONE);
    }

    /**
     * See all / Show less (spec §9.4). Each section expands in place: the carousel
     * becomes a paged vertical list inside the results scroll. Albums and artists
     * switch to a 2-column grid; songs are already a vertical list.
     */
    private void toggleSection(Boolean artists) {
        if (bind == null) return;
        if (artists == null) {
            songsExpanded = !songsExpanded;
            if (songsExpanded) {
                songHorizontalAdapter.setItems(songResults);
                bind.searchSongsSeeAll.setText(R.string.search_show_less);
            } else {
                songHorizontalAdapter.setItems(songResults.size() > PAGE_SIZE ? songResults.subList(0, PAGE_SIZE) : songResults);
                bind.searchSongsSeeAll.setText(R.string.search_see_all);
            }
            return;
        }
        if (artists) {
            artistsExpanded = !artistsExpanded;
            if (artistsExpanded) {
                bind.searchResultArtistRecyclerView.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(requireContext(), 2));
                bind.searchResultArtistRecyclerView.setNestedScrollingEnabled(false);
                artistAdapter.setItems(artistResults);
                bind.searchArtistsSeeAll.setText(R.string.search_show_less);
            } else {
                resetArtistLayout();
                bind.searchArtistsSeeAll.setText(R.string.search_see_all);
            }
        } else {
            albumsExpanded = !albumsExpanded;
            if (albumsExpanded) {
                bind.searchResultAlbumRecyclerView.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(requireContext(), 2));
                bind.searchResultAlbumRecyclerView.setNestedScrollingEnabled(false);
                albumAdapter.setItems(albumResults);
                bind.searchAlbumsSeeAll.setText(R.string.search_show_less);
            } else {
                resetAlbumLayout();
                bind.searchAlbumsSeeAll.setText(R.string.search_see_all);
            }
        }
    }

    private void resetArtistLayout() {
        bind.searchResultArtistRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        bind.searchResultArtistRecyclerView.setNestedScrollingEnabled(true);
        artistAdapter.setItems(artistResults.size() > PAGE_SIZE ? artistResults.subList(0, PAGE_SIZE) : artistResults);
    }

    private void resetAlbumLayout() {
        bind.searchResultAlbumRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        bind.searchResultAlbumRecyclerView.setNestedScrollingEnabled(true);
        albumAdapter.setItems(albumResults.size() > PAGE_SIZE ? albumResults.subList(0, PAGE_SIZE) : albumResults);
    }

    private void maybeLoadMoreArtists(androidx.recyclerview.widget.RecyclerView recyclerView) {
        if (!artistsExpanded || artistLoading || !artistHasMore) return;
        androidx.recyclerview.widget.LinearLayoutManager lm = (androidx.recyclerview.widget.LinearLayoutManager) recyclerView.getLayoutManager();
        if (lm == null || !(lm instanceof androidx.recyclerview.widget.GridLayoutManager)) return;
        int last = lm.findLastVisibleItemPosition();
        if (last >= artistResults.size() - 4) fetchArtistPage();
    }

    private void maybeLoadMoreAlbums(androidx.recyclerview.widget.RecyclerView recyclerView) {
        if (!albumsExpanded || albumLoading || !albumHasMore) return;
        androidx.recyclerview.widget.LinearLayoutManager lm = (androidx.recyclerview.widget.LinearLayoutManager) recyclerView.getLayoutManager();
        if (lm == null || !(lm instanceof androidx.recyclerview.widget.GridLayoutManager)) return;
        int last = lm.findLastVisibleItemPosition();
        if (last >= albumResults.size() - 4) fetchAlbumPage();
    }

    private void maybeLoadMoreSongs(androidx.recyclerview.widget.RecyclerView recyclerView) {
        if (!songsExpanded || songLoading || !songHasMore) return;
        androidx.recyclerview.widget.LinearLayoutManager lm = (androidx.recyclerview.widget.LinearLayoutManager) recyclerView.getLayoutManager();
        if (lm == null) return;
        int last = lm.findLastVisibleItemPosition();
        if (last >= songResults.size() - 4) fetchSongPage();
    }

    private void fetchArtistPage() {
        String token = currentSearchToken;
        artistLoading = true;
        searchViewModel.searchArtistsPage(currentQuery, artistOffset, PAGE_SIZE).observe(getViewLifecycleOwner(), artists -> {
            if (bind == null || !token.equals(currentSearchToken)) return;
            artistLoading = false;
            List<ArtistID3> page = artists == null ? Collections.emptyList() : artists;
            if (page.isEmpty() || page.size() < PAGE_SIZE) artistHasMore = false;
            artistResults.addAll(page);
            artistOffset += page.size();
            artistAdapter.setItems(artistResults);
        });
    }

    private void fetchAlbumPage() {
        String token = currentSearchToken;
        albumLoading = true;
        searchViewModel.searchAlbumsPage(currentQuery, albumOffset, PAGE_SIZE).observe(getViewLifecycleOwner(), albums -> {
            if (bind == null || !token.equals(currentSearchToken)) return;
            albumLoading = false;
            List<AlbumID3> page = albums == null ? Collections.emptyList() : albums;
            if (page.isEmpty() || page.size() < PAGE_SIZE) albumHasMore = false;
            albumResults.addAll(page);
            albumOffset += page.size();
            albumAdapter.setItems(albumResults);
        });
    }

    private void fetchSongPage() {
        String token = currentSearchToken;
        songLoading = true;
        searchViewModel.searchSongsPage(currentQuery, songOffset, PAGE_SIZE).observe(getViewLifecycleOwner(), songs -> {
            if (bind == null || !token.equals(currentSearchToken)) return;
            songLoading = false;
            List<Child> page = songs == null ? Collections.emptyList() : songs;
            if (page.isEmpty() || page.size() < PAGE_SIZE) songHasMore = false;
            songResults.addAll(page);
            songOffset += page.size();
            songHorizontalAdapter.setItems(songResults);
        });
    }

    /**
     * Top result card (spec §9.4), only on the All chip: an exact or prefix name
     * match on artist, then album, then song; otherwise the first artist.
     */
    private void updateTopResult() {
        if (bind == null) return;
        String query = currentQuery.toLowerCase(Locale.ROOT).trim();

        com.eddyizm.tempus.subsonic.models.ArtistID3 topArtist = null;
        if (!artistResults.isEmpty()) {
            for (ArtistID3 artist : artistResults) {
                String name = artist.getName() == null ? "" : artist.getName().toLowerCase(Locale.ROOT);
                if (name.equals(query) || name.startsWith(query)) {
                    topArtist = artist;
                    break;
                }
            }
            if (topArtist == null) topArtist = artistResults.get(0);
        }
        com.eddyizm.tempus.subsonic.models.AlbumID3 topAlbum = null;
        if (!albumResults.isEmpty()) {
            for (AlbumID3 album : albumResults) {
                String name = album.getName() == null ? "" : album.getName().toLowerCase(Locale.ROOT);
                if (name.equals(query) || name.startsWith(query)) {
                    topAlbum = album;
                    break;
                }
            }
        }
        Child topSong = null;
        if (!songResults.isEmpty()) {
            for (Child song : songResults) {
                String title = song.getTitle() == null ? "" : song.getTitle().toLowerCase(Locale.ROOT);
                if (title.equals(query) || title.startsWith(query)) {
                    topSong = song;
                    break;
                }
            }
        }

        final com.eddyizm.tempus.subsonic.models.AlbumID3 chosenAlbum = topAlbum;
        final com.eddyizm.tempus.subsonic.models.ArtistID3 chosenArtist = topArtist;
        final Child chosenSong = topSong;
        // Spec §9.4 order: exact/prefix match on artist, then album, then song.
        if (topArtist != null && (topArtist.getName() != null
                && (topArtist.getName().toLowerCase(Locale.ROOT).equals(query)
                || topArtist.getName().toLowerCase(Locale.ROOT).startsWith(query)))) {
            bindTopResult("artist", topArtist.getCoverArtId(), topArtist.getName(),
                    getString(R.string.search_top_result_artist), R.drawable.ic_artists, () -> {
                        Bundle bundle = new Bundle();
                        bundle.putParcelable(Constants.ARTIST_OBJECT, chosenArtist.strippedForNav());
                        Navigation.findNavController(requireView()).navigate(R.id.artistPageFragment, bundle);
                    });
        } else if (topAlbum != null) {
            bindTopResult("album", topAlbum.getCoverArtId(), topAlbum.getName(),
                    getString(R.string.search_top_result_album), R.drawable.ic_albums, () -> {
                        Bundle bundle = new Bundle();
                        bundle.putParcelable(Constants.ALBUM_OBJECT, chosenAlbum);
                        Navigation.findNavController(requireView()).navigate(R.id.albumPageFragment, bundle);
                    });
        } else if (topArtist != null) {
            bindTopResult("artist", topArtist.getCoverArtId(), topArtist.getName(),
                    getString(R.string.search_top_result_artist), R.drawable.ic_artists, () -> {
                        Bundle bundle = new Bundle();
                        bundle.putParcelable(Constants.ARTIST_OBJECT, chosenArtist.strippedForNav());
                        Navigation.findNavController(requireView()).navigate(R.id.artistPageFragment, bundle);
                    });
        } else if (topSong != null) {
            bindTopResult("song", topSong.getCoverArtId(), topSong.getTitle(),
                    getString(R.string.search_top_result_song), R.drawable.ic_mix_from_here, () -> {
                        MediaManager.startQueue(mediaBrowserListenableFuture,
                                new ArrayList<>(Collections.singletonList(chosenSong)), 0);
                        activity.setBottomSheetInPeek(true);
                    });
        }
        updateTopResultVisibility();
    }

    private void bindTopResult(String type, String coverArtId, String title, String subtitle, int iconRes, Runnable onOpen) {
        View card = bind.searchTopResultSector.getRoot();
        card.setTag(type);
        bind.searchTopResultSector.searchTopResultTitle.setText(title != null ? title : "");
        bind.searchTopResultSector.searchTopResultSubtitle.setText(subtitle);
        bind.searchTopResultSector.searchTopResultTypeIcon.setImageResource(iconRes);
        ImageView cover = bind.searchTopResultSector.searchTopResultCover;
        if (coverArtId != null && !coverArtId.isEmpty()) {
            com.eddyizm.tempus.glide.CustomGlideRequest.Builder
                    .from(requireContext(), coverArtId, com.eddyizm.tempus.glide.CustomGlideRequest.ResourceType.Album)
                    .build()
                    .into(cover);
        } else {
            cover.setImageResource(R.drawable.ic_placeholder_album);
        }
        // The inner card layout is clickable in XML and would swallow taps
        // before they reached a listener on the outer root; attach to it.
        bind.searchTopResultSector.searchTopResultCard.setOnClickListener(v -> onOpen.run());
    }

    private void initSearchView() {
        setRecentSuggestions();

        bind.searchView
                .getEditText()
                .setOnEditorActionListener((textView, actionId, keyEvent) -> {
                    String query = bind.searchView.getText().toString();

                    if (isQueryValid(query)) {
                        search(query);
                        return true;
                    }

                    return false;
                });

        bind.searchView
                .getEditText()
                .addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence charSequence, int start, int count, int after) {

                    }

                    @Override
                    public void onTextChanged(CharSequence charSequence, int start, int before, int count) {
                        if (start + count > 1) {
                            setSearchSuggestions(charSequence.toString());
                        } else {
                            setRecentSuggestions();
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable editable) {

                    }
                });
    }

    public void setRecentSuggestions() {
        if (SlskSeams.ownsSuggestions(this)) return;
        bind.searchViewSuggestionContainer.removeAllViews();

        // Empty Library search with no recents: a genre grid to browse (spec §9.4).
        List<String> recents = searchViewModel.getRecentSearchSuggestion();
        if (recents.isEmpty()) {
            loadGenreSuggestions();
            return;
        }

        for (String suggestion : recents) {
            View view = LayoutInflater.from(bind.searchViewSuggestionContainer.getContext()).inflate(R.layout.item_search_suggestion, bind.searchViewSuggestionContainer, false);

            ImageView leadingImageView = view.findViewById(R.id.search_suggestion_icon);
            TextView titleView = view.findViewById(R.id.search_suggestion_title);
            ImageView tailingImageView = view.findViewById(R.id.search_suggestion_delete_icon);

            leadingImageView.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_history));
            titleView.setText(suggestion);

            view.setOnClickListener(v -> search(suggestion));

            tailingImageView.setOnClickListener(v -> {
                searchViewModel.deleteRecentSearch(suggestion);
                setRecentSuggestions();
            });

            bind.searchViewSuggestionContainer.addView(view);
        }
    }

    /** Genre grid shown when the Library scope has no recent searches (spec §9.4). */
    private androidx.lifecycle.LiveData<List<com.eddyizm.tempus.subsonic.models.Genre>> genreSuggestionsLive;
    private boolean genreObserverAttached = false;

    private void loadGenreSuggestions() {
        TextView header = new TextView(requireContext());
        header.setText(R.string.search_browse_genres);
        header.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                header, com.google.android.material.R.attr.colorOnSurfaceVariant));
        header.setPadding(0, 24, 0, 8);
        bind.searchViewSuggestionContainer.addView(header);

        if (!genreObserverAttached) {
            // One observer for the fragment's lifetime; re-renders below are guarded.
            genreSuggestionsLive = searchViewModel.getGenres();
            genreSuggestionsLive.observe(getViewLifecycleOwner(), genres -> renderGenreSuggestions(genres));
            genreObserverAttached = true;
        }
        renderGenreSuggestions(genreSuggestionsLive.getValue());
    }

    private void renderGenreSuggestions(java.util.List<com.eddyizm.tempus.subsonic.models.Genre> genres) {
        if (bind == null) return;
        // The container may have been repopulated with typed suggestions meanwhile;
        // only fill it while it is still ours (header + nothing).
        if (bind.searchViewSuggestionContainer.getChildCount() > 1) return;
        if (genres == null || genres.isEmpty()) return;

        for (com.eddyizm.tempus.subsonic.models.Genre genre : genres) {
            View view = LayoutInflater.from(bind.searchViewSuggestionContainer.getContext())
                    .inflate(R.layout.item_search_suggestion, bind.searchViewSuggestionContainer, false);

            ImageView leadingImageView = view.findViewById(R.id.search_suggestion_icon);
            TextView titleView = view.findViewById(R.id.search_suggestion_title);
            ImageView tailingImageView = view.findViewById(R.id.search_suggestion_delete_icon);

            leadingImageView.setImageDrawable(getResources().getDrawable(R.drawable.ic_graphic_eq, null));
            titleView.setText(genre.getGenre());
            tailingImageView.setVisibility(View.GONE);

            view.setOnClickListener(v -> {
                Bundle bundle = new Bundle();
                bundle.putParcelable(Constants.GENRE_OBJECT, genre);
                Navigation.findNavController(requireView()).navigate(R.id.songListPageFragment, bundle);
            });

            bind.searchViewSuggestionContainer.addView(view);
        }
    }

    public void setSearchSuggestions(String query) {
        if (SlskSeams.ownsSuggestions(this)) return;
        searchViewModel.getSearchSuggestion(query).observe(getViewLifecycleOwner(), suggestions -> {
            bind.searchViewSuggestionContainer.removeAllViews();

            for (String suggestion : suggestions) {
                View view = LayoutInflater.from(bind.searchViewSuggestionContainer.getContext()).inflate(R.layout.item_search_suggestion, bind.searchViewSuggestionContainer, false);

                ImageView leadingImageView = view.findViewById(R.id.search_suggestion_icon);
                TextView titleView = view.findViewById(R.id.search_suggestion_title);
                ImageView tailingImageView = view.findViewById(R.id.search_suggestion_delete_icon);

                leadingImageView.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_search));
                titleView.setText(suggestion);
                tailingImageView.setVisibility(View.GONE);

                view.setOnClickListener(v -> search(suggestion));

                bind.searchViewSuggestionContainer.addView(view);
            }
        });
    }

    public void search(String query) {
        if (SlskSeams.onSearchSubmitted(this, query)) {
            bind.searchView.hide();
            return;
        }
        searchViewModel.setQuery(query);
        bind.allSongs.setText(this.getView().getContext().getString(R.string.search_all_songs_loading));
        playlistHorizontalAdapter.setItems(Collections.emptyList());
        bind.searchBar.setText(query);
        bind.searchView.hide();
        performSearch(query);
    }

    /** Bottom-bar Search tab reselected while already on Search (spec §9.4/D13). */
    public void onSearchTabReselected() {
        if (bind != null) inputFocus();
    }

    public void updateUI(List<Playlist> allSongs) {
        if (allSongs != null && !allSongs.isEmpty()) {
            playlistHorizontalAdapter.setItems(allSongs);
            if (getView() != null && bind != null) {
                bind.allSongs.setText(this.getView().getContext().getString(R.string.search_all_songs_play, String.valueOf(allSongs.get(0).getName())));
            }
        } else {
            playlistHorizontalAdapter.setItems(Collections.emptyList());
        }
    }
    private void performSearch(String query) {
        currentQuery = query;
        currentSearchToken = query + "#" + System.nanoTime();
        String token = currentSearchToken;

        // Reset paging state: every section restarts at its first page (the 20-item
        // sample inside search3), collapsed.
        artistResults.clear();
        albumResults.clear();
        songResults.clear();
        artistOffset = PAGE_SIZE;
        albumOffset = PAGE_SIZE;
        songOffset = PAGE_SIZE;
        artistsExpanded = false;
        albumsExpanded = false;
        songsExpanded = false;
        artistHasMore = true;
        albumHasMore = true;
        songHasMore = true;
        artistLoading = false;
        albumLoading = false;
        songLoading = false;
        playlistsMatched = false;
        resetArtistLayout();
        resetAlbumLayout();
        bind.searchArtistsSeeAll.setText(R.string.search_see_all);
        bind.searchAlbumsSeeAll.setText(R.string.search_see_all);
        bind.searchSongsSeeAll.setText(R.string.search_see_all);
        bind.searchTopResultSector.getRoot().setTag(null);

        searchViewModel.search3(this, query).observe(getViewLifecycleOwner(), result -> {
            // An older query's answer must not overwrite a newer one's sections.
            if (bind == null || !token.equals(currentSearchToken)) return;

            artistResults.clear();
            if (result.getArtists() != null) artistResults.addAll(result.getArtists());
            albumResults.clear();
            if (result.getAlbums() != null) albumResults.addAll(result.getAlbums());
            songResults.clear();
            if (result.getSongs() != null) songResults.addAll(result.getSongs());

            artistAdapter.setItems(artistResults);
            albumAdapter.setItems(albumResults);
            songHorizontalAdapter.setItems(songResults);

            // See all exists once a section has data (spec §9.4); the buttons are
            // hidden by default in the layout.
            bind.searchArtistsSeeAll.setVisibility(!artistResults.isEmpty() ? View.VISIBLE : View.GONE);
            bind.searchAlbumsSeeAll.setVisibility(!albumResults.isEmpty() ? View.VISIBLE : View.GONE);
            bind.searchSongsSeeAll.setVisibility(!songResults.isEmpty() ? View.VISIBLE : View.GONE);

            updateTopResult();
            applyFilter();

            if (artistResults.isEmpty() && albumResults.isEmpty() && songResults.isEmpty()) {
                bind.emptyResponseContainer.setVisibility(View.VISIBLE);
            } else {
                bind.emptyResponseContainer.setVisibility(View.GONE);
            }
        });

        // Playlists are matched on the device against the user's playlist list
        // (search3 does not return playlists, spec §9.4).
        searchViewModel.getAllPlaylists().observe(getViewLifecycleOwner(), playlists -> {
            if (bind == null || !token.equals(currentSearchToken)) return;
            String needle = query.toLowerCase(Locale.ROOT).trim();
            List<Playlist> matched = new ArrayList<>();
            if (playlists != null) {
                for (Playlist playlist : playlists) {
                    String name = playlist.getName() == null ? "" : playlist.getName().toLowerCase(Locale.ROOT);
                    if (name.contains(needle)) matched.add(playlist);
                }
            }
            playlistsMatched = !matched.isEmpty();
            playlistResultsAdapter.setItems(matched);
            applyFilter();
        });

        bind.searchResultLayout.setVisibility(View.VISIBLE);
    }

    private boolean isQueryValid(String query) {
        return !query.equals("") && query.trim().length() > 1;
    }

    private void inputFocus() {
        bind.searchView.show();
    }

    private void initializeMediaBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(), new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class))).buildAsync();
    }

    private void releaseMediaBrowser() {
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    @Override
    public void onMediaClick(Bundle bundle) {
        MediaManager.startQueue(mediaBrowserListenableFuture, bundle.getParcelableArrayList(Constants.TRACKS_OBJECT), bundle.getInt(Constants.ITEM_POSITION));
        songHorizontalAdapter.notifyDataSetChanged();
        activity.setBottomSheetInPeek(true);
    }

    @Override
    public void onMediaLongClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.songBottomSheetDialog, bundle);
    }

    @Override
    public void onPlaylistClick(Bundle bundle) {
        PlaylistWithSongs playlistWithSongs = bundle.getParcelable(Constants.PLAYLIST_OBJECT);
        if (playlistWithSongs != null) {
            MediaManager.startQueue(mediaBrowserListenableFuture, playlistWithSongs.getEntries(), 0);
        }
    }

    @Override
    public void onPlaylistLongClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.playlistBottomSheetDialog, bundle);
    }

    @Override
    public void onAlbumClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.albumPageFragment, bundle);
    }

    @Override
    public void onAlbumLongClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.albumBottomSheetDialog, bundle);
    }

    @Override
    public void onArtistClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.artistPageFragment, bundle);
    }

    @Override
    public void onArtistLongClick(Bundle bundle) {
        Navigation.findNavController(requireView()).navigate(R.id.artistBottomSheetDialog, bundle);
    }

    private void observePlayback() {
        playbackViewModel.getCurrentSongId().observe(getViewLifecycleOwner(), id -> {
            if (songHorizontalAdapter != null) {
                Boolean playing = playbackViewModel.getIsPlaying().getValue();
                songHorizontalAdapter.setPlaybackState(id, playing != null && playing);
            }
        });
        playbackViewModel.getIsPlaying().observe(getViewLifecycleOwner(), playing -> {
            if (songHorizontalAdapter != null) {
                String id = playbackViewModel.getCurrentSongId().getValue();
                songHorizontalAdapter.setPlaybackState(id, playing != null && playing);
            }
        });
    }

    private void reapplyPlayback() {
        if (songHorizontalAdapter != null) {
            String id = playbackViewModel.getCurrentSongId().getValue();
            Boolean playing = playbackViewModel.getIsPlaying().getValue();
            songHorizontalAdapter.setPlaybackState(id, playing != null && playing);
        }
    }

    private void setMediaBrowserListenableFuture() {
        songHorizontalAdapter.setMediaBrowserListenableFuture(mediaBrowserListenableFuture);
    }
}
