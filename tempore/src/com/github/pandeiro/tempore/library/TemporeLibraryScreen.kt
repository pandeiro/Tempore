package com.github.pandeiro.tempore.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.eddyizm.tempus.R
import com.eddyizm.tempus.glide.CustomGlideRequest
import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.ArtistID3
import com.eddyizm.tempus.subsonic.models.Playlist
import com.eddyizm.tempus.ui.components.rememberDataSavingMode
import com.eddyizm.tempus.ui.components.rememberAppColorScheme
import com.eddyizm.tempus.util.Preferences
import com.github.pandeiro.tempore.ui.rememberGridColumns

/** Chip identities for the Library list (spec §9.6). */
enum class TemporeLibraryChip { PLAYLISTS, ALBUMS, ARTISTS, LIKED, DOWNLOADED }

enum class TemporeLibrarySort { AZ, RECENTLY_ADDED, RECENTLY_PLAYED }

data class TemporeLibraryCallbacks(
    val onChipSelected: (TemporeLibraryChip) -> Unit = {},
    val onSortSelected: (TemporeLibraryChip, TemporeLibrarySort) -> Unit = { _, _ -> },
    val onLayoutToggled: (TemporeLibraryChip) -> Unit = {},
    val onFolders: () -> Unit = {},
    val onGenres: () -> Unit = {},
    val onPlaylistClick: (Playlist) -> Unit = {},
    val onAlbumClick: (AlbumID3) -> Unit = {},
    val onArtistClick: (ArtistID3) -> Unit = {},
    val onLikedSongsPlay: () -> Unit = {},
)

private const val GRID_TILE = 150

