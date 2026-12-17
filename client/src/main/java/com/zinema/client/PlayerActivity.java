package com.zinema.client;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.util.Locale;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.json.JSONObject;

public class PlayerActivity extends Activity {
    private static final int VLC_REQUEST = 41;
    private String path;
    private String title;
    private String posterUrl;
    private String ownerNodeId;
    private String mediaId;
    private String ownerKind;
    private String seriesId;
    private int seasonNumber;
    private String progressKey;
    private String profileId;
    private String playbackSessionId;
    private String playbackTicketId;
    private String playbackApiBase;
    private String playbackApiToken;
    private long positionOffsetMs;
    private VideoView videoView;
    private FrameLayout playerRoot;
    private boolean internalPlayer;
    private boolean prepared;
    private boolean playbackFinishing;
    private LinearLayout controlsPanel;
    private TextView playPauseButton;
    private TextView playbackTime;
    private SeekBar playbackSeekBar;
    private boolean draggingSeekBar;
    private ImageButton previousChapterButton;
    private ImageButton nextChapterButton;
    private TextView nextEpisodeButton;
    private JSONObject nextEpisode;
    private JSONObject previousEpisode;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService playbackSessionIo = Executors.newSingleThreadExecutor();
    private boolean playbackSessionReleased;
    private boolean playbackTicketReleased;
    private boolean preservePlaybackSessionOnFinish;
    private final Runnable hideControlsTicker = () -> {
        if (controlsPanel != null) {
            controlsPanel.setVisibility(View.GONE);
            if (videoView != null) videoView.requestFocus();
        }
    };
    private final Runnable controlsTicker = new Runnable() {
        @Override public void run() {
            if (!internalPlayer || !prepared || videoView == null) return;
            updatePlaybackControls();
            progressHandler.postDelayed(this, 500L);
        }
    };

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    private final Runnable playbackHeartbeat = new Runnable() {
        @Override public void run() {
            if (playbackSessionId == null || playbackSessionId.isEmpty() || playbackSessionReleased) return;
            sendPlaybackSessionRequest("heartbeat");
            progressHandler.postDelayed(this, 25000L);
        }
    };
    private final Runnable nextEpisodeTicker = new Runnable() {
        @Override public void run() {
            if (!internalPlayer || !prepared || videoView == null || nextEpisode == null) return;
            int duration = videoView.getDuration();
            int position = videoView.getCurrentPosition();
            if (duration > 0 && duration - position <= Math.min(30000, duration / 20)) {
                if (nextEpisodeButton != null) nextEpisodeButton.setVisibility(TextView.VISIBLE);
            } else if (nextEpisodeButton != null) nextEpisodeButton.setVisibility(TextView.GONE);
            progressHandler.postDelayed(this, 1000L);
        }
    };
    private final Runnable progressSaveTicker = new Runnable() {
        @Override public void run() {
            if (!internalPlayer || !prepared || playbackFinishing || videoView == null) return;
            if (videoView.isPlaying()) saveCurrentProgress(false);
            progressHandler.postDelayed(this, 15000L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        hideSystemUi();
        String url = getIntent().getStringExtra("url");
        playbackTicketId = playbackTicketFromUrl(url);
        path = getIntent().getStringExtra("path");
        title = getIntent().getStringExtra("title");
        posterUrl = getIntent().getStringExtra("poster_url");
        ownerNodeId = getIntent().getStringExtra("owner_node_id");
        mediaId = getIntent().getStringExtra("media_id");
        ownerKind = getIntent().getStringExtra("owner_kind");
        seriesId = getIntent().getStringExtra("series_id");
        seasonNumber = getIntent().getIntExtra("season_number", 0);
        progressKey = getIntent().getStringExtra("progress_key");
        profileId = getIntent().getStringExtra("profile_id");
        playbackSessionId = getIntent().getStringExtra("playback_session_id");
        playbackApiBase = getIntent().getStringExtra("playback_api_base");
        playbackApiToken = getIntent().getStringExtra("playback_api_token");
        positionOffsetMs = Math.max(0L, getIntent().getLongExtra("position_offset", 0L));
        if (playbackSessionId != null && !playbackSessionId.isEmpty())
            progressHandler.post(playbackHeartbeat);
        String nextRaw = getIntent().getStringExtra("next_episode_json");
        try { if (nextRaw != null && !nextRaw.isEmpty()) nextEpisode = new JSONObject(nextRaw); }
        catch (Exception ignored) { }
        String previousRaw = getIntent().getStringExtra("previous_episode_json");
        try { if (previousRaw != null && !previousRaw.isEmpty()) previousEpisode = new JSONObject(previousRaw); }
        catch (Exception ignored) { }
        if (progressKey == null || progressKey.isEmpty()) progressKey = "watch:" + path;
        long resumeAt = getIntent().getLongExtra("position", 0L);
        if (url == null || url.isEmpty()) {
            releasePlaybackSession();
            finish();
            return;
        }

        boolean preferVlc = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .getString("player", "builtin").equals("vlc");
        boolean hlsPlayback = url.toLowerCase(Locale.ROOT).endsWith(".m3u8");
        if (!preferVlc && !hlsPlayback) {
            startInternalPlayer(url, resumeAt);
            return;
        }

        Intent vlc = new Intent(Intent.ACTION_VIEW);
        vlc.setComponent(new ComponentName("org.videolan.vlc", "org.videolan.vlc.StartActivity"));
        // HLS streams need a full video decoder and controls; VLC handles them more
        // consistently than Android's legacy VideoView, so use it even in builtin mode.
        vlc.setDataAndType(Uri.parse(url), "video/*");
        vlc.putExtra("title", title == null ? "Zinema" : title);
        vlc.putExtra("position", (int) Math.max(0L, resumeAt));
        vlc.putExtra("return_result", true);
        vlc.putExtra("secure_uri", true);
        try {
            startActivityForResult(vlc, VLC_REQUEST);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "VLC no está instalado. Se abrirá el reproductor de Zinema.",
                    Toast.LENGTH_LONG).show();
            startInternalPlayer(url, resumeAt);
        }
    }

    private void startInternalPlayer(String url, long resumeAt) {
        internalPlayer = true;
        FrameLayout root = new FrameLayout(this);
        playerRoot = root;
        root.setBackgroundColor(Color.BLACK);
        videoView = new VideoView(this);
        videoView.setFocusable(true);
        videoView.setFocusableInTouchMode(true);
        root.addView(videoView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        if (nextEpisode != null) {
            nextEpisodeButton = new TextView(this);
            nextEpisodeButton.setText("Ver siguiente capítulo  ▶");
            nextEpisodeButton.setTextColor(Color.WHITE);
            nextEpisodeButton.setTextSize(16);
            nextEpisodeButton.setTypeface(null, android.graphics.Typeface.BOLD);
            nextEpisodeButton.setGravity(Gravity.CENTER);
            nextEpisodeButton.setPadding(24, 14, 24, 14);
            nextEpisodeButton.setBackgroundColor(0xEEB20710);
            nextEpisodeButton.setFocusable(true);
            nextEpisodeButton.setClickable(true);
            nextEpisodeButton.setVisibility(TextView.GONE);
            FrameLayout.LayoutParams nextParams = new FrameLayout.LayoutParams(-2, -2,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            nextParams.bottomMargin = dp(130);
            root.addView(nextEpisodeButton, nextParams);
            nextEpisodeButton.setOnClickListener(v -> {
                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                        .putString("auto_play_episode:" + profileId, nextEpisode.toString()).apply();
                finishWithProgress(true, false);
            });
        }
        addPlaybackControls(root);
        setContentView(root);
        videoView.setOnClickListener(v -> showPlaybackControls());
        videoView.setOnPreparedListener(player -> {
            applyDefaultTracks(player);
            prepared = true;
            centerVideo(player.getVideoWidth(), player.getVideoHeight());
            long duration = player.getDuration();
            if (resumeAt > 0L && duration > 0L && resumeAt < duration - 5000L) {
                videoView.seekTo((int) Math.min(Integer.MAX_VALUE, resumeAt));
            }
            videoView.start();
            videoView.requestFocus();
            updatePlaybackControls();
            showPlaybackControls();
            progressHandler.removeCallbacks(controlsTicker);
            progressHandler.post(controlsTicker);
            progressHandler.removeCallbacks(nextEpisodeTicker);
            progressHandler.postDelayed(nextEpisodeTicker, 1000L);
            progressHandler.removeCallbacks(progressSaveTicker);
            progressHandler.postDelayed(progressSaveTicker, 15000L);
        });
        videoView.setOnCompletionListener(player -> finishWithProgress(true));
        videoView.setOnErrorListener((player, what, extra) -> {
            String reason = playbackErrorReason(what, extra);
            Log.e("ZinemaPlayer", "MediaPlayer error: what=" + what + ", extra=" + extra
                    + ", reason=" + reason);
            Toast.makeText(this, "No se pudo reproducir: " + reason + " (" + what + "/" + extra + ").",
                    Toast.LENGTH_LONG).show();
            finishWithProgress(false);
            return true;
        });
        videoView.setVideoURI(Uri.parse(url));
    }

    private void centerVideo(int videoWidth, int videoHeight) {
        if (playerRoot == null || videoView == null || videoWidth <= 0 || videoHeight <= 0) return;
        playerRoot.post(() -> {
            int availableWidth = playerRoot.getWidth();
            int availableHeight = playerRoot.getHeight();
            if (availableWidth <= 0 || availableHeight <= 0) return;
            float scale = Math.min(availableWidth / (float) videoWidth,
                    availableHeight / (float) videoHeight);
            int width = Math.max(1, Math.round(videoWidth * scale));
            int height = Math.max(1, Math.round(videoHeight * scale));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height, Gravity.CENTER);
            videoView.setLayoutParams(params);
        });
    }

    private String playbackErrorReason(int what, int extra) {
        if (extra == MediaPlayer.MEDIA_ERROR_UNSUPPORTED)
            return "códec o formato no compatible con este TV/deco";
        if (extra == MediaPlayer.MEDIA_ERROR_MALFORMED)
            return "el archivo o flujo está dañado o tiene un formato no reconocido";
        if (extra == MediaPlayer.MEDIA_ERROR_IO)
            return "error leyendo el vídeo desde la red";
        if (extra == MediaPlayer.MEDIA_ERROR_TIMED_OUT)
            return "tiempo de espera agotado al cargar el vídeo";
        if (what == MediaPlayer.MEDIA_ERROR_SERVER_DIED)
            return "el decodificador del dispositivo se ha detenido";
        return "fallo del reproductor o del decodificador del dispositivo";
    }

    private void hideSystemUi() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View decor = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        decor.setSystemUiVisibility(flags);
        decor.setOnSystemUiVisibilityChangeListener(visibility -> {
            if ((visibility & View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0)
                decor.post(this::hideSystemUi);
        });
    }

    private void addPlaybackControls(FrameLayout root) {
        controlsPanel = new LinearLayout(this);
        controlsPanel.setOrientation(LinearLayout.VERTICAL);
        controlsPanel.setPadding(dp(18), dp(10), dp(18), dp(12));
        controlsPanel.setBackgroundColor(0xCC08090C);
        controlsPanel.setFocusable(false);
        controlsPanel.setElevation(dp(8));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        controlsPanel.addView(row, new LinearLayout.LayoutParams(-1, dp(46)));

        playPauseButton = new TextView(this);
        playPauseButton.setTextColor(Color.WHITE);
        playPauseButton.setTextSize(20);
        playPauseButton.setGravity(Gravity.CENTER);
        playPauseButton.setFocusable(true);
        playPauseButton.setClickable(true);
        row.addView(playPauseButton, new LinearLayout.LayoutParams(dp(52), -1));
        playPauseButton.setOnClickListener(v -> togglePlayback());

        playbackSeekBar = new SeekBar(this);
        playbackSeekBar.setMax(1000);
        playbackSeekBar.setContentDescription("Posición del vídeo");
        playbackSeekBar.setFocusable(true);
        LinearLayout.LayoutParams seekParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        seekParams.leftMargin = dp(8);
        seekParams.rightMargin = dp(8);
        row.addView(playbackSeekBar, seekParams);
        playbackSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && videoView != null && videoView.getDuration() > 0) {
                    long target = (long) videoView.getDuration() * progress / seekBar.getMax();
                    playbackTime.setText(formatTime(target) + " / " + formatTime(videoView.getDuration()));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { draggingSeekBar = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (videoView != null && videoView.getDuration() > 0)
                    videoView.seekTo((int) ((long) videoView.getDuration() * seekBar.getProgress()
                            / seekBar.getMax()));
                draggingSeekBar = false;
                updatePlaybackControls();
                showPlaybackControls();
            }
        });

        playbackTime = new TextView(this);
        playbackTime.setTextColor(Color.WHITE);
        playbackTime.setTextSize(13);
        playbackTime.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        row.addView(playbackTime, new LinearLayout.LayoutParams(dp(96), -1));

        if ("season".equals(ownerKind)) {
            LinearLayout episodeRow = new LinearLayout(this);
            episodeRow.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams episodeRowParams = new LinearLayout.LayoutParams(-1, dp(44));
            episodeRowParams.topMargin = dp(6);
            controlsPanel.addView(episodeRow, episodeRowParams);
            previousChapterButton = episodeNavigationButton(R.drawable.ic_skip_previous,
                    "Capítulo anterior", previousEpisode);
            nextChapterButton = episodeNavigationButton(R.drawable.ic_skip_next,
                    "Siguiente capítulo", nextEpisode);
            LinearLayout.LayoutParams previousParams = new LinearLayout.LayoutParams(dp(44), dp(40));
            previousParams.rightMargin = dp(12);
            episodeRow.addView(previousChapterButton, previousParams);
            LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(dp(44), dp(40));
            nextParams.leftMargin = dp(12);
            episodeRow.addView(nextChapterButton, nextParams);
        }
        root.addView(controlsPanel, new FrameLayout.LayoutParams(-1, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    }

    private ImageButton episodeNavigationButton(int iconResource, String label, JSONObject episode) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconResource);
        button.setColorFilter(episode == null ? 0x77FFFFFF : Color.WHITE);
        button.setScaleType(ImageButton.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(10), dp(8), dp(10), dp(8));
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        background.setColor(episode == null ? 0x44333333 : 0xFFB20710);
        button.setBackground(background);
        button.setContentDescription(label);
        button.setFocusable(episode != null);
        button.setClickable(episode != null);
        button.setEnabled(episode != null);
        if (episode != null) button.setOnClickListener(v -> playEpisode(episode));
        return button;
    }

