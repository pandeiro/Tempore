package com.github.pandeiro.tempore.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.signature.ObjectKey
import com.eddyizm.tempus.R
import com.eddyizm.tempus.glide.CustomGlideRequest
import com.eddyizm.tempus.subsonic.models.Child
import com.eddyizm.tempus.subsonic.models.AlbumID3
import com.eddyizm.tempus.subsonic.models.Playlist
import com.eddyizm.tempus.ui.components.rememberDataSavingMode
import com.eddyizm.tempus.ui.components.rememberAppColorScheme
import com.eddyizm.tempus.util.Preferences

/** Every user action the Home tab can take; the fragment owns the implementations. */
data class TemporeHomeCallbacks(
    val onSeeAllRecent: () -> Unit = {},
    val onSeeAllNewest: () -> Unit = {},
    val onAlbumClick: (TemporeHomeViewModel.Tile) -> Unit = {},
    val onResumePointClick: (Preferences.ResumePoint) -> Unit = {},
    val onMixClick: (TemporeHomeViewModel.Tile) -> Unit = {},
    val onShuffleAll: () -> Unit = {},
    val onRediscoverClick: (List<Child>, Int) -> Unit = { _, _ -> },
    val onPlaylistClick: (Playlist) -> Unit = {},
    val onGenreClick: (GenreTile) -> Unit = {},
    val onSeeAllGenres: () -> Unit = {},
)

private const val CAROUSEL_TILE_SIZE = 150