/**
 * The fork-owned Library screen (spec §9.6): a Browse row (Folders, Genres) above a
 * chip list — Playlists · Albums · Artists · Liked · Downloaded — with sort and
 * grid/list layout remembered per chip. Genres and Folders keep their existing
 * catalogue destinations.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun TemporeLibraryScreen(
    selectedChip: TemporeLibraryChip,
    playlists: List<Playlist>,
    albums: List<AlbumID3>,
    artists: List<ArtistID3>,
    starredAlbums: List<AlbumID3>,
    starredArtists: List<ArtistID3>,
    likedSongsCount: Int,
    sort: TemporeLibrarySort,
    isGrid: Boolean,
    callbacks: TemporeLibraryCallbacks,
    modifier: Modifier = Modifier,
) {
    MaterialTheme(colorScheme = com.github.pandeiro.tempore.ui.rememberTemporeColorScheme(), typography = com.github.pandeiro.tempore.ui.rememberAppTypography()) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 180.dp),
        ) {
            item(key = "browse") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.tempore_library_browse),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    BrowsePill(stringResource(R.string.tempore_library_folders), callbacks.onFolders)
                    Spacer(modifier = Modifier.width(8.dp))
                    BrowsePill(stringResource(R.string.tempore_library_genres), callbacks.onGenres)
                }
            }
            item(key = "chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TemporeLibraryChip.entries.forEach { chip ->
                        item(key = chip.name) {
                            FilterChip(
                                selected = chip == selectedChip,
                                onClick = { callbacks.onChipSelected(chip) },
                                label = {
                                    Text(
                                        when (chip) {
                                            TemporeLibraryChip.PLAYLISTS -> stringResource(R.string.tempore_library_playlists)
                                            TemporeLibraryChip.ALBUMS -> stringResource(R.string.tempore_library_albums)
                                            TemporeLibraryChip.ARTISTS -> stringResource(R.string.tempore_library_artists)
                                            TemporeLibraryChip.LIKED -> stringResource(R.string.tempore_library_liked)
                                            TemporeLibraryChip.DOWNLOADED -> stringResource(R.string.tempore_library_downloaded)
                                        }
                                    )
                                },
                            )
                        }
                    }
                }
            }
            item(key = "content") {
                when (selectedChip) {
                    TemporeLibraryChip.PLAYLISTS -> SortableGridList(
                        count = playlists.size,
                        sortLabel = sortLabel(sort),
                        isGrid = isGrid,
                        onSort = { cycleSort(sort, callbacks.onSortSelected, TemporeLibraryChip.PLAYLISTS) },
                        onToggleLayout = { callbacks.onLayoutToggled(TemporeLibraryChip.PLAYLISTS) },
                        rowContent = { index ->
                            val playlist = playlists[index]
                            MediaTile(
                                coverArtId = playlist.coverArtId,
                                title = playlist.name.orEmpty(),
                                subtitle = playlist.songCount.toString() + " " + stringResource(R.string.search_title_song).lowercase(),
                                isGrid = isGrid,
                                onClick = { callbacks.onPlaylistClick(playlist) },
                            )
                        },
                    )
                    TemporeLibraryChip.ALBUMS -> SortableGridList(
                        count = albums.size,
                        sortLabel = sortLabel(sort),
                        isGrid = isGrid,
                        onSort = { cycleSort(sort, callbacks.onSortSelected, TemporeLibraryChip.ALBUMS) },
                        onToggleLayout = { callbacks.onLayoutToggled(TemporeLibraryChip.ALBUMS) },
                        rowContent = { index ->
                            val album = albums[index]
                            MediaTile(
                                coverArtId = album.coverArtId,
                                title = album.name.orEmpty(),
                                subtitle = album.artist.orEmpty(),
                                isGrid = isGrid,
                                onClick = { callbacks.onAlbumClick(album) },
                            )
                        },
                    )
                    TemporeLibraryChip.ARTISTS -> SortableGridList(
                        count = artists.size,
                        sortLabel = sortLabel(sort),
                        isGrid = isGrid,
                        onSort = { cycleSort(sort, callbacks.onSortSelected, TemporeLibraryChip.ARTISTS) },
                        onToggleLayout = { callbacks.onLayoutToggled(TemporeLibraryChip.ARTISTS) },
                        rowContent = { index ->
                            val artist = artists[index]
                            MediaTile(
                                coverArtId = artist.coverArtId,
                                title = artist.name.orEmpty(),
                                subtitle = "",
                                isGrid = isGrid,
                                onClick = { callbacks.onArtistClick(artist) },
                            )
                        },
                    )
                    TemporeLibraryChip.LIKED -> LikedContent(
                        likedSongsCount = likedSongsCount,
                        albums = starredAlbums,
                        artists = starredArtists,
                        callbacks = callbacks,
                    )
                    TemporeLibraryChip.DOWNLOADED -> {
                        // Nothing inline: selecting the chip opens the existing
                        // Downloads screen (all of its actions stay in one place).
                    }
                }
            }
        }
    }
}

private fun sortLabel(sort: TemporeLibrarySort) = when (sort) {
    TemporeLibrarySort.AZ -> R.string.tempore_library_sort_az
    TemporeLibrarySort.RECENTLY_ADDED -> R.string.tempore_library_sort_recently_added
    TemporeLibrarySort.RECENTLY_PLAYED -> R.string.tempore_library_sort_recently_played
}

private fun cycleSort(
    current: TemporeLibrarySort,
    onSortSelected: (TemporeLibraryChip, TemporeLibrarySort) -> Unit,
    chip: TemporeLibraryChip,
) {
    val next = when (current) {
        TemporeLibrarySort.AZ -> TemporeLibrarySort.RECENTLY_ADDED
        TemporeLibrarySort.RECENTLY_ADDED -> TemporeLibrarySort.RECENTLY_PLAYED
        TemporeLibrarySort.RECENTLY_PLAYED -> TemporeLibrarySort.AZ
    }
    onSortSelected(chip, next)
}

@Composable
private fun BrowsePill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Header (sort + layout toggle) above the chip's items. Rows of two when the
 * grid layout is on, single-column list rows otherwise.
 */
@Composable
private fun SortableGridList(
    count: Int,
    sortLabel: Int,
    isGrid: Boolean,
    onSort: () -> Unit,
    onToggleLayout: () -> Unit,
    rowContent: @Composable (Int) -> Unit,
) {
    val columns = rememberGridColumns()
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSort() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(sortLabel),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            val toggleLabel = stringResource(
                if (isGrid) R.string.tempore_library_switch_to_list
                else R.string.tempore_library_switch_to_grid,
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .semantics { contentDescription = toggleLabel }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onToggleLayout() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (isGrid) "⊞" else "☰",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (count == 0) return@Column
        if (isGrid) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                (0 until count).chunked(columns).forEach { rowIndices ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowIndices.forEach { index ->
                            Box(modifier = Modifier.weight(1f)) {
                                rowContent(index)
                            }
                        }
                        if (rowIndices.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        } else {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                (0 until count).forEach { index ->
                    rowContent(index)
                }
            }
        }
    }
}

