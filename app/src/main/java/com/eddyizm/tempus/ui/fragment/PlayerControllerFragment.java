package com.eddyizm.tempus.ui.fragment;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ToggleButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.Format;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.RepeatModeUtil;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaBrowser;
import androidx.media3.session.SessionToken;
import androidx.media3.ui.DefaultTimeBar;
import androidx.viewpager2.widget.ViewPager2;

import com.eddyizm.tempus.R;
import com.eddyizm.tempus.databinding.InnerFragmentPlayerControllerBinding;
import com.eddyizm.tempus.service.MediaManager;
import com.eddyizm.tempus.service.MediaService;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.eddyizm.tempus.glide.CustomGlideRequest;
import com.eddyizm.tempus.helper.ThemeHelper;
import com.eddyizm.tempus.subsonic.models.Child;
import com.eddyizm.tempus.util.AlbumArtAccentApplier;
import com.eddyizm.tempus.util.ArtworkAccent;
import com.eddyizm.tempus.ui.activity.MainActivity;
import com.eddyizm.tempus.ui.dialog.PlaybackSpeedDialog;
import com.eddyizm.tempus.ui.dialog.SleepTimerDialog;
import com.eddyizm.tempus.util.SleepTimerManager;

import androidx.core.graphics.ColorUtils;
import androidx.core.widget.ImageViewCompat;
import android.content.res.ColorStateList;
import com.eddyizm.tempus.ui.dialog.RatingDialog;
import com.eddyizm.tempus.ui.dialog.TrackInfoDialog;
import com.eddyizm.tempus.ui.fragment.pager.PlayerControllerHorizontalPager;
import com.eddyizm.tempus.util.AssetLinkUtil;
import com.eddyizm.tempus.util.Constants;
import com.eddyizm.tempus.upnp.UpnpPlayer;
import com.eddyizm.tempus.util.MusicUtil;
import com.eddyizm.tempus.util.Preferences;
import com.eddyizm.tempus.viewmodel.PlayerBottomSheetViewModel;
import com.eddyizm.tempus.util.FavoriteRegistry;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.elevation.SurfaceColors;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@UnstableApi
public class PlayerControllerFragment extends Fragment {
    private static final String TAG = "PlayerCoverFragment";

    private InnerFragmentPlayerControllerBinding bind;
    private com.eddyizm.tempus.lan.LanPlayerAdapter remotePlayer;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener lanSwitchListener = (prefs, key) -> {
        if (Preferences.LAN_REMOTE_ENABLED.equals(key)) updateRemoteToggleVisibility();
        if (Preferences.UPNP_ENABLED.equals(key)) updateDevicesButtonVisibility();
    };
    private boolean renderingRemote;
    private ViewPager2 playerMediaCoverViewPager;
    private ToggleButton buttonFavorite;
    private ImageButton playerOverflowButton;
    private String accentCoverId;
    private Boolean accentApplied;
    private TextView playerMediaTitleLabel;
    private TextView playerArtistNameLabel;
    private TextView playerArtistAlbumSeparatorLabel;
    private TextView playerAlbumNameLabel;
    private Chip playbackSpeedButton;
    private ToggleButton skipSilenceToggleButton;
    private Chip playerQualityChip;
    private Chip playerFormatChip;
    private Chip playerRateChip;
    private ConstraintLayout playerQuickActionView;
    private ImageButton playerOpenQueueButton;
    private ImageButton playerOpenLyricsButton;
    private ImageButton playerOpenRadioButton;
    private LinearLayout playerOpenDevicesContainer;
    private ImageButton playerOpenDevicesButton;
    private TextView playerOpenDevicesLabel;
    private ImageButton playerTrackInfo;
    private Chip sleepTimerChip;
    private ChipGroup assetLinkChipGroup;
    private Chip playerSongLinkChip;
    private Chip playerAlbumLinkChip;
    private Chip playerArtistLinkChip;
    private com.google.android.material.chip.Chip viewRemoteToggle;
    // Quality chip content: format part (suffix / transcode label) and bitrate part
    // (kbps • depth • rate), assembled by updateQualityChip().
    private String qualityFormatText = "";
    private String qualityRateText = "";
    private String qualityDetailText = "";
    private Observer<List<Child>> radioMixObserver;
    private final com.eddyizm.tempus.repository.SongRepository songRepository =
            new com.eddyizm.tempus.repository.SongRepository();
    private String albumFetchedForSongId;
    private String fetchedAlbumForSongId;
    private String fetchedAlbumName;
    private String lastArtistAlbumSongId;
    private LiveData<com.eddyizm.tempus.subsonic.models.Child> albumFetchLive;
    private Observer<com.eddyizm.tempus.subsonic.models.Child> albumFetchObserver;

    private MainActivity activity;
    private PlayerBottomSheetViewModel playerBottomSheetViewModel;
    private ListenableFuture<MediaBrowser> mediaBrowserListenableFuture;

    private MediaService.LocalBinder mediaServiceBinder;
    private boolean isServiceBound = false;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        bind = InnerFragmentPlayerControllerBinding.inflate(inflater, container, false);
        View view = bind.getRoot();

        playerBottomSheetViewModel = new ViewModelProvider(requireActivity()).get(PlayerBottomSheetViewModel.class);

        init();
        remotePlayer = new com.eddyizm.tempus.lan.LanPlayerAdapter();
        // Settings is a fragment in this activity, so a flipped switch is heard here rather than on resume.
        com.eddyizm.tempus.App.getInstance().getPreferences().registerOnSharedPreferenceChangeListener(lanSwitchListener);
        com.eddyizm.tempus.lan.LanRemoteSession.state().observe(getViewLifecycleOwner(), state -> refreshPlaybackDestination());
        com.eddyizm.tempus.lan.LanRemoteSession.queueState().observe(getViewLifecycleOwner(), queue -> refreshPlaybackDestination());
        initTrackMenuButton();
        initQuickActionView();
        initCoverLyricsSlideView();
        initMediaListenable();