    private void playEpisode(JSONObject episode) {
        if (episode == null || profileId == null || profileId.isEmpty()) return;
        getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                .putString("auto_play_episode:" + profileId, episode.toString()).apply();
        finishWithProgress(false, false);
    }

    private void seekForwardTenSeconds() {
        if (videoView == null || !prepared) return;
        int duration = Math.max(0, videoView.getDuration());
        videoView.seekTo(Math.min(duration, videoView.getCurrentPosition() + 10000));
        updatePlaybackControls();
        showPlaybackControls();
    }

    private void togglePlayback() {
        if (videoView == null || !prepared) return;
        if (videoView.isPlaying()) videoView.pause(); else videoView.start();
        updatePlaybackControls();
        showPlaybackControls();
    }

    private void updatePlaybackControls() {
        if (videoView == null || playbackTime == null) return;
        int position = Math.max(0, videoView.getCurrentPosition());
        int duration = Math.max(0, videoView.getDuration());
        playbackTime.setText(formatTime(position) + " / " + formatTime(duration));
        if (playbackSeekBar != null && !draggingSeekBar) {
            int progress = duration == 0 ? 0 : (int) ((long) position * playbackSeekBar.getMax() / duration);
            playbackSeekBar.setProgress(progress);
        }
        if (playPauseButton != null) {
            boolean playing = videoView.isPlaying();
            playPauseButton.setText(playing ? "Ⅱ" : "▶");
            playPauseButton.setContentDescription(playing ? "Pausar" : "Reproducir");
        }
    }