/**
 * The fork-owned Home (music) tab, fixed section order per spec §9.3:
 * Jump back in · Continue listening · New in your library · Mixes · Rediscover ·
 * Pinned playlists. Every section hides itself when its data is empty.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun TemporeHomeScreen(
    listState: androidx.compose.foundation.lazy.LazyListState,
    jumpBackIn: List<TemporeHomeViewModel.Tile>,
    continueListening: List<Preferences.ResumePoint>,
    newestAlbums: List<AlbumID3>,
    mixSeeds: List<TemporeHomeViewModel.Tile>,
    rediscover: List<Child>,
    rediscoverPeriodLabel: String,
    genreTiles: List<GenreTile>,
    pinnedPlaylists: List<Playlist>,
    callbacks: TemporeHomeCallbacks,
    modifier: Modifier = Modifier,
) {
    // The appbar scrolling-view behavior measures this list taller than the
    // visible screen (it scrolls under the collapsing toolbar), so the viewport
    // bottom hangs past the display. Measure that overhang and add it to the
    // padding, so the LAST tile always scrolls clear of the mini-player + nav
    // with a fixed visible clearance.
    var listOverhangPx by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val screenHeightPx = LocalView.current.resources.displayMetrics.heightPixels
    val bottomPadding = with(LocalDensity.current) {
        176.dp + listOverhangPx.toFloat().toDp()
    }
    MaterialTheme(colorScheme = com.github.pandeiro.tempore.ui.rememberTemporeColorScheme(), typography = com.github.pandeiro.tempore.ui.rememberAppTypography()) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { c ->
                    listOverhangPx = (c.boundsInWindow().bottom - screenHeightPx).coerceAtLeast(0f).toInt()
                },
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            // Item is always present: sections load asynchronously, and an item
            // inserted above the viewport's anchor shifts the anchor down - the
            // home screen would open scrolled. Empty state renders nothing.
            item(key = "jump_back_in") {
                if (jumpBackIn.isNotEmpty()) {
                    SectionHeader(
                        title = stringResource(R.string.tempore_home_jump_back_in),
                        actionLabel = stringResource(R.string.tempore_home_see_all),
                        onAction = callbacks.onSeeAllRecent,
                    )
                    JumpBackInGrid(jumpBackIn.take(4), callbacks.onAlbumClick)
                }
            }
            if (continueListening.isNotEmpty()) {
                item(key = "continue_listening") {
                    SectionHeader(stringResource(R.string.tempore_home_continue_listening))
                    ContinueListeningRow(continueListening, callbacks.onResumePointClick)
                }
            }
            if (newestAlbums.isNotEmpty()) {
                item(key = "new_in_library") {
                    SectionHeader(
                        title = stringResource(R.string.tempore_home_new_in_library),
                        actionLabel = stringResource(R.string.tempore_home_see_all),
                        onAction = callbacks.onSeeAllNewest,
                    )
                    AlbumCarousel(newestAlbums.take(10), callbacks.onAlbumClick)
                }
            }
            if (mixSeeds.isNotEmpty()) {
                item(key = "mixes") {
                    SectionHeader(
                        title = stringResource(R.string.tempore_home_mixes),
                        actionLabel = stringResource(R.string.tempore_home_shuffle_all),
                        onAction = callbacks.onShuffleAll,
                    )
                    MixesRow(mixSeeds, callbacks.onMixClick)
                }
            }
            if (rediscover.isNotEmpty()) {
                item(key = "rediscover") {
                    SectionHeader(
                        title = stringResource(R.string.tempore_home_rediscover),
                        subtitle = rediscoverPeriodLabel,
                    )
                    RediscoverRow(rediscover, callbacks.onRediscoverClick)
                }
            }
            if (genreTiles.isNotEmpty()) {
                item(key = "genres") {
                    SectionHeader(
                        title = stringResource(R.string.tempore_home_genres),
                        actionLabel = stringResource(R.string.tempore_home_see_all),
                        onAction = callbacks.onSeeAllGenres,
                    )
                    GenresGrid(genreTiles, callbacks.onGenreClick)
                }
            }
            if (pinnedPlaylists.isNotEmpty()) {
                item(key = "pinned_playlists") {
                    SectionHeader(stringResource(R.string.tempore_home_pinned_playlists))
                    PlaylistRow(pinnedPlaylists, callbacks.onPlaylistClick)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String? = null, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAction() }
                    .padding(8.dp),
            )
        }
    }
}

/** Compact 2-column grid, up to 8 tiles (spec §9.3 item 1). */
@Composable
private fun JumpBackInGrid(tiles: List<TemporeHomeViewModel.Tile>, onAlbumClick: (TemporeHomeViewModel.Tile) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowTiles.forEach { tile ->
                    Box(modifier = Modifier.weight(1f)) {
                        CoverTile(
                            coverArtId = tile.coverArtId,
                            title = tile.title,
                            subtitle = tile.subtitle,
                            size = 0.dp,
                            showSubtitle = true,
                            onClick = { onAlbumClick(tile) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (rowTiles.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AlbumCarousel(albums: List<AlbumID3>, onAlbumClick: (TemporeHomeViewModel.Tile) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums.size, key = { albums[it].id ?: it }) { index ->
            val album = albums[index]
            val tile = TemporeHomeViewModel.Tile(
                id = album.id.orEmpty(),
                title = album.name.orEmpty(),
                subtitle = album.artist.orEmpty(),
                coverArtId = album.coverArtId,
            )
            CoverTile(
                coverArtId = album.coverArtId,
                title = album.name.orEmpty(),
                subtitle = album.artist.orEmpty(),
                size = CAROUSEL_TILE_SIZE.dp,
                showSubtitle = true,
                onClick = { if (tile.id.isNotEmpty()) onAlbumClick(tile) },
            )
        }
    }
}

@Composable
private fun MixesRow(seeds: List<TemporeHomeViewModel.Tile>, onMixClick: (TemporeHomeViewModel.Tile) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(seeds.size, key = { seeds[it].id }) { index ->
            val seed = seeds[index]
            Column(
                modifier = Modifier
                    .width(CAROUSEL_TILE_SIZE.dp)
                    .clickable { onMixClick(seed) }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverArt(
                    coverArtId = seed.coverArtId,
                    contentDescription = seed.title,
                    modifier = Modifier
                        .size(CAROUSEL_TILE_SIZE.dp - 8.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    seed.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.tempore_home_mixes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RediscoverRow(songs: List<Child>, onRediscoverClick: (List<Child>, Int) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(songs.size, key = { songs[it].id }) { index ->
            val song = songs[index]
            Column(
                modifier = Modifier
                    .width(CAROUSEL_TILE_SIZE.dp)
                    .clickable { onRediscoverClick(songs, index) }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverArt(
                    coverArtId = song.coverArtId,
                    contentDescription = song.title ?: "",
                    modifier = Modifier
                        .size(CAROUSEL_TILE_SIZE.dp - 8.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    song.title ?: "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    song.artist ?: "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun ContinueListeningRow(points: List<Preferences.ResumePoint>, onResumePointClick: (Preferences.ResumePoint) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(points.size, key = { points[it].id }) { index ->
            val point = points[index]
            Row(
                modifier = Modifier
                    .width(260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onResumePointClick(point) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverArt(
                    coverArtId = point.coverArtId,
                    contentDescription = point.title ?: "",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(point.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(point.album ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(R.string.tempore_home_resume_at, formatPosition(point.position)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun GenresGrid(tiles: List<GenreTile>, onGenreClick: (GenreTile) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowTiles.forEach { tile ->
                    GenreTileCard(tile, Modifier.weight(1f), onGenreClick)
                }
                if (rowTiles.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GenreTileCard(tile: GenreTile, modifier: Modifier, onGenreClick: (GenreTile) -> Unit) {
    val (container, content) = genreAccent(tile.accentIndex)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .clickable { onGenreClick(tile) }
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(content.copy(alpha = 0.7f)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                tile.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
        Spacer(Modifier.height(4.dp))
        if (tile.albumCount >= 0) {
            Text(
                if (tile.capped) {
                    stringResource(R.string.tempore_home_genre_album_count_capped, tile.albumCount)
                } else {
                    pluralStringResource(
                        R.plurals.tempore_home_genre_album_count,
                        tile.albumCount,
                        tile.albumCount,
                    )
                },
                style = MaterialTheme.typography.labelSmall,
                color = content.copy(alpha = 0.7f),
            )
        }
    }
}

/**
 * Stable accent per genre: no icons to source, so the tile's color is derived from
 * its name. Role pairs keep text contrast in both light and dark themes.
 */
@Composable
private fun genreAccent(index: Int): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val accents = listOf(
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
        scheme.errorContainer to scheme.onErrorContainer,
        scheme.surfaceContainerHigh to scheme.onSurface,
        scheme.primary to scheme.onPrimary,
        scheme.secondary to scheme.onSecondary,
        scheme.tertiary to scheme.onTertiary,
    )
    return accents[Math.floorMod(index, accents.size)]
}

@Composable
private fun PlaylistRow(playlists: List<Playlist>, onPlaylistClick: (Playlist) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(playlists.size, key = { playlists[it].id }) { index ->
            val playlist = playlists[index]
            Column(
                modifier = Modifier
                    .width(CAROUSEL_TILE_SIZE.dp)
                    .clickable { onPlaylistClick(playlist) }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CoverArt(
                    coverArtId = playlist.coverArtId,
                    contentDescription = playlist.name ?: "",
                    modifier = Modifier
                        .size(CAROUSEL_TILE_SIZE.dp - 8.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    playlist.name ?: "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Cover tile: square art on top, title + optional artist below. */
@Composable
private fun CoverTile(
    coverArtId: String?,
    title: String,
    subtitle: String,
    size: Dp,
    showSubtitle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .then(
                if (size > 0.dp) Modifier.width(size) else Modifier
            )
            .clickable { onClick() },
    ) {
        CoverArt(
            coverArtId = coverArtId,
            contentDescription = title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp)),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        if (showSubtitle && subtitle.isNotBlank()) {
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Glide cover loader with the app's saving-mode + cache-signature semantics. */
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
            GlideImage(
                model = CustomGlideRequest.createUrl(coverArtId, size),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                requestBuilderTransform = { request ->
                    request
                        .signature(ObjectKey(coverArtId))
                        .diskCacheStrategy(CustomGlideRequest.DEFAULT_DISK_CACHE_STRATEGY)
                        .let { if (dataSaving) it.onlyRetrieveFromCache(true) else it }
                },
                loading = placeholder,
                failure = placeholder,
            )
        }
    }
}

private fun formatPosition(positionMs: Long): String {
    val total = positionMs / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.US, "%d:%02d", m, s)
}
