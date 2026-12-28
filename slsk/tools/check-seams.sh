#!/usr/bin/env bash
# Tempore seam guard (claude spec §11.2, strategy updated 2026-12-20 — PLAN.md D14):
#   1. diff budget: outside slsk/, tempore/, docs/, and our workflow files — see cap below.
#      The budget is a tripwire over REGISTERED divergence, not an austerity target:
#      every upstream file may be touched only as a seam row in slsk/SEAMS.md with an
#      anchor_check here, raised in the same PR that adds the divergence.
#   2. anchor check: every anchor in slsk/SEAMS.md still exists
# Fails CLOSED: without an upstream/main merge-base it exits 1 instead of diffing
# against HEAD (which silently passed in CI before 2026-12-20 — the release train
# never fetched the upstream remote, so the guard diffed HEAD against itself).
set -euo pipefail
cd "$(dirname "$0")/../.."

BASE=$(git merge-base HEAD upstream/main 2>/dev/null || true)
if [ -z "$BASE" ]; then
  echo "FAIL: no merge-base with upstream/main — fetch upstream first (git fetch upstream) or the seam diff is meaningless" >&2
  exit 1
fi

# 1) diff budget. README/AGENTS/PLAN/CHANGELOG are the fork documentation layer
# (declared fork-owned, see slsk/SEAMS.md rules).
read -r FILES ADDED <<<"$(git diff --numstat "$BASE" HEAD -- . ':!slsk' ':!tempore' ':!ARCHITECTURE.md' ':!PLAN.md' ':!README.md' ':!AGENTS.md' ':!CHANGELOG.md' ':!.github/workflows/slsk_*.yml' \
  | awk '{f++; a+=$1} END {print (f+0)" "(a+0)}')"
echo "seam diff outside slsk/ + tempore/ + fork docs: $FILES files, $ADDED added lines"
# fork-owned rebrand-identity resources (seam R3) raised this from 12;
# launcher-adjacent recolors + shortcut icon (seam R4) raised it to 16;
# update-check rechannel (seams S8/S9) raised it to 18;
# artist-page release-type fallback (seam S10, issue #6) raised it to 20;
# github_release.yml tempore-tag guard (seam S11) raised it to 21;
# artist-biography rendering (seam S12) raised it to 25;
# listening-UX P1 (spec §9.1: chip row, Artist•Album line, track menu, queue long-press,
# cover overlay removal) raised it to 45 / 1300;
# related-album rows (seam P2-1..P2-4, spec §9.2) raised it to 50 / 1700;
# search results + bottom-bar Search tab (seams P4-1..P4-4, spec §9.4) raised it to 60 / 2400;
# listening-ux P1/P2 in-place player + album-page edits (spec §9.1–§9.2, measured at the
# 2026-12-08 epic state: 54 files / 2648 added lines) raised it to 60 / 3000;
# Home Genres row (seam P3-2, spec §9.3) raised it to 64 / 3000.
# UX polish epic phases 0-5 (seams U0-U5, spec §10) restyled shared upstream surfaces
# (45 theme-tinted drawables, motion animators + nav_graph actions, typography/spacing,
# player hierarchy, album-art accent, AMOLED ladder): measured 142 files / 4315 added
# lines at 2026-12-20 (497871b7). Raising to 150 / 4600 embraces that divergence (D14):
# the cap stays a tripwire ~5% over measured reality — next raise must come with
# measured delta + SEAMS.md rows + a PLAN.md log entry, in the same PR.
# Accent-through-system-bars (seams U6-U9, spec §11) measured 144 files / 4755 added
# lines at 2026-12-20; raising only the line cap to 5000 (~5% over measured).
# Phase 7b accessibility batch (seam U10, spec §10) measured 188 files / 5058 added
# lines at 2026-12-24 (working tree vs merge-base; 43 new layout files is the file-cap
# driver). Owner-approved raise to 200 / 5250 (PLAN.md D16).
# Upstream v4.35.0 sync (2026-12-27) re-measured 188 files / 5187 added lines vs the new
# merge-base; line cap raised to 5450 (~5% over measured, D14 process).
if [ "$FILES" -gt 200 ] || [ "$ADDED" -gt 5450 ]; then
  echo "FAIL: seam budget exceeded (max 200 files / 5450 added lines): register the new divergence in slsk/SEAMS.md, then raise the cap here with the measured delta (PLAN.md D14)" >&2
  git diff --numstat "$BASE" HEAD -- . ':!slsk' ':!tempore' ':!ARCHITECTURE.md' ':!PLAN.md' ':!README.md' ':!AGENTS.md' ':!CHANGELOG.md' ':!.github/workflows/slsk_*.yml'
  exit 1
