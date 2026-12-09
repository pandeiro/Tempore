package com.eddyizm.tempus.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.eddyizm.tempus.interfaces.StarCallback;
import com.eddyizm.tempus.repository.AlbumRepository;
import com.eddyizm.tempus.repository.ArtistRepository;
import com.eddyizm.tempus.repository.FavoriteRepository;
import com.eddyizm.tempus.subsonic.models.AlbumID3;
import com.eddyizm.tempus.subsonic.models.AlbumInfo;
import com.eddyizm.tempus.subsonic.models.ArtistID3;
import com.eddyizm.tempus.subsonic.models.ArtistInfo2;
import com.eddyizm.tempus.subsonic.models.ArtistWithAlbumsID3;
import com.eddyizm.tempus.subsonic.models.Child;
import com.eddyizm.tempus.subsonic.models.SimilarArtistID3;
import com.eddyizm.tempus.util.NetworkUtil;
import com.eddyizm.tempus.util.FavoriteRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class AlbumPageViewModel extends AndroidViewModel {
    private final AlbumRepository albumRepository;
    private final ArtistRepository artistRepository;
    private final FavoriteRepository favoriteRepository;
    private String albumId;
    private String artistId;
    private final MutableLiveData<AlbumID3> album = new MutableLiveData<>(null);
    private LiveData<List<Child>> albumSongLiveList;

    public AlbumPageViewModel(@NonNull Application application) {
        super(application);

        albumRepository = new AlbumRepository();
        artistRepository = new ArtistRepository();
        favoriteRepository = new FavoriteRepository();
    }

    public LiveData<List<Child>> getAlbumSongLiveList() {
        return albumSongLiveList;
    }

    public MutableLiveData<AlbumID3> getAlbum() {
        return album;
    }

    public void setAlbum(LifecycleOwner owner, AlbumID3 album) {
        this.albumId = album.getId();
        this.album.postValue(album);
        this.artistId = album.getArtistId();
        this.albumSongLiveList = albumRepository.getAlbumTracks(albumId);

        albumRepository.getAlbum(album.getId()).observe(owner, albums -> {
            if (albums != null) this.album.setValue(albums);
        });
    }

    public void setFavorite() {
        AlbumID3 currentAlbum = album.getValue();
        if (currentAlbum == null) return;
        
        if (FavoriteRegistry.resolve(FavoriteRegistry.Kind.ALBUM, currentAlbum.getId(), currentAlbum.getStarred() != null)) {
            if (NetworkUtil.isOffline()) {
                removeFavoriteOffline(currentAlbum);
            } else {
                removeFavoriteOnline(currentAlbum);
            }
        } else {
            if (NetworkUtil.isOffline()) {
                setFavoriteOffline(currentAlbum);
            } else {
                setFavoriteOnline(currentAlbum);
            }
        }
    }

    private void removeFavoriteOffline(AlbumID3 album) {
        favoriteRepository.starLater(null, album.getId(), null, false);
        album.setStarred(null);
        this.album.postValue(album);
    }

    private void removeFavoriteOnline(AlbumID3 album) {
        favoriteRepository.unstar(null, album.getId(), null, new StarCallback() {
            @Override
            public void onError() {
                favoriteRepository.starLater(null, album.getId(), null, false);
            }
        });

        album.setStarred(null);
        this.album.postValue(album);
    }

    private void setFavoriteOffline(AlbumID3 album) {
        favoriteRepository.starLater(null, album.getId(), null, true);
        album.setStarred(new Date());
        this.album.postValue(album);
    }

    private void setFavoriteOnline(AlbumID3 album) {
        favoriteRepository.star(null, album.getId(), null, new StarCallback() {
            @Override
            public void onError() {
                favoriteRepository.starLater(null, album.getId(), null, true);
            }
        });

        album.setStarred(new Date());
        this.album.postValue(album);
    }

    public LiveData<ArtistID3> getArtist() {
        return artistRepository.getArtistInfo(artistId);
    }

    public LiveData<AlbumInfo> getAlbumInfo() {
        return albumRepository.getAlbumInfo(albumId);
    }

    // -------------------------------------------------------------------------
    // Related rows (spec §9.2): "More by <artist>" and "You might also like".
    // Loaded lazily after the track list is drawn, cached per album id. A failed
    // call only hides its row: nothing is written to the LiveData, so the row
    // stays collapsed.
    // -------------------------------------------------------------------------

    private static final int MORE_BY_LIMIT = 12;
    private static final int SIMILAR_LIMIT = 12;
    private static final int SIMILAR_ARTISTS_USED = 5;
    private static final int ALBUMS_PER_SIMILAR_ARTIST = 2;

    /** Rows for one album; a part stays null while it is not loaded yet. */
    private static class RelatedRows {
        List<AlbumID3> moreBy;
        List<AlbumID3> similar;
    }

    /** Per-load assembly state for "You might also like"; main thread only. */
    private static class AlsoLikeState {
        final AlbumID3 album;
        final List<AlbumID3> fromSimilar = new ArrayList<>();
        final Set<String> usedIds = new HashSet<>();
        List<AlbumID3> fromGenre;
        boolean similarDone;

        AlsoLikeState(AlbumID3 album) {
            this.album = album;
        }
    }

    private final Map<String, RelatedRows> relatedCache = new HashMap<>();
    private final MutableLiveData<List<AlbumID3>> moreByArtistAlbums = new MutableLiveData<>(null);
    private final MutableLiveData<List<AlbumID3>> youMightAlsoLike = new MutableLiveData<>(null);

    public LiveData<List<AlbumID3>> getMoreByArtistAlbums() {
        return moreByArtistAlbums;
    }

    public LiveData<List<AlbumID3>> getYouMightAlsoLike() {
        return youMightAlsoLike;
    }

    /**
     * Fills the two rows below the track list. Called once the track list has been
     * drawn (lazily). Cached per album id: revisiting an album replays the cached
     * rows instead of refetching. A cache hit requires both parts, so an album
     * whose load partially failed retries on the next visit.
     */
    public void loadRelatedContent(AlbumID3 album) {
        if (album == null || album.getId() == null) return;
        RelatedRows cached = relatedCache.get(album.getId());
        if (cached != null && cached.moreBy != null && cached.similar != null) {
            moreByArtistAlbums.setValue(cached.moreBy);
            youMightAlsoLike.setValue(cached.similar);
            return;
        }
        moreByArtistAlbums.setValue(Collections.emptyList());
        youMightAlsoLike.setValue(Collections.emptyList());
        loadMoreByArtist(album);
        loadYouMightAlsoLike(album);
    }

    private void loadMoreByArtist(AlbumID3 album) {
        String artistId = album.getArtistId();
        if (artistId == null || artistId.isEmpty()) {
            completeMoreBy(album, Collections.emptyList());
            return;
        }
        MutableLiveData<ArtistID3> live = artistRepository.getArtist(artistId);
        live.observeForever(new Observer<ArtistID3>() {
            @Override
            public void onChanged(ArtistID3 artist) {
                if (artist == null) return; // hold out for the real emission
                live.removeObserver(this);
                List<AlbumID3> result = Collections.emptyList();
                if (artist instanceof ArtistWithAlbumsID3 && ((ArtistWithAlbumsID3) artist).getAlbums() != null) {
                    // newest first, without the album on screen
                    result = ((ArtistWithAlbumsID3) artist).getAlbums().stream()
                            .filter(a -> a.getId() == null || !a.getId().equals(album.getId()))
                            .sorted(Comparator.comparingInt(AlbumID3::getYear).reversed())
                            .limit(MORE_BY_LIMIT)
                            .collect(Collectors.toList());
                }
                completeMoreBy(album, result);
            }
        });
    }

    private void completeMoreBy(AlbumID3 album, List<AlbumID3> result) {
        moreByArtistAlbums.setValue(result);
        RelatedRows rows = relatedCache.computeIfAbsent(album.getId(), k -> new RelatedRows());
        rows.moreBy = result;
    }

    private void loadYouMightAlsoLike(AlbumID3 album) {
        AlsoLikeState state = new AlsoLikeState(album);
        fetchGenreAlbums(state);
        String artistId = album.getArtistId();
        if (artistId == null || artistId.isEmpty()) {
            state.similarDone = true;
            tryFinishAlsoLike(state);
            return;
        }
        MutableLiveData<ArtistInfo2> live = artistRepository.getArtistFullInfo(artistId);
        live.observeForever(new Observer<ArtistInfo2>() {
            @Override
            public void onChanged(ArtistInfo2 artistInfo) {
                if (artistInfo == null) return;
                live.removeObserver(this);
                List<SimilarArtistID3> similar = artistInfo.getSimilarArtists() == null
                        ? Collections.emptyList()
                        : artistInfo.getSimilarArtists().stream()
                                .filter(a -> a.getId() != null && !a.getId().isEmpty())
                                .limit(SIMILAR_ARTISTS_USED)
                                .collect(Collectors.toList());
                fetchSimilarArtistAlbums(state, similar, 0);
            }
        });
    }

    private void fetchSimilarArtistAlbums(AlsoLikeState state, List<SimilarArtistID3> similar, int index) {
        if (index >= similar.size()) {
            state.similarDone = true;
            tryFinishAlsoLike(state);
            return;
        }
        MutableLiveData<ArtistID3> live = artistRepository.getArtist(similar.get(index).getId());
        live.observeForever(new Observer<ArtistID3>() {
            @Override
            public void onChanged(ArtistID3 artist) {
                if (artist == null) return;
                live.removeObserver(this);
                // A similar artist not in the library (getArtist fails) just
                // contributes nothing.
                if (artist instanceof ArtistWithAlbumsID3 && ((ArtistWithAlbumsID3) artist).getAlbums() != null) {
                    List<AlbumID3> picked = ((ArtistWithAlbumsID3) artist).getAlbums().stream()
                            .filter(a -> includeInAlsoLike(state, a))
                            .sorted(Comparator.comparingInt(AlbumID3::getYear).reversed())
                            .limit(ALBUMS_PER_SIMILAR_ARTIST)
                            .collect(Collectors.toList());
                    for (AlbumID3 pickedAlbum : picked) {
                        state.usedIds.add(pickedAlbum.getId());
                        state.fromSimilar.add(pickedAlbum);
                    }
                }
                fetchSimilarArtistAlbums(state, similar, index + 1);
            }
        });
    }

    private void fetchGenreAlbums(AlsoLikeState state) {
        String genre = state.album.getGenre();
        if (genre == null || genre.trim().isEmpty()) {
            state.fromGenre = Collections.emptyList();
            tryFinishAlsoLike(state);
            return;
        }
        MutableLiveData<List<AlbumID3>> live = albumRepository.getAlbumsByGenre(genre.trim(), SIMILAR_LIMIT);
        live.observeForever(new Observer<List<AlbumID3>>() {
            @Override
            public void onChanged(List<AlbumID3> albums) {
                live.removeObserver(this);
                int year = state.album.getYear();
                // same genre, same era: the API cannot filter genre and year
                // together, so keep only albums within ±5 years of this one.
                state.fromGenre = (albums == null ? Collections.<AlbumID3>emptyList() : albums).stream()
                        .filter(a -> a.getYear() > 0 && Math.abs(a.getYear() - year) <= 5)
                        .filter(a -> includeInAlsoLike(state, a))
                        .collect(Collectors.toList());
                tryFinishAlsoLike(state);
            }
        });
    }

    private boolean includeInAlsoLike(AlsoLikeState state, AlbumID3 candidate) {
        String id = candidate.getId();
        if (id == null || id.isEmpty()) return false;
        if (id.equals(state.album.getId())) return false;
        if (state.usedIds.contains(id)) return false;
        // the album's own artist is row 1's job ("More by"), never row 2's
        String ownArtistId = state.album.getArtistId();
        if (ownArtistId != null && !ownArtistId.isEmpty()) {
            if (ownArtistId.equals(candidate.getArtistId())) return false;
        } else if (state.album.getArtist() != null && state.album.getArtist().equals(candidate.getArtist())) {
            return false;
        }
        return true;
    }

    private void tryFinishAlsoLike(AlsoLikeState state) {
        if (!state.similarDone || state.fromGenre == null) return;
        List<AlbumID3> result = new ArrayList<>(state.fromSimilar);
        for (AlbumID3 candidate : state.fromGenre) {
            if (result.size() >= SIMILAR_LIMIT) break;
            result.add(candidate);
            state.usedIds.add(candidate.getId());
        }
        if (result.size() > SIMILAR_LIMIT) {
            result = new ArrayList<>(result.subList(0, SIMILAR_LIMIT));
        }
        completeAlsoLike(state.album, result);
    }

    private void completeAlsoLike(AlbumID3 album, List<AlbumID3> result) {
        youMightAlsoLike.setValue(result);
        RelatedRows rows = relatedCache.computeIfAbsent(album.getId(), k -> new RelatedRows());
        rows.similar = result;
    }
}
