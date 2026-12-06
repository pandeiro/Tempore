package com.eddyizm.tempus.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.util.UnstableApi;

import com.eddyizm.tempus.model.RecentSearch;
import com.eddyizm.tempus.repository.GenreRepository;
import com.eddyizm.tempus.repository.PlaylistRepository;
import com.eddyizm.tempus.repository.SearchingRepository;
import com.eddyizm.tempus.subsonic.models.AlbumID3;
import com.eddyizm.tempus.subsonic.models.ArtistID3;
import com.eddyizm.tempus.subsonic.models.Child;
import com.eddyizm.tempus.subsonic.models.Playlist;
import com.eddyizm.tempus.subsonic.models.SearchResult2;
import com.eddyizm.tempus.subsonic.models.SearchResult3;
import com.eddyizm.tempus.ui.fragment.SearchFragment;

import java.util.ArrayList;
import java.util.List;

public class SearchViewModel extends AndroidViewModel {
    private static final String TAG = "SearchViewModel";

    private String query = "";

    private final SearchingRepository searchingRepository;

    public SearchViewModel(@NonNull Application application) {
        super(application);

        searchingRepository = new SearchingRepository();
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;

        if (!query.isEmpty()) {
            insertNewSearch(query);
        }
    }

    public LiveData<SearchResult2> search2(String title) {
        return searchingRepository.search2(title);
    }

    @UnstableApi
    public LiveData<SearchResult3> search3(SearchFragment sf, String title) {
        return searchingRepository.search3(sf, title);
    }

    public void insertNewSearch(String search) {
        searchingRepository.insert(new RecentSearch(search, System.currentTimeMillis() / 1000L));
    }

    public void deleteRecentSearch(String search) {
        searchingRepository.delete(new RecentSearch(search, 0));
    }

    public LiveData<List<String>> getSearchSuggestion(String query) {
        return searchingRepository.getSuggestions(query);
    }

    /** Full paged result fetches for the search "See all" lists (spec §9.4). */
    @UnstableApi
    public LiveData<List<Child>> searchSongsPage(String query, int offset, int size) {
        return searchingRepository.searchSongsPage(query, offset, size);
    }

    @UnstableApi
    public LiveData<List<ArtistID3>> searchArtistsPage(String query, int offset, int size) {
        return searchingRepository.searchArtistsPage(query, offset, size);
    }

    @UnstableApi
    public LiveData<List<AlbumID3>> searchAlbumsPage(String query, int offset, int size) {
        return searchingRepository.searchAlbumsPage(query, offset, size);
    }

    /** User playlists, matched on the device against the query (spec §9.4). */
    @androidx.annotation.OptIn(markerClass = UnstableApi.class)
    public MutableLiveData<List<Playlist>> getAllPlaylists() {
        return new PlaylistRepository().getPlaylists(false, 0);
    }

    /** Genre list for the empty-search genre grid (spec §9.4). */
    @androidx.annotation.OptIn(markerClass = UnstableApi.class)
    public MutableLiveData<List<com.eddyizm.tempus.subsonic.models.Genre>> getGenres() {
        return new GenreRepository().getGenres(false, -1);
    }

    public List<String> getRecentSearchSuggestion() {
        ArrayList<String> suggestions = new ArrayList<>();
        suggestions.addAll(searchingRepository.getRecentSearchSuggestion());

        return suggestions;
    }
}