        // Sync UI immediately in case a timer survived a rotation.
        updateSleepTimerUI();

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        initializeBrowser();
        bindMediaController();
    }

    @Override
    public void onStop() {
        releaseBrowser();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        com.eddyizm.tempus.App.getInstance().getPreferences().unregisterOnSharedPreferenceChangeListener(lanSwitchListener);
        if (bind != null) bind.nowPlayingMediaControllerView.setPlayer(null);
        if (remotePlayer != null) remotePlayer.release();
        remotePlayer = null;
        bind = null;
    }

    private void refreshPlaybackDestination() {
        if (bind == null || remotePlayer == null) return;
        updateRemoteToggleVisibility();
        if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) {
            remotePlayer.refresh();
            bind.nowPlayingMediaControllerView.setPlayer(remotePlayer);
            com.eddyizm.tempus.lan.LanRemoteState state = com.eddyizm.tempus.lan.LanRemoteSession.current();
            viewRemoteToggle.setText(getString(R.string.lan_operating_on, state.getName()));
            viewRemoteToggle.setContentDescription(getString(R.string.lan_controlling, state.getName()));
            viewRemoteToggle.setSelected(true);
            bind.nowPlayingMediaControllerView.setShowShuffleButton(true);
            bind.nowPlayingMediaControllerView.setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL | RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE);
            bind.nowPlayingMediaControllerView.setShowRewindButton(false);
            bind.nowPlayingMediaControllerView.setShowFastForwardButton(false);
            bind.nowPlayingMediaControllerView.setShowPreviousButton(true);
            bind.nowPlayingMediaControllerView.setShowNextButton(true);
            skipSilenceToggleButton.setVisibility(View.GONE);
            buttonFavorite.setVisibility(View.VISIBLE);
            var displayedSong = playerBottomSheetViewModel.getLiveMedia().getValue();
            buttonFavorite.setEnabled(displayedSong != null && Objects.equals(displayedSong.getId(), state.getMediaId()));
            renderingRemote = true;
            try {
                MediaMetadata metadata = com.eddyizm.tempus.lan.LanPlayerAdapter.metadata(com.eddyizm.tempus.lan.LanRemoteSession.currentSong());
                setMetadata(metadata);
                setMediaInfo(metadata);
                playbackSpeedButton.setText(getString(R.string.player_playback_speed, state.getSpeed()));
                playbackSpeedButton.setVisibility(state.getSpeed() != 1.0f ? View.VISIBLE : View.GONE);
                updateSleepTimerUI();
            } finally { renderingRemote = false; }
        } else {
            viewRemoteToggle.setText(R.string.lan_play_on);
            viewRemoteToggle.setContentDescription(getString(R.string.lan_play_on));
            viewRemoteToggle.setSelected(false);
            buttonFavorite.setEnabled(true);
            MediaBrowser browser = getBrowser();
            if (browser != null) {
                bind.nowPlayingMediaControllerView.setPlayer(browser);
                setMediaControllerUI(browser);
                setMetadata(browser.getMediaMetadata());
                setMediaInfo(browser.getMediaMetadata());
            }
        }
    }

    private void init() {
        playerMediaCoverViewPager = bind.getRoot().findViewById(R.id.player_media_cover_view_pager);
        buttonFavorite = bind.getRoot().findViewById(R.id.button_favorite);
        playerOverflowButton = bind.getRoot().findViewById(R.id.player_overflow_button);
        playerMediaTitleLabel = bind.getRoot().findViewById(R.id.player_media_title_label);
        playerArtistNameLabel = bind.getRoot().findViewById(R.id.player_artist_name_label);
        playerArtistAlbumSeparatorLabel = bind.getRoot().findViewById(R.id.player_artist_album_separator);
        playerAlbumNameLabel = bind.getRoot().findViewById(R.id.player_album_name_label);
        playbackSpeedButton = bind.getRoot().findViewById(R.id.player_playback_speed_button);
        skipSilenceToggleButton = bind.getRoot().findViewById(R.id.player_skip_silence_toggle_button);
        playerFormatChip = bind.getRoot().findViewById(R.id.player_format_chip);
        playerRateChip = bind.getRoot().findViewById(R.id.player_rate_chip);
        playerQualityChip = bind.getRoot().findViewById(R.id.player_quality_chip);
        playerQuickActionView = bind.getRoot().findViewById(R.id.player_quick_action_view);
        playerOpenQueueButton = bind.getRoot().findViewById(R.id.player_open_queue_button);
        playerOpenLyricsButton = bind.getRoot().findViewById(R.id.player_open_lyrics_button);
        playerOpenRadioButton = bind.getRoot().findViewById(R.id.player_open_radio_button);
        playerOpenDevicesContainer = bind.getRoot().findViewById(R.id.player_open_devices_container);
        playerOpenDevicesButton = bind.getRoot().findViewById(R.id.player_open_devices_button);
        playerOpenDevicesLabel = bind.getRoot().findViewById(R.id.player_open_devices_label);
        playerTrackInfo = bind.getRoot().findViewById(R.id.player_info_track);
        assetLinkChipGroup = bind.getRoot().findViewById(R.id.asset_link_chip_group);
        playerSongLinkChip = bind.getRoot().findViewById(R.id.asset_link_song_chip);
        playerAlbumLinkChip = bind.getRoot().findViewById(R.id.asset_link_album_chip);
        playerArtistLinkChip = bind.getRoot().findViewById(R.id.asset_link_artist_chip);
        sleepTimerChip = bind.getRoot().findViewById(R.id.player_sleep_timer_chip);
        viewRemoteToggle = bind.getRoot().findViewById(R.id.player_remote_toggle);
        viewRemoteToggle.setOnClickListener(v -> com.eddyizm.tempus.lan.LanDevicePicker.toggle(requireActivity()));
    }

    private void initTrackMenuButton() {
        if (playerOverflowButton != null) {
            playerOverflowButton.setOnClickListener(v -> showTrackMenu());
        }
    }

    /**
     * The ⋮ menu is the regular track menu (SongBottomSheetDialog) in player mode:
     * Play next / Add to queue hidden, player-only rows appended.
     */
    private void showTrackMenu() {
        Child song = playerBottomSheetViewModel.getLiveMedia().getValue();
        if (song == null) return;
        Bundle bundle = new Bundle();
        bundle.putParcelable(Constants.TRACK_OBJECT, song);
        bundle.putBoolean(Constants.PLAYER_MODE, true);
        com.eddyizm.tempus.ui.fragment.bottomsheetdialog.SongBottomSheetDialog dialog =
                new com.eddyizm.tempus.ui.fragment.bottomsheetdialog.SongBottomSheetDialog();
        dialog.setArguments(bundle);
        dialog.show(requireActivity().getSupportFragmentManager(), null);
    }

    private void initQuickActionView() {
        playerQuickActionView.setVisibility(Preferences.getQuickActionVisible() ? View.VISIBLE : View.GONE);
        updateQueueButtonTint(false);

        playerOpenQueueButton.setOnClickListener(view -> {
            PlayerBottomSheetFragment playerBottomSheetFragment = (PlayerBottomSheetFragment) requireActivity()
                    .getSupportFragmentManager().findFragmentByTag("PlayerBottomSheet");
            if (playerBottomSheetFragment != null) {
                playerBottomSheetFragment.goToQueuePage();
            }
        });
        playerOpenDevicesButton.setOnClickListener(view ->
                com.eddyizm.tempus.ui.devices.DevicesSheetHost.show(requireActivity()));
        Runnable showDevice = () -> com.eddyizm.tempus.ui.devices.DevicesButton.show(
                playerOpenDevicesButton, playerOpenDevicesLabel, this::setTextIfChanged);
        showDevice.run();
        updateDevicesButtonVisibility();
        com.eddyizm.tempus.ui.devices.DevicesButton.watch(getViewLifecycleOwner(), requireContext(), showDevice);
        playerOpenLyricsButton.setOnClickListener(view -> {
            int currentItem = playerMediaCoverViewPager.getCurrentItem();
            if (currentItem == 0) {
                playerMediaCoverViewPager.setCurrentItem(1, true);
            } else if (currentItem == 1) {
                playerMediaCoverViewPager.setCurrentItem(0, true);
            }
        });
        playerOpenRadioButton.setOnClickListener(view -> startRadio());
    }

    /**
     * Radio = instant mix from the current track that replaces the queue (the one
     * behavior the track menu's "Instant mix" always had). Multiple clicks replace
     * the previous pending observer so a fast re-tap cannot fire startQueue twice.
     */
    private void startRadio() {
        Child song = playerBottomSheetViewModel.getLiveMedia().getValue();
        if (song == null) return;
        ListenableFuture<MediaBrowser> future = activity.getMediaBrowserListenableFuture();
        if (future == null) return;
        Toast.makeText(requireContext(), R.string.bottom_sheet_generating_instant_mix, Toast.LENGTH_SHORT).show();

        LiveData<List<Child>> mix = playerBottomSheetViewModel.getMediaInstantMix(getViewLifecycleOwner(), song);
        if (radioMixObserver != null) {
            mix.removeObserver(radioMixObserver);
        }
        radioMixObserver = media -> {
            if (media == null || media.isEmpty() || !isAdded()) return;
            MusicUtil.ratingFilter(media);
            MediaManager.startQueue(future, media, 0);
        };
        mix.observe(getViewLifecycleOwner(), radioMixObserver);
    }

    private void initializeBrowser() {
        mediaBrowserListenableFuture = new MediaBrowser.Builder(requireContext(),
                new SessionToken(requireContext(), new ComponentName(requireContext(), MediaService.class)))
                .buildAsync();
    }

    private void releaseBrowser() {
        SleepTimerManager.getInstance().setTickListener(null);
        MediaBrowser.releaseFuture(mediaBrowserListenableFuture);
    }

    private void bindMediaController() {
        mediaBrowserListenableFuture.addListener(() -> {
            try {
                MediaBrowser mediaBrowser = mediaBrowserListenableFuture.get();

                bind.nowPlayingMediaControllerView.setPlayer(com.eddyizm.tempus.lan.LanRemoteSession.isActive() ? remotePlayer : mediaBrowser);
                mediaBrowser.setShuffleModeEnabled(Preferences.isShuffleModeEnabled());
                mediaBrowser.setRepeatMode(Preferences.getRepeatMode());
                setMediaControllerListener(mediaBrowser);
                initSleepTimerButton(mediaBrowser);
                initPlaybackSpeedButton(mediaBrowser);
                refreshPlaybackDestination();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, MoreExecutors.directExecutor());
    }

    private void setMediaControllerListener(MediaBrowser mediaBrowser) {
        setMediaControllerUI(mediaBrowser);
        setMetadata(mediaBrowser.getMediaMetadata());
        setMediaInfo(mediaBrowser.getMediaMetadata());

        mediaBrowser.addListener(new Player.Listener() {
            @Override
            public void onMediaMetadataChanged(@NonNull MediaMetadata mediaMetadata) {
                setMediaControllerUI(mediaBrowser);
                setMetadata(mediaMetadata);
                setMediaInfo(mediaMetadata);
            }

            @Override
            public void onTracksChanged(@NonNull Tracks tracks) {
                setMediaFormatFromFileReturnedByServer();
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    setMediaFormatFromFileReturnedByServer();
                }
            }

            @Override
            public void onShuffleModeEnabledChanged(boolean shuffleModeEnabled) {
                Preferences.setShuffleModeEnabled(shuffleModeEnabled);
            }

            @Override
            public void onRepeatModeChanged(int repeatMode) {
                Preferences.setRepeatMode(repeatMode);
            }
        });
    }

    private void setMetadata(MediaMetadata mediaMetadata) {
        if (bind == null || (com.eddyizm.tempus.lan.LanRemoteSession.isActive() && !renderingRemote)) return;
        String type = mediaMetadata.extras != null ? mediaMetadata.extras.getString("type") : null;

        if (Objects.equals(type, Constants.MEDIA_TYPE_RADIO)) {
            // For radio: always read from extras first (radioArtist, radioTitle,
            // stationName)
            // MediaMetadata.title/artist are formatted for notification
            String stationName = mediaMetadata.extras != null
                    ? mediaMetadata.extras.getString("stationName",
                            mediaMetadata.artist != null ? String.valueOf(mediaMetadata.artist) : "")
                    : mediaMetadata.artist != null ? String.valueOf(mediaMetadata.artist) : "";

            String artist = mediaMetadata.extras != null
                    ? mediaMetadata.extras.getString("radioArtist", "")
                    : "";

            String title = mediaMetadata.extras != null
                    ? mediaMetadata.extras.getString("radioTitle", "")
                    : "";

            // Format: "Artist - Song" or fallback to title or station name
            String mainTitle;
            if (!TextUtils.isEmpty(artist) && !TextUtils.isEmpty(title)) {
                mainTitle = artist + " - " + title;
            } else if (!TextUtils.isEmpty(title)) {
                mainTitle = title;
            } else if (!TextUtils.isEmpty(artist)) {
                mainTitle = artist;
            } else {
                mainTitle = stationName;
            }

            setTextIfChanged(playerMediaTitleLabel, mainTitle);

            playerMediaTitleLabel.setSelected(true);

            playerMediaTitleLabel.setVisibility(!TextUtils.isEmpty(mainTitle) ? View.VISIBLE : View.GONE);

            updateArtistAlbumLine(mediaMetadata, null);
            return;
        }

        setTextIfChanged(playerMediaTitleLabel,
                Preferences.getTrackNumberVisible()
                        && mediaMetadata.trackNumber != null
                        && !String.valueOf(mediaMetadata.trackNumber).isEmpty()
                                ? String.format("%02d", mediaMetadata.trackNumber) + ". "
                                        + String.valueOf(mediaMetadata.title)
                                : String.valueOf(mediaMetadata.title));

        playerMediaTitleLabel.setSelected(true);

        playerMediaTitleLabel.setVisibility(
                mediaMetadata.title != null && !Objects.equals(mediaMetadata.title, "") ? View.VISIBLE : View.GONE);

        updateArtistAlbumLine(mediaMetadata, null);
    }

    private void setTextIfChanged(TextView label, CharSequence text) {
        // Remote position updates arrive every second. Reassigning the same
        // title restarts Android's marquee before it can begin scrolling.
        if (!TextUtils.equals(label.getText(), text)) label.setText(text);
    }

    private void setMediaInfo(MediaMetadata mediaMetadata) {
        if (bind == null || (com.eddyizm.tempus.lan.LanRemoteSession.isActive() && !renderingRemote)) return;
        MediaBrowser browser = getBrowser();
        boolean isLocal = !com.eddyizm.tempus.lan.LanRemoteSession.isActive() && MusicUtil.isCurrentTrackLocal(browser);
        if (browser != null && browser.getCurrentMediaItem() != null) {
            android.net.Uri currentUri = browser.getCurrentMediaItem().requestMetadata.mediaUri;
            Log.d(TAG, "Playback source: id=" + browser.getCurrentMediaItem().mediaId
                    + ", uriScheme=" + (currentUri != null ? currentUri.getScheme() : null)
                    + ", local=" + isLocal
                    + ", suffix=" + (mediaMetadata.extras != null
                            ? mediaMetadata.extras.getString("suffix") : null));
        }

        if (mediaMetadata.extras != null) {
            String extension = mediaMetadata.extras.getString("suffix", getString(R.string.player_unknown_format));
            int rawBitrate = mediaMetadata.extras.getInt("bitrate", 0);
            String bitrate = rawBitrate != 0 ? rawBitrate + "kbps" : "Original";
            String samplingRate = mediaMetadata.extras.getInt("samplingRate", 0) != 0
                    ? new java.text.DecimalFormat("0.#").format(mediaMetadata.extras.getInt("samplingRate", 0) / 1000.0)
                            + "kHz"
                    : "";
            String bitDepth = mediaMetadata.extras.getInt("bitDepth", 0) != 0
                    ? mediaMetadata.extras.getInt("bitDepth", 0) + "b"
                    : "";

            qualityFormatText = extension;

            // File type / rate / quality are separate pills now (owner note
            // 2026-12-08): rate = bitrate, quality = depth + sample rate.
            qualityRateText = bitrate.equals("Original") && !isLocal ? "" : bitrate;
            List<String> qualityItems = new ArrayList<>();
            if (!bitDepth.trim().isEmpty())
                qualityItems.add(bitDepth);
            if (!samplingRate.trim().isEmpty())
                qualityItems.add(samplingRate);
            qualityDetailText = TextUtils.join(" • ", qualityItems);
            updateQualityChips();
        }

        if (!isLocal) {
            setMediaFormatFromFileReturnedByServer();
        }

        playerTrackInfo.setOnClickListener(view -> {
            TrackInfoDialog dialog = new TrackInfoDialog(mediaMetadata);
            dialog.show(activity.getSupportFragmentManager(), null);
        });

        playerFormatChip.setOnClickListener(view -> {
            TrackInfoDialog dialog = new TrackInfoDialog(mediaMetadata);
            dialog.show(activity.getSupportFragmentManager(), null);
        });
    }

    private void applyAlbumName(String name, String songId) {
        if (TextUtils.isEmpty(name) || TextUtils.isEmpty(songId)) return;
        fetchedAlbumForSongId = songId;
        fetchedAlbumName = name;
        if (playerAlbumNameLabel == null || bind == null) return;
        // another track took over while the answer was out?
        com.eddyizm.tempus.subsonic.models.Child liveNow =
                playerBottomSheetViewModel.getLiveMedia().getValue();
        if (liveNow == null || !songId.equals(liveNow.getId())) return;
        playerAlbumNameLabel.setText(name);
        playerAlbumNameLabel.setSelected(true); // keep the marquee running
        playerAlbumNameLabel.setVisibility(View.VISIBLE);
        playerArtistAlbumSeparatorLabel.setVisibility(
                !TextUtils.isEmpty(playerArtistNameLabel.getText()) ? View.VISIBLE : View.GONE);
    }

    private void updateQualityChips() {
        if (playerFormatChip == null) return;
        playerFormatChip.setText(qualityFormatText != null && !qualityFormatText.isEmpty()
                ? qualityFormatText
                : getString(R.string.player_unknown_format));
        boolean detailVisible = Preferences.getBitrateVisible();
        playerRateChip.setVisibility(qualityRateText != null && !qualityRateText.isEmpty() && detailVisible
                ? View.VISIBLE : View.GONE);
        playerRateChip.setText(qualityRateText != null ? qualityRateText : "");
        playerQualityChip.setVisibility(qualityDetailText != null && !qualityDetailText.isEmpty() && detailVisible
                ? View.VISIBLE : View.GONE);
        playerQualityChip.setText(qualityDetailText != null ? qualityDetailText : "");
    }

    private MediaBrowser getBrowser() {
        if (mediaBrowserListenableFuture == null || !mediaBrowserListenableFuture.isDone()) return null;
        try {
            return mediaBrowserListenableFuture.get();
        } catch (Exception e) {
            Log.e(TAG, "Unable to resolve media browser", e);
            return null;
        }
    }

    private void setMediaFormatFromFileReturnedByServer() {
        if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) return;
        if (playerFormatChip == null) return;

        MediaBrowser browser = getBrowser();
        // Guard against local files here too: onTracksChanged also calls this, and a local
        // file's format comes from its metadata in setMediaInfo, not the decoder label.
        if (MusicUtil.isCurrentTrackLocal(browser)) return;

        Format format = MusicUtil.getCurrentAudioFormat(browser);
        if (format == null) return;

        // A renderer's unknown format says nothing about the stream, and it carries no bitrate.
        boolean renderer = UpnpPlayer.FORMAT_ID.equals(format.id);
        if (renderer && MimeTypes.AUDIO_UNKNOWN.equals(format.sampleMimeType)) return;

        String actual = MusicUtil.audioFormatLabel(format.sampleMimeType);
        // A renderer plays the server's file, not a transcoded download.
        String original = renderer
                ? MusicUtil.sourceSuffix(browser.getMediaMetadata().extras)
                : MusicUtil.getCurrentOriginalSuffix(browser);
        boolean transcoded = MusicUtil.isTranscodedFormat(actual, original);
        String currentMediaId = browser.getCurrentMediaItem() != null
                ? browser.getCurrentMediaItem().mediaId : "unknown";
        Log.d(TAG, "Playback decoder: id=" + currentMediaId
                + ", mime=" + format.sampleMimeType
                + ", sourceSuffix=" + original
                + ", transcoded=" + transcoded);

        if (actual != null && !actual.isEmpty()) {
            qualityFormatText = transcoded
                    ? actual + " (" + getString(R.string.player_transcoding) + ")"
                    : actual;
        }

        if (Objects.equals(browser.getMediaMetadata().extras.getString("type"), Constants.MEDIA_TYPE_RADIO)) {
            qualityRateText = (format.bitrate / 1000) + "kbps";
        } else if (format.bitrate != Format.NO_VALUE && format.bitrate > 0) {
            if (transcoded) {
                qualityRateText = (format.bitrate / 1000) + "kbps";
            }
        } else if (transcoded) {
            String targetBitrate = MusicUtil.getBitratePreference();
            qualityRateText = !targetBitrate.equals("0") ? targetBitrate + "kbps" : "";
        }
        updateQualityChips();

    }

    /**
     * The line under the title: the artist stays anchored and always full, and
     * the release marquees when it overflows. Each part is link-colored and
     * tappable when its id exists, plain otherwise; radio shows the plain
     * station name.
     */
    private void updateArtistAlbumLine(MediaMetadata mediaMetadata, String fetchedAlbumOverride) {
        if (playerArtistNameLabel == null || playerAlbumNameLabel == null) return;
        String mediaType = mediaMetadata.extras != null
                ? mediaMetadata.extras.getString("type", Constants.MEDIA_TYPE_MUSIC)
                : Constants.MEDIA_TYPE_MUSIC;
        if (!Constants.MEDIA_TYPE_MUSIC.equals(mediaType)) {
            // Radio: no album/artist pages - plain station name, no links.
            bindAssetLinkView(playerArtistNameLabel, null);
            playerArtistNameLabel.setText(mediaMetadata.artist != null ? String.valueOf(mediaMetadata.artist) : "");
            playerArtistNameLabel.setVisibility(TextUtils.isEmpty(mediaMetadata.artist) ? View.GONE : View.VISIBLE);
            bindAssetLinkView(playerAlbumNameLabel, null);
            playerAlbumNameLabel.setVisibility(View.GONE);
            playerArtistAlbumSeparatorLabel.setVisibility(View.GONE);
            return;
        }

        String songId = mediaMetadata.extras != null ? mediaMetadata.extras.getString("id") : null;
        String albumId = mediaMetadata.extras != null ? mediaMetadata.extras.getString("albumId") : null;
        String artistId = mediaMetadata.extras != null ? mediaMetadata.extras.getString("artistId") : null;

        // The asset-link chip row has been dead upstream: <include android:id> on
        // player_asset_link_row overrides the ChipGroup root's own
        // asset_link_chip_group id, so assetLinkChipGroup was always null. The
        // chip row stays behind this guard until that quirk is fixed upstream.
        if (assetLinkChipGroup != null) {
            bindAssetLinkChip(playerSongLinkChip, AssetLinkUtil.TYPE_SONG, songId);
            bindAssetLinkChip(playerAlbumLinkChip, AssetLinkUtil.TYPE_ALBUM, albumId);
            bindAssetLinkChip(playerArtistLinkChip, AssetLinkUtil.TYPE_ARTIST, artistId);
            syncAssetLinkGroupVisibility();
        }

        String artistName = mediaMetadata.artist != null ? String.valueOf(mediaMetadata.artist) : "";
        CharSequence albumTitle = mediaMetadata.extras != null ? mediaMetadata.extras.getString("album") : null;
        if (TextUtils.isEmpty(albumTitle)) albumTitle = mediaMetadata.albumTitle;
        if (TextUtils.isEmpty(albumTitle)) {
            // fall back to the playing track object, which always carries the album
            com.eddyizm.tempus.subsonic.models.Child liveMedia = playerBottomSheetViewModel.getLiveMedia().getValue();
            String mediaId = mediaMetadata.extras != null ? mediaMetadata.extras.getString("id") : null;
            if (liveMedia != null && liveMedia.getAlbum() != null
                    && (mediaId == null || mediaId.equals(liveMedia.getId()))) {
                albumTitle = liveMedia.getAlbum();
            }
        }
        if (TextUtils.isEmpty(albumTitle) && fetchedAlbumForSongId != null
                && fetchedAlbumForSongId.equals(songId) && fetchedAlbumName != null) {
            albumTitle = fetchedAlbumName;
        }
        if (songId != null && !songId.isEmpty()) {
            lastArtistAlbumSongId = songId;
        }

        // Artist: anchored, always full; tappable when the id gives it a page.
        AssetLinkUtil.AssetLink artistLink = AssetLinkUtil.buildAssetLink(AssetLinkUtil.TYPE_ARTIST, artistId);
        bindAssetLinkView(playerArtistNameLabel, artistLink);
        setupCopyTextOnLongTap(playerArtistNameLabel);
        playerArtistNameLabel.setText(artistName);
        playerArtistNameLabel.setVisibility(TextUtils.isEmpty(artistName) ? View.GONE : View.VISIBLE);

        // Release: fills the rest of the line and marquees when it overflows;
        // tappable when the albumId gives it a page.
        AssetLinkUtil.AssetLink songLink = AssetLinkUtil.buildAssetLink(AssetLinkUtil.TYPE_SONG, songId);
        AssetLinkUtil.AssetLink albumLink = AssetLinkUtil.buildAssetLink(AssetLinkUtil.TYPE_ALBUM, albumId);
        // The artwork itself is inert now: the overlay is gone and navigation
        // lives in the title and this line.
        bindAssetLinkView(playerMediaCoverViewPager, null);
        bindAssetLinkView(playerMediaTitleLabel, songLink);
        if (songLink != null) {
            playerMediaTitleLabel.setOnClickListener(v -> showTrackMenu());
            setupCopyTextOnLongTap(playerMediaTitleLabel);
        }

        bindAssetLinkView(playerAlbumNameLabel, albumLink);
        setupCopyTextOnLongTap(playerAlbumNameLabel);
        boolean hasAlbum = !TextUtils.isEmpty(albumTitle);
        playerAlbumNameLabel.setText(hasAlbum ? String.valueOf(albumTitle) : "");
        playerAlbumNameLabel.setSelected(hasAlbum); // the marquee only runs while selected
        playerAlbumNameLabel.setVisibility(hasAlbum ? View.VISIBLE : View.GONE);
        playerArtistAlbumSeparatorLabel.setVisibility(
                !TextUtils.isEmpty(artistName) && hasAlbum ? View.VISIBLE : View.GONE);

        // Saved-queue and instant-mix items can lose the album field entirely
        // (device-verified 2026-12-08: title + artist present, album absent in the
        // Child AND in the mapped extras). Fetch the full song once per song id
        // and fill the label when it lands.
        if (!hasAlbum && songId != null && !songId.isEmpty()
                && !songId.equals(albumFetchedForSongId)
                && !com.eddyizm.tempus.util.NetworkUtil.isOffline()) {
            albumFetchedForSongId = songId;
            if (albumFetchObserver != null && albumFetchLive != null) {
                albumFetchLive.removeObserver(albumFetchObserver);
            }
            albumFetchLive = songRepository.getSong(songId);
            albumFetchObserver = full -> {
                if (full == null) return;
                albumFetchLive.removeObserver(albumFetchObserver);
                if (bind == null || TextUtils.isEmpty(full.getAlbum())) return;
                // another track took over while the answer was out?
                com.eddyizm.tempus.subsonic.models.Child liveNow =
                        playerBottomSheetViewModel.getLiveMedia().getValue();
                if (liveNow == null || !songId.equals(liveNow.getId())) return;
                applyAlbumName(full.getAlbum(), songId);
            };
            albumFetchLive.observe(getViewLifecycleOwner(), albumFetchObserver);
        }
    }

    private AssetLinkUtil.AssetLink bindAssetLinkChip(Chip chip, String type, String id) {
        if (chip == null)
            return null;
        if (TextUtils.isEmpty(id)) {
            clearAssetLinkChip(chip);
            return null;
        }

        String label = getString(AssetLinkUtil.getLabelRes(type));
        AssetLinkUtil.AssetLink assetLink = AssetLinkUtil.buildAssetLink(type, id);
        if (assetLink == null) {
            clearAssetLinkChip(chip);
            return null;
        }

        chip.setText(getString(R.string.asset_link_chip_text, label, assetLink.id));
        chip.setVisibility(View.VISIBLE);

        chip.setOnClickListener(v -> {
            if (assetLink != null) {
                activity.openAssetLink(assetLink);
            }
        });

        chip.setOnLongClickListener(v -> {
            if (assetLink != null) {
                AssetLinkUtil.copyToClipboard(requireContext(), assetLink);
                Toast.makeText(requireContext(), getString(R.string.asset_link_copied_toast, id), Toast.LENGTH_SHORT)
                        .show();
            }
            return true;
        });

        return assetLink;
    }

    private void clearAssetLinkChip(Chip chip) {
        if (chip == null)
            return;
        chip.setVisibility(View.GONE);
        chip.setText("");
        chip.setOnClickListener(null);
        chip.setOnLongClickListener(null);
    }

    private void bindAssetLinkView(View view, AssetLinkUtil.AssetLink assetLink) {
        if (view == null)
            return;
        if (assetLink == null) {
            AssetLinkUtil.clearLinkAppearance(view);
            view.setOnClickListener(null);
            view.setOnLongClickListener(null);
            view.setClickable(false);
            view.setLongClickable(false);
            return;
        }

        view.setClickable(true);
        view.setLongClickable(true);
        AssetLinkUtil.applyLinkAppearance(view);
        view.setOnClickListener(v -> {
            boolean collapse = !AssetLinkUtil.TYPE_SONG.equals(assetLink.type);
            activity.openAssetLink(assetLink, collapse);
        });
        view.setOnLongClickListener(v -> {
            AssetLinkUtil.copyToClipboard(requireContext(), assetLink);
            Toast.makeText(requireContext(), getString(R.string.asset_link_copied_toast, assetLink.id),
                    Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    private void syncAssetLinkGroupVisibility() {
        if (assetLinkChipGroup == null)
            return;
        boolean hasVisible = false;
        for (int i = 0; i < assetLinkChipGroup.getChildCount(); i++) {
            View child = assetLinkChipGroup.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE) {
                hasVisible = true;
                break;
            }
        }
        assetLinkChipGroup.setVisibility(hasVisible ? View.VISIBLE : View.GONE);
    }

    private void setMediaControllerUI(MediaBrowser mediaBrowser) {
        if (bind == null || com.eddyizm.tempus.lan.LanRemoteSession.isActive()) return;
        initPlaybackSpeedButton(mediaBrowser);

        if (mediaBrowser.getMediaMetadata().extras != null) {
            switch (mediaBrowser.getMediaMetadata().extras.getString("type", Constants.MEDIA_TYPE_MUSIC)) {
                case Constants.MEDIA_TYPE_PODCAST:
                    bind.nowPlayingMediaControllerView.setShowShuffleButton(false);
                    bind.nowPlayingMediaControllerView.setShowRewindButton(true);
                    bind.nowPlayingMediaControllerView.setShowPreviousButton(false);
                    bind.nowPlayingMediaControllerView.setShowNextButton(false);
                    bind.nowPlayingMediaControllerView.setShowFastForwardButton(true);
                    bind.nowPlayingMediaControllerView.setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_NONE);
                    bind.getRoot().findViewById(R.id.player_skip_silence_toggle_button).setVisibility(View.VISIBLE);
                    bind.getRoot().findViewById(R.id.button_favorite).setVisibility(View.GONE);
                    setPlaybackParameters(mediaBrowser);
                    break;
                case Constants.MEDIA_TYPE_RADIO:
                    bind.nowPlayingMediaControllerView.setShowShuffleButton(false);
                    bind.nowPlayingMediaControllerView.setShowRewindButton(false);
                    bind.nowPlayingMediaControllerView.setShowPreviousButton(false);
                    bind.nowPlayingMediaControllerView.setShowNextButton(false);
                    bind.nowPlayingMediaControllerView.setShowFastForwardButton(false);
                    bind.nowPlayingMediaControllerView.setRepeatToggleModes(RepeatModeUtil.REPEAT_TOGGLE_MODE_NONE);
                    bind.getRoot().findViewById(R.id.player_skip_silence_toggle_button).setVisibility(View.GONE);
                    bind.getRoot().findViewById(R.id.button_favorite).setVisibility(View.GONE);
                    setPlaybackParameters(mediaBrowser);
                    break;
                case Constants.MEDIA_TYPE_MUSIC:
                default:
                    bind.nowPlayingMediaControllerView.setShowShuffleButton(true);
                    bind.nowPlayingMediaControllerView.setShowRewindButton(false);
                    bind.nowPlayingMediaControllerView.setShowPreviousButton(true);
                    bind.nowPlayingMediaControllerView.setShowNextButton(true);
                    bind.nowPlayingMediaControllerView.setShowFastForwardButton(false);
                    bind.nowPlayingMediaControllerView.setRepeatToggleModes(
                            RepeatModeUtil.REPEAT_TOGGLE_MODE_ALL | RepeatModeUtil.REPEAT_TOGGLE_MODE_ONE);
                    bind.getRoot().findViewById(R.id.player_skip_silence_toggle_button).setVisibility(View.GONE);
                    bind.getRoot().findViewById(R.id.button_favorite).setVisibility(View.VISIBLE);
                    setPlaybackParameters(mediaBrowser);
                    break;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Sleep timer
    // -------------------------------------------------------------------------

    /**
     * Wire up the sleep timer button click listener and connect the
     * {@link SleepTimerManager} tick callback so that:
     * - the countdown label refreshes every second, and
     * - the player pauses automatically when the timer expires.
     */
    private void initSleepTimerButton(MediaBrowser mediaBrowser) {
        sleepTimerChip.setOnClickListener(v -> {
            SleepTimerDialog dialog = new SleepTimerDialog();
            dialog.setSleepTimerListener(new SleepTimerDialog.SleepTimerListener() {
                @Override
                public void onTimerSet(int minutes) {
                    if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) { com.eddyizm.tempus.lan.LanRemoteSession.sleepTimer("minutes", minutes); return; }
                    SleepTimerManager.getInstance().startTimer(minutes);
                    connectSleepTimerTick(mediaBrowser);
                }

                @Override
                public void onTimerCancelled() {
                    if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) { com.eddyizm.tempus.lan.LanRemoteSession.sleepTimer("cancel", 0); return; }
                    SleepTimerManager.getInstance().cancelTimer();
                    updateSleepTimerUI();
                }

                @Override
                public void onEndOfTrackSet() {
                    if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) { com.eddyizm.tempus.lan.LanRemoteSession.sleepTimer("end", 0); return; }
                    SleepTimerManager.getInstance().startEndOfTrack();
                    connectSleepTimerTick(mediaBrowser);
                }
            });
            dialog.show(requireActivity().getSupportFragmentManager(), null);
        });

        connectSleepTimerTick(mediaBrowser);
    }

    /**
     * (Re-)registers the UI tick listener with {@link SleepTimerManager}.
     * Called on first bind and whenever the fragment reconnects after rotation.
     * Fade-out and pause are now handled by BaseMediaService via its own
     * ServiceActionListener — this callback only refreshes the UI label.
     */
    private void connectSleepTimerTick(MediaBrowser mediaBrowser) {
        SleepTimerManager.getInstance().setTickListener(expired -> updateSleepTimerUI());
    }

    /**
     * Refreshes the sleep timer countdown chip: visible only while a timer runs.
     * Safe to call from any thread because {@link SleepTimerManager} always
     * invokes the tick listener on the main thread.
     */
    private void updateSleepTimerUI() {
        if (sleepTimerChip == null)
            return;

        boolean remote = com.eddyizm.tempus.lan.LanRemoteSession.isActive();
        com.eddyizm.tempus.lan.LanRemoteState remoteState = com.eddyizm.tempus.lan.LanRemoteSession.current();
        boolean active = remote ? remoteState.getTimerActive() : SleepTimerManager.getInstance().isActive();

        if (active) {
            boolean isEndOfTrack = remote ? remoteState.getTimerEndOfTrack() : SleepTimerManager.getInstance().isEndOfTrack();
            String label = isEndOfTrack
                    ? getString(R.string.sleep_timer_end_of_track_label)
                    : remote ? remoteState.getTimerRemaining() : SleepTimerManager.getInstance().getRemainingFormatted();
            sleepTimerChip.setText(label);
            sleepTimerChip.setVisibility(View.VISIBLE);
        } else {
            sleepTimerChip.setVisibility(View.GONE);
        }
    }

    private void initCoverLyricsSlideView() {
        playerMediaCoverViewPager.setOrientation(ViewPager2.ORIENTATION_HORIZONTAL);
        playerMediaCoverViewPager.setAdapter(new PlayerControllerHorizontalPager(this));
        playerMediaCoverViewPager.setUserInputEnabled(false);
        playerMediaCoverViewPager.setNestedScrollingEnabled(false);
        if (playerMediaCoverViewPager.getChildCount() > 0) {
            playerMediaCoverViewPager.getChildAt(0).setNestedScrollingEnabled(false);
        }

        playerMediaCoverViewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);

                if (getParentFragment() instanceof PlayerBottomSheetFragment) {
                    ((PlayerBottomSheetFragment) getParentFragment()).updateBottomSheetDraggableState();
                } else if (position == 0) {
                    activity.setBottomSheetDraggableState(true);
                } else if (position == 1) {
                    activity.setBottomSheetDraggableState(false);
                }
                if (position == 0) {
                    playerMediaCoverViewPager.setUserInputEnabled(false);
                    updateLyricsButtonTint(false);
                } else if (position == 1) {
                    playerMediaCoverViewPager.setUserInputEnabled(true);
                    updateLyricsButtonTint(true);
                }
            }
        });
    }

    private void updateLyricsButtonTint(boolean isLyricsActive) {
        if (playerOpenLyricsButton == null)
            return;
        int colorAttr = isLyricsActive
                ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurface;
        int color = com.google.android.material.color.MaterialColors.getColor(playerOpenLyricsButton, colorAttr);
        ImageViewCompat.setImageTintList(playerOpenLyricsButton, ColorStateList.valueOf(color));
    }

    public void updateQueueButtonTint(boolean isQueueActive) {
        if (playerOpenQueueButton == null)
            return;
        int colorAttr = isQueueActive
                ? com.google.android.material.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurface;
        int color = com.google.android.material.color.MaterialColors.getColor(playerOpenQueueButton, colorAttr);
        ImageViewCompat.setImageTintList(playerOpenQueueButton, ColorStateList.valueOf(color));
    }

    private void initMediaListenable() {
        playerBottomSheetViewModel.getLiveMedia().observe(getViewLifecycleOwner(), media -> {
            if (media != null) {
                if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()
                        && !Objects.equals(media.getId(), com.eddyizm.tempus.lan.LanRemoteSession.current().getMediaId())) return;
                buttonFavorite.setEnabled(true);
                buttonFavorite.setChecked(FavoriteRegistry.resolve(FavoriteRegistry.Kind.SONG, media.getId(), media.getStarred() != null));
                buttonFavorite.setOnClickListener(v -> playerBottomSheetViewModel.setFavorite(requireContext(), media));
                buttonFavorite.setOnLongClickListener(v -> {
                    Bundle bundle = new Bundle();
                    bundle.putParcelable(Constants.TRACK_OBJECT, media);

                    RatingDialog dialog = new RatingDialog();
                    dialog.setArguments(bundle);
                    dialog.show(requireActivity().getSupportFragmentManager(), null);

                    return true;
                });

                updateArtworkAccent(media.getCoverArtId());

                if (getActivity() != null) {
                    playerBottomSheetViewModel.refreshMediaInfo(requireActivity(), media);
                }
            }
        });
    }

    private void setupCopyTextOnLongTap(TextView textView) {
        if (textView == null) return;
        textView.setOnLongClickListener(v -> {
            CharSequence text = textView.getText();
            if (!TextUtils.isEmpty(text)) {
                ClipboardManager clipboardManager = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clipData = ClipData.newPlainText(getString(R.string.app_name), text);
                clipboardManager.setPrimaryClip(clipData);
                Toast.makeText(requireContext(), getString(R.string.asset_link_copied_toast, text), Toast.LENGTH_SHORT).show();
            }
            return true;
        });
    }

    private void initPlaybackSpeedButton(MediaBrowser mediaBrowser) {
        playbackSpeedButton.setOnClickListener(view -> {
            PlaybackSpeedDialog dialog = new PlaybackSpeedDialog();
            dialog.setPlaybackSpeedListener(speed -> {
                applyPlaybackSpeed(speed);
            });
            dialog.show(requireActivity().getSupportFragmentManager(), null);
        });

        skipSilenceToggleButton.setOnClickListener(view -> {
            Preferences.setSkipSilenceMode(!skipSilenceToggleButton.isChecked());
        });
    }

    public void goToControllerPage() {
        playerMediaCoverViewPager.setCurrentItem(0, false);
    }

    public void goToLyricsPage() {
        playerMediaCoverViewPager.setCurrentItem(1, true);
    }

    public boolean isLyricsPage() {
        return playerMediaCoverViewPager != null && playerMediaCoverViewPager.getCurrentItem() == 1;
    }

    private void setPlaybackParameters(MediaBrowser mediaBrowser) {
        float currentSpeed = Preferences.getPlaybackSpeed();
        boolean skipSilence = Preferences.isSkipSilenceMode();

        mediaBrowser.setPlaybackParameters(getPlaybackParameters(currentSpeed));
        playbackSpeedButton.setText(getString(R.string.player_playback_speed, currentSpeed));
        playbackSpeedButton.setVisibility(currentSpeed != 1.0f ? View.VISIBLE : View.GONE);

        // TODO Skippare il silenzio
        skipSilenceToggleButton.setChecked(skipSilence);
    }

    private void resetPlaybackParameters(MediaBrowser mediaBrowser) {
        mediaBrowser.setPlaybackParameters(getPlaybackParameters(1.0f));
        // TODO Resettare lo skip del silenzio
    }

    private void applyPlaybackSpeed(float speed) {
        playbackSpeedButton.setText(getString(R.string.player_playback_speed, speed));
        playbackSpeedButton.setVisibility(speed != 1.0f ? View.VISIBLE : View.GONE);
        if (com.eddyizm.tempus.lan.LanRemoteSession.isActive()) {
            com.eddyizm.tempus.lan.LanRemoteSession.playbackParameters(speed, getPlaybackParameters(speed).pitch);
            return;
        }

        if (mediaBrowserListenableFuture == null) {
            return;
        }

        mediaBrowserListenableFuture.addListener(() -> {
            try {
                MediaBrowser mediaBrowser = mediaBrowserListenableFuture.get();
                mediaBrowser.setPlaybackParameters(getPlaybackParameters(speed));
            } catch (Exception e) {
                Log.e(TAG, "Error applying playback speed", e);
            }
        }, MoreExecutors.directExecutor());
    }

    private PlaybackParameters getPlaybackParameters(float speed) {
        float pitch = Preferences.isPlaybackSpeedPitchEnabled()
                ? getAdjustedPitch(speed)
                : 1.0f;
        return new PlaybackParameters(speed, pitch);
    }

    private float getAdjustedPitch(float speed) {
        return Preferences.isPlaybackSpeedManualPitchEnabled()
                ? Preferences.getPlaybackSpeedManualPitch()
                : speed;
    }

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            mediaServiceBinder = (MediaService.LocalBinder) service;
            isServiceBound = true;
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mediaServiceBinder = null;
            isServiceBound = false;
        }
    };

    private void bindMediaService() {
        Intent intent = new Intent(requireActivity(), MediaService.class);
        intent.setAction(MediaService.ACTION_BIND_EQUALIZER);
        requireActivity().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        isServiceBound = true;
    }

    @Override
    public void onResume() {
        super.onResume();
        bindMediaService();

        boolean enabled = Preferences.isAlbumArtAccentEnabled();
        if (accentApplied == null || accentApplied != enabled) {
            accentCoverId = null;
            Child media = playerBottomSheetViewModel.getLiveMedia().getValue();
            updateArtworkAccent(media != null ? media.getCoverArtId() : null);
        }
    }

    private void updateRemoteToggleVisibility() {
        if (bind == null) return;
        viewRemoteToggle.setVisibility(com.eddyizm.tempus.lan.LanDevicePicker.isOffered() ? View.VISIBLE : View.GONE);
    }

    private void updateDevicesButtonVisibility() {
        if (bind == null) return;
        playerOpenDevicesContainer.setVisibility(
                com.eddyizm.tempus.ui.devices.DevicesSheetHost.isOffered(requireContext()) ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onPause() {
        super.onPause();
        if (isServiceBound) {
            requireActivity().unbindService(serviceConnection);
            isServiceBound = false;
        }
    }

    /**
     * Album-art accent (U1): tints the player backdrop and the seek bar with a colour
     * pulled from the current cover. The blur half of U4 is deferred until the
     * frame-budget spike proves it on a low-end device.
     */
    @androidx.annotation.OptIn(markerClass = UnstableApi.class)
    private void updateArtworkAccent(@Nullable String coverArtId) {
        if (bind == null || getActivity() == null) return;

        boolean enabled = Preferences.isAlbumArtAccentEnabled();
        accentApplied = enabled;

        ImageView image = requireActivity().findViewById(R.id.player_backdrop_image);
        View scrim = requireActivity().findViewById(R.id.player_backdrop_scrim);
        DefaultTimeBar bar = bind.getRoot().findViewById(R.id.exo_progress);

        int surface = ThemeHelper.themeColor(requireContext(),
                com.google.android.material.R.attr.colorSurface);
        if (!enabled || coverArtId == null || coverArtId.isEmpty()) {
            accentCoverId = null;
            if (image != null) {
                image.animate().cancel();
                image.setAlpha(0f);
                image.setImageDrawable(null);
            }
            if (scrim != null) scrim.setBackgroundColor(surface);
            if (bar != null) {
                int played = ThemeHelper.themeColor(requireContext(),
                        com.google.android.material.R.attr.colorOnPrimaryContainer);
                bar.setPlayedColor(played);
                bar.setScrubberColor(played);
            }
            View header = requireActivity().findViewById(R.id.player_header_layout);
            if (header != null) {
                header.setBackgroundColor(surface);
            }
            return;
        }
        if (coverArtId.equals(accentCoverId)) return;
        accentCoverId = coverArtId;

        AlbumArtAccentApplier.loadByCoverId(requireContext().getApplicationContext(), coverArtId,
                new AlbumArtAccentApplier.Listener() {
                    @Override
                    public void onAccent(@NonNull Bitmap bitmap, int accent) {
                        if (bind == null || getActivity() == null) return;
                        if (!coverArtId.equals(accentCoverId)) return;

                        ImageView target = requireActivity().findViewById(R.id.player_backdrop_image);
                        if (target != null) {
                            target.setImageBitmap(bitmap);
                            target.animate().alpha(0.45f).setDuration(300).start();
                        }
                        View targetScrim = requireActivity().findViewById(R.id.player_backdrop_scrim);
                        if (targetScrim != null) {
                            targetScrim.setBackground(
                                    AlbumArtAccentApplier.scrimGradient(accent, surface));
                        }
                        DefaultTimeBar targetBar = bind != null
                                ? bind.getRoot().findViewById(R.id.exo_progress)
                                : null;
                        if (targetBar != null) {
                            targetBar.setPlayedColor(accent);
                            targetBar.setScrubberColor(accent);
                        }
                        // Miniplayer (collapsed peek header) carries the same tint
                        // app-wide while a track is loaded (spec §11).
                        View header = requireActivity().findViewById(R.id.player_header_layout);
                        if (header != null) {
                            header.setBackgroundColor(
                                    AlbumArtAccentApplier.topBlend(accent, surface));
                        }
                    }

                    @Override
                    public void onCleared() {
                    }
                });
    }
}