fi

# 2) anchors
check() { # file, grep-pattern-anchor
  local file="$1" anchor="$2"
  if ! echo "path: $file" | grep -q . || [ -z "$anchor" ]; then return 0; fi
}
anchor_check() {
  if [ ! -f "$1" ] || ! grep -qF "$2" "$1"; then
    echo "FAIL: seam anchor missing in $1: $2" >&2
    exit 1
  fi
}
anchor_check settings.gradle "apply from: 'slsk/gradle/settings-hook.gradle'"
anchor_check app/build.gradle "apply from: '../slsk/gradle/app-hook.gradle'"
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "SlskSeams.attachSearchScreen(this, bind.searchBar, bind.searchView, bind.searchViewSuggestionContainer, bind.emptyResponseContainer, this::search);"
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "if (SlskSeams.shouldAutoShow(this)) inputFocus();"
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "if (SlskSeams.ownsSuggestions(this)) return;"
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "SlskSeams.onSearchSubmitted(this, query)"
anchor_check app/src/main/res/layout/fragment_search.xml '<include layout="@layout/slsk_view_search_cta" />'
anchor_check app/src/main/res/xml/global_preferences.xml 'android:key="slsk_settings_entry"'
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SettingsContainerFragment.java 'com.github.pandeiro.tempore.slsk.ui.SlskSettingsActivity'
anchor_check app/src/main/res/navigation/nav_graph.xml '<include app:graph="@navigation/slsk_nav_graph" />'
anchor_check app/src/main/java/com/eddyizm/tempus/App.java 'com.github.pandeiro.tempore.glue.SlskGlueInstaller.install(context);'
anchor_check app/src/main/AndroidManifest.xml 'android:icon="@mipmap/slsk_launcher"'
anchor_check app/src/main/AndroidManifest.xml 'android:enableOnBackInvokedCallback="false"'
anchor_check app/src/main/AndroidManifest.xml 'android:label="@string/slsk_app_name"'
anchor_check app/src/main/res/drawable/ic_toolbar_tempo.xml '#FFC98352'
anchor_check app/src/main/res/drawable/ic_splash_logo.xml '#FFC98352'
anchor_check app/src/main/res/drawable/ic_launcher_background.xml '#FFC98352'
anchor_check app/src/main/res/drawable/ic_launcher_foreground.xml '#FFC98352'
anchor_check app/src/main/java/com/eddyizm/tempus/util/AppShortcuts.java '"login_activity_shortcut"' # seam R4: login shortcut now built in AppShortcuts.build() (upstream publisher replaces the whole list)
anchor_check app/src/main/java/com/eddyizm/tempus/github/Github.java 'return "https://api.github.com/";'
anchor_check app/src/main/java/com/eddyizm/tempus/util/Preferences.kt 'private const val GITHUB_UPDATE_CHECK = "github_update_check"'
anchor_check app/src/main/java/com/eddyizm/tempus/viewmodel/ArtistPageViewModel.java 'absence of metadata defaults to "album"'
anchor_check .github/workflows/github_release.yml "contains(github.ref_name, 'tempore')" # seam S11: train tags never re-trigger the legacy workflow
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/PlayerControllerFragment.java "private void showTrackMenu()" # seam P1-1: player ⋮ opens the track menu
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/PlayerControllerFragment.java "private void startRadio()" # seam P1-1: bottom-row Radio replaces the queue
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/PlayerCoverFragment.kt "onCoverClick = {" # seam P1-2: cover overlay removed, art inert
anchor_check app/src/main/res/layout/inner_fragment_player_controller_layout.xml "@+id/player_chip_row" # seam P1-3: under-the-art chip row
anchor_check app/src/main/res/layout/inner_fragment_player_controller_layout.xml "@+id/player_open_radio_button" # seam P1-3: bottom row Radio
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/bottomsheetdialog/SongBottomSheetDialog.java "private void initPlayerModeRows(View view)" # seam P1-4: player-mode track menu rows
anchor_check app/src/main/java/com/eddyizm/tempus/ui/queue/PlayerQueueBridge.kt "onTrackLongClick = { _, clickedSong ->" # seam P1-5: queue long-press menu
anchor_check app/src/main/java/com/eddyizm/tempus/util/Constants.kt 'const val PLAYER_MODE = "PLAYER_MODE"' # seam P1-6
anchor_check app/src/main/java/com/eddyizm/tempus/viewmodel/AlbumPageViewModel.java "public void loadRelatedContent(AlbumID3 album)" # seam P2-1: related rows, cached per album id
anchor_check app/src/main/java/com/eddyizm/tempus/ui/adapter/RelatedAlbumsRowAdapter.java "setItems(@Nullable List<AlbumID3> albums)" # seam P2-2: section row adapter
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/AlbumPageFragment.java "private void initRelatedRows(AlbumID3 album)" # seam P2-3: rows appended via ConcatAdapter
anchor_check app/src/main/java/com/eddyizm/tempus/repository/AlbumRepository.java "getAlbumList2ByGenre(genre, size, 0)" # seam P2-4: byGenre call
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/HomeFragment.java "pager.addFragment(new com.github.pandeiro.tempore.home.HomeTabTemporeFragment()" # seam P3-1: fork-owned Home tab swap
anchor_check app/src/main/java/com/eddyizm/tempus/navigation/NavigationHelper.java "setOnItemReselectedListener" # seam P4-1: reselect focuses the input
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "public void onSearchTabReselected()" # seam P4-1: reselect focuses the input
anchor_check app/src/main/java/com/eddyizm/tempus/repository/SearchingRepository.java "public MutableLiveData<List<ArtistID3>> searchArtistsPage" # seam P4-2: paged search fetches
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/SearchFragment.java "private void initFilterChips()" # seam P4-3: filter chips + expandable results
anchor_check app/src/main/res/navigation/nav_graph.xml 'com.github.pandeiro.tempore.library.TemporeLibraryFragment' # seam P5-1: fork-owned Library swap
anchor_check tempore/src/com/github/pandeiro/tempore/library/TemporeLibraryFragment.kt 'class TemporeLibraryFragment : Fragment()' # seam P5-1
anchor_check tempore/src/com/github/pandeiro/tempore/library/TemporeLibraryScreen.kt 'enum class TemporeLibraryChip' # seam P5-2
anchor_check app/src/main/java/com/eddyizm/tempus/util/MusicUtil.java 'public static String getReadableMultilineString(String string)' # seam S12
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/ArtistPageFragment.java 'private boolean bindBiography(String biography, String lastFmUrl)' # seam S12
anchor_check app/src/main/res/layout/fragment_artist_page.xml '@+id/bio_text_view' # seam S12
anchor_check app/src/main/res/values/strings.xml 'artist_page_title_biography_less_button' # seam S12
anchor_check app/src/main/java/com/eddyizm/tempus/subsonic/utils/EmptyDateTypeAdapter.kt 'if (!json.isJsonPrimitive || !json.asJsonPrimitive.isString) return null' # seam S13: non-string date guard over upstream rewrite
anchor_check app/src/main/java/com/eddyizm/tempus/helper/ThemeHelper.kt "fun themeColor(context: Context, @AttrRes attr: Int): Int =" # seam U0: theme-attr color resolution for Java call sites
anchor_check app/src/main/java/com/eddyizm/tempus/ui/components/AppColorScheme.kt "fun rememberAppColorScheme(): ColorScheme {" # seam U0: one Compose color source from live theme attrs
anchor_check app/src/main/java/com/eddyizm/tempus/ui/queue/PlayerQueueSheet.kt "fun rememberAppColorScheme(): ColorScheme" # seam U0: forwarding shim for upstream DevicesSheet import
anchor_check app/src/main/res/values/typography.xml '<item name="android:textColor">?attr/colorOnSurface</item>' # seam U0: typography colors from theme attrs, not fixed values
anchor_check app/src/main/res/drawable/ic_play.xml 'android:fillColor="?attr/colorOnSurface"' # seam U0: 45 drawables tint via theme attr (7 system-loaded icons stay static, SEAMS.md U0)
anchor_check app/src/main/res/values/dimens.xml '<dimen name="space_4">4dp</dimen>' # seam U1: 4dp spacing scale
anchor_check app/src/main/res/navigation/nav_graph.xml 'app:enterAnim="@animator/ux_axis_y_in"' # seam U2: shared-axis motion on all 55 actions
anchor_check app/src/main/res/animator/ux_axis_x_in.xml '<objectAnimator' # seam U2: lateral axis animator set (8 ux_axis_* files + 4 nav_default_* overrides)
anchor_check app/src/main/res/layout/inner_fragment_player_controller_layout.xml 'app:touch_target_height="48dp"' # seam U3: 48dp seek-bar touch target (all four player variants)
anchor_check app/src/main/java/com/eddyizm/tempus/util/Preferences.kt 'fun isAlbumArtAccentEnabled(): Boolean {' # seam U4: album-art accent toggle (default on)
anchor_check app/src/main/java/com/eddyizm/tempus/util/ArtworkAccent.java 'public static int fromPixels(int[] pixels) {' # seam U4: palette extraction, no palette dependency
anchor_check app/src/main/res/values/colors.xml '<color name="md_theme_amoled_surface_container">#131313</color>' # seam U5: AMOLED elevation ladder step
anchor_check app/src/main/java/com/eddyizm/tempus/util/AlbumArtAccentApplier.java "public final class AlbumArtAccentApplier" # seam U6: shared accent load/blend/decor-tint helper (spec §11)
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/AlbumPageFragment.java "private void applyAlbumAccent(" # seam U7: album-page accent headers + decor tint
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/ArtistPageFragment.java "private void applyArtistAccent(" # seam U8: artist backdrop accent scrim + decor tint
anchor_check app/src/main/res/layout/fragment_artist_page.xml '@+id/artist_backdrop_accent_scrim' # seam U8: accent scrim over artist backdrop
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/PlaylistPageFragment.java "private void applyPlaylistAccent(" # seam U9: playlist header accent + decor tint
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/AlbumPageFragment.java "collapseAppBarIfRestoredScrolled" # seam P2-3: scroll-restore appbar collapse (2026-12-27)
anchor_check app/src/main/java/com/eddyizm/tempus/ui/fragment/PlaylistPageFragment.java "collapseAppBarIfRestoredScrolled" # seam U9: scroll-restore appbar collapse (2026-12-27)
anchor_check app/src/main/res/layout/fragment_download.xml 'android:contentDescription="@string/download_go_back_button_content_description"' # seam U10: Phase 7b a11y labels
anchor_check app/src/main/res/layout/fragment_album_page.xml 'android:contentDescription="@string/tempore_cover_show"' # seam U10: album cover control label in XML
anchor_check app/src/main/res/layout/layout_fast_scrollbar.xml 'android:contentDescription="@string/content_description_fast_scroll"' # seam U10: fastscroll handle label

echo "OK: seam budget + anchors pass"
