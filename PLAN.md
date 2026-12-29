# PLAN.md — Tempore living spec & development log

**This is the canonical feature/behavior spec for the Tempore fork.** It merges the
work-in-progress drafts (claude architecture draft + qwen draft, both from 2026-11-07, kept
in git history only). Claude's architecture and scope won; qwen's Compose/Room/Hilt choices
were rejected to keep the upstream merge delta tiny. The merged background reference lives in
§5 below. Rule 1 applies from here on: changes go to the log with the code.

Rules for this file:

1. Every feature/behavior change lands here **before or with the code**: add a dated entry to
   the log below, and update the relevant section of this document so it always describes
   current reality.
2. Specs, not wishes: each feature states its scope, decisions, and how it is verified.
3. When upstream behavior is knowingly superseded (e.g. a bug fix in fork code), the entry
   notes it — those lines are upstream-sync attention points (see also `slsk/SEAMS.md`).

---

## 1. Product definition

Tempus (Subsonic/Navidrome Android client), rebranded **Tempore** and extended with
Soulseek search & download backed by a self-hosted slskd; Navidrome is the library of record.
Design principles (unchanged from the claude draft §1): slskd is the source of truth; the app
is a thin client; additive modules + tiny seams upstream; all slskd I/O behind a gateway
interface; Library search and Soulseek search are never blended.

## 2. Current feature set (nailed down)

### 2.1 Identity / rebrand
- applicationId `com.github.pandeiro.tempore` (flavors `.degoogled`, `.play` debug builds
  add `.debug`); Kotlin package stays `com.eddyizm.tempus`.
- Launcher label "Tempore", same icon recolored sandstone orange (`#FFC98352`); in-app
  toolbar title "Tempore" (default `app_name` only; per-locale copies untouched). Every
  remaining tempus-red launcher asset (`ic_launcher_background/foreground`) and the
  home-screen long-press "Log in" shortcut icon (`@mipmap/slsk_launcher`) are sandstone too.
- Release signing when `slsk/keystore/local.properties` exists (gitignored).

### 2.2 slskd settings & connection
- Settings → **Soulseek (slskd)** category (accordion row, wired like upstream's LAN entry).
- Fields: base URL (scheme auto-prepended for bare `host:port`), API key (masked, blank =
  keep saved), optional cert SHA-256 pin (TOFU, scope-limited to the slskd client). Each
  field has one floating label; example/explanation text is a Material placeholder shown
  only while the field is empty.
- **Test connection** shows reachable · authenticated · slskd version · Soulseek state.
- Auto-scan toggle (on by default) after the download handoff.
- Credentials: Keystore AES-GCM over one JSON blob in `slsk_secure` prefs; API key never in
  URL, redacted (`redactHeader`) from any HTTP log; no security-crypto, no Room.
- Debug builds only: `SlskSettingsActivity` accepts `slsk_debug_url` / `slsk_debug_key`
  extras to seed config (used by adb-driven acceptance runs).

### 2.3 Search scope & results
- **Search screen** (fork controller `SlskSearchScreen`, seam S3; details and rationale in
  §8) owns the inside of upstream's expanded SearchView. It installs even without slskd;
  the Soulseek pieces appear only once slskd is configured.
  - The **Library/Soulseek toggle and a Downloads button** (active-transfer count) sit in
    the SearchView header (`addHeaderView`), so they stay usable while typing. The
    collapsed SearchBar also gets a Downloads menu icon with a badge.
  - Switching scope keeps each scope's own draft, swaps the hint ("Search Soulseek (any
    words)"), and turns IME suggestions off for Soulseek. It never submits.
  - **Scope policy (D5 as amended)**: a fresh entry into Search starts on Library. A
    back-stack return keeps the scope in use. The scope is never persisted.
  - **Library**: with empty input, show the 6 most recent Library searches, newest first,
    with "Show all" and per-row remove. From 2 characters, show live candidates (upstream's
    search3 request via the host bridge), sanitized: trimmed, ≤ 60 chars, deduped
    case-insensitively, at most 10.
  - **Soulseek**: ad hoc, with no autocomplete. With empty input, a "Last results" card
    reopens the latest search, followed by recent Soulseek searches showing status
    (*Searching · N folders* / *N folders · age*).
  - Recents are a fork DataStore history per scope (`SlskdStores.searchHistory(scope)`,
    50 per scope). Upstream's `recent_search` table and its "sort chronologically" setting
    no longer drive this screen.
  - **Input text** is restored from the user's own draft on every expand, never from the
    SearchBar text (the old query ghost). The bar text means "query of the Library
    results below" and is blank in Soulseek scope.
  - **Entry policy**: a fresh entry auto-expands with the keyboard (upstream). A
    back-stack return never re-expands over results. Library results are re-run (the
    recreated view has empty adapters); otherwise the SearchView opens on recents without
    the keyboard.
  - Submit stays IME action or row tap. The empty-Library CTA reads "Search Soulseek for
    «q»" and submits that query immediately.
- Soulseek results stream live (slskd poll 1.5 s, foreground only), grouped by
  (username, directory) with quality pill (lossless 16/44.1 / hi-res / MP3 320+ / lossy),
  free-slot, speed, queue; default ranking quality → free slot → speed → short queue →
  more files; top-100 render + load more.
- **Filters** (toolbar → bottom sheet): audio types (lossless flac/wav/aiff/wv/ape, lossy
  mp3/m4a/ogg/opus; none ticked = all types), a lossy bitrate range in kbps (min/max, either
  optional; applies to every lossy type, lossless never bitrate-constrained, a lossy file
  with unknown derived bitrate is excluded once a bound is set) and "free upload slot only".
  A group is shown when at least one of its files passes every enabled constraint. Filtering
  is client-side (slskd has no bitrate field; bitrate is derived from size/length). The
  filter set persists across searches and app restarts (`SlskdStores.resultFilters`,
  DataStore JSON) and is the single source of truth the results ViewModel collects.
- **One results screen per search**: submitting a Soulseek search pops back to the Search
  destination before opening the new results (deep link + `popUpTo`), so back from results
  always lands on Search. Earlier result sets are reachable again only through the
  history (below), never by stacking screens. The query travels in the deep link (`?q=`).
  The results toolbar title is the query; tapping it or **Edit search** goes back to Search
  in Soulseek scope with the query ready to refine.
- **Reopen, don't re-run**: the coordinator keeps the last 3 runs in memory, finished ones
  included. Opening a results screen for an id (history row, Last-results card,
  process-death restart) reattaches the in-memory run, or re-reads the search from slskd
  (`GET /searches/{id}` + `/responses`, gateway `reopen`). Only a 404 (*slskd no longer
  has this search*) offers an explicit **Run again**.
  - A superseded or stopped search is told to stop seeking and kept on slskd, never
    DELETEd (D8).
  - Each search has its own fallback result set and remembered hits, so a new search can
    never show the previous query's folders while slskd's `/responses` is catching up.
  - A retry, run-again or restart never flashes the previous run's rows, and the previous
    run's collectors are cancelled.
- Allowlist extensions only (audio + cover images); executables/archives hidden, locked
  files visible but not selectable. Banner "Results from other Soulseek users"; first-use
  privacy sheet shown once.
- Batch endpoints of slskd ≥0.27 are probed first with fallback to the 0.26 per-user
  enqueue; failures (incl. offline peer 500s) surface via snackbar; (username, filename)
  dedupe prevents double-queueing.
- **Load full folder** browses the peer (`POST /users/{u}/directory`, parsed shape-tolerantly:
  `Directory` object, array of directories or bare file array; bare browse filenames get the
  directory prefix). A failed, unparseable or empty live listing falls back to the
  remembered search hits; when that fallback equals what is already shown the sheet says
  "Full folder listing unavailable from this peer" instead of pretending.

### 2.4 Transfers & handoff
- Activity screen: per-folder groups, per-file state rows parsed from slskd's composite
  state tokens (`Completed, Succeeded` / `Aborted` / `Queued, Remotely` …), retry-failed,
  cancel (with remove flag); polling 3 s while resumed with backoff.
- **Clear completed** (visible when any row succeeded or failed; slskd
  `DELETE /transfers/downloads/all/completed`) and **Clear all** (visible whenever rows
  exist; confirmation dialog; slskd has no clear-all endpoint, so every row of a fresh
  snapshot is cancelled + removed via `DELETE /transfers/downloads/{u}/{id}?remove=true`).
- Handoff: on all-files-succeeded → 5 s wait → `startScan` → poll `getScanStatus` ≤2 min →
  `search3` for parsed artist/album → *In library* chip with deep-link open, or honest
  *Downloaded, not visible in library yet* + manual rescan. Auto-scan honors the toggle.
- Server contract documented in `slsk/README.md` §handoff (slskd downloads dir must land
  inside Navidrome's music folder).

### 2.5 Upstream-merge discipline
- New code: `:slsk:core` (no upstream imports), `:slsk:ui` (`slsk_` resource prefix), glue
  sources compiled into `:app` via the S2 hook; hook scripts `slsk/gradle/*.gradle`;
  own catalog `slsk/gradle/slsk.versions.toml`; guard script `slsk/tools/check-seams.sh`.
  **Seam strategy (re-set 2026-12-20, decision D14)**: the fork deliberately diverges
  beyond a minimal delta — the listening-UX (§9) and UX-polish (§10) epics restyled
  shared upstream surfaces in place. The guard's job is no longer austerity; it is
  *registry completeness + a tripwire*: every upstream file touched must be a row in
  `slsk/SEAMS.md` with an anchor check, landed in the same PR, and the budget
  (≤200 files / ≤5250 added lines vs the `upstream/main` merge-base, excl. `slsk/`,
  `tempore/`, fork-doc layer, `slsk_*.yml`; measured 188 / 5058 at 2026-12-24 after
  the Phase 7b batch, D16) sits
  ~5% over measured reality so exceeding it means *unregistered* divergence.
  Whole-screen swaps in `tempore/` remain preferred for new screens (§9.7).
  The guard fails closed without an upstream merge-base; CI fetches upstream first
  (release train + `slsk_pr_guard.yml`), after a Dec 2026 stretch where the train
  diffed HEAD against itself and the guard stayed vacuously green while local runs
  were red.
- Upstream edits allowed only at registered seams: S1 `settings.gradle`, S2 `app/build.gradle`,
  S3 `SearchFragment.java`, S4 `fragment_search.xml`, S5 `global_preferences.xml` +
  `SettingsContainerFragment.java`, S6 `nav_graph.xml`, S7 `App.java`, S8 `Github.java`,
  S9 `Preferences.kt`, S11 `github_release.yml`, S12 `MusicUtil.java` +
  `ArtistPageFragment.java` + `fragment_artist_page.xml` + default `strings.xml`,
  R1 manifest, R2 default `app_name` + `support_url`-adjacent strings,
  R3 rebrand icon recolors, R4 launcher-adjacent recolors + login shortcut icon
  (`MainActivity.java`) — all recorded with anchors in `slsk/SEAMS.md`.
- Sync: upstream remotes are not auto-synced by CI; on each upstream release create a
  `sync/YYYY-MM-DD` branch off main, merge the upstream tag, re-apply seams per SEAMS.md,
  re-run `slsk/tools/check-seams.sh` + the build gate below.

### 2.6 Verified live environment (acceptance harness)
- Device: Pixel 10a via adb UI automation; servers: slskd 0.26.1.0 (VPS) + Navidrome 0.64.2.
- Golden fixtures under `slsk/contract/fixtures/` drive unit tests (MockWebServer) and the
  seam guard; live-API facts live in `slsk/SPIKE.md`.

### 2.7 Update check (fork release channel)

- The GitHub update check polls the **fork's own release channel**, never upstream:
  `Github.java` queries `pandeiro/Tempore` (API `/repos/pandeiro/Tempore/releases/latest`,
  prerelease `-dev` tags excluded by GitHub automatically). Upstream tags never drive the
  fork's dialog — that was the "attached to upstream" nag: the fork sat below upstream's
  latest version forever (live-checked 2026-11-23: upstream latest published release is
  `v4.32.0`), so every app start (once per 24 h) offered upstream APKs the fork cannot
  even install (different appId/signature).
  **Live fact (2026-11-23)**: `pandeiro/Tempore` is public but has no published GitHub
  releases yet (tags only), so `/releases/latest` 404s → `SystemRepository` leaves the
  LiveData unset → observer no-ops → silent skip until the first stable fork release is
  published (`github_release.yml` publishes one on every non-dev `v*` tag).
- **Opt-in, off by default**: `github_update_check` preference defaults to `false`
  (`Preferences.kt` gate + `global_preferences.xml` SwitchPreference). Fresh installs never
  phone GitHub or show the dialog until the user enables Settings → Updates. The 24-hour
  snooze (`NEXT_UPDATE_CHECK`, set by the dialog's negative button) and the
  version-name/tag comparison (`UpdateUtil.showUpdateDialog`) are unchanged.
- Dialog/UX unchanged: positive button opens the fork release page (`htmlUrl` of the
  matched release), negative snoozes 24 h, neutral opens the support link.
- `degoogled` flavor still never checks (existing flavor gate in `MainActivity`).

### 2.8 Fork CI automation (release train + upstream sync sentinel)

Two automated lanes keep the fork installable without hand-running Gradle (built 2026-11-26,
branch `feat/automated-builds`); both are fork-owned workflows and touch no upstream files.

- **Release train** (`.github/workflows/slsk_release.yml`, trigger: push to `main`,
  plus `workflow_dispatch` re-run button): seam guard → `./gradlew check` → build
  `assembleTempusRelease assembleDegoogledRelease` → sign both flavors with the fork
  keystore → publish a GitHub **prerelease** tagged `v<versionName>` with both APKs and
  gzipped R8 mapping files. Concurrency group `fork-release` serializes runs.
- **Stable lane = promoted prerelease**: the in-app update check polls `/releases/latest`
  (§2.7), which ignores prereleases, so automated builds can never hijack the update
  channel. Cutting a stable release is unchecking "Set as a pre-release" on the chosen
  prerelease; its tag already matches the APK `versionName`, so the update check matches
  it. The legacy tag-driven `github_release.yml` stays for hand-cut tags but is no longer
  the fork's release path (and does not build the play AAB lane — dropped from the train;
  build it locally if a Play bundle is ever needed). Its job-level `if` excludes
  `tempore` tags so train-published tags can never re-trigger it (double build / draft
  conflict); it is the one intentionally divergent `.github` file, to be re-applied
  across upstream syncs.
- **Versioning (D10, supersedes the `baseCode*100+N` scheme of 2026-11-23)**:
  `versionName` = `<upstream base>-tempore.<N>`, `versionCode` = `baseCode*10000+N`,
  with `N` = the release train's `run_number` (monotonic by construction). The S2 hook
  (`slsk/gradle/app-hook.gradle`) accepts `-PtemporeRc=N`; local/default builds keep `N=1`
  (`530001` under the new scheme — still monotonic vs the hand-built `5201`/`5301`).
  An upstream sync rolling `baseCode` 53→54 moves the `*10000` block forward, never back,
  so update checks always see a rising `versionCode`. The scheme allows `N < 10000` fork
  releases per upstream base before rollover — decades at current cadence.
- **Installing local builds over CI builds**: the `N=1` default (`530001`) sits below every
  automated release, so `adb install -r` of a local release APK over a phone running a CI
  build fails with `INSTALL_FAILED_VERSION_DOWNGRADE`. `slsk/tools/local-install.sh` reads
  the newest published `-tempore.N` from GitHub, builds with `N+1` and installs (add
  `--degoogled` for that flavor). Debug builds are unaffected — they carry the `.debug`
  application id suffix and install alongside.
- **Promotion = clearing the prerelease flag** on a train-published release (GitHub UI
  "Edit" → uncheck "Set as a pre-release", or `gh release edit <tag> --prerelease=false`).
  There is no store upload: the APKs were already attached and signed when the train ran.
  Only the "Latest" release matters to the in-app update check — `releases/latest` ignores
  prereleases — so promoting `v4.32.0-tempore.2` (2026-12-01) is what makes the fork's
  update dialog start offering it.
- **Signing**: the fork keystore (`slsk/keystore/tempore-release.jks`, gitignored) is
  mirrored into GitHub Actions secrets (`KEYSTORE_BASE64`, `KEY_ALIAS_GITHUB`,
  `KEYSTORE_PASSWORD`, `KEY_PASSWORD_GITHUB`, set 2026-11-26) so CI can sign. The local
  `slsk/keystore/local.properties` remains the source of truth for local builds; losing
  either copy still bricks updates for installed devices — back both up.
- **Upstream sync sentinel** (`.github/workflows/slsk_sync_sentinel.yml`, daily cron +
  `workflow_dispatch` with `mode` input; implements the §5.6 "nightly dry-run" TODO and
  the pre-validation half of the sync procedure):
  - *check* (default): if the latest upstream release tag is not already an ancestor of
    `main` (ancestry is the sync state — no marker files), dry-run `git merge --no-ff`
    the tag on a scratch checkout, run `slsk/tools/check-seams.sh` + the full §5.6 build
    gate, and create/update an open issue **"Upstream sync needed: vX.Y.Z"** with a
    🟢 clean-merge+gates / 🟡 gates-red / 🔴 conflicts verdict and the brought-in commit list.
  - *prepare*: the mechanical half of a sync — branch `sync/YYYY-MM-DD` off `main`, merge
    the tag (input `tag` overrides latest), run the gates, push the branch, open the PR.
    Refuses on conflict or red gates: those need a human at the seams (§2.5 discipline).
  - The merge itself is never automated: verdict issues are reports, PRs are proposals;
    a human reviews and merges, which triggers the release train.
- **Gate asymmetry is deliberate**: the sentinel runs the full §5.6 set (it stands in for
  a sync day); the release train runs `./gradlew check` only, matching `github-pr.yml`,
  because the train immediately assembles + signs both release flavors afterwards — the
  build itself is the stronger gate there.
- Sync PRs are named `sync/<date>-<tag-without-v>` (unique across same-day re-prepares);
  verdict issues auto-close when the sentinel's ancestry check confirms the sync landed.

## 3. Verification gates (definition of done)

Per change set, all must pass:

```bash
./gradlew assembleTempusDebug assembleDegoogledDebug testTempusDebugUnitTest lintDegoogledDebug
./gradlew :slsk:core:testDebugUnitTest
slsk/tools/check-seams.sh
```

Plus `assembleTempusRelease` whenever the change touches R8-sensitive code (serialization
DTOs, OkHttp, Keystore). End-to-end acceptance (Settings → search → download → in-library)
is exercised at feature milestones against the real servers.

## 4. Decisions log (binding)

| # | Decision | Rationale |
| --- | --- | --- |
| D1 | Polling, not SignalR/push | API key never in URL/query; one dependency less; transfers live server-side |
| D2 | No Room/Hilt/security-crypto in slsk feature | keeps annotation-processor config + schemas + merge surface upstream-pure |
| D3 | Per-user enqueue with batches probe | slskd 0.26.1 lacks `/transfers/downloads/batches` (404) — fallback is the live contract |
| D4 | Deep-link nav into included graph | `<include>` destinations are nested, not id-flattened; deeplinks are the supported route |
| D5 | Scope starts on Library on every fresh Search entry; kept across back-stack returns; never persisted (amended 2026-11-23) | spec §5.2 "never auto-selected"; persisted scope must not hijack Library search, but coming back from Soulseek results must not flip you to Library |
| D8 | Superseded/stopped Soulseek searches are stopped (PUT), not DELETEd | keeps them reopenable from history; slskd's own retention (or its UI) clears them |
| D6 | Epoch millis (no java.time) | upstream ships no core-library desugaring; minSdk 24 |
| D7 | Fork keeps upstream Kotlin package | only appId/label/icon change; seams stay tiny for frictionless upstream merges |
| D9 | Update check is opt-in and polls the fork repo (`pandeiro/Tempore`), never upstream | the fork can never match upstream's version curve, so the default-on check nagged every start with APKs the fork cannot install (different appId/signature); silent network call at every cold start also conflicts with minimal-footprint rebrand |
| D10 | Automated fork releases (spec §2.8): every merge to `main` → signed prerelease; `N` = release-train `run_number`, `versionCode` = `baseCode*10000+N` (supersedes `baseCode*100+N`); stable = promoted prerelease | installable APKs from GitHub with zero local steps; `/releases/latest` ignores prereleases so the in-app update channel stays curated; scheme stays monotonic across upstream syncs |
| D11 | Upstream merges stay human (§2.5): the sync sentinel only detects, dry-runs, gates, and prepares sync branches/PRs | an unattended merge can silently break a seam; the sentinel turns sync day into "read the verdict issue → prepare → review → merge" |
| D12 | Fork keystore mirrored into GitHub Actions secrets (encrypted, set 2026-11-26) | required for CI-signed releases; personal fork key whose exposure surface is "GitHub Actions"; alternative (hand-signing every build) defeats the automation |
| D13 | Bottom bar is Home / Search / Library. Downloads moves into Library as a filter (spec §9.5–§9.6, owner-approved 2026-12-01) | Matches the Spotify/Qobuz model. Search is a main destination, not a toolbar icon, and downloads are a view of your library rather than a place of their own. Downloads keeps its tab until the Library filter ships (§9.8) |
| D14 | Embrace the divergence: the seam guard is a registry + tripwire, not austerity (spec §2.5, owner-approved 2026-12-20). Budget ≤150 files / ≤4600 added lines (~5% over the measured 142 / 4315); every upstream touch needs a `slsk/SEAMS.md` row + anchor in the same PR; cap raises only with measured delta + dated log entry. The guard fails closed without the `upstream/main` merge-base, and CI fetches upstream before running it (release train + new `slsk_pr_guard.yml`) | The §9/§10 epics intentionally restyled shared upstream surfaces (theme/motion/player) — pretending the delta was still ≤64 files made the guard red locally while CI diffed HEAD against itself and stayed green for a dozen prereleases. Honest registration beats a fake budget: sync conflicts are managed at the seams (SEAMS.md re-application notes), not avoided by keeping the delta artificially tiny |
| D15 | Album-art accent extends through the system bars on music-context screens: player (existing), miniplayer header, album page, artist page, playlist page (spec §11, owner-approved 2026-12-20). Mechanism is draw-behind (transparent bars + window decor-background gradient), never `window.statusBarColor` (no-op on Android 15+/targetSdk 36). Every application restores prior backgrounds on exit; the `album_art_accent` preference gates all of it | The accent identity should feel continuous: the player already paints through the status bar because its sheet is full-height; album/artist/playlist headers are the same "now browsing this artwork" context and get the same treatment via the window decor background that shows through the transparent status strip. Global tinting (Home/Library with no album context) and the queue sheet are deferred — no honest artwork to derive from there |
| D16 | UX polish Phase 7b ships the live+podcast accessibility batch (83 `ContentDescription` fixes in 43 layout files, seam U10) and raises the seam cap to 200 files / 5,250 added lines (spec §10, owner-approved 2026-12-24; measured 188 / 5,058). The 16 dormant-layout baseline entries (old Library/Home-tab layouts) stay suppressed until those screens are revived | The file cap was the binding constraint (145 files with only ~5 files of headroom), not the line cap. Live surfaces are where TalkBack users actually go; the dormant layouts belong to fragments already accepted as dormant in P3/P5, so touching them would spend sync-conflict surface for zero reachable benefit. Cap stays a tripwire ~5% over measured (D14 process) |

## 5. Merged spec reference (from the 2026-11-07 drafts; now the only copy)

### 5.1 Topology
```
 Android device                              Home server or VPS
+--------------------------------+          +-------------------------------------+
| Tempore (upstream :app + seams)| Subsonic |  Navidrome                          |
|   + 7 small seams              |--------->|     reads /music                    |
| :slsk:ui    screens, VMs       |          |                                     |
| :slsk:core  gateway, DTOs,     | REST     |  slskd (:5030 / :5031)              |
|             auth, ranking      |--------->|     writes downloads/ --> /music    |
+--------------------------------+ /api/v0  |     <--> Soulseek network (:50300)  |
                                            +-------------------------------------+
```

### 5.2 slskd transport & server hardening
| Transport | When | Notes |
| --- | --- | --- |
| Reverse proxy with real certificate | remote use | URL base supported; enforce IP rules at the proxy |
| VPN/mesh (WireGuard, Tailscale) | remote use | plain HTTP inside the tunnel is fine; slskd never public |
| slskd built-in HTTPS (5031) | LAN | self-signed by default; TOFU fingerprint pin supported by the app |
| Plain HTTP on LAN | convenience | warn + suggest CIDR restriction on the API key |

Server checklist: change default `slskd`/`slskd` credentials; keep `remote_configuration`
and `remote_file_management` off; Swagger/metrics off in production; never expose 5030/5031
to the internet without proxy/VPN; create a dedicated low-privilege API key for the phone
(avoid Administrator role outside LAN); disable completed-download retention so slskd can
never delete files that Navidrome scans.

### 5.3 Client-side rules
- Hand-written Retrofit/OkHttp client, tolerant JSON (`ignoreUnknownKeys`-style)) —
  slskd's generated OpenAPI is unreliable (search endpoints have no response schemas).