    private String formatTime(long milliseconds) {
        long totalSeconds = Math.max(0, milliseconds / 1000);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    private void showPlaybackControls() {
        if (controlsPanel == null) return;
        controlsPanel.setVisibility(View.VISIBLE);
        progressHandler.removeCallbacks(hideControlsTicker);
        if (videoView != null && videoView.isPlaying())
            progressHandler.postDelayed(hideControlsTicker, 5000L);
    }

    private void applyDefaultTracks(MediaPlayer player) {
        try {
            MediaPlayer.TrackInfo[] tracks = player.getTrackInfo();
            int basqueAudio = -1;
            int spanishAudio = -1;
            int firstAudio = -1;
            for (int i = 0; i < tracks.length; i++) {
                int type = tracks[i].getTrackType();
                if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                    if (firstAudio < 0) firstAudio = i;
                    String language = normalizeTrackLanguage(tracks[i].getLanguage());
                    if (basqueAudio < 0 && isBasque(language)) basqueAudio = i;
                    if (spanishAudio < 0 && isSpanish(language)) spanishAudio = i;
                } else if (type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE
                        || type == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT) {
                    try { player.deselectTrack(i); } catch (IllegalStateException ignored) { }
                    catch (IllegalArgumentException ignored) { }
                }
            }

            // Prefer Euskara when present, then Spanish. If neither exists,
            // preserve sound by selecting the file's first audio track.
            int selectedAudio = basqueAudio >= 0 ? basqueAudio
                    : spanishAudio >= 0 ? spanishAudio : firstAudio;
            if (selectedAudio >= 0) {
                try { player.selectTrack(selectedAudio); }
                catch (IllegalStateException ignored) { }
                catch (IllegalArgumentException ignored) { }
            }
        } catch (IllegalStateException ignored) {
            // Some platform decoders do not expose selectable tracks.
        }
    }