/** Square-cover tile (grid) or row (list) — one composable, two layouts. */
@Composable
private fun MediaTile(
    coverArtId: String?,
    title: String,
    subtitle: String,
    isGrid: Boolean,
    onClick: () -> Unit,
) {
    if (isGrid) {
        Column(
            modifier = Modifier
                .semantics(mergeDescendants = true) {}
                .clickable { onClick() },
        ) {
            CoverArt(
                coverArtId = coverArtId,
                contentDescription = "",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .clickable { onClick() }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                coverArtId = coverArtId,
                contentDescription = "",
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Liked chip: the Spotify-style "Liked songs" entry, then starred albums + artists. */
@Composable
private fun LikedContent(
    likedSongsCount: Int,
    albums: List<AlbumID3>,
    artists: List<ArtistID3>,
    callbacks: TemporeLibraryCallbacks,
) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        if (likedSongsCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .semantics(mergeDescendants = true) {}
                    .clickable { callbacks.onLikedSongsPlay() }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_favorite),
                        contentDescription = null, // adjacent text carries the label
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.tempore_library_liked_songs), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        likedSongsCount.toString() + " " + stringResource(R.string.search_title_song).lowercase(),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        if (albums.isNotEmpty()) {
            Text(
                stringResource(R.string.tempore_library_albums),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(albums.size, key = { "liked_album_" + (albums[it].id ?: it) }) { index ->
                    val album = albums[index]
                    Column(
                        modifier = Modifier
                            .width(GRID_TILE.dp)
                            .semantics(mergeDescendants = true) {}
                            .clickable { callbacks.onAlbumClick(album) },
                    ) {
                        CoverArt(
                            coverArtId = album.coverArtId,
                            contentDescription = "",
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(album.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(album.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (artists.isNotEmpty()) {
            Text(
                stringResource(R.string.tempore_library_artists),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(artists.size, key = { "liked_artist_" + (artists[it].id ?: it) }) { index ->
                    val artist = artists[index]
                    Column(
                        modifier = Modifier
                            .width(GRID_TILE.dp)
                            .semantics(mergeDescendants = true) {}
                            .clickable { callbacks.onArtistClick(artist) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CoverArt(
                            coverArtId = artist.coverArtId,
                            contentDescription = "",
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(artist.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (likedSongsCount == 0 && albums.isEmpty() && artists.isEmpty()) {
            Text(
                stringResource(R.string.search_title_empty_response),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

/** Glide cover loader, same saving-mode + cache semantics as the Home tab. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun CoverArt(coverArtId: String?, contentDescription: String, modifier: Modifier = Modifier, size: Int = 400) {
    val placeholderContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_placeholder_album),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
    val placeholder = com.bumptech.glide.integration.compose.placeholder(placeholderContent)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (coverArtId.isNullOrEmpty()) {
            placeholderContent()
        } else {
            val dataSaving = rememberDataSavingMode()
            com.bumptech.glide.integration.compose.GlideImage(
                model = CustomGlideRequest.createUrl(coverArtId, size),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                requestBuilderTransform = { request ->
                    request
                        .signature(com.bumptech.glide.signature.ObjectKey(coverArtId))
                        .diskCacheStrategy(CustomGlideRequest.DEFAULT_DISK_CACHE_STRATEGY)
                        .let { if (dataSaving) it.onlyRetrieveFromCache(true) else it }
                },
                loading = placeholder,
                failure = placeholder,
            )
        }
    }
}

/** Per-chip remember helpers (SharedPreferences owned by the fork screen). */
object TemporeLibraryPrefs {
    private const val FILE = "tempore_library_prefs"
    private const val KEY_SORT = "sort_"
    private const val KEY_LAYOUT = "layout_"

    fun loadSort(context: android.content.Context, chip: TemporeLibraryChip): TemporeLibrarySort {
        val name = context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .getString(KEY_SORT + chip.name, TemporeLibrarySort.AZ.name)
        return runCatching { TemporeLibrarySort.valueOf(name ?: TemporeLibrarySort.AZ.name) }
            .getOrDefault(TemporeLibrarySort.AZ)
    }

    fun saveSort(context: android.content.Context, chip: TemporeLibraryChip, sort: TemporeLibrarySort) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY_SORT + chip.name, sort.name).apply()
    }

    fun loadGrid(context: android.content.Context, chip: TemporeLibraryChip): Boolean =
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .getBoolean(KEY_LAYOUT + chip.name, true)

    fun saveGrid(context: android.content.Context, chip: TemporeLibraryChip, grid: Boolean) {
        context.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LAYOUT + chip.name, grid).apply()
    }
}