- Timeouts: 10 s connect / 20 s read normal; search call `searchTimeout` + 15 s.
- Capability probe on connect (version + fallback endpoint shapes, remembered per session);
  notice (not error) outside the tested version window.
- Idempotency: client-generated GUID search ids; enqueue dedupe by (username, filename)
  against current transfers so a retry cannot double-queue.
- slskd is single-tenant: the app tags its searches with an id prefix and filters on it.
- Polling is foreground-only via `repeatOnLifecycle`; slskd keeps transfers server-side, so
  closing the app never kills a download.
- Never put result sets into Bundles/SavedState — pass ids only (upstream has a
  TransactionTooLargeException history).

### 5.4 State ownership
| State | Owner | Lifetime |
| --- | --- | --- |
| Connection profile (URL, auth, pin) | App (Keystore + encrypted blob) | persistent |
| Search session (id, responses) | slskd | until slskd retention (app never DELETEs, D8); app keeps last 3 runs in memory, finished included |
| Search scope, drafts, last Library query | `SlskSearchScreenState` (SearchFragment-scoped ViewModel) | survives back-stack returns, dies with the fragment; never persisted |
| Grouping, sort | ViewModel | per screen |
| Result filters (types, lossy bitrate range, free slot) | App (DataStore JSON, `result_filters`) | persistent; results ViewModel collects |
| Transfers | slskd | polled, never mirrored |
| Recent completions log | App (DataStore JSON) | 30 days, cap 200 |
| Search history (scoped Library / Soulseek; Soulseek entries keep slskd id + folder count) | App (DataStore `slsk_history`) | persistent, cap 50 per scope |

### 5.5 Error & empty states (contract for every surface)
- Not configured → setup card (no crash freight).
- slskd unreachable/timeout → banner + Retry; Library search unaffected.
- Key rejected (401/403) → banner linking to Settings.
- slskd up but disconnected from Soulseek → banner, submit disabled.
- Zero-responder search → suggest shorter query / loosen filters.
- Enqueue partially failed → per-file failures with Retry failed (read the failures list;
  never trust a 2xx alone).
- Transfer errored/rejected/timed out → row-level reason + Retry.
- Navidrome unreachable at handoff → skip scan, mark Downloaded, offer manual rescan.

### 5.6 Sync procedure (upstream releases)
```bash
git config rerere.enabled true
git fetch upstream --tags
git checkout -b sync/$(date +%F) main
git merge --no-ff vX.Y.Z              # resolve conflicts using slsk/SEAMS.md
slsk/tools/check-seams.sh
./gradlew assembleTempusDebug assembleDegoogledDebug testTempusDebugUnitTest :slsk:core:testDebugUnitTest lintDegoogledDebug
```
Expected conflicts only in seam files. Nightly dry-run merges upstream `development` into a
scratch branch (green/red/conflict report only) — TODO optional for this fork.

### 5.7 Test strategy
- Unit: gateway ↔ MockWebServer with golden fixtures (in `slsk/core/src/test`), mappers,
  grouping/ranking, ViewModels (Turbine); the fake gateway doubles as demo mode.
- Contract: re-record fixtures when upgrading slskd; diff the endpoints/params/status codes
  we use against the recorded snapshot when bumping.
- Instrumented smoke (milestones): settings entry exists, scope toggle appears, fake-server
  flow completes.
- Manual device checklist per release: LAN HTTP; pinned HTTPS; rejected key; slskd stopped
  mid-search; disconnected-from-Soulseek; partial batch failure; long remote queue; app
  killed mid-download; handoff with watcher off; minified release build; both flavors.

### 5.8 Licensing & legal
- GPL-3.0 inheritance stays intact: fork of GPL-3.0 Tempus → keeps GPL-3.0 with notices;
  Navidrome/slskd are separate network processes, not linked. Soulseek queries broadcast
  under the slskd account's name; downloaded material may be copyrighted — personal builds
  only, never Play/F-Droid distribution, alias account and VPN recommended. Not legal advice.

## 6. Development log

### 2026-11-08 — Tempore MVP shipped (release `4.31.0-tempore.1`, versionCode 5201)
- Scaffolding: `:slsk:core` / `:slsk:ui` + hooks (S1/S2), spike notes + redacted fixtures
  from live slskd 0.26.1.0.
- Core: `SlskdGatewayImpl` (block-POST + 1.5 s poll, per-user enqueue fallback, dedupe,
  TOFU pinning, `X-API-Key` redaction), `NavidromeClient` (Subsonic 1.15.0), grouping/ranking
  engines, `KeystoreCredentialStore`, DataStore stores (search history ≤50, completions log
  ≤200/30 d), fake gateway; 43 JVM tests incl. fixture round-trips.
- UI: scope toggle facade, results screen (streaming, filters, top-100, banner, first-use
  sheet), folder sheet (select/load-full/download), activity screen (states, retry/cancel/
  clear, handoff with In-library deep-link or manual-rescan state), settings activity with
  Test connection + debug seeding.
- Seams S1–S7 wired; rebrand R1/R2; launcher icon recolored; fork release keystore wired
  through the S2 hook.
- Verification: full gate green; on-device acceptance passed — real search streamed
  (resp. 169 / 7226 files), folder of 10 FLACs completed 10/10 (~100 s) on a free-slot peer,
  handoff marked `Speak No Evil` *In library* (search3-verified, 6 songs), honest
  not-visible state rendered for folders outside the mount; stock tempus + degoogled builds
  uninstalled, signed release installed as the only instance.
- Fixes from the device run: duplicate results-toolbar menu (removed code inflate), scope
  reset per spec D5, in-app "Tempore" title (R2), crash tee gated to debug builds.

### 2026-11-09 — Docs made canonical; drafts merged & removed
- `PLAN.md` created as the living spec; `docs/spec/product.claude.md` /
  `docs/spec/product.qwen.md` merged into `PLAN.md` §1–§7 and deleted from the tree
  (recoverable from git history).