    private String normalizeTrackLanguage(String language) {
        if (language == null) return "";
        String normalized = language.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int separator = normalized.indexOf('-');
        return separator >= 0 ? normalized.substring(0, separator) : normalized;
    }

    private boolean isBasque(String language) {
        return "eu".equals(language) || "eus".equals(language) || "baq".equals(language);
    }

    private boolean isSpanish(String language) {
        return "es".equals(language) || "spa".equals(language) || "esp".equals(language);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != VLC_REQUEST || playbackFinishing) return;
        playbackFinishing = true;
        // VLC can return the playback extras with RESULT_CANCELED when the user
        // leaves the player with Back. Keep the last position in either case.
        if (data != null) {
            long position = data.getLongExtra("extra_position", -1L);
            long duration = data.getLongExtra("extra_duration", -1L);
            long sourcePosition = position < 0 ? position : position + positionOffsetMs;
            long sourceDuration = duration < 0 ? duration : duration + positionOffsetMs;
            if (isComplete(sourcePosition, sourceDuration)) {
                markCompleted();
            } else if (sourcePosition > 10000L) {
                saveProgress(sourcePosition);
                markProfileStateDirty();
            }
        }
        releasePlaybackSession();
        finish();
    }

    @Override public void onBackPressed() {
        if (internalPlayer) finishWithProgress(false);
        else super.onBackPressed();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (internalPlayer && prepared && videoView != null) {
            View focused = getCurrentFocus();
            boolean controlsFocused = isControlFocused(focused);
            if (controlsFocused && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                showPlaybackControls();
                return super.onKeyDown(keyCode, event);
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && playPauseButton != null) {
                showPlaybackControls();
                playPauseButton.requestFocus();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (videoView.isPlaying()) videoView.pause(); else videoView.start();
                updatePlaybackControls();
                showPlaybackControls();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                videoView.seekTo(Math.max(0, videoView.getCurrentPosition() - 10000));
                updatePlaybackControls();
                showPlaybackControls();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                seekForwardTenSeconds();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean isControlFocused(View focused) {
        if (focused == null || controlsPanel == null) return false;
        View current = focused;
        while (current != null) {
            if (current == controlsPanel) return true;
            if (!(current.getParent() instanceof View)) return false;
            current = (View) current.getParent();
        }
        return false;
    }

    @Override protected void onPause() {
        if (internalPlayer && prepared && !playbackFinishing) saveCurrentProgress(false);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        hideSystemUi();
    }

    @Override protected void onDestroy() {
        progressHandler.removeCallbacks(nextEpisodeTicker);
        progressHandler.removeCallbacks(progressSaveTicker);
        progressHandler.removeCallbacks(playbackHeartbeat);
        progressHandler.removeCallbacks(hideControlsTicker);
        progressHandler.removeCallbacks(controlsTicker);
        if (isFinishing()) {
            if (!preservePlaybackSessionOnFinish) releasePlaybackSession();
            else releasePlaybackTicket();
        }
        super.onDestroy();
    }

    private String playbackTicketFromUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            java.util.List<String> segments = Uri.parse(url).getPathSegments();
            for (int i = 0; i + 1 < segments.size(); i++) {
                if ("playback".equals(segments.get(i))) return segments.get(i + 1);
            }
        } catch (Exception ignored) { }
        return "";
    }

    private void sendPlaybackSessionRequest(String action) {
        if (playbackApiBase == null || playbackApiToken == null
                || playbackApiBase.isEmpty() || playbackApiToken.isEmpty()) return;
        playbackSessionIo.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String endpoint = playbackApiBase + "/api/v1/playback-sessions/"
                        + playbackSessionId + "/" + action;
                connection = (HttpURLConnection) new URL(endpoint).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setRequestProperty("Authorization", "Bearer " + playbackApiToken);
                connection.setDoOutput(true);
                connection.getOutputStream().close();
                connection.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void releasePlaybackSession() {
        releasePlaybackTicket();
        if (playbackSessionReleased || playbackSessionId == null || playbackSessionId.isEmpty()) return;
        playbackSessionReleased = true;
        progressHandler.removeCallbacks(playbackHeartbeat);
        sendPlaybackSessionRequest("release");
    }

    private void releasePlaybackTicket() {
        if (playbackTicketReleased || playbackTicketId == null || playbackTicketId.isEmpty()
                || playbackApiBase == null || playbackApiToken == null
                || playbackApiBase.isEmpty() || playbackApiToken.isEmpty()) return;
        playbackTicketReleased = true;
        String ticketId = playbackTicketId;
        playbackSessionIo.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String endpoint = playbackApiBase + "/api/v1/playback/" + ticketId + "/release";
                connection = (HttpURLConnection) new URL(endpoint).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setRequestProperty("Authorization", "Bearer " + playbackApiToken);
                connection.setDoOutput(true);
                connection.getOutputStream().close();
                connection.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void finishWithProgress(boolean completed) {
        finishWithProgress(completed, true);
    }

    private void finishWithProgress(boolean completed, boolean reserveSeat) {
        if (playbackFinishing) return;
        playbackFinishing = true;
        preservePlaybackSessionOnFinish = !reserveSeat;
        if (reserveSeat) releasePlaybackSession();
        if (videoView == null) {
            finish();
            return;
        }
        long position = Math.max(0, videoView.getCurrentPosition()) + positionOffsetMs;
        long duration = Math.max(0, videoView.getDuration()) + positionOffsetMs;
        if (completed || isComplete(position, duration)) {
            markCompleted();
        } else if (position > 10000L) {
            saveProgress(position);
            markProfileStateDirty();
        }
        Intent result = new Intent();
        result.putExtra("extra_position", position);
        result.putExtra("extra_duration", duration);
        setResult(RESULT_OK, result);
        progressHandler.removeCallbacks(nextEpisodeTicker);
        progressHandler.removeCallbacks(progressSaveTicker);
        if (videoView.isPlaying()) videoView.pause();
        finish();
    }

    private void saveCurrentProgress(boolean completed) {
        if (videoView == null || !prepared) return;
        long position = Math.max(0, videoView.getCurrentPosition()) + positionOffsetMs;
        long duration = Math.max(0, videoView.getDuration()) + positionOffsetMs;
        if (completed || isComplete(position, duration)) {
            markCompleted();
        } else if (position > 10000L) {
            saveProgress(position);
        }
        markProfileStateDirty();
    }

    private void saveProgress(long position) {
        if (path == null || path.isEmpty()) return;
        try {
            JSONObject item = new JSONObject();
            item.put("title", title == null ? "Vídeo" : title);
            item.put("path", path);
            item.put("stream", path);
            item.put("poster_url", posterUrl == null ? "" : posterUrl);
            item.put("owner_node_id", ownerNodeId == null ? "" : ownerNodeId);
            item.put("node_id", ownerNodeId == null ? "" : ownerNodeId);
            item.put("media_id", mediaId == null ? "" : mediaId);
            item.put("owner_kind", ownerKind == null ? "" : ownerKind);
            item.put("series_id", seriesId == null ? "" : seriesId);
            item.put("season_number", seasonNumber);
            item.put("position", (int) Math.min(Integer.MAX_VALUE, position));
            item.put("updated", System.currentTimeMillis());
            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                    .putString(progressKey == null || progressKey.isEmpty() ? "watch:" + path : progressKey,
                            item.toString()).apply();
        } catch (Exception ignored) { }
    }

    private boolean isComplete(long position, long duration) {
        return duration > 0L && position >= duration * 0.80d;
    }

    private void markCompleted() {
        android.content.SharedPreferences.Editor editor = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .edit().remove(progressKey);
        if (profileId != null && !profileId.isEmpty() && mediaId != null && !mediaId.isEmpty()
                && !"null".equals(mediaId)) {
            editor.putBoolean("p:" + profileId + ":seen:file:" + mediaId, true)
                    .putString("completed_media:" + profileId, mediaId)
                    .putString("completed_owner:" + profileId, ownerNodeId == null ? "" : ownerNodeId)
                    .putString("completed_kind:" + profileId, ownerKind == null ? "" : ownerKind);
            if ("movie".equals(ownerKind) && ownerNodeId != null && !ownerNodeId.isEmpty())
                editor.putBoolean("p:" + profileId + ":seen:node:" + ownerNodeId, true);
            if ("season".equals(ownerKind) && seriesId != null && !seriesId.isEmpty()) {
                String seriesSuggestionKey = "series_next_episode:" + profileId + ":" + seriesId;
                if (nextEpisode != null) {
                    try {
                        JSONObject suggestion = new JSONObject(nextEpisode.toString());
                        suggestion.put("series_id", seriesId);
                        suggestion.put("suggestion_type", ownerNodeId != null
                                && ownerNodeId.equals(suggestion.optString("owner_node_id"))
                                ? "next_episode" : "next_season");
                        suggestion.put("updated", System.currentTimeMillis());
                        editor.putString(seriesSuggestionKey, suggestion.toString())
                                .putString("next_episode:" + profileId, suggestion.toString());
                    } catch (Exception ignored) { }
                } else {
                    editor.remove(seriesSuggestionKey);
                    String oldSuggestion = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                            .getString("next_episode:" + profileId, "");
                    try {
                        if (!oldSuggestion.isEmpty()
                                && seriesId.equals(new JSONObject(oldSuggestion).optString("series_id")))
                            editor.remove("next_episode:" + profileId);
                    } catch (Exception ignored) { }
                }
            } else if (nextEpisode != null) {
                editor.putString("next_episode:" + profileId, nextEpisode.toString());
            }
        }
        editor.apply();
        markProfileStateDirty();
    }

    private void markProfileStateDirty() {
        if (profileId == null || profileId.isEmpty()) return;
        getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                .putBoolean("profile_sync_dirty:" + profileId, true).apply();
    }
}
