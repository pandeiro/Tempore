#!/usr/bin/env bash
# Tempore seam guard (claude spec §11.2):
#   1. diff budget: outside slsk/, docs/, and our workflow files — <=12 files, <=150 added lines
#   2. anchor check: every anchor in slsk/SEAMS.md still exists
set -euo pipefail
cd "$(dirname "$0")/../.."

BASE=$(git merge-base HEAD upstream/main 2>/dev/null || echo HEAD)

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
# Home Genres row (seam P3-2, spec §9.3) raised it to 62 / 3000.
if [ "$FILES" -gt 62 ] || [ "$ADDED" -gt 3000 ]; then
  echo "FAIL: seam budget exceeded (max 62 files / 3000 added lines)" >&2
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
anchor_check app/src/main/java/com/eddyizm/tempus/ui/activity/MainActivity.java 'R.mipmap.slsk_launcher'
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

echo "OK: seam budget + anchors pass"