- Development-log discipline added to `AGENTS.md` (Guidelines #5); fork banner added to
  `README.md`; `PLAN.md`/`README.md`/`AGENTS.md`/`CHANGELOG.md` declared the fork
  documentation layer in the seam budget (`slsk/tools/check-seams.sh` +
  `slsk/SEAMS.md` rules).

### 2026-11-09 — In-app brand color (seam R3)
- `ic_toolbar_tempo.xml` + `ic_splash_logo.xml` gradient stops recolored tempus-red
  `#FFEC4A4A` → tempore sandstone `#FFC98352` (home/drawer toolbar disc, cold-start splash,
  widget placeholder). Budget consciously raised 12 → 13 files; degoogled icon variants
  intentionally untouched; launcher pair superseded by `@mipmap/slsk_launcher`; `logo.xml`
  unreferenced, left as-is.

### 2026-11-09 — ARCHITECTURE.md mergeability explainer
- New plain-language overview (`ARCHITECTURE.md`) of the upstream-merge strategy for readers
  without Android background: three rules, seam model, layering diagram, boundary table,
  sync flowchart, alternatives table. Declared part of the fork documentation layer
  (seam-budget exclusion), referenced from `AGENTS.md` + `README.md`.

### 2026-11-10 — PR review fixes (security + correctness)
- **Strict TLS pinning (#1, high)**: a configured cert pin is now the sole identity — a
  mismatching (or expired/invalid) chain fails the handshake with no system-CA fallback and
  no MITM window even with hostname verification effectively bypassed for LAN-IP slskd.
  Transport rules live in `slsk/core/gateway/SlskTls.kt`; pinned vs. mismatching chains
  proven with real TLS handshakes (okhttp-tls + MockWebServer).
- **Plain-HTTP warning (#2)**: inline ⚠ warning in slskd settings whenever the effective
  URL is `http://` (kept the http-prepend for LAN convenience; `Tailscale`/HTTPS advised).
- **Test connection (#3)** now builds a throwaway gateway for the typed config — never
  persists credentials and always probes what the user typed.
- **Keystore robustness (#4)**: `load()` wraps IV/cipher init into `StoreError`; `install()`
  treats ANY storage failure as surfaceable (setup card), and Settings' save catches and
  displays secure-storage errors instead of crashing.
- **Folder sheet (#5)**: checkboxes can now deselect files (locked stay pinned).
- **TimeSpan parsing (#6)**: day-form `1.02:03:04.5` parses correctly (fixes remaining-time
  display); unit-covered (`SlskdMapperTimeSpanTest`).
- Nits: `SlskdConfig.toString()` redacts the API key; transfers fixture per-file usernames
  fully aliased.

### 2026-11-15 — Feedback round 1 (8 issues)
- **Icons (seam R4)**: `ic_launcher_background/foreground` recolored to `#FFC98352`; login
  dynamic shortcut uses `R.mipmap.slsk_launcher`. Budget raised 13 → 16 files (3 upstream
  files). If a launcher still shows red after reinstall, that is the launcher's icon cache.
- **Filters redesigned** (§2.3): bottom sheet with format chips + lossy bitrate range +
  free slot, persisted in DataStore (`SlskResultFilters` in `:slsk:core`, unit-covered by
  `ResultFiltersTest` + `SlskdStoresTest`); old lossless/320 popup menu removed.
- **Results navigation** (§2.3): deep link now carries `popUpTo(<search destination>)` and
  the query (`?q=`). Id navigation was rejected: `NavController` resolves ids only among the
  current graph's direct children and parents, so the nested `<include>` destination is not
  reachable by id from Search (decision D4 stands). `bindRun` also resets the group cache.
  Device run found the real cause of "results not reset / back stops working": upstream's
  editor-action listener fires on ENTER down AND up, so a second submit pushed a second
  results screen on top of the first (whose run was cancelled → stuck at "0 responders").
  `SlskSeams.onSearchSubmitted` now consumes submits while results are already current.
  Results also hide the leftover search keyboard and got a toolbar up-arrow.
- **Back gesture (seam R1)**: `android:enableOnBackInvokedCallback="false"`. At targetSdk 37
  predictive back is on by default and Material 1.10 `SearchView` leaks its
  `OnBackInvokedCallback` when navigation detaches it mid-hide (unregister uses
  `view.findOnBackInvokedDispatcher()` → null): every later back/swipe was swallowed —
  reproduced on device with the results fragment still RESUMED after a swipe. Same leak
  explains the intermittent album-detail swipe-back failure (album reached from search).
  Verified after the change: swipe-back results → Search (twice, 2nd results never
  reachable), album page → search, settings/library unaffected.
- **Settings**: double hints removed — floating label on the layout, example text as
  `app:placeholderText` (API-key placeholder set only when a key is saved).
- **Load full folder** (§2.3): `userDirectory` returns the raw body, parsed by
  `SlskdMapper.directoryFiles` (the old `List<SearchFileDto>` type could never parse slskd's
  `Directory` object, so live browse never worked); empty live listings no longer mask the
  search-hit fallback; honest "listing unavailable" snackbar. MockWebServer-covered.
  **Live-verified on slskd 0.26.1**: a 1-file search hit (BoinkBonk, Lighthouse) expanded to
  the full 38-file folder (`slsk/SPIKE.md`; raw JSON shape not captured from the release build).
- **Activity** (§2.4): "Clear all" FAB (confirm dialog, per-row cancel+remove); "Clear
  completed" now shows whenever any row finished (succeeded or failed), not only when a whole
  folder succeeded. Both FABs (and the results "Load more" button) were rendered BEHIND the
  host's mini player + bottom nav — the old "Clear completed" was never visible on device.
  Now inset by `@dimen/slsk_host_bottom_inset` (164dp, mirrors upstream
  `global_padding_bottom`). Dialog verified; server-side clear not exercised against the
  user's real queue.
- **Other device-found fixes**: `SlskdStores` production constructor used file names without
  `.preferences_pb` → DataStore threw on first access and filters never persisted (tests now
  go through the production constructor); folder-sheet rows set `isChecked` before detaching
  the recycled listener → wrong file toggled + RecyclerView "computing a layout" crash;
  search-hit memory could list a file twice; filter sheet opens expanded and rides above the
  IME (min → max via IME "next").
- Verified on device: filter (mp3 192–320) applied, survived force-stop + new search, Reset
  clears; settings placeholders vanish on typing; login shortcut icon sandstone (launcher
  uses themed monochrome icons, so the home icon follows the system theme).

### 2026-11-23 — Upstream sync v4.32.0 (Android Auto voice search)
- Issue: "Hey Google, play Thelonious Monk on Tempore" in Android Auto — Gemini announced
  playback, then spoke an error. Cause (v4.31.0 code): Media3 turns the legacy
  `playFromSearch` into `onSetMediaItems`/`onAddMediaItems` with a blank `mediaId` and
  `requestMetadata.searchQuery`; `MediaLibraryServiceCallback` ignored the query and queued
  the blank item (no URI), so playback failed.
- Fix: no fork code — merged upstream **v4.32.0** (branch `sync/2026-11-23`, clean merge, no
  seam conflicts). It brings upstream #1214: voice query → `search3` → `VoiceQueryRouter`
  (exact artist → instant mix; exact album → album; else matching songs with the exact title
  first; near miss → closest artist/album; blank query → random songs). A query with nothing
  playable fails the request so current playback continues. Also brings ~20 upstream fixes
  (large-queue OOM, offline launch with queued downloads, widget oversized art, rating the
  previous song, stream reconnect, scan-status polling #1215 — closes our backlog item).
- Version: hook derives `4.32.0-tempore.N` / versionCode `53xx` automatically.
- Gates: `check-seams.sh` OK (16 files / 47 added lines); `assembleTempusDebug
  assembleDegoogledDebug testTempusDebugUnitTest :slsk:core:testDebugUnitTest
  lintDegoogledDebug` green (363 tests, 0 failures, incl. upstream `VoiceQueryRouterTest` +
  `MediaLibrarySessionCallbackVoiceTest`).
- Pending: device verification in the car (artist, album, song, misheard name, "play some
  music", cold start with Tempore not running, server unreachable). Follow-up only if the car
  test shows it: route on Gemini's structured extras (`EXTRA_MEDIA_FOCUS`, `_ARTIST`,
  `_ALBUM`, `_TITLE`) when the free-text query misses, e.g. "play Round Midnight by Monk".
  Degoogled flavor has no Android Auto (out of scope).

### 2026-11-23 — Search UX epic (branch `feat/search-ux`, one PR)
- Seven field issues traced to code-level root causes (§8.1) and fixed in one change:
  stale previous-query results, no way back to results/downloads, query ghost, Soulseek
  autocomplete, overlong Library candidates, recents ordering/mixing, scope ergonomics.
- Core:
  - Gateway state is per search (fixes I2; MockWebServer regression test fails on the old
    gateway).
  - New `reopen(searchId)` with a `SearchExpiredException` on 404.
  - Superseded searches are stopped, not DELETEd (D8).
  - History is scoped Library/Soulseek with slskd id + folder count.
  - New `SuggestionSanitizer` and `HostBridge.librarySuggestions`.
- UI:
  - New `SlskSearchScreen` controller (§2.3): header toggle + Downloads, per-scope drafts,
    hints and IME flags, recents, candidates, Last-results card, entry policy.
  - The coordinator keeps finished runs and gains `reattach`.
  - Results: title = query, Edit search, expired banner with Run again.
  - Activity gets a deep link.
- Seam S3 reworked: 4 lines changed or added in `SearchFragment.java`. No new upstream
  files; still 16 files. D5 amended, D8 added.
- Fixed in passing: `search_polls_state_groups_results_and_does_not_delete_completed_searches`
  was flaky (the search could complete before the worker's POST landed), so the test now
  waits for the POST.
- Finding while building: coming back to Search through the back stack recreates its view
  with **empty** Library adapters. Upstream's auto-expand-on-every-entry was hiding that
  blank page, so "no auto-expand on return" comes with a re-run of the last Library query
  (§8.2).
- Verification: §3 gate + `assembleTempusRelease` (results in the PR). Device acceptance
  (§8.5) is pending.

### 2026-11-23 — Update check: opt-in + fork release channel (seams S8/S9)
- **Problem**: the GitHub update check (tempus flavor, `MainActivity.checkTempusUpdate()`,
  fires at every app start, throttled to once per 24 h) polled **upstream**
  (`eddyizm/Tempus`, hardcoded in `Github.java`), so the fork compared its `versionName`
  against upstream's release curve (`4.31.0-tempore.N` < upstream `v4.32.0` while the
  fork lagged the sync; upstream's next release would re-trigger it even at parity). The
  dialog nagged on every cold start — offering upstream APKs the fork cannot install
  (different appId `com.github.pandeiro.tempore.*`, fork keystore). Default was on
  (`github_update_check` default `true`), buried in Settings → Updates.
- **Decision (D9, spec §2.7)**: opt-in by default + poll the fork's own releases.
  (Decision renumbered D8 → D9 during the merge: search-UX already took D8.)
- **Implemented (2026-11-23, branch `fix/update-check-opt-in`, worktree
  `Tempore-update-check`, remerged on top of the v4.32.0 sync + search-UX epic)**; diff:
  1. `Github.java` (seam S8): `OWNER` `"eddyizm"` → `"pandeiro"`, `REPO` `"Tempus"` →
     `"Tempore"` — `/releases/latest` ignores prerelease `-dev` tags, so the fork's
     stable channel is the comparison target.
  2. `Preferences.kt` (seam S9): `isGithubUpdateEnabled()` default `true` → `false`.
  3. `global_preferences.xml` (S5 amendment): `SwitchPreference` `defaultValue` `true` →
     `false`.
  4. `values/strings.xml` (R2 amendment): reworded default-locale
     `settings_github_update_summary` to reflect opt-in + fork channel (per-locale
     copies untouched, R2 convention).
  Gates (post-remerge): `assembleTempusDebug assembleDegoogledDebug
  testTempusDebugUnitTest lintDegoogledDebug :slsk:core:testDebugUnitTest`;
  `slsk/tools/check-seams.sh` (budget 18). Device checks pending: fresh install
  (clear data) → no dialog and no GitHub traffic on start; Settings → Updates → enable
  → silent skip while the fork has no published release, then once-per-24-h dialog when
  a stable fork tag > versionName; negative button snoozes.
- **Unchanged on purpose**: 24-h snooze via the dialog's negative button
  (`NEXT_UPDATE_CHECK`), `UpdateUtil.showUpdateDialog` tag comparison (verified
  compatible with the `-tempore.N` versionName suffix: divergence is detected in the
  first two numeric parts; equal versions hit the suffix parse-fail path and return
  false — no false positive), flavor gate (`degoogled` never checks), dialog UX
  (release page / snooze / support link). `support_url` still points at upstream
  ko-fi — left as-is (see backlog).

### 2026-11-24 — Artist page: no release type inferred from track count (issue #6)
- **Problem**: upstream `ArtistPageViewModel.sectionType(AlbumID3)` fell back to a
  song-count heuristic when the server reports no `releaseTypes` (absent, empty list, or
  blank first entry as gonic sends): ≤2 tracks → "single", 3–7 → "ep", ≥8 → "album".
  Tagless releases — the common case for Soulseek downloads, since the slsk pipeline
  writes no tags — were therefore labelled **EP** on the artist page regardless of what
  they actually are. Upstream Tempus behaviour, not a fork regression.
- **Decision**: absence of metadata must not assert a release type. The track-count
  heuristic is removed; with no server-reported type the release is filed under
  **album** (the issue's preferred option 1). Explicit metadata still always wins and is
  lowercased; unknown types still get their own title-cased section. Cosmetic,
  artist-page bucket only — nothing written to files, server, or DB.
- **Implemented**: `sectionType` returns `"album"` as the fallback; `getAutoType`
  deleted; tests in `ArtistPageViewModelTest` updated to pin the new fallback (blank,
  empty, null, and `[""]` cases all → `"album"`). `AlbumSectionsAdapter` already titles
  and orders "album" first, so no UI change beyond re-bucketing.
- **Seam (S10)**: this supersedes upstream behavior in an upstream file, so it is
  registered in `slsk/SEAMS.md` (anchor = the fork comment above the fallback return)
  with an `anchor_check` in `slsk/tools/check-seams.sh`; guard budget raised
  18 → 20 files (rules line + script comment, R3/R4/S8-S9 precedent) — the two touched
  files (`ArtistPageViewModel.java`, its test) were upstream-identical before. Divergence
  kept minimal: net −9 lines vs upstream, one file + its test, artist-page bucket only.
  Candidate to upstream so the seam can be dropped (issue exists upstream; unfixed there
  as of `be56e984`).
- **Verification**: `assembleTempusDebug assembleDegoogledDebug testTempusDebugUnitTest
  lintDegoogledDebug :slsk:core:testDebugUnitTest`; `slsk/tools/check-seams.sh`
  (20 files / 66 added lines vs raised budget 20 / 150).
  Device check pending: artist page of a tagless 3–7-track release shows "Album" section.

### 2026-11-26 — Automated builds: fork release train + upstream sync sentinel (branch `feat/automated-builds`)

- **Problem**: fork releases were hand-built and hand-signed (single lane, `5201`/`5301`
  hand versioned); CI had run tests only (one PR-check run total, no secrets, no tags);
  upstream syncs were detected manually despite §5.6 naming a nightly dry-run as an
  optional TODO. End state requested: (1) upstream release → pre-validated sync with
  minimal clicks; (2) merge to `main` → installable release on GitHub.
- **Implemented** (spec §2.8, decisions D10–D12):
  - Fork keystore mirrored into GitHub Actions secrets (`KEYSTORE_BASE64`,
    `KEY_ALIAS_GITHUB`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD_GITHUB`); alias `tempore`
    verified against the JKS locally before upload.
  - `slsk/gradle/app-hook.gradle`: `temporeRc` now overridable via `-PtemporeRc=N`;
    version scheme widened to `baseCode*10000+N` (was `baseCode*100+N`) so the automated
    counter stays monotonic across upstream syncs. Fork-owned file — no seam touched,
    diff budget unchanged.
  - `.github/workflows/slsk_release.yml`: push to `main` (+ `workflow_dispatch`) →
    seam guard → `./gradlew check` → both release flavors → sign → prerelease
    `v<versionName>` with APKs + gzipped mappings. Version `N` = `run_number`.
  - `.github/workflows/slsk_sync_sentinel.yml`: daily dry-run of the latest upstream
    release tag (ancestry vs `main` is the state), verdict issue
    "Upstream sync needed: vX.Y.Z" (🟢/🟡/🔴), plus `prepare` mode that cuts
    `sync/YYYY-MM-DD` + PR after gates go green.
- **Verification**: `check-seams.sh` unchanged-green; local `assembleTempusDebug
  -PtemporeRc=99` confirms the override (versionCode `530099`, versionName
  `4.32.0-tempore.99`); release train + sentinel verified on first CI runs.
- **Seam (S11)**: the legacy `github_release.yml` guard edit is a registered upstream-file
  seam (SEAMS.md, anchor-check in `slsk/tools/check-seams.sh`); the budget is raised
  20 → 21 files for it.
- **Deferred**: none — both lanes shipped together; legacy `github_release.yml` /
  `github_prerelease.yml` kept for hand-cut tags but idle in normal operation.
- **Review round 1 (PR #8, 2026-11-27)**: fixed broken `git push`/`gh pr create` line in
  the sentinel's prepare step (joined-line syntax error — ship-blocker); added
  `pull-requests: write` to sentinel permissions; sync branches now
  `sync/<date>-<tag>` (same-day uniqueness); prepare explicitly requires
  `gate.outcome == 'success'` (was implicitly safe — failed gate fails the job — now
  intent-explicit); legacy `github_release.yml` excludes `tempore` tags (train tags
  `v<base>-tempore.N` would otherwise re-trigger it); upstream tag resolution moved to
  `git ls-remote --tags upstream` (upstream-only, fork tags can't poison `LATEST`);
  version greps anchored to defaultConfig lines; `paths-ignore: '**.md'` on the train;
  sentinel auto-closes stale verdict issues when ancestry check confirms the sync
  landed; remote-add insurance; PLAN gains gate-asymmetry rationale + versionCode
  bound (`N < 10000` per upstream base).

### 2026-11-30 — Artist biography: paragraphs preserved, collapsed preview (branch `fix/artist-bio-paragraphs`)

- **Problem**: biographies rendered as one giant block. Root cause: `MusicUtil.getReadableString`
  sent the server text through `Html.fromHtml(..., FROM_HTML_MODE_COMPACT)`; Android's
  `HtmlToSpannedConverter.characters()` collapses every run of spaces/newlines inside a text node
  into a single space, so the plain-text `\n\n` that Navidrome forwards from Last.fm disappeared
  before the `TextView` ever saw it. Same pass had three more defects: COMPACT emitted one newline
  per `<p>`, the `<a>`-strip regex ran *after* conversion (dead code), and `&amp;` mapped to `'`.
- **Implemented** (seam S12):
  - `MusicUtil.getReadableMultilineString`: converts `<br>`/`<li>` to a newline and
    `</p>`/`</div>`/headings to a blank line, strips remaining tags, decodes named + numeric
    entities, drops the Last.fm "Read more" footer *before* conversion, trims per-line edge spaces
    and collapses 3+ newlines to a paragraph break. `forceReadableString` now delegates to it, so
    the artist bio, album notes and podcast channel description all keep line structure.
  - `ArtistPageFragment`: bio renders collapsed to 6 lines (`maxLines` + `ellipsize`); the header
    text control is a real More/Less toggle that expands in place, hidden when the text fits
    (ellipsis count after first layout); the Last.fm jump moved to a separate
    "Read more on Last.fm" link under the bio. Removed a stray `>` text node in
    `fragment_artist_page.xml`.
- **Upstream**: path was byte-identical to `eddyizm/tempus` `main`/`development`; reported as
  eddyizm/tempus#1358 (2026-11-25, no maintainer response as of this entry). Seam S12 stays
  registered until upstream takes the fix, then the fork's copy is dropped.
- **Verification**: `MusicUtilTest` covers plain-text `\n\n`, `<p>`/`<br>`, the Last.fm footer,
  entity decoding, blank-line trimming and null; `./gradlew testTempusDebugUnitTest
  --tests '*MusicUtilTest*'`; `slsk/tools/check-seams.sh` (budget 25 files / 300 added lines).
  Device (Pixel 10a, Navidrome): 6-line collapsed preview with ellipsis, More/Less expands and
  collapses in place, Last.fm link renders when the artist has an external URL. Paragraph gaps
  cannot be exercised on Navidrome at all (next bullet) and are unit-tested only; opening the
  Last.fm link in a browser was not re-verified after the touch-target change.
- **Root-cause correction (2026-11-30)**: Navidrome flattens the biography before any client
  sees it — `core/external/provider.go:423` (0.64.2, `callGetBiography`) runs
  `str.SanitizeText(bio)` then `strings.ReplaceAll(bio, "\n", " ")`. Two Last.fm-backed
  artists on the live server come back as a single-paragraph string, so no client fix can
  restore paragraph gaps on Navidrome; the converter still matters for servers and fields that
  do preserve newlines (album notes, gonic/Airsonic/LMS) and for `<p>`/`<a>`/entity handling.
  Issue #1358 was amended with this finding.
- **Follow-ups (same day)**: `v4.32.0-tempore.2` promoted to Latest (2026-12-01) so the in-app
  update check offers it; More/Less and the Last.fm link now carry a 48dp touch target
  (`minHeight`/`minWidth`, borderless ripple) since the bare text label measured ~23×22dp on
  device; `slsk/tools/local-install.sh` builds with the newest published RC + 1 so local
  release APKs install over CI builds instead of failing the version downgrade check.

### 2026-12-01 — Listening UX epic planned (spec §9, no code yet)

- **Trigger**: on device, the Now Playing screen seemed to offer no way to the playing
  track's album. A side-by-side with Qobuz's player led to a whole-app audit against the
  Qobuz/Spotify bar for playback, organization and search.
- **Audit finding**: most features exist but can't be reached from where the user is. Tapping
  the player title already opens the album (`PlayerControllerFragment.initMediaLabelButton`),
  but it isn't styled as a link and only works once the album fetch has loaded. The track
  menu (`SongBottomSheetDialog`) is complete but can't be opened from the player or the
  queue. The cover-art overlay hides four unlabeled actions, one of them a duplicate. Root
  causes and the target UX per surface are in §9.1–§9.6.
- **Owner decisions (2026-12-01)**: bottom bar becomes Home / Search / Library, and Downloads
  becomes a Library filter (D13). The same-label related-albums row is deferred to the backlog.
  Delivery order: Player → Album page → Home → Search results → Library (§9.8).
- **Code placement (owner-approved 2026-12-01, §9.7)**: new code lives in a fork-owned
  `tempore/` tree. Whole screens are swapped in at one-line hooks, and the seam budget (25
  files / 287 lines against a 25 / 300 cap) is raised per phase by the measured delta.
- Work happens on the epic branch `epic/listening-ux`, with one PR per phase.

### 2026-12-01 — Listening UX P1 "Now Playing" built (spec §9.1)

- **Implemented on `epic/listening-ux`, no device pass yet** (Pixel/Navidrome acceptance per
  §9.8 pending). Seam delta measured on the committed tree: 41 files / 1,108 added lines; cap raised to
  45 / 1,300 in
  `check-seams.sh`; seams recorded as P1-1..P1-7 in `slsk/SEAMS.md` with anchors.
- **Device-verified follow-up (2026-12-08)**: the album line needed three extra fixes —
  (3) the three-view "Artist • Album" row kept fighting itself on device (marquee +
  link-colored fragments + GONE-view constraint collapse rendered garbage), so it is now
  ONE TextView (`player_artist_album_label`) with styled spans — artist / " • " / album,
  each part link-colored and tappable when its id exists, plain otherwise; no marquee,
  no weights.
  (1) the asset-link chip row has been dead upstream (`<include android:id>` on
  `player_asset_link_row` overrides the ChipGroup root's `asset_link_chip_group` id, so
  `updateAssetLinkChips` always returned before touching the labels); the label logic now
  runs independently of the chip row, and (2) instant-mix and saved-queue items can lose
  the album field entirely (title + artist present, album absent in the Child and in the
  mapped extras), so the line falls back through extras "album" → `mediaMetadata.albumTitle`
  → the playing `Child` → a one-shot full-song fetch per song id. The quality chip row
  became three pills (file type / rate / quality) with distinct container tones per owner
  note.
- **Artist • Album line**: `player_artist_name_label` keeps the artist; new
  `player_album_name_label` + `player_artist_album_separator` ("•") sit to its right. Both are
  link-styled (`AssetLinkUtil.applyLinkAppearance`) and navigate via the track's own
  `albumId`/`artistId` (`activity.openAssetLink`), so they work immediately — the
  `getLiveAlbum()`/`getLiveArtist()` deferred listeners (`initMediaLabelButton` /
  `initArtistLabelButton`) are deleted. Long-press still copies the visible text; when
  `albumId` or the metadata album title is missing (radio, podcasts), the album part is hidden.
- **⋮ opens the track menu**: `SongBottomSheetDialog` reused in a new player mode
  (`Constants.PLAYER_MODE`): Play next / Add to queue hidden, four rows appended — Playback
  speed, Sleep timer, Equalizer (only when the built-in EQ is selected), LAN play (only when
  offered). `player_overflow_menu.xml` deleted.
- **Cover overlay removed**: tap button, 2×2 button group and its four handlers are gone from
  `PlayerCoverFragment` / `inner_fragment_player_cover.xml`. Download and Add to playlist now
  live in ⋮; the duplicate Lyrics button is gone; the artwork itself is inert.
- **Top row demoted to a chip row under the art** (`player_chip_row`, all four controller
  layout variants): one quality chip (format + bitrate/depth/rate; tap = track-info dialog;
  the bitrate-visibility preference still gates the bitrate part), speed chip visible only
  ≠1.00x, LAN target chip (active device when `LanDevicePicker.isOffered()`, moved in from the
  parent layout), sleep-timer countdown chip while a timer runs. The long-press toggles for
  bitrate/quick-row visibility were removed with the old top row.
- **Bottom row = Radio · Lyrics · Info · Queue**: Radio generates an instant mix from the
  current track and **replaces** the queue (`MediaManager.startQueue`, matching the track
  menu) — the overlay's append (`enqueue`) behavior is gone. Info moves from the old top row
  into the bottom row; land variants keep their hidden quick-action row, Info stays reachable
  via the quality chip. sw600dp gains a ⋮ button (it had none).
- **Queue rows**: long-press opens the same player-mode track menu
  (`PlayerQueueItem` → `PlayerQueueList` → `PlayerQueueSheet` → `PlayerQueueBridge`); swipe
  and drag unchanged.
- **P1b ("Playing from …") deferred** as planned — not started in this pass.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`, `lintTempusDebug`,
  `testTempusDebugUnitTest`, `check-seams.sh` all green.

### 2026-12-04 — Listening UX P2 "Album page" built (spec §9.2)

- **Implemented on `epic/listening-ux`, no device pass yet** (§9.8 Pixel/Navidrome
  acceptance pending). Seam delta measured: 8 files / +408 added lines (committed totals
  48 files / 1,516 added); cap raised to 50 / 1,700; seams P2-1..P2-4 recorded in
  `slsk/SEAMS.md` with anchors.
- **Rows ride inside the track list.** `AlbumPageFragment` appends the two section rows to
  `songRecyclerView` via `ConcatAdapter` (songs → More by → You might also like), so the page
  keeps scrolling as one list and no `fragment_album_page` layout changes were needed — the
  "2 layouts" estimate from §9.7 was not consumed. Rows are set up once per album id (the
  album observer re-fires on the repo refetch) and triggered lazily via
  `songRecyclerView.post` after the track list is drawn.
- **More by <artist>**: `ArtistRepository.getArtist` albums minus the open album, newest
  first, max 12; header opens the artist page through `MainActivity.openAssetLink`.
- **You might also like**: `getArtistInfo2` similar artists (first 5 with ids; a similar
  artist not in the library contributes nothing), newest-first 2 albums each, then
  `getAlbumList2 type=byGenre` on the album's first genre filtered to ±5 years client-side;
  deduped, excluding this album and this artist, capped at 12. `byGenre` needed a new
  Retrofit overload (`AlbumSongListService.getAlbumList2ByGenre`) because the existing
  `getAlbumList2` method cannot express the genre query.
- **Caching / failure**: rows cached per album id in `AlbumPageViewModel`; a cache hit
  requires both parts so a partially failed album retries on the next visit. A failed call
  writes nothing — its row stays collapsed (airplane mode hides both rows quietly).
- **Row UI**: new `RelatedAlbumsRowAdapter` + `view_album_related_row.xml` — tappable header
  (row 1) above a horizontal `AlbumCarouselAdapter` carousel (artist name shown on row 2
  only); empty list ⇒ 0 items ⇒ collapsed.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`, `lintTempusDebug`,
  `testTempusDebugUnitTest`, `check-seams.sh` all green.

### 2026-12-06 — Listening UX P3 "Home" built (spec §9.3)

- **Implemented on `epic/listening-ux`, no device pass yet** (§9.8 acceptance runs at the
  end of the epic, per owner). Upstream touch: exactly one line (`HomeFragment.java`
  swaps `HomeTabMusicFragment` for `tempore/…/HomeTabTemporeFragment` in the `HomePager`).
  The old fragment stays compiled but dormant.
- **Fork-owned tree landed**: `tempore/src` + `tempore/res` compile into the app module via
  the S2 app-hook (same mechanism as `slsk/app-glue`), excluded from the seam budget like
  `slsk/` (`check-seams.sh` now excludes `:!tempore`). No separate module needed; the
  `:slsk:ui` catalog is untouched.
- **New tab (fixed order)**, all sections self-hiding when empty:
  1. **Jump back in** — 2-column grid, up to 8 tiles: local play history first (Room
     `chronology` table, deduped per album id, newest first), filled from the server
     `recent` album list; header opens the Recently played album list.
  2. **Continue listening** — same resume points as upstream
     (`Preferences.getContinueListening()` + `QueueRepository.syncBookmarksFromServer`),
     DSub-style resume via the fork's `TemporeHomeViewModel.resume` (album tracks +
     saved position, single-track fallback).
  3. **New in your library** — `getAlbumList2?type=newest`; header opens the Recently
     added list. Soulseek downloads appear here once scanned.
  4. **Mixes** — 4 artist cards seeded from the most recently played artists in local
     history; each mix generated on tap (`getArtistInstantMix`, replaces the queue); the
     Discovery **shuffle all** sits in the header.
  5. **Rediscover** — the Flashback chronology row (top-played songs), upstream's default
     last-week period in v1; tap plays the song in queue context. The period picker
     (last month / year) is not carried — noted.
  6. **Pinned playlists** — only when any exist.
- **Dropped sections audit** (spec §9.3: every cut must stay reachable or be noted):
  starred tracks/albums/artists → P5 Library → Liked (**unreachable between P3 and P5,
  accepted with the fixed phase order**); best-of and artist radio and top songs → artist
  page sectors (Library → Artists); most-played albums → Library → Albums → sort by most
  played; discovery songs row → Mixes + shuffle all; flashback → Rediscover.
  **Shares are cut with no replacement** — they had no other surface (spec permits noting
  the cut); revisit in P5 or drop permanently.
- **Upstream's Reorganize** doesn't apply to the new tab (fixed order v1); the
  `HomeRearrangementDialog` is dormant with the old fragment.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`, `lintTempusDebug`,
  `testTempusDebugUnitTest`, `check-seams.sh` all green (upstream delta: 1 line).

### 2026-12-06 — Listening UX P4 "Search results" built (spec §9.4)

- **Implemented on `epic/listening-ux`, no device pass yet** (acceptance at the end of the
  epic). Upstream delta: 8 files / +~780 added lines (committed totals ~57 files / ~2,300
  added); cap raised to 60 / 2,400; seams P4-1..P4-4 in `slsk/SEAMS.md` with anchors.
- **Bottom bar (D13)**: Home · Search · Library · Downloads. `searchFragment` added to
  `bottom_nav_menu.xml` and `NavigationHelper.isTargetDestination`. First selection is a
  fresh entry (new view → the §8.2 auto-show policy runs); reselecting while on Search
  re-expands the input (`SearchFragment.onSearchTabReselected()`, reached from a
  reselect listener in `NavigationHelper`); back-stack returns keep the §8.2 behavior.
  The toolbar search icon from Home and Library already existed (§8), unchanged.
- **Filter chips** above the results: All · Songs · Albums · Artists · Playlists
  (single-select ChipGroup); sector visibility recomputed on every change.
- **Top result card on All**: exact/prefix name match on artist → album → song, else the
  first artist; tap navigates (or plays a song).
- **See all**: each section expands in place — the horizontal carousel becomes a paged
  vertical list (2-column grid for artists/albums, plain list for songs), `search3`
  offsets fetch the next page at the end of the list, and "Show less" collapses back to
  the 20-item sample. Pages and answers from an older query are dropped via a search
  token. No separate screen, so no nav-graph growth.
- **Playlists**: matched on the device against the user's playlist list
  (`search3` doesn't return playlists), shown in a new Playlists section.
- **Empty Library search with no recents**: a genre grid in the suggestion area;
  a genre tap opens the genre's song list.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`, `lintTempusDebug`,
  `testTempusDebugUnitTest`, `check-seams.sh` all green.

### 2026-12-08 — Home: tabs removed + opens-at-top fix (spec §9.3 amendment)

- **Owner decision 2026-12-08 (§9.3 amendment): the Music / Podcast / Radio tab bar is
  removed entirely** — Podcasts and Radio have no use in the fork and the tab bar cost
  vertical space on every screen above the home content. `HomeFragment.initHomePager` now
  adds only the fork-owned Home page; the `TabLayout` is never created. The
  `isPodcastSectionVisible`/`isRadioSectionVisible` settings toggles remain compiled for
  upstream parity; re-adding tabs means restoring one `addFragment` call each. The old
  podcast/radio fragments stay compiled but unreachable from Home.
- **Home opens at the top of the list.** Root cause of "opens at midpoint": sections load
  asynchronously, and the Jump back in data arrives *last*, so its item is inserted at
  index 0 above the list's already-established viewport anchor, which shifts the visible
  position. Fix (fork-owned): the `jump_back_in` LazyColumn item is now unconditional
  (empty state renders nothing), so no item is ever inserted above the anchor. Scroll
  state stays plain `remember` (fresh top each open, as decided 2026-12-08).

### 2026-12-09 — Genre page: one header + Shuffle All (spec §9.3)

- **Header**: a genre page now shows a single `Genre: Funk` title in the toolbar (back
  arrow + title). The 84dp title sector is hidden for this mode, removing the duplicate
  genre name and the "Albums" toolbar label + gap the owner flagged as unpolished.
- **Shuffle All** is the first list row (fork-owned `ShuffleAllHeaderAdapter` +
  `item_shuffle_all.xml` under `tempore/`, so no seam budget): tapping it fetches
  `getRandomSongs(..., genre)`, shuffles the result, starts the queue and peeks the player.
  Capped at `maxNumber` (500) because Navidrome caps `getRandomSongs`; "all" would mean
  paging `getSongsByGenre` (dozens of requests for large genres) and is deliberately not
  done. The row's subtitle is the verified album count.
- **Albums** follow unchanged (byGenre list, verified counts).
- **Verified**: `assembleTempusRelease`, `testTempusDebugUnitTest`, `check-seams.sh`
  green; installed on the Pixel 10a.

### 2026-12-08 — Home: Genres row (spec §9.3 amendment)

- **Genres row** (fork-owned Compose, `tempore/src/com/github/pandeiro/tempore/home/`):
  3 rows × 2 accent-colored tiles between Rediscover and Pinned playlists. No icons to
  source, so each tile's Material color pair is derived from the genre name; the subtitle
  is the album count.
- **Selection** (`HomeGenreSelection`, pure and unit-tested): `score = 0.6 × recency +
  0.4 × relevance`. Recency is rank-decayed over the server's `recent` albums already
  fetched for Jump back in; relevance is log-normalized `albumCount` from `getGenres`
  (falls back to `songCount`, then uniform). Top 4 by score, then 2 weighted-random picks
  seeded by the day + server id, skipping genres shown in the last 7 days. The day's picks
  and last-shown times live in fork-owned `TemporeHomePrefs` — no new Room state.
- **Navigation**: a tile opens the existing `AlbumListPageFragment` in a new by-genre mode
  (`ALBUM_BY_GENRE` + `GENRE_OBJECT`, seam P3-2), so it lists releases rather than songs;
  See all opens `GenreCatalogueFragment`.
- **Verified**: `testTempusDebugUnitTest` (new `HomeGenreSelectionTest`),
  `assembleTempusRelease` (lintVital clean), installed on the Pixel 10a over the existing
  release package (`-PtemporeRc=5` keeps versionCode monotonic); `check-seams.sh` green.
  Visual pass pending (the device was locked at install time).

### 2026-12-08 — Home Genres: verified counts + no empty genres (spec §9.3 feedback)

- **Bug (owner-reported):** a "Southern Soul" tile advertised 1 album but its detail page
  listed none. Two causes: (1) the `getAlbumList2ByGenre` Retrofit overload never sent
  `type=byGenre`, so every by-genre request failed with Subsonic error 10 and the detail
  page was always empty; (2) `getGenres` aggregates genres from song tags server-wide,
  while `getAlbumList2?type=byGenre` is album-level and honors the active music folder, so
  a genre can be advertised yet have no album-list result.
- **Fix:** the overload now sends `type=byGenre` (`AlbumSongListService`/`Client`); the
  home row then ranks candidates (`HomeGenreSelection.rank`) and probes them in order with
  `getAlbumList2?type=byGenre&size=1` (`AlbumRepository.getAlbumsByGenreCheck`), keeping
  the first six with real albums. Navidrome's `X-Total-Count` header gives the exact total,
  so the tile shows the same count the detail page will; servers without the header get no
  count at all (never a wrong one). Genres with zero albums are dropped and the next
  candidate backfills. Counts are capped at the detail page's 500 ("500+ albums").
- **Cache:** the picks key is versioned (`v2`) so the pre-fix day cache is ignored; the
  verified tiles (with the capped flag) are cached as before.
- **Follow-up (owner-reported Funk (38) → page (0)):** the full 38-album Funk payload parses
  fine and the server returns it in <100 ms, so the empty page was the page's pre-response
  state: `getAlbumsByGenre` seeded its LiveData with an empty list, so the subtitle said
  `0` while the request was still in flight. It now starts with no value; the page shows
  "Loading…" until the response and "No albums" (with an error log) if it really is empty.

### 2026-12-20 — UX polish PR 8: Soulseek theming + list motion (spec §10, branch `feat/ux-slsk-theme`)

- **Night palette**: the slsk module's tint/status colors were light-only. New
  `slsk/ui/values-night/colors.xml`: the teal result wash gains strength on black
  (`#14007E8B → #1E007E8B`), the badge pill flips to white-on-dark (`#20000000 →
  #20FFFFFF`), and the status tones lighten for AA on black (good `#81C784`,
  bad `#E57373`, warn `#FFB74D`). AMOLED inherits the night set.
- **Dead color removed**: `slsk_soulseek_accent` had no references.
- **Safe area**: the standalone slskd settings heading drew under the status bar
  (pre-existing: this activity never applied system-bar insets; not introduced here).
  `SlskSettingsActivity` now pads `android.R.id.content` by system bars/display
  cutout, matching `LoginActivity`/`LanPlaybackActivity`, which also covers the
  activity fragment opened over settings.
- **List motion**: the results→activity action had no transition and deep-link
  navigations skipped animations by construction. Library-local copies of the lateral
  shared-axis animators (`slsk_ux_axis_x_*` — the `slsk_` prefix is required by
  `:slsk:ui` lint; the app module owns the unprefixed originals from PR 4) now drive
  the graph action
  and both deep-link `NavOptions` in `SlskSeams`. `SlskResultsFragment.openActivity`
  navigates via the action id so the graph animations apply.
- **Verification caveat (closed 2026-12-20)**: the original pass was emulator-side
  only — the slskd setup could not be completed there (Keystore-backed API key,
  unreliable scripted taps), so dark-mode visuals needed an on-device pass. Done
  after the rebase onto merged PRs #25/#26: release `-PtemporeRc=16` on the Pixel 10a
  over Wi-Fi ADB — results screen reopened live from slskd (night badge pills,
  `#81C784` free-slot/status tones and teal card wash all readable on black),
  activity screen reached via the new graph action (live completed folders, handoff
  chips), and `SlskSettingsActivity` heading now clears the status bar. (Navidrome
  itself was unreachable that evening — unrelated to this change; slskd was fine.)
  Motion itself can't be judged from stills; the wiring is code-reviewed and the
  action/deep-link navigations exercised above ran without error.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `:slsk:core:testDebugUnitTest`,
  `lintTempusDebug`, `lintDegoogledDebug` green after rebase; `check-seams.sh` green
  at the D14 cap (142 files / 4,368 lines — this phase touches only `slsk/`, outside
  the budget).

### 2026-12-20 — UX polish PR 7: AMOLED elevation ladder + responsive grids (spec §10, branch `feat/ux-amoled`)

- **AMOLED ladder**: the AMOLED overlay styles flattened every surface role to
  `#000000`, so cards, the bottom bar, sheets and dialogs were invisible against the
  canvas. They now step up from pure black without elevation overlays: container
  `#131313`, high `#1C1C1C`, highest `#262626`, outlineVariant `#2C2C2C`. Bottom bar,
  bottom sheet and dialogs each take their M3 step; the canvas, window and bars stay
  pure black.
- **Compose mapping**: `TemporeColorScheme` still used the deprecated `ColorScheme`
  constructor, which defaulted the container roles to `surface` (all black). It now
  builds on `darkColorScheme().copy(...)` and maps the five container roles plus
  surfaceDim/Bright from the live theme, so the Compose home/library ride the ladder
  (the queue's shared scheme already did). This also removes the deprecation warning.
- **Responsive grids**: the home "Jump back in" + genre grids and the library cover
  grid hardcoded 2 columns. A new `rememberGridColumns()` (2 compact / 3 ≥600dp /
  4 ≥840dp, pure helper `gridColumnsFor` for tests) drives all three.
- **Insets**: untouched. The home overhang padding hack still does its job; any inset
  rework stays out of this PR.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green. On the emulator (AMOLED pref set): home and player show
  the ladder (nav bar/cards read above the black canvas; the player sheet is
  art-accented per PR 6); `wm size 1600x2424` → 3 columns, `2400x2424` → 4, then reset;
  standard dark unaffected.

### 2026-12-18 — UX polish PR 6: album-art accent (spec §10, branch `feat/ux-art-accent`)

- **U1**: new "Album-art accent" switch in the UI settings (default on) and
  `Preferences.isAlbumArtAccentEnabled()`.
- **Accent extraction**: `ArtworkAccent.fromPixels(int[])` buckets pixels at 4 bits per
  channel, drops transparent/near-black/near-white ones and scores buckets by count and
  saturation - no palette dependency, pure integer math, covered by `ArtworkAccentTest`.
- **U4 (gradient half)**: the player body gains a dimmed cover image under a gradient
  scrim that runs from a 30%-accent-tinted surface to plain surface.
  `PlayerControllerFragment` owns the update from its live-media observer: it reloads on
  track change, hides when the accent is off or the art is missing (radio), and re-reads
  the preference on resume. The seek bar's played track and scrubber take the same accent.
- **Blur deferred**: the spike (frame budget on a low-end device) can't be run here, so
  only the gradient fallback ships; the `RenderEffect` blur on API 31+ follows once the
  spike has numbers.
- **Verification caveat**: the palette is unit-tested and the accent application is
  code-verified on the emulator (the seek bar is found and the colour set), but the tint
  is too subtle to confirm from stills - a device eyeball pass is requested.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green.

### 2026-12-18 — UX polish PR 5: player control hierarchy (spec §10, branch `feat/ux-player`)

- **U2 applied**: the star rating is gone from the player in all four layout variants
  (portrait, landscape, and both tablet ones). Rating is now only ⋮ → Rate, which opens
  the existing `RatingDialog` from the track sheet; long-pressing the heart keeps the
  same dialog shortcut. The `RatingBar` listener, `RatingViewModel`, and the
  `showItemStarRating` visibility helper are removed from `PlayerControllerFragment`.
- **Touch targets**: playback controls 32-42dp → 48dp, skip-silence 24dp → 48dp,
  favorite/overflow 20dp → 48dp. Padding keeps the icon sizes visually unchanged.
- **Seek bar**: `touch_target_height` 48dp with 14/18dp enabled/dragged scrubbers (the
  visible bar stays 2dp) in every variant.
- **Chip hierarchy**: two styles. Info pills (format, rate, quality) keep their distinct
  container tones from spec §9.1; action chips (remote, playback speed, sleep timer) are
  now text-first outlined chips with primary text and icon, so the two groups read apart.
- **Lyrics**: the scroll view shows a fading vertical scrollbar, and the text gets 24dp
  top / 96dp bottom padding so the floating download and sync buttons no longer cover
  the last lines.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green.
### 2026-12-16 — UX polish PR 4: motion system (spec §10, branch `feat/ux-motion`)

- **Decision U3 applied**: shared axis. Lateral (X) for peer destinations, vertical (Y)
  for drill-downs, and the reverse on pop.
- **Animators**: eight view animators in `res/animator` (`ux_axis_{x,y}_{in,out,back_in,back_out}`)
  built from the Material emphasized easing interpolators: 30dp offset, 300ms translation,
  210ms fade-in, 90ms fade-out.
- **Menu-driven navigation** (bottom bar, drawer) goes through `NavigationUI`, which reads
  its own `nav_default_*` animator resources. Those four are overridden in `res/animator`
  with the lateral set, so tabs and drawer peers slide sideways instead of the library's
  default fade. Drill-downs set explicit animations on their actions and win over the
  defaults.
- **`nav_graph.xml`**: all 55 actions get explicit enter/exit/pop animations; the 5 whose
  destination is a bottom-bar destination use X, the other 50 use Y.
- **Artwork crossfade**: `NowPlayingArtworkPager` wraps its cover (and radio artwork) in a
  300ms Compose `Crossfade` keyed by the art id/URI, so art replaced in place fades;
  page swipes keep the pager's own slide.
- **Queue**: no animation added. `sh.calvin.reorderable`'s `ReorderableItem` already applies
  `LazyItemScope.animateItem` to every row, so adding another would double-animate.
- **Result**: no behavior change; only transitions. Motion can't be shown in a still, so the
  PR carries a short screen recording converted to GIF.
- **Observed (unrelated)**: in the emulator, bottom-bar taps are not reachable while some
  fragments (Search) are showing - their scroll content extends past the window and covers
  the bar. Not touched by this PR; noted as a follow-up.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green; emulator smoke test (launch, toolbar navigation, back, no
  crashes in logcat).

### 2026-12-13 — UX polish PR 3: home section-header component (spec §10, branch `feat/ux-home-header`)

- **Decision (deviation from the PR 3 sketch)**: the plan named a reusable
  `view_section_header.xml` plus gutter normalization in `fragment_home_tab_music.xml`.
  That screen is dormant in every flavor: `HomeFragment` swaps the music tab for the
  fork-owned `HomeTabTemporeFragment` (SEAMS P3-1), so the XML home is compiled but never
  shown and an XML header component would be dead code. The component is therefore built
  on the live path, as a shared Compose `SectionHeader`.
- **New**: `tempore/src/.../ui/components/SectionHeader.kt` owns the header gutter and
  rhythm: 16dp leading, 24dp top, 4dp bottom, and an 8dp trailing row inset so the action's
  text ends on the same 16dp gutter as the content (its 8dp padding keeps the touch area).
  It supports a title, an optional subtitle and an optional action.
- **Home**: `TemporeHomeScreen` drops its private header and uses the shared one. The
  title column takes the row weight (the spacer is gone), the subtitle is
  `onSurfaceVariant` instead of inheriting the title color, and the header sits 4dp
  tighter at the top (28 → 24) with a 4dp bottom gap.
- **Result**: no behavior change; all carousels already share the 16dp gutter, so the
  header was the remaining mismatch. The `tempore/src` tree is fork-owned, so
  `slsk/SEAMS.md` needs no anchor note.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green; emulator before/after screenshots on the PR.

### 2026-12-13 — UX polish PR 2: typography and spacing tokens (spec §10, branch `polish/ux-typography`)

- **Typography**: `typography.xml` is rewritten around documented M3 roles
  (headline = page titles, title = section/row titles, body = long-form, label =
  compact UI). High-traffic roles keep their established appearance so screens don't
  shift: `TitleLarge` 22/700, `TitleMedium` 14/400 (secondary line),
  `LabelMedium` 14/500, `LabelSmall` 12/400. The incoherent roles are fixed:
  `BodyLarge` 24/700 → 16/400 (lyrics), `BodyMedium` 14/500 → 14/400, `LabelLarge`
  18/700 → 16/500, `LabelExtraLarge` 22/700 → 20/700, `HeadlineSmall` 22/700 →
  20/600, `LabelExtraSmall` 10/300 → 10/400. `TemporeTypography` mirrors the values.
- **Spacing**: `dimens.xml` gains a 4dp scale (`space_4/8/12/16/24`), consumed in the
  player layouts via an exact-value substitution (no visual change). The radius scale
  lands with the phases that rework shapes (3/5).
- **Cleanup**: the duplicated `setTextIfChanged(...)` call in
  `PlayerControllerFragment` is removed.
- **Deferred**: migrating every call site to true M3 sizes needs per-screen visual QA,
  so it stays per-screen: player in Phase 3, home in PR 3. The player's inline
  `textSize` overrides move with Phase 3.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green.

### 2026-12-13 — UX polish epic + Phase 0 color foundation (spec §10, branch `polish/ux-colors`)

- **Epic**: the full UX audit is captured in §10 with six owner-approved decisions
  (U1–U6). Phase 0 is the prerequisite: nothing downstream can theme safely while text
  and icon colors are fixed values.
- **Text**: `typography.xml` now uses `?attr/colorOnSurface` /
  `?attr/colorOnSurfaceVariant` instead of `@color/titleTextColor` /
  `@color/subtitleTextColor`; the player time labels (all four layout variants) use
  `?attr/colorOnSurfaceVariant`; the login menu icon tint uses
  `?attr/colorOnSurface`. `subtitleTextColor` is deleted.
- **Icons**: 45 vector drawables in `res/drawable` fill with `?attr/colorOnSurface`.
  Seven are deliberately left static because the system loads them outside our theme:
  `ic_download`, `ic_queue`, `ic_error`, `ic_check_circle` (notification small icons)
  and `ic_favorite`, `ic_favorites_outlined`, `ic_bookmark_sync` (media-session command
  icons). Their in-app consumers already tint them.
- **Code colors**: `ThemeHelper.themeColor(context, attr)` resolves a theme attribute so
  Java call sites (toolbar overflow tints, home dots indicator) stop reading a fixed
  color; `SearchFragment` loads `ic_history`/`ic_search` through `AppCompatResources`
  because a null-theme `getDrawable` cannot resolve theme attributes.
- **Compose**: `rememberAppColorScheme()` moved from `PlayerQueueSheet.kt` to
  `ui/components/AppColorScheme.kt` and now resolves every role from the live theme
  attributes. The hard-coded AMOLED `#121212`/`#1E1E1E` overrides are gone: AMOLED is
  flat black by design until Phase 5 introduces an elevation ladder. The tempore
  screens and `TemporeTypography` use the same attributes, so Compose and XML share one
  source of color.
- **Result**: light/dark/AMOLED/dynamic accent flow from AppTheme into XML text, icons,
  Java and Compose without per-screen color values.
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`, `lintTempusDebug`,
  `lintDegoogledDebug` green (lint baseline unchanged).
- **Follow-ups**: explicit in-app tints for the seven static icons; fold
  `rememberTemporeColorScheme()` into the shared scheme; visual pass on a device
  (light/dark/AMOLED/dynamic) before the PR.

### 2026-12-06 — Listening UX P5 "Library" built (spec §9.5–§9.6)

- **Implemented on `epic/listening-ux`, no device pass yet** (acceptance at the end of the
  epic). Upstream delta: 2 files (nav_graph destination class swap, Downloads menu item
  removed); everything else fork-owned in `tempore/…/library/`, outside the budget. Seams
  P5-1/P5-2 recorded in `slsk/SEAMS.md`.
- **Library screen** (fork-owned, Compose): a Browse row (Folders → index, Genres → the
  existing genre catalogue) above the chip list — Playlists · Albums · Artists · Liked ·
  Downloaded — replacing the old stacked sections (`LibraryFragment` stays compiled but
  dormant, exactly like the old music tab after P3).
- **Liked**: a "Liked songs" playlist-style entry at the top (tap plays the starred songs,
  rating-filtered) plus starred albums and artists (`getStarred2` through the existing
  repositories).
- **Downloaded**: selecting the chip opens the existing `downloadFragment` destination —
  the whole Downloads surface (group-by, refresh, shuffle all, delete) keeps its one home;
  the tab itself is gone from the bottom bar (§9.5).
- **Sort + layout**: A–Z / Recently added / Recently played with a grid/list toggle,
  remembered per chip in fork-owned SharedPreferences. Albums sort server-side
  (`alphabeticalByName` / `newest` / `recent`), playlists client-side (name / changed /
  lastPlayed); artists A–Z only — `ArtistID3` carries no play or add dates (noted).
- **Verified**: `assembleTempusDebug`, `assembleDegoogledDebug`, `lintTempusDebug`,
  `testTempusDebugUnitTest`, `check-seams.sh` all green.

### 2026-12-20 — Seam strategy re-set: embrace the divergence, guard fails closed (D14)

- **Problem found**: `slsk/tools/check-seams.sh` was red locally on `main` —
  142 files / 4,315 added lines vs. the 64 / 3,000 cap last raised 2026-12-08 for the
  Home genre tiles. The UX-polish epic (PRs #15–#23) then restyled shared upstream
  surfaces (45 theme-tinted drawables, 12 motion animators + explicit animations on all
  55 `nav_graph` actions, typography/spacing tokens, player touch targets/chips/lyrics,
  album-art accent, AMOLED elevation ladder) without seam rows or a cap raise — most
  PR log entries still claimed the guard green; the last ones stopped mentioning it.
- **Why CI never caught it**: the guard diffs against the `upstream/main` merge-base,
  falling back to `HEAD` when the ref is absent. The release train ran the guard but
  never added/fetched the `upstream` remote, so it diffed the tree against itself and
  passed vacuously for every prerelease (`.3`–`.13`). The sync sentinel *does* fetch
  upstream but short-circuits on "already synced" (true since the v4.32.0 sync), so it
  never ran the guard either; the upstream PR workflow runs only `./gradlew check`.
  The app was never broken — the *enforcement* was.
- **Decision (D14, owner-approved 2026-12-20, §2.5)**: embrace the divergence. The
  guard becomes registry-completeness + tripwire: every upstream touch needs a
  `slsk/SEAMS.md` row + `anchor_check` in the same PR; the cap (150 files / 4,600
  added lines) sits ~5% over the measured 142 / 4,315 so exceeding it means
  *unregistered* divergence. Whole-screen swaps in `tempore/` stay preferred for new
  screens; in-place restyles of shared surfaces are registered seams, not smuggled edits.
- **Implemented** (branch `fix/seam-guard`):
  - `slsk/SEAMS.md`: new grouped seams **U0–U5** (color foundation, typography/spacing,
    motion, player hierarchy, album-art accent, AMOLED ladder) with anchors and
    re-application notes; Rules budget paragraph rewritten to the D14 strategy.
  - `slsk/tools/check-seams.sh`: cap 64/3000 → 150/4600 with the measured-delta history
    comment; the `HEAD` fallback deleted — missing merge-base now fails closed with a
    "fetch upstream" message; 11 new `anchor_check`s for U0–U5.
  - `slsk_release.yml`: fetch upstream (`git fetch upstream --tags`, sentinel pattern)
    before the Seam guard step.
  - New fork-owned `.github/workflows/slsk_pr_guard.yml`: runs the guard on every PR to
    `main` (fetch upstream → `check-seams.sh`; no JDK needed), closing the hole the
    polish PRs slipped through. Excluded from the seam budget like other `slsk_*.yml`.
  - This file: §2.5 strategy, D14, §10/§10.2 status corrections (Phases 3 and 5 were
    still marked "in progress" though merged in PRs #19/#22/#23; Phase 6 now noted as
    in progress on `feat/ux-slsk-theme`).
- **Verification**: `slsk/tools/check-seams.sh` green at the new cap (142 / 4,315) plus
  all anchors incl. U0–U5; fail-closed proven by temporarily deleting
  `refs/remotes/upstream/main` (guard exits 1 with the fetch-upstream message, ref
  restored); workflow YAML parsed; `testTempusDebugUnitTest` +
  `testDegoogledDebugUnitTest` green (no app code changes — docs/guard/CI only);
  tip installed on the Pixel 10a over Wi-Fi ADB as `4.32.0-tempore.14` for the
  §8.5/§9.8/§10.5 device-acceptance pass (the emulator-only verification caveats in
  the PR 4–7 entries are what this pass closes).
- **Sync consequence**: the next upstream sync re-applies U0–U5 at their anchors; the
  sentinel's dry-run now also exercises the guard for real (it fetches upstream), and
  a red guard there means "register the new divergence", not "shrink the epic".

### 2026-12-20 — Album-art accent fix: vivid buckets beat concentrated dark buckets (branch `fix/artwork-accent`)

- **Device-verified bug** (the eyeball pass PR 6 asked for): playing *Gris-Gris*
  (Dr. John) showed no accent — pixel samples of the player screenshot: cover art
  itself `#CC4C2A` (saturated orange), but backdrop-top neutral `#2A2930` (R−B = −6,
  where a 30% orange blend should be ≈ +30) and the seek bar's played portion
  `#241614` (near-black, scrubber likewise). Control case on the same build/session:
  Terry Callier's (placeholder) art produced played bar `#0058D3`, exactly the
  simulated top bucket — so application mechanics (Glide bitmap → scrim gradient →
  `setPlayedColor`) worked; *selection* failed for this cover.
- **Root cause**: `ArtworkAccent.fromPixels` scored buckets
  `count × (0.35 + saturation)`. On photographic covers the vivid colour fragments
  across many 4-bit buckets while dark smoke/background concentrates in a few; the
  concentrated dark bucket (`#241815`, 800 px in simulation × 0.77) beat each orange
  fragment. The PR 6 unit tests used solid colours and never exercised fragmentation.
- **Fix** (`ArtworkAccent.java`): tiered picking — tier 1 bright+vivid
  (`max ≥ 64`, `saturation ≥ 0.25`, score `count × (0.15 + sat²)`), tier 2
  dark-but-vivid, tier 3 the original score for anything left; grey fallback
  unchanged. A near-black bucket can no longer outrank a vivid one on a dark theme.
- **Tests** (`ArtworkAccentTest`): regression case reproducing the Gris-Gris shape
  (400 px concentrated dark vs orange fragmented over 5 buckets → orange wins;
  old scoring picks the dark bucket) + tier-2 case (dark vivid beats larger grey).
  Existing four tests unchanged and green.
- **Verification**: `ArtworkAccentTest` green on both flavors; release build
  `-PtemporeRc=15` installed on the Pixel 10a over Wi-Fi ADB and re-checked on the
  same track — played bar and backdrop now sample orange (see PR description).
  Merged after PR #25 (D14) via a trivial PLAN.md log rebase keeping both entries.

### 2026-12-20 — UX polish Phase 7 (scoped batch): content descriptions in seamed files + fork-owned semantics (spec §10, branch `feat/ux-a11y`)

- **Audit**: upstream layouts carry 164 baseline-suppressed `ContentDescription`
  lint issues in 65 files. Split by the D14 registry: **55 issues in 9
  already-seamed files** (the four player-controller variants, header sheet, song
  dialog/artist page/search/lyrics singletons) fit the current cap with no new
  files; the other 109 across 56 new files would raise the cap to ~205 files —
  deferred as a separate measured decision (owner-approved scope 2026-12-20).
- **Upstream layouts**: every unlabeled `ImageButton`/`ImageView` in those 9 files
  now has `android:contentDescription` — real labels for controls (overflow/shuffle
  reuse existing strings; 10 new `player_cd_*` strings for rewind/previous/next/
  fast-forward/play-pause/repeat/lyrics/track-info/queue/bookmark, default locale
  only per R2), `@null` for decorative art/empty-state images whose adjacent text
  carries the information. The 55 corresponding `lint-baseline.xml` entries are
  surgically removed (deletions only; baseline otherwise untouched).
- **Fork-owned Compose** (`tempore/`): section titles are `heading()` semantics;
  Browse pills, the Library sort label and the grid/list toggle are now ≥48dp
  targets (were ~28dp text-clickables), and the toggle glyph (`⊞`/`☰`) gets a real
  label ("Switch to list/grid view"); Home/Library tiles merge descendant
  semantics into one TalkBack node (cover descriptions emptied where the adjacent
  title text already carries the name, avoiding double announcement).
- **Fork-owned layouts** (`slsk/ui`): search-row remove (✕) target 40dp → 48dp
  (glyph size unchanged via padding).
- **Verified**: both-flavor debug builds + unit tests, `:slsk:core` tests,
  `lintTempusDebug`/`lintDegoogledDebug` (baseline now 55 entries lighter),
  `:slsk:ui:lintDebug`, and `check-seams.sh` (143 files — `lint-baseline.xml` joins
  the diff with deletions only, no new upstream files; +62 added lines) all green;
  release build installed on the Pixel 10a over
  Wi-Fi ADB (rc=18) and screens re-checked visually. A final TalkBack pass with
  speech on is still owed — semantics changes were verified by lint + node
  inspection, not by ear.

### 2026-12-20 — Album-art accent through the system bars (spec §11, branch `feat/accent-bars`)

- **Scope (owner-approved)**: extend the PR 6/U4 album-art accent from the player to
  the miniplayer header, album page, artist page and playlist page, including the
  status-bar strip (draw-behind via window decor background — `statusBarColor` is
  a no-op at targetSdk 36). Deferred: queue-sheet tint, global Home/Library tint,
  player status-icon contrast flips (Tier 0).
- **Implementation**: shared `AlbumArtAccentApplier` (new seam U6) extracting the
  player's existing Glide-96px → `ArtworkAccent` → blend pipeline, plus decor-tint
  save/restore; player refactored onto it (no visual change), miniplayer header
  tinted from the same callback; album/artist/playlist fragments apply header
  blends + decor gradient on accent-ready and restore everything in
  `onDestroyView`. Artist accent loads by backdrop URL (artist art has no
  `coverArtId`). Playlist page is a new seam (U9).
- **Budget**: measured 144 files / 4,755 added lines (new helper + playlist seam;
  only +1 file, +325 lines over the Phase 7 state). Cap raised per D14: lines
  4,600 → 5,000 (~5% over measured), files stay 150. Seams U6–U9 registered.
- **Verification** (emulator `tempore_api37`, debug build, light + dark):
  status-strip pixel samples — Home baseline `#FEFBFF` vs album `#BEDCC4` (light) /
  `#1E3D27` (dark), artist (B&W) `#BDBBBE`, artist (color) `#EEDEDC`, playlist
  mosaic `#DCCAC2`; miniplayer header takes the track tint on Home; back-navigation
  restores the plain surface strip (Library shot). Player regression-checked
  (backdrop/seek bar unchanged). Both-flavor builds + unit tests + lint
  (incl. `:slsk:ui:lintDebug`) + seam guard green. AMOLED matrix and a physical-
  device pass remain follow-ups (emulator default theme here is dynamic light/dark).

### 2026-12-20 — §11 follow-ups: artist hero proportion + fullscreen cover viewer (branch `feat/accent-bars`)

- **Artist hero fade**: the §11 scrim over the artist backdrop reused the player's
  translucent-to-opaque gradient, washing the photo out (emulator: Abbey Lincoln /
  A Tribe Called Quest heroes barely visible vs the Library tiles). New
  `artistHeroScrimGradient` in the applier: accent tint concentrated at the top
  (status strip continuity), transparent through the middle (photo untouched), and
  only a light surface fade in the bottom title zone — upstream's own top gradient
  still darkens behind the toolbar as before. Player scrim unchanged.
- **Fullscreen cover viewer**: tapping the album cover (album page) or the artwork
  (player, previously inert per P1) opens a fork-owned fullscreen viewer
  (`tempore/…/ui/CoverViewerActivity`, self-contained matrix pinch/pan zoom — no new dependency: PhotoView is JitPack-only and would not resolve on demand)
  loading the cover at viewport resolution (`getCoverArt` at the display's max
  dimension, fit-center, pinch/pan zoom, tap/back dismisses, system bars hidden).
  Album cover gets a "Show cover" content description (it is now a control).
  Manifest entry is an R1 amendment; viewer code/layout are fork-owned.
- **Pinch displacement fix** (device-reported, two rounds): (a) the viewer's
  translation clamp force-centered any axis where the scaled image was smaller
  than the view, fighting the pinch focal point; (b) after that, the edge clamp
  still bounded letterboxed axes on every scale step (pinching toward the lower
  edge shoved the image back down) and panning didn't track the active pointer
  across pointer up/down (stale delta → reposition). Final gesture pipeline:
  pure focal transform while fingers are down (no translation clamp in
  `onScale`, no clamp in pan), animated `settle()` on ACTION_UP/ACTION_CANCEL
  (`centerSmaller = true` centers letterboxed axes, oversized axes edge-clamp,
  ≤1.02× snaps to the fit matrix), active-pointer tracking by id across
  POINTER_DOWN/UP, and pan only with one finger/not scaling/zoomed. The clamp
  rule remains pure `CoverZoomClamp.delta(..., centerSmaller)` (unit-tested,
  8 cases: inside-rect no-delta, edges, settle centering). Synthetic pinch
  cannot be driven on the emulator (virtio sendevent is a no-op; injected
  input can't hit the double-tap window), so device validation is the user's
  finger test.

### 2026-12-24 — Redesign status headers corrected; UX polish Phase 7b implemented (D16)

- **Stale headers fixed (docs only, no behavior change).** §9 still read
  *"planned, no code yet"* and §10 *"phases 0–5 merged; 6 in progress, 7 planned"*,
  contradicting their own as-built subsections, the §10.2 table, and git (PR #12
  merged §9 P1–P5; PRs #15–#24 merged §10 phases 0–6; PRs #28–#31 shipped §11).
  §9 now reads implemented/merged (P1b + §7 follow-ups deferred; §9.8 acceptance
  exercised piecemeal, not formally closed), §10 reads phases 0–6 merged with
  Phase 7 in progress/remainder scoped, and §8's "device acceptance pending" is
  clarified to *partially exercised, formal checklist not yet closed* (the
  2026-12-20 rc14 install for the §8.5/§9.8/§10.5 pass and the Phase 6/7 device
  rechecks did not sign off the §8.5 list item by item).
- **Phase 7 remainder audited** (`app/lint-baseline.xml`, 2026-12-24). The
  109 remaining `ContentDescription` baseline issues in 56 files break down as:
  - **10 issues / 1 file — dead entries.** `item_player_queue_song.xml` exists in
    neither the fork nor upstream (the queue is Compose `PlayerQueueItem.kt`
    since P1-5); the baseline entries are inert cruft, deletable at zero seam
    cost (`lint-baseline.xml` already counts in the diff from Phase 7a).
  - **16 issues / 12 files — dormant/dead layouts.** `fragment_library.xml`
    (`LibraryFragment` dormant since the P5 swap), the Home podcast/radio tab
    layouts (tab bar removed 2026-12-08), `item_home_*` + `item_horizontal_home_sector`
    (dormant `HomeTabMusicFragment` since P3-1), and `layout_toolbar.xml`
    (lint `UnusedResources`). Touching these buys no TalkBack benefit until a
    layout is revived; their baseline entries keep lint green meanwhile.
  - **4 issues / 3 files — podcast-low.** `bottom_sheet_podcast_{channel,episode}_dialog.xml`
    + `item_horizontal_podcast_channel.xml`; destinations remain in the nav
    graph but the fork UI has no entry point since the tab removal.
  - **79 issues / 40 files — live.** Row/sheet/dialog/page/album-artist-download
    surfaces reachable today, incl. port+land variants. By element type
    (heuristic audit): ~38 cover-art/empty-state/logo images next to carrying
    text (→ `@null`, the Phase 7a precedent), ~15 icon-only controls (overflow
    `ic_more_vert` rows, music-directory/folder/index play+more, Download
    go-back/group-by → real labels; `content_description_more_options` and the
    existing Play strings cover most, ~2–4 new strings may be needed e.g. fast
    scroll), and 26 others to eyeball per element (playlist-row icons are
    decorative beside row labels; track-row star/preferred/play-pause are
    indicators; crash art and the toolbar tempo disc are decorative; the
    fastscroller handle and playlist-editor share button are real controls).
- **Measured projection for a live-only Phase 7b** (79 issues; +4 podcast issues
  if included): **+40 files (145 → 185; 188 with podcast), +~85 added lines
  (4,899 → ~4,985)** — one added line per attribute, plus a few strings in the
  already-seamed `strings.xml`; baseline deletions add none. The **file cap
  (150) is the binding constraint**, the line cap (5,000) nearly so. Doing all
  99 live+dormant issues would land at 200 files / ~5,005 lines for no
  reachable-surface gain.
- **Decision (D16, owner-approved 2026-12-24) + implemented same day:** Phase 7b
  shipped as live+podcast (83 issues / 43 files, incl. dropping the 10 dead
  baseline entries), registered as seam **U10** in `slsk/SEAMS.md`, cap raised to
  **200 files / 5,250 lines**. Dormant-layout entries (16) stay
  baseline-suppressed until/unless those screens are revived. Alternatives
  considered: live-only at 195 / 5,250, or all-99 at 210 / 5,250.
- **Phase 7b as built:** 65 decorative `@null`; 18 real labels (7 overflow →
  existing `content_description_more_options`, 2 music play → existing
  `album_page_play_button`, 3 navigate-next → new `content_description_open`,
  Download go-back/group-by → new `download_go_back/group_by_button_content_description`
  following the refresh-button precedent, fastscroller → new
  `content_description_fast_scroll`, playlist-editor share → existing
  `song_bottom_sheet_share`, album cover port+land → `tempore_cover_show` in XML,
  the string `AlbumPageFragment` already sets at runtime). Also fixed 2
  never-baselined top-result-card warnings (already-seamed P4-3 file, `@null` ×2)
  and the fork-owned cover-viewer photo (`@null`). Baseline: 93 entries removed
  (83 fixed + 10 dead); lint regenerated line numbers for shifted entries.
  Track-row state indicators (stars, favorite, downloaded, now-playing) are
  `@null` in this layout-only batch — announcing them properly needs
  adapter-level semantics merging (§7 backlog).
- **Measured + verified:** working-tree seam diff **188 files / 5,058 added
  lines** (projection was 188 / ~4,990; +68 lines is lint-regenerated baseline
  entries for shifted lines). `assembleTempusDebug`, `assembleDegoogledDebug`,
  `testTempusDebugUnitTest`, `testDegoogledDebugUnitTest`,
  `:slsk:core:testDebugUnitTest`, `lintTempusDebug`, `lintDegoogledDebug` green;
  lint reports **0 `ContentDescription` warnings on both flavors**. TalkBack
  pass with speech on still owed (semantics verified by lint + element audit,
  not by ear).

### 2026-12-24 — Device acceptance pass: §8.5/§9.8/§10.5 partial (Pixel 10a, rc22)

- **Setup:** Phase 7b branch built via `slsk/tools/local-install.sh`
  (`-PtemporeRc=22`) and installed over the rc21 train build on the Pixel 10a
  (Wi-Fi ADB, data preserved; Navidrome + slskd both reachable). Driven by
  adb taps/swipes + screencaps (bundled sequences; the companion screen-share
  app on the same phone repeatedly took foreground mid-drive, so taps were
  only trusted when the resulting screenshot confirmed the surface).
  Device settings touched for the drive (animation scales 0 — needed for
  `uiautomator dump`, see below — and rotation lock) were restored to their
  recorded originals (1/1/1, accelerometer on) afterwards; playback left paused.
- **Verified on device:**
  - **Home (§9.3):** opens at top; Jump back in grid, Continue listening, New
    in your library, Mixes sections in order; miniplayer header carries the
    §11 track accent.
  - **Search (§8/§9.4):** fresh entry starts on Library (D5) with keyboard,
    newest-first Library recents with per-row remove; live candidates from
    2 chars (multi-artist names sanitized); results show filter chips
    (All/Songs/Albums/Artists/Playlists), Top result card, Artists/Albums
    carousels with See all; empty-Library CTA reads "Search Soulseek for «q»".
  - **Soulseek scope (§8.2):** hint swaps to "Search Soulseek (any words)",
    per-scope draft (empty where Library had text), Last-results card +
    Recent Soulseek searches with folder counts/ages, no autocomplete and no
    IME suggestion strip on fresh entry; submit opens the results screen
    (title = query, Edit/Filter/Downloads actions, "Results from other
    Soulseek users" banner, live responder/file counts).
  - **Library (§9.5/§9.6):** Browse row (Folders/Genres) above chips
    Playlists/Albums/Artists/Liked/Downloaded (Downloads tab gone, D13);
    Liked shows the "Liked songs" entry (63 songs) with no starred
    album/artist sections below; Downloaded opens the Downloads screen
    (empty state here — no offline downloads on this device).
  - **Album page (§9.2):** Miles Davis *'Four' & More* shows both related
    rows — "More by Miles Davis" (newest first) and "You might also like"
    (similar-artist Coltrane albums, artist name on row 2). Norman Feels
    (one-album artist in this library) correctly shows neither row.
  - **Cover viewer (§11):** album-cover tap opens the fullscreen viewer
    (fit-center, bars hidden); back dismisses.
  - **Player (§9.1/§10):** Artist • Album link line, three quality pills,
    ⋮ opens the player-mode track menu (Instant mix, Rate, Download, Add to
    playlist, Playback speed, Sleep timer visible), bottom row
    Radio/Lyrics/Info/Queue, no cover overlay, no star rating (U2); seek-bar
    played portion takes the artwork accent (orange on the Ibrahim cover).
  - **Accent through system bars (§11, pixel samples):** status strip =
    Home `(20,28,41)` vs Miles album top `(33,36,40)` vs Norman Feels album
    `(39,35,40)` — decor gradient active on album pages in dark theme
    (subtle, as designed at 30% accent over dark surface).
  - **Landscape:** album page two-pane layout seen (cover left, tracks right).
  - **Release build installed and ran** the whole pass (R8 build from
    `local-install.sh`): no crashes observed during the drive.
- **Not verified / blocked:**
  - `uiautomator dump` never reaches idle on Tempore (player handlers keep
    the queue busy even paused; animator scales 0 helped other apps, not
    this one) — so Phase 7b runtime accessibility nodes were **not**
    hierarchy-verified; lint (0 CD warnings) + source audit stands.
    TalkBack-by-ear still owed.
  - Track-info dialog (chip/Info taps were lost to sheet-transition
    contention), Lyrics view, Queue long-press menu (same dialog as the
    verified ⋮ menu), Radio-replaces-queue (destructive — skipped),
    See-all expanded paging past 20, artist-page §11 hero, genre page
    Shuffle All, Downloads actions (group-by/refresh/shuffle — no downloads
    present), light/AMOLED/dynamic-off themes, tablet-width player.
- **Observations to recheck manually (not confirmed defects):**
  - Back-stack return from Soulseek results landed on an expanded SearchView
    with keyboard up and the Gboard suggestion strip visible (fresh Soulseek
    entry correctly has neither) — §8.2 expects recents without keyboard on
    return. Possibly automation-induced (foreground-restore intents during
    the drive); needs a clean manual check.
  - Top result for "miles" picked the album *Miles Ahead* over the artist
    *Miles Davis* (both prefix matches) — worth confirming the §9.4
    artist-first tie-break is intended.
  - Soulseek results list was still empty 5 s after submit while counts
    already read 156 responders / 12,400 files (streaming render delay or
    screenshot timing).
- **Status impact:** §8.5 and §9.8 move from "pending" to *partially
  exercised* (this entry); §10.5's light/AMOLED/dynamic/landscape-player
  cells and the TalkBack pass remain open. The formal checklists stay
  unclosed until the blocked items above are driven.

### 2026-12-27 — Album/playlist scroll-restore fix: app bar now matches the restored list position

- **Bug (owner-reported):** returning to an album page often showed the cover
  fully expanded with the track list already scrolled (mid-list tracks in a
  small strip below the header); scrolling up made the proportion fix itself.
  Reproduced on the `tempore_api37` emulator (debug build): open an album,
  scroll down, navigate to a related album, Back — cover expanded, list
  restored at track 3.
- **Root cause:** on back-stack/process return the `RecyclerView` restores its
  scroll position (pending `LinearLayoutManager` state) but `AppBarLayout`
  always restarts expanded. The scrolling-view behavior then sizes the list
  viewport to the strip below the tall header, showing the restored mid-list
  position in a few rows until nested scrolling re-syncs the two.
- **Fix (seams P2-3/U9 amended, `collapseAppBarIfRestoredScrolled` in both
  `AlbumPageFragment` and `PlaylistPageFragment`):** after `setItems` in the
  songs observer, a double `post` (lands after the restore layout) collapses
  the app bar instantly when `findFirstVisibleItemPosition() > 0` — the page
  returns exactly as left. Portrait only: the guard requires the app bar's
  parent to be a `CoordinatorLayout` (land variants nest it in a
  `NestedScrollView` whose own state restores consistently). An earlier
  one-shot layout-listener version fired before the pending scroll applied
  and was replaced by the double-post. Running the check on every songs
  update is harmless: a scrolled list always implies a collapsed bar.
  Artist page is untouched (single `NestedScrollView` page — different
  restore mechanism); other `appbar_scrolling_view_behavior` list pages have
  small (84dp) headers where the mismatch is not the reported symptom.
- **Verification (emulator `tempore_api37`, debug build):** before — Back
  return showed expanded cover + tracks 3–6 in a strip; after — Back return
  shows the collapsed pinned toolbar with tracks 3+ at full height, exactly
  the pre-navigation state. Fresh opens unaffected (album and playlist both
  open expanded at track 1). Full gate green: both-flavor debug builds, unit
  tests, `:slsk:core` tests, both-flavor lint. Seam delta +47 lines in the
  two already-seamed files (projected 188 files / ~5,105 lines, inside the
  D16 cap). Mechanism refined during the v4.35 sync validation below: the
  double-post raced the async restore on long albums, replaced by a
  persistent pre-draw check (collapse only when fully expanded + first
  visible > 0).

### 2026-12-27 — Upstream sync v4.35.0 (56 commits from v4.32.0)

- **Scope:** merged upstream `v4.35.0` (2026-12-23) onto `main` (post PR #33/#34).
  Brings the devices sheet + cast/UPnP playback-output refactor (#1451/#1452),
  app shortcuts (pinned/recent, `AppShortcuts`/`ShortcutActivity`), experimental
  cover-art cache (#1397), bottom-sheet icon rows (#1399), all-songs library
  destination (#1374), current-server info in settings (#1435), Dutch/Polish
  locales, and fixes (search list cut off after empty results #1407, deleted
  playlists lingering #1429, queue sync behind nginx #1395, broken-stream
  resume #1392, page-reopen crash after server switch #1379). The sentinel's
  verdict issue #32 was 🔴 with empty details; a local probe merge measured
  the real surface first: **16 conflicted files / 23 hunks** (of 37 files
  touched on both sides), 228 files brought in.
- **Conflict resolutions:** `nav_graph` — accepted upstream's deleted login
  actions, kept U2 animators on survivors and added them to the new
  all-songs action (53 actions, all explicit; devices sheet is a dialog).
  Player bottom row — upstream's devices container spliced second in the
  P1 chain (Radio · Devices · Lyrics · Info · Queue, all 4 variants,
  constraints rewired); upstream's sleep-timer container dropped (P1
  chip + ⋮ row supersede it, and the merged fragment is chip-based).
  `SongBottomSheetDialog` — upstream icon rows kept, player-mode GONE logic
  reapplied on the row views, player-only rows re-added as icon rows.
  `EmptyDateTypeAdapter` — upstream regex/Calendar rewrite kept plus our
  non-string guard (registered retroactively as **S13** — the catch-all from
  134dfd60 was never rowed). `MusicUtil` — both methods kept (upstream
  `getSongArtistSubtitle` inserted at the same point; upstream still uses
  `Html.fromHtml`, S12 supersede stands). `NowPlayingArtworkPager` — fork
  Crossfade reapplied over upstream's cover-cache body, keyed by
  Triple(cover, track, album) (a captured-values version failed lint's
  UnusedCrossfadeTargetStateParameter, correctly). `App` — glue install +
  cover-cache reconcile coexist. `MainActivity`/`AppShortcuts` — upstream's
  `publish()` replaces the whole dynamic list, so the fork login shortcut
  moved inside `AppShortcuts.build()` (R4 amended; `la_shortcut_label`
  re-added after upstream deleted it; icon stays `slsk_launcher`).
  `values-night/styles` — ladder items kept (overlay disabled in both).
  `PlayerQueueSheet` — `rememberAppColorScheme` forwarding shim because
  upstream's `DevicesSheet` imports it from its pre-U0 location.
- **Scroll-restore refinement (from the entry above):** post-sync validation
  caught the double-post racing the pending restore on long albums with
  async song loading (Can, 19 tracks: first-visible still 0 at double-post
  time, restore applies a layout later — logcat-verified). Replaced in both
  fragments by a persistent `OnPreDrawListener` that collapses only when
  the app bar is fully expanded while first-visible > 0 (a state user
  scrolling never produces), removed in `onDestroyView`.
- **Budget re-measure:** 188 files / **5,187 lines** vs the new merge-base
  (was 188 / 5,105 pre-sync vs v4.32 base; the merge reshuffles both sides).
  Line cap raised 5250 → **5450** to restore the ~5% D14 tripwire headroom;
  file cap unchanged at 200. Version derivation verified on device:
  `4.35.0-tempore.1` / versionCode 560001 (debug).
- **Verification:** full gate green on the merged tree (both-flavor debug +
  release builds incl. R8, both unit-test suites, `:slsk:core` tests,
  both-flavor lint, seam guard at the new cap). Emulator (`tempore_api37`)
  smoke pass: Home; Search results (chips/Top result/carousels unchanged);
  album page (related rows, overflow incl. upstream "Pin to app shortcuts",
  scroll-restore fixed in both synchronous and async song cases, fresh
  opens unaffected); playlist fresh open; player (merged Radio+Devices
  bottom row, Devices sheet opens and discovers the LG TV on the LAN, ⋮
  menu with upstream icon rows + our speed/sleep/EQ rows, Queue sheet,
  Radio instant-mix replaces the queue); Settings (categories intact,
  Soulseek entry present, UI category shows Album-art accent toggle on).
  Sentinel issues #9/#14/#32 auto-close once this lands on `main`.

### 2026-12-28 — Verification pass (emulator): remaining acceptance cells + two Search fixes

- **Scope:** drove the still-open §8.5/§9.8/§10.5 cells on `tempore_api37`
  (debug build, server data present; slskd unconfigured there, so Soulseek
  observations stay Pixel-only — see `MANUAL-QA-2026-12-28.md`). The emulator
  flipped to light theme mid-drive (System default), giving light-theme
  coverage across most surfaces for free.
- **Verified:** track-info dialog via Info (full metadata, readable in light);
  Lyrics empty state rendered for an instrumental track (with-text variant
  goes to the Pixel list — no lyric track was driven here); Queue long-press
  opens the player-mode track menu (light theme, upstream icon rows + our
  speed/sleep/EQ rows); See-all expansion paged deep (Songs section scrolled
  to its "Play all 323 songs" footer); artist page §11 hero (photo preserved,
  tint top/bottom only; status-strip pixel `(185,183,188)` light vs Home
  baseline `(254,251,255)`); genre page (single `Genre: Funk` header,
  Shuffle all (73) first row, tap starts shuffled playback); Downloads
  actions end-to-end (downloaded one song via track menu, grouped listing,
  group-by menu, refresh, Shuffle all plays it); landscape player + Downloads
  (drawer nav); theme matrix — Dark, AMOLED true-black (ladder steps read on
  pure black), Dynamic-off (accent falls back to the static palette), then
  restored to System default / true-black off / dynamic on, verified in the
  Theme editor.
- **Bug found + fixed (Search, P4 code):** (1) Top-result priority was
  album-before-artist in `updateTopResult`, contradicting §9.4
  (artist → album → song) — "miles" picked *Miles Ahead* over *Miles Davis*
  on Pixel and emulator alike. Reordered: a genuine artist prefix/exact
  match now wins, then album prefix, then the first-artist fallback, then
  song. (2) The Top-result card never responded to taps on the card itself:
  the click listener sat on the include root while the inner card layout is
  `clickable=true` in XML and swallowed the taps (present since P4).
  Listener moved to the inner card (`searchTopResultCard`). Both verified
  on the emulator after the fix (Top result = Miles Davis / Artist; tap
  navigates to the artist page).
- **Observations logged, not fixed:** in the landscape player the
  Artist • Album line renders over the cover art's left edge (land variant
  label placement; readable but odd — visual follow-up candidate).
- **Pixel manual QA:** `MANUAL-QA-2026-12-28.md` (repo root, working-tree
  file) lists the owner-side checks: TalkBack tour (incl. indicator-state
  baseline for the pending semantics fix), cast-to-TV playback, LAN row,
  Android Auto queries, cover-viewer pinch gestures, the Dec-24 Soulseek
  observations, lyrics-with-text, Downloads delete, and AMOLED panel checks.
  Items needing the fixes above are marked as requiring a post-fix build
  (rc24 predates them).
- **Verification:** `testTempusDebugUnitTest`, `lintTempusDebug`,
  `assembleDegoogledDebug` green with the fixes; emulator re-drive of the
  Top-result flow green.

## 7. Backlog (post-MVP candidates)

- Revisit `POST /transfers/downloads/batches` when the server upgrades past slskd 0.26.x
  (per-user path already tolerates both).
- Queue-position row (`/transfers/downloads/{u}/{id}/position`) surfaced per transfer row.
- Completion notifications (slskd webhook → ntfy or WorkManager), wishlist/standing
  searches, peer-folder browsing, JWT auth strategy, staging importer (beets) deployment
  recipe.
- Translation of `slsk_` strings (lint already tolerates MissingTranslation).
- Upstream generic contribution candidates: pluggable search scopes. (`ScanRepository
  .getScanStatus()` bug was fixed upstream in v4.32.0, #1215.)
- Android Auto voice: structured-extras fallback (see 2026-11-23 entry) if device tests
  show free-text routing misses.
- Listening UX follow-ups (§9):
  - Shares had no replacement when P3 cut the Home shares row (§9.3, 2026-12-06); decide:
    a Library entry point, or drop the surface permanently.
  - "More from this label" album row. `AlbumID3.recordLabels` is already parsed, but the
    Subsonic API has no label filter, so it needs a client-side library index.
  - Multi-artist chooser on the player artist link. `Child` doesn't model OpenSubsonic
    `artists`, so this needs an upstream model change.
  - Mini-player swipe left/right to skip.
  - TalkBack semantics for track-row state indicators (stars/favorite/downloaded/
    now-playing): Phase 7b marked them `@null` in-layout (U10); proper fix merges
    descendant semantics / sets state descriptions in `SongHorizontalAdapter`.
  - Upstream the player-navigation fix (§9.1) as a generic contribution, like
    eddyizm/tempus#1358.

## 8. Search UX epic (2026-11-23 · branch `feat/search-ux`)

Status: **implemented; §8.5 device acceptance partially exercised, formal checklist not yet closed** (2026-12-20 rc14 install for the §8.5/§9.8/§10.5 pass, plus Phase 6/7 device rechecks — see §6). Search is both "play my stuff"
(Library) and the only door to Soulseek downloads; the screen was built for one mode. §2.3
and §4 describe the resulting behavior; this section keeps the root causes, the design
rationale and the acceptance list.

### 8.1 Issues → verified root causes

| # | Field issue | Root cause (in code, 2026-11-23 `main`) |
| --- | --- | --- |
| I1 | No way back to downloads or to the last results without re-running | The Activity screen is reachable only from the results toolbar (`slsk_menu_results.xml`). Search is entered from the Home/Library/Downloads toolbar actions, so leaving it destroys `SearchFragment` and the fragment-scoped `SlskResultsViewModel`. `SlskSearchCoordinator` drops a run from its LRU as soon as the job completes (`invokeOnCompletion → recent.remove`), so a finished search can't be reattached even within the same process. `SlskSeams.observeTransferCount` exists but nothing on the host side calls it. |
| I2 | A new Soulseek search briefly shows the previous query's results | `SlskdGatewayImpl.lastKnownGroups` belongs to the whole gateway, not to one search. During a new search's first polls slskd already reports `responseCount > 0` while `/responses` is still empty or fails, so `groupAndRemember` returns the **previous search's** groups. `lastSearchFiles` also keeps growing across searches with no bound. |
| I3 | The input gets pre-filled with an old term after it was cleared | Material 1.10 `SearchViewAnimationHelper` copies `SearchBar.getText()` into the input on every `show()`. Upstream `search()` pins each Library query and suggestion tap onto the bar (`bind.searchBar.setText(query)`). Clearing the input never clears the bar, and the Soulseek path never updates it, so the old Library term keeps coming back. |
| I4 | Soulseek search runs Library autocomplete | The upstream text watcher calls `setSearchSuggestions` (Navidrome `search3`) no matter which scope is active. IME autocorrect also mangles the partial terms people type for Soulseek. |
| I5 | Very long "artist" candidates | `SearchingRepository.getSuggestions` adds the raw `ArtistID3.getName()`. When the server joins multi-artist tags into one name, the result is a huge string. Nothing limits the length. |
| I6 | Recents on open aren't the most recent, and Library/Soulseek queries are mixed | `sort_search_chronologically` defaults to `false`, which gives `RecentSearchDao.getAlpha()` = `ORDER BY search DESC` (reverse alphabetical) with no limit. Everything goes into one table, so a query first sent to Library (e.g. no results → "Search Soulseek" CTA) also lands there. `SlskdStores.addSearch` exists but is never called. |
| I7 | You can't switch scope from the expanded search screen | The toggle is injected into `search_result_layout`, **behind** the full-screen `SearchView`. `inputFocus()` re-expands the SearchView on every `onCreateView`, including returns via the back stack. `attachScopeToggle` resets the scope to Library on every view creation, including back from Soulseek results. |

### 8.2 Target UX

```
 ┌───────────────────────────────────────────┐   expanded SearchView
 │ ←  Search Soulseek (any words)         ✕  │   hint follows scope
 │ [ Library | Soulseek ]           ⇅ 2      │   header: scope + transfers (active count)
 ├───────────────────────────────────────────┤
 │ ▶ Last results: "geogaddi flac"           │   resume card (Soulseek, empty input)
 │   Searching · 132 folders                 │   live while the run polls
 │ Recent Soulseek searches                  │
 │ ⟲ aphex saw 2                          ✕  │   tap = reopen, not re-run
 │   41 folders · 2 hours ago                │   gone from slskd → "Run again" on results
 └───────────────────────────────────────────┘
```

- **Scope lives inside the expanded SearchView** (`SearchView.addHeaderView`) and stays
  visible while typing. Switching scope keeps the typed text, swaps the hint, the suggestion
  mode and the IME flags, and never submits. When collapsed, the SearchBar hint shows the
  scope.
- **Library mode**: with empty input, show the 6 most recent Library searches, newest first
  (+ "Show all"). From 2 typed characters, show live candidates: artist/album/song,
  ≤ 60 chars each, deduped case-insensitively, at most 10.
- **Soulseek mode**: no autocomplete. The IME uses `TYPE_TEXT_FLAG_NO_SUGGESTIONS`. With empty
  input, show a resume card for the latest search and the next 6 recent Soulseek searches,
  each with its state (*Searching · N folders* / *N folders · age*). Whether slskd still has
  a search is only known when it's opened; expired ones show "Run again". Typing shows
  nothing, and only IME submit runs the search.
- **Transfers are always one tap away** from Search: an icon in the header plus a SearchBar
  menu item, both showing the active-transfer badge.
- **Scope policy (amends D5)**: a fresh entry into Search starts on Library. Coming back
  through the back stack (from results, album, activity) keeps the scope that was in use.
  The scope is never persisted across processes, so it still can't hijack Library search.
- **Auto-expand only on a fresh entry.** Coming back through the back stack never
  re-expands over results. Found while building: the recreated view has **empty** Library
  adapters (upstream's re-expand-on-every-entry was hiding a blank page). So when the last
  submit was a Library search it is re-run (collapsed, results visible again); otherwise the
  SearchView opens on recents / last results without the keyboard. Results → Edit search
  opens Soulseek with the keyboard and the query.
- **Input text** is restored from the user's own draft for that scope (empty if they cleared
  it), never from the SearchBar text. The bar text only means "query of the Library results
  shown below".
- **Library no-results CTA** becomes "Search Soulseek for «q»" and submits right away.
- **Results toolbar**: the title is the query. Tapping it goes back to Search in Soulseek
  scope with the query in the input, ready to refine.

### 8.3 Architecture (as built)

- **`SlskSearchScreen`** (`:slsk:ui`, one per SearchFragment view, tracked weakly in
  `SlskSeams`). It owns the inside of the SearchView: the header (`addHeaderView`), the
  suggestion container, a transition listener, IME flags, and the SearchBar menu + badge.
  - Its state (scope, drafts, last Library query, last submit scope) lives in
    `SlskSearchScreenState`, a ViewModel scoped to the SearchFragment. It survives
    back-stack view recreation and dies with the fragment.
  - **Ghost fix**: Material sets `SHOWING` *before* copying `SearchBar.getText()` into the
    input, and keeps the content invisible until a posted runnable runs. The controller
    marks writes as non-user while `SHOWING` and posts a draft restore, which runs before
    anything is visible.
- **Pure logic in `:slsk:core`** (JVM-tested):
  - `SuggestionSanitizer`.
  - Scoped history: `SlskSearchHistoryEntry` gains defaulted `scope`, `searchId` and
    `folderCount` (old JSON still decodes). The cap of 50 applies per scope, newest first;
    re-submitting moves an entry to the top and takes the new id.
- **Library candidates**: `HostBridge.librarySuggestions(query)` (default empty),
  implemented in `slsk/app-glue` with the same search3 request upstream's
  `SearchingRepository.getSuggestions` makes, run synchronously on IO. Debounced 200 ms;
  stale answers are dropped.
- **Gateway**: per-search `SearchMemory` (fallback groups + remembered hits), last 3 kept;
  folder fallback searches newest first. `reopen(searchId)` covers the cases: complete →
  one emit; in progress → polls; 404 → `SearchExpiredException`.
- **Coordinator**: finished runs stay in the LRU (size-evicted only). A stopped run's last
  snapshot is re-emitted as complete, and the folder count is written to history on
  completion. `start` records the Soulseek history entry. `reattach` tries memory (unless
  that run failed), then `reopen`.
- **Seams: S3 only** (no new upstream files, budget stays at 16 files):
  `attachSearchScreen(...)` replaces `attachScopeToggle(...)`; `inputFocus()` is guarded by
  `shouldAutoShow`; and both upstream suggestion renderers return early via
  `ownsSuggestions`. `onSearchSubmitted` records Library history and falls through for
  Library. `slsk/SEAMS.md` and `check-seams.sh` anchors are updated.
- **Install policy**: always installed. The Library fixes (I3, I5, I6, I7) apply without
  slskd. The toggle, Downloads, Last results and CTA appear only once slskd is configured.
- **Superseded upstream behavior (sync attention)**: upstream's `recent_search` list and the
  `sort_search_chronologically` setting no longer drive the Search screen (upstream still
  writes its table via `setQuery`). Upstream's auto-expand-on-every-entry is replaced by the
  entry policy above.

### 8.4 Delivery

One PR (owner's call, 2026-11-23) instead of the three originally planned. Verification:
the §3 gate, plus `assembleTempusRelease` because the serialized history entry changed.

### 8.5 Device acceptance (Pixel, real servers)
- I2: run two different Soulseek searches back to back; the second never shows the first
  one's folders, including during the first 3 s.
- I1: search → Home → search again → the resume card reopens the same results with no new
  slskd search (check `GET /searches` count); Activity can be opened straight from Search;
  after force-stop, a recent entry reopens from slskd or says *expired*.
- I3: tap a Library suggestion, clear the input, back out, re-enter → the input is empty.
  Switch scopes → each scope keeps its own draft.
- I4/I6: Soulseek mode shows no candidates and no keyboard suggestions; on open, each scope's
  recents list only its own queries, newest first.
- I5: a server artist name over 60 chars never shows as a candidate.
- I7: open Search → switch to Soulseek → submit with no back-navigation; back from results →
  still on Soulseek, SearchView on recents without the keyboard; Library search → album →
  back → collapsed with the Library results re-shown; results → Edit search → Soulseek
  input holds the query.
- Regression: back gesture (R1 notes), flavor parity (tempus + degoogled), Library search
  without slskd configured.

### 8.6 Decisions taken (owner-approved 2026-11-23)
1. The controller installs without slskd (Library fixes for everyone).
2. Superseded Soulseek searches stay on slskd (D8).
3. Upstream `recent_search` rows are not imported: Library history starts fresh. The
   upstream DAO doesn't expose timestamps.
4. The candidate length limit is 60 chars, applied to live candidates only (not to result
   lists).

## 9. Listening UX epic (2026-12-01 · implemented, merged)

Status: **implemented and merged** (branch `epic/listening-ux`, PR #12; P1–P5 as built in §9.1–§9.6 plus the 2026-12-08/09 amendments in §6 — Home tabs removed, Genres row, genre page). Deferred: P1b ("Playing from …") and the §7 follow-ups. The §9.8 device-acceptance checklist was exercised piecemeal on device (P1 fix 2026-12-08, Phase 6/7 rechecks 2026-12-20) but is not formally closed. Goal: bring playback, browsing and search up to the Qobuz/Spotify bar. The
guiding finding is that **reachability, not missing features**, is the gap: Tempore already
has most of the actions (track menu, instant mix, album/artist pages, a strong queue editor),
but they're hidden, duplicated, or missing from the surface the user is on.

### 9.1 Now Playing (phase P1)

**As built (2026-12-01, no device pass yet):** everything below is implemented except P1b
("Playing from …"), which stays deferred. Details and the seam/budget accounting are in the
development-log entry of the same date; seams P1-1..P1-7 in `slsk/SEAMS.md`.

**Today** (`PlayerControllerFragment`, `PlayerCoverFragment`, `inner_fragment_player_*`):
- The title opens the album and the artist opens the artist page, but neither looks
  tappable. The title's listener is only attached once `getLiveAlbum()` has loaded, so an
  early tap does nothing. The album name is never shown.
- The top row is speed (always shown, even at 1.00x), format, bitrate/depth/rate and ⓘ.
- The ⋮ menu has only LAN play, EQ and Add to playlist.
- A hand-pointer button over the cover art opens a 2×2 overlay with four unlabeled icons:
  Download, Add to playlist, Instant mix and Lyrics. Lyrics duplicates the bottom-row
  button. The overlay's Instant mix *appends* (`MediaManager.enqueue`), while the track
  menu's Instant mix *replaces* the queue (`startQueue`). Same name, different behavior.
- Bottom row: sleep timer, lyrics, queue.

**Target** (modeled on Qobuz's player):
```
 ┌──────────────────────────────────────┐
 │                ▔▔▔                   │
 │      ┌────────────────────────┐      │
 │      │       cover art        │      │  no overlay, no button on the art
 │      └────────────────────────┘      │
 │  [ FLAC 16/44.1 ]  [ ⌂ Living room ] │  quality chip (tap = track info) · LAN target chip
 │  I Am Somebody                ♡   ⋮  │
 │  Grant Green • Live at Club Mozam…   │  two separate links, link-styled
 │  ━━━━━━━━━━━○──────────────────────  │
 │   ⤮     ⏮      ( ▶ )      ⏭     ⟳    │
 │   ⟟ Radio   ❝ Lyrics   ⓘ Info   ≡ Queue │
 └──────────────────────────────────────┘
```
- **`Artist • Album` line** under the title, two separate tap targets using the existing
  `AssetLinkUtil.applyLinkAppearance`. Navigation uses the track's own `albumId`/`artistId`,
  so it works right away instead of waiting for `getLiveAlbum()`/`getLiveArtist()`.
  Long-press to copy stays. When `albumId` is missing (e.g. internet radio), the album part
  is hidden.
- **⋮ opens the track menu** (`SongBottomSheetDialog`, reused rather than copied). Items
  that make no sense for the current track (Play next, Add to queue) are hidden. Player-only
  items are appended: Playback speed, Sleep timer, Equalizer (when selected), LAN play.
- **Cover overlay removed.** Download and Add to playlist live in ⋮, and the duplicate Lyrics
  button goes. Instant mix becomes the bottom-row **Radio**, with one behavior everywhere:
  replace the queue, starting from the current track (matching the track menu).
- **Top row demoted.** Format and bitrate become one quality chip under the art; tapping it
  opens the existing track-info dialog. Speed shows as a chip only when it isn't 1.00x. A LAN
  target chip shows the active device when `LanDevicePicker.isOffered()`. While a sleep timer
  runs, a countdown chip appears in the same row.
- **Bottom row:** Radio · Lyrics · Info · Queue.
- **Queue rows** (`ui/queue/PlayerQueueItem.kt`): long-press opens the same track menu, so
  Go to album, Go to artist and Add to playlist work from the queue. Swipe and drag stay
  unchanged.
- **Stretch (P1b): "Playing from …"** header at the top of the player, naming the album,
  playlist, artist, mix or search that started playback. Tapping it navigates there. Needs
  a small piece of new state recorded wherever a queue starts (`MediaManager.startQueue`
  callers), so it ships after P1 if it touches too many call sites.
- Every layout variant gets the same treatment: `layout`, `layout-land`, `layout-sw600dp`,
  `layout-sw600dp-land` (`inner_fragment_player_controller_layout.xml` has all four, and
  sw600dp has no ⋮ today).

### 9.2 Album page (phase P2)

**As built (2026-12-04, no device pass yet):** both rows implemented as specified below —
no layout edits were needed because the rows ride inside the track-list `RecyclerView` as
`ConcatAdapter` sections. Details in the development-log entry of the same date; seams
P2-1..P2-4 in `slsk/SEAMS.md`.

Today the page ends after the last track. Two rows are appended below the track list, each
hidden when empty:
1. **More by <album artist>**: the artist's albums (the same `getArtist` call the artist page
   makes) without the current one, newest first, max 12. Tapping the header opens the artist
   page.
2. **You might also like**: up to 12 albums, filled in this order and deduped, excluding
   this album and this artist:
   - a. albums by **similar artists that are in the library** (`getArtistInfo2`
     `similarArtist` with ids; Navidrome sources these from Last.fm). Take at most 2 albums
     from each of the first 5 similar artists.
   - b. **same genre, same era**: `getAlbumList2?type=byGenre` for the album's first genre,
     keeping only albums within ±5 years of this one (the API can't filter genre and year
     together).
- Loaded lazily after the track list is drawn and cached per album id in the page's
  ViewModel. A failed call only hides its row; it never shows an error.
- Same-label row: backlog (§7, owner decision 2026-12-01).

### 9.3 Home (phase P3)

**As built (2026-12-06, no device pass yet):** the new tab is fork-owned
(`tempore/src/com/github/pandeiro/tempore/home/`, Compose) and swapped in at exactly one
upstream line (`HomePager.addFragment` in `HomeFragment.java`). Upstream
`HomeTabMusicFragment` stays compiled but dormant (nothing instantiates it). Section order
and reachability audit in the development-log entry of the same date; seam P3-1 in
`slsk/SEAMS.md`. **2026-12-08:** a Genres row was added between Rediscover and Pinned
playlists (seam P3-2; details in the log entry of that date).

Today the music tab (`HomeTabMusicFragment`, ~1,400 lines) has about 17 possible sections:
starred tracks, albums and artists; best of; made for you; flashback; last week; most played;
top songs; new releases; recently added; last played; continue listening; discovery; pinned
playlists; shares; radio stations. Target: a short, fixed order:
1. **Jump back in**: a compact 2-column grid of the 6–8 albums, playlists and artists played
   most recently, from the local play history plus the server's `recent` album list.
2. **Continue listening**: the existing resume row.
3. **New in your library**: `getAlbumList2?type=newest`. This is where Soulseek downloads
   show up once the server has scanned them.
4. **Mixes**: instant-mix cards seeded from the 3–4 artists played most recently. Each mix is
   generated when tapped, not fetched in advance. The existing Discovery "shuffle all" sits
   alongside.
5. **Rediscover**: the existing Flashback, retitled.
6. **Genres**: six accent-colored tiles (3 rows × 2) from the whole genre catalogue,
   chosen by a blend of recency (recently played albums), relevance (album count) and a
   day-stable random draw that avoids genres shown in the last week. A tile only appears
   when the server really has albums in that genre, and its count is the verified
   album-list total. Tap opens the genre page: a single `Genre: X` header, a Shuffle All
   row (up to 500 shuffled songs), then the albums; See all opens the genre catalogue.
7. **Pinned playlists**: only when any exist.
- Starred items move to Library → Liked (§9.6). ~~Radio and Podcasts stay as tabs~~ —
  removed 2026-12-08 (owner decision; see log).
- Before anything is cut, check each dropped section's data source. Anything that can't be
  reached elsewhere gets an entry point in Library or Search, or the cut is noted here.
- Upstream's "Reorganize" doesn't apply to the new tab (fixed order in v1).

### 9.4 Search results (phase P4)

**As built (2026-12-06, no device pass yet):** all five bullets implemented; "See all"
expands each section in place (carousel → paged vertical, 2-col grid for artists/albums)
instead of opening a separate screen, so no new nav destination was needed. Bottom bar is
Home · Search · Library · Downloads (Downloads removal is P5). Seams P4-1..P4-4 in
`slsk/SEAMS.md`; details in the dev-log entry of the same date.

§8 already settled the search box (input, drafts, suggestions, recents, scope). P4 covers
what's below it and how Search is entered.
- **Bottom-bar Search tab** (D13). Selecting the tab is a *fresh entry* under the §8.2
  policy. Reselecting it while on Search focuses the input. Back-stack returns behave as in
  §8.2. The toolbar search icon goes from Home and Library.
- **Filter chips** above the results: All · Songs · Albums · Artists · Playlists.
- **Top result** card on All: an exact or prefix name match on artist, then album, then song.
  Otherwise the first artist.
- **See all** for each section opens a full paged list. `search3` offsets already page songs
  (`SearchingRepository`, the songs-only call); the same is added for albums and artists.
  Today artists and albums stop at 20 in sideways carousels with no way to see more.
- **Playlists** are matched on the device against the user's playlist list. `search3`
  doesn't return playlists.
- **Empty Library search** with no recents: a genre grid to browse.

### 9.5 Bottom bar (phases P4–P5, D13)

**As built (2026-12-06):** P4 shipped Home · Search · Library · Downloads; P5 removed the
Downloads item. The Downloads destination stays in the nav graph and opens from the
Library → Downloaded chip, so group-by, refresh, shuffle all and delete keep their one
home. `NavigationHelper.isTargetDestination` still treats it as a bar destination, so the
bar stays visible there.

- P4 adds Search: Home · Search · Library · Downloads (temporary).
- P5 removes the Downloads tab once Library → Downloaded ships. Nothing in Downloads may
  become unreachable (group-by, refresh, shuffle all, delete).

### 9.6 Library (phase P5)

**As built (2026-12-06, no device pass yet):** the new Library is fork-owned
(`tempore/src/com/github/pandeiro/tempore/library/`, Compose) and swapped in by changing
the destination class of `libraryFragment` in the nav graph (one line). Chips: Playlists ·
Albums · Artists · Liked · Downloaded; Folders and Genres remain Browse pills opening
their existing catalogues. Liked = "Liked songs" playlist-style entry + starred albums +
artists. Downloaded opens the existing Downloads screen (all actions intact). Sort +
grid/list layout remembered per chip (artists A–Z only — `ArtistID3` carries no dates).
Seams P5-1/P5-2 in `slsk/SEAMS.md`; details in the dev-log entry of the same date.

Today Library is a stack of sections (Folders, Albums, Artists, Genres, Playlists), each with
its own "See all", while liked items live on Home. Target is one list:
- **Chips**: Playlists · Albums · Artists · Liked · Downloaded. Genres and Folders are a
  "Browse" row above the list, not chips.
- **Liked**: starred songs, albums and artists (`getStarred2`). Songs show as one "Liked
  songs" playlist-style entry at the top, Spotify-style.
- **Downloaded**: the current Downloads content and actions, hosted inside Library.
- **Sort**: recently played · recently added · A–Z. **Layout**: grid/list toggle. Both are
  remembered per chip.

### 9.7 Code placement & seam budget (decide before P1)

`slsk/tools/check-seams.sh` today: **25 files / 287 added lines** against a 25 / 300 cap, so
the budget is already full. Estimated upstream touch for the whole epic:
- **P1**: the player fragments + 4 controller layouts + the cover layout + `PlayerQueueItem.kt`
  + strings.
- **P2**: `AlbumPageFragment` + 2 layouts.
- **P3**: the `HomePager` tab registration.
- **P4–P5**: `bottom_nav_menu.xml`, `MainActivity` + the S6 nav graph, and S3/S4 growth.

That's roughly 12–15 new upstream files.

Approved by the owner on 2026-12-01:
1. **New code is fork-owned** in a new top-level `tempore/` tree, built like `:slsk:ui` and
   app-glue (own resource prefix, compiled through the S2 hook) and excluded from the budget
   the same way `slsk/` is. Putting it under `slsk/` would mislabel it, since it isn't
   Soulseek code.
2. **Whole screens are swapped, not edited**: the new Home tab, the album-page rows and the
   new Library are fork-owned and hooked in at one line each. Only the player (P1) and queue
   rows are real in-place edits, because they have to be.
3. **The budget is raised per phase** with the measured delta, as was done for S8–S12, and
   each new seam is recorded in `slsk/SEAMS.md` with anchors.
4. **P1's navigation fix is offered upstream** (§7). If upstream takes it, the fork drops
   those lines.

### 9.8 Delivery & acceptance

One PR per phase, in order P1 → P2 → P3 → P4 → P5 (owner-approved 2026-12-01). Each PR must
pass the §3 gate and update this section with "as built" notes. Device acceptance runs on
the Pixel against Navidrome, both flavors:
- **P1**: tap the artist and the album within 1 s of a track change, and both navigate. ⋮
  shows Go to album, Go to artist, Download, Add to playlist, Share, Rate and Playback speed.
  No overlay button on the art. The quality chip opens track info. Radio replaces the queue.
  Long-press a queue row to open the track menu. Check portrait, landscape and a tablet-width
  window.
- **P2**: an artist with one album has no "More by" row. Grant Green → Live at Club
  Mozambique shows his other albums, then similar-artist and jazz ±5y albums. Airplane mode
  hides both rows quietly.
- **P3**: Home has at most 6 sections. A freshly scanned Soulseek download appears in New
  in your library. Every dropped section's content is reachable somewhere.
- **P4**: Search tab is a fresh entry, and reselect focuses the input. "See all" pages past
  20. A playlist name finds the playlist. §8.5 regressions still pass.
- **P5**: the Downloads tab is gone and every one of its actions works from Library →
  Downloaded. Liked shows starred songs, albums and artists.

### 9.9 Decisions taken (owner-approved 2026-12-01)

1. Bottom bar: Home / Search / Library. Downloads becomes a Library filter (D13).
2. Related albums v1: More by artist + similar artists + genre ±5y. Label row deferred.
3. Phase order: Player → Album page → Home → Search results → Library.
4. Home keeps new-music surfacing, mixes and jump-back-in, and loses most of the rest.
5. Code placement and seam budget per §9.7: fork-owned `tempore/` tree, screens swapped in at
   one-line hooks, budget raised per phase.

## 10. UX polish epic (2026-12-13 · phases 0–6 merged; 7 in progress, remainder scoped 2026-12-24)

Goal: make the UI feel intentional and modern without changing what the app does.
North star: *calm, album-art-led, readable in light / dark / AMOLED.*

Non-goals: navigation structure or information architecture changes; new features or
server/slskd protocol changes; rewriting Java fragments as Compose (only the queue stays
Compose).

### 10.1 Decisions (owner-approved 2026-12-13)

Numbered U1–U6 to avoid colliding with the binding D-series in §4.

| # | Decision | Rationale |
| --- | --- | --- |
| U1 | Album-art accent is on by default, with an Appearance settings toggle | Part of the identity out of the box, but AMOLED/minimal users can opt out |
| U2 | The compact player's star rating moves to the overflow menu (⋮ → Rate) | The compact player is crowded and the scaled RatingBar shrank touch targets; the full track menu already lives there |
| U3 | Navigation motion uses Material shared-axis: lateral for peer screens, vertical for hierarchical drill-downs | Directional meaning that matches the app's navigation model |
| U4 | Player backdrop is a gradient scrim plus an optional blur, gated by a spike | Gradient alone is safe; blur must prove its frame budget on a low-end device and falls back to gradient below API 31 |
| U5 | Documentation home is a `PLAN.md` section plus dated development-log entries | Matches the established repo standard (§6, §10.3) |
| U6 | Decisions and results are recorded per PR | Phases are too coarse to capture deviations; per PR keeps them traceable to changes |

### 10.2 Phases and status

| Phase | Scope | Status |
| --- | --- | --- |
| 0 | Color foundation: theme-aware text/icon colors, one Compose color source | merged (PR 1) |
| 1 | Typography and spacing scale; home section-header component | merged (PR 2, PR 3) |
| 2 | Motion system: nav transitions, artwork crossfade, queue item animations | merged (PR 4) |
| 3 | Player screen: touch targets, chip hierarchy, lyrics, seek bar, rating (U2) | merged (PR 5 + icon-size fix PR 22) |
| 4 | Album-art color theming (U1, U4) | merged (PR 6) |
| 5 | AMOLED elevation ladder + responsive covers/insets | merged (PR 7) |
| 6 | Soulseek module theming and list motion | merged (PR 8, `feat/ux-slsk-theme`) |
| 7 | Accessibility sweep: content descriptions, touch targets, TalkBack | in progress (PR #27: seamed-files + fork-owned batch. Phase 7b implemented 2026-12-24 (D16, seam U10): 83 live/podcast descriptions fixed, 10 dead baseline entries dropped, 16 dormant-layout entries remain baseline-suppressed, lint `ContentDescription` warnings = 0 on both flavors. Still owed: TalkBack pass by ear; adapter-level semantics for track-row state indicators, §7) |

### 10.3 Documentation contract (part of every PR)

1. A dated §6 log entry: decisions (with ids), what changed by area/file, the result
   (including deviations), verification evidence, and follow-ups.
2. The §10.2 status row for the phase updated in the same change.
3. The affected spec section updated whenever behavior changes (e.g. the seek bar
   becomes interactive, rating moves to the overflow menu).
4. `slsk/SEAMS.md` anchor notes when a seam file is touched and `slsk/SPIKE.md` when a
   live API fact is learned.
5. Before/after screenshots in the PR description for UI changes (CONTRIBUTING.md).

### 10.4 PR stack

Short stacks only (depth 2–3). Stack A carried the real dependencies:
1 → 2 → 3 (all merged). Everything else branches off `main`.

1. `chore(ui): theme-aware text and icon colors` (Phase 0)
2. `refactor(ui): typography and spacing tokens` (Phase 1)
3. `feat(ui): home section header component` (Phase 1)
4. `feat(ui): navigation and artwork transitions` (Phase 2)
5. `feat(player): control hierarchy and touch targets` (Phase 3)
6. `feat(player): album-art derived accent` (Phase 4)
7. `feat(ui): amoled elevation + responsive covers` (Phase 5)
8. `feat(slsk): theme-aware colors and list motion` (Phase 6)
9. `fix(a11y): content descriptions and touch targets` (Phase 7)

### 10.5 Verification gates

Every PR runs the §3 gate (both flavors' debug builds, unit tests, lint, seam check when
a seam file is touched) plus a manual matrix: phone portrait, tablet landscape,
light/dark/AMOLED, dynamic color on and off, gesture navigation. Any new color pair gets
an AA (4.5:1) contrast check. Later phases add their own evidence (frame timings for
motion and blur, TalkBack pass for accessibility).

## 11. Album-art accent through the system bars (2026-12-20, decision D15)

Goal: the album-art accent (U1/U4, PR #20 + fix PR #26) should read as one continuous
surface from the status bar down on every screen that is *about* a piece of artwork —
not just inside the player body.

**Mechanism.** Bars are already transparent (`ManualEdgeToEdge` Api29+:
`setDecorFitsSystemWindows(false)` + transparent `statusBarColor`/`navigationBarColor`,
and `MainActivity.fixUpEdgeToEdge()` pads `android.R.id.content` below the status bar,
consuming the status-bar inset for descendants). At targetSdk 36 (Android 16),
`window.statusBarColor` is enforced-transparent/no-op, so tinting must be done by
*drawing behind* the bars:

- The **player** already does this implicitly: its bottom sheet is full-height, so the
  backdrop image + scrim gradient cover the status strip (verified in device
  screenshots — gradient visible behind the clock).
- Other screens get it explicitly: while the screen is resumed with an accent ready,
  the activity window's **decor background** is set to an opaque accent→surface
  gradient. Fragment roots are opaque, so the decor only shows through the transparent
  system-bar strips (and the content root's top padding region) — exactly the strips
  we want to tint, top color at the status bar, surface color at the navigation bar.
  The original decor background is saved on first apply and restored on exit.

**Shared applier (seam U6).** `AlbumArtAccentApplier` (new file in `util/`):
96px Glide load by `coverArtId` (album/playlist/player) or by URL (artist backdrop),
`ArtworkAccent.fromPixels`, blend/gradient construction matching the player's existing
ratios (top = 30% accent over surface α≈0.7 for scrims over imagery; opaque blends for
decor/header backgrounds), decor save/restore, and a stale-result guard (a load that
resolves after the screen moved to another artwork is dropped). The player callback is
refactored onto it with no intended visual change, and additionally tints the
miniplayer header (`player_header_layout`) so the accent is visible app-wide whenever
a track is loaded.

**Screens.**

- *Album page* (seam P2-3 file): accent from the album's `coverArtId`; tint the
  `album_info_sector` header with a vertical blend gradient, the pinned toolbar with
  the solid top blend (so the collapsed state keeps the color), and the decor
  gradient. Restore header/toolbar backgrounds (null / surface) and decor in
  `onDestroyView`.
- *Artist page* (seam S12 files): new scrim view over `artist_backdrop_image_view`;
  accent from the backdrop URL; scrim gradient over the image + decor gradient.
  Restore both on destroy.
- *Playlist page* (new seams U9): accent from the playlist cover; header-sector blend
  + decor gradient, restored on destroy. (Playlist mosaic covers that are collages
  will extract a blended accent — acceptable, same mechanism as player placeholders.)

**Rules.** The `album_art_accent` preference gates every surface (existing player
semantics: disabled/null cover ⇒ backdrop cleared, scrim/bar colors back to theme,
decor restored). No screen may leave a decor tint behind after `onDestroyView` —
the back-navigation restore shot is part of verification. Light-theme blends stay
light (30% accent over light surface), dark/AMOLED blends stay dark; status-icon
appearance is *not* flipped per accent (Tier 0 deferred: it needs sheet-expanded
signaling to restore correctly).

**Deferred.** Queue-sheet tint (Compose state plumbing), tinting Home/Library with no
album context, playlist/artist follow-ups in notifications (system-owned), player
status-icon contrast flips.

**Budget.** New files: the applier and the playlist fragment/layout seams. Cap raised
with the measured delta at PR time (D14 process); recorded in `slsk/SEAMS.md` (U6+)
and `slsk/tools/check-seams.sh` anchors.

**Follow-up (2026-12-20).** The artist-page scrim initially reused the player's
fade-to-opaque gradient, washing out artist photos (emulator-verified). The artist
hero now uses a dedicated proportion (tint concentrated at the top, transparent
middle, light surface fade only in the title zone; upstream's own top gradient is
unchanged). Tapping the album cover on the album page or the artwork in the player
opens a fullscreen cover viewer at viewport resolution (fork-owned activity in
`tempore/` with built-in matrix pinch/pan zoom; manifest entry under R1). The player artwork
is therefore no longer inert (supersedes the P1 "artwork itself is inert" note for
the tap target only — swipe paging and all controls are unchanged).
