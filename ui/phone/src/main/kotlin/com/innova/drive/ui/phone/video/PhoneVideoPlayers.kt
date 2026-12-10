package com.innova.drive.ui.phone.video

import com.innova.drive.core.design.components.color
import com.innova.drive.ui.phone.components.SoftIcon
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.theme.DarkInnovaColors
import com.innova.drive.ui.phone.components.PhoneIcons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.PlayPauseButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.ui.StreamError
import com.innova.drive.ui.car.ui.StreamErrorPanel
import com.innova.drive.ui.car.ui.StreamErrors
import com.innova.drive.ui.phone.R
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay

private const val MaxStreamRetries = 5

/** 16:9 rounded video box with `background` fill. */
fun Modifier.videoBox(): Modifier = this.fillMaxWidth().aspectRatio(16f / 9f)

/**
 * ExoPlayer for IPTV streams and local video on the phone. Own player instance (never the media session),
 * retried with backoff on stream errors, released when it leaves composition — which is what the safety
 * gate does when the car starts moving.
 */
@Composable
fun PhoneStreamPlayer(
    url: String,
    modifier: Modifier = Modifier,
    headers: Map<String, String> = emptyMap(),
    live: Boolean = true,
    startPositionMs: Long = 0,
    onStart: () -> Unit = {},
    onPosition: (Long) -> Unit = {},
    fullscreen: Boolean = false,
    /** Shows the fullscreen toggle when set (TV). */
    onToggleFullscreen: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = InnovaTheme.colors
    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .build()
    }
    val latestPosition by rememberUpdatedState(onPosition)
    DisposableEffect(player) {
        onDispose {
            if (!live) latestPosition(player.currentPosition)
            player.release()
        }
    }
    // Leaving the app (home button, screen off) pauses the video instead of playing on unseen in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    var attempt by remember(url) { mutableIntStateOf(0) }
    var errored by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    var buffering by remember(url) { mutableStateOf(true) }
    var playing by remember(url) { mutableStateOf(false) }
    var lastError by remember(url) { mutableStateOf<StreamError?>(null) }

    DisposableEffect(player, url) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val e = StreamErrors.from(error)
                lastError = e
                // 403/404/TLS/format: retrying cannot help, explain at once.
                if (e.permanent) failed = true else errored = true
            }
            override fun onPlaybackStateChanged(playbackState: Int) { buffering = playbackState == Player.STATE_BUFFERING }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (isPlaying) attempt = 0
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(url) {
        onStart()
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value?.let(http::setUserAgent)
        http.setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) })
        val source = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)).createMediaSource(MediaItem.fromUri(url))
        player.setMediaSource(source, if (live) C.TIME_UNSET else startPositionMs)
        player.prepare()
        player.playWhenReady = true
    }
    LaunchedEffect(errored) {
        if (!errored) return@LaunchedEffect
        if (attempt >= MaxStreamRetries) {
            failed = true
            return@LaunchedEffect
        }
        delay(Backoff().delayFor(attempt))
        attempt += 1
        errored = false
        if (live) player.seekToDefaultPosition()
        player.prepare()
    }
    if (!live) {
        LaunchedEffect(playing) {
            while (playing) {
                delay(5_000)
                latestPosition(player.currentPosition)
            }
        }
    }
    val shape = if (fullscreen) RectangleShape else RoundedCornerShape(InnovaTheme.shapes.medium)
    Box(modifier.clip(shape).background(VideoCanvas), contentAlignment = Alignment.Center) {
        if (failed) {
            StreamErrorPanel(lastError, onRetry = {
                failed = false
                attempt = 0
                errored = false
                lastError = null
                if (live) player.seekToDefaultPosition()
                player.prepare()
            })
        } else {
            PlayerSurface(player = player, modifier = Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW)
            if (buffering || errored) {
                InlineLoading(
                    text = if (errored || attempt > 0) {
                        stringResource(R.string.phone_video_retrying, attempt + 1, MaxStreamRetries)
                    } else {
                        stringResource(com.innova.drive.core.design.R.string.innova_loading)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(InnovaTheme.shapes.small))
                        .background(colors.scrim)
                        .padding(InnovaTheme.spacing.s),
                )
            }
            VideoControlsOverlay(
                playing = playing,
                onPlayPause = { if (player.isPlaying) player.pause() else player.play() },
                live = live,
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
            )
        }
    }
}

/** Letterbox behind video in both themes (the dark palette's background token). */
val VideoCanvas: Color = DarkInnovaColors.background

/**
 * Controls drawn over a video.
 * Inline: play/pause bottom-start, "CANLI" top-end, fullscreen toggle bottom-end — always visible.
 * Fullscreen: only the picture; a tap shows exit + play/pause (and the live badge), which hide again after 3 s of
 * playback or on the next tap. Every control is ≥ 56 dp with pressed/focused states.
 */
@Composable
fun VideoControlsOverlay(
    playing: Boolean,
    onPlayPause: () -> Unit,
    live: Boolean,
    fullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (!fullscreen) {
        Box(modifier.fillMaxSize()) {
            if (live) LiveBadge(Modifier.align(Alignment.TopEnd).padding(InnovaTheme.spacing.m))
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(InnovaTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayPauseButton(isPlaying = playing, onClick = onPlayPause, size = 56.dp)
                Spacer(Modifier.weight(1f))
                if (onToggleFullscreen != null) {
                    OverlayIconButton(PhoneIcons.Fullscreen, stringResource(R.string.phone_tv_fullscreen), onToggleFullscreen, "tv_fullscreen")
                }
            }
        }
        return
    }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(visible, playing) {
        if (visible && playing) {
            delay(3_000)
            visible = false
        }
    }
    val dark = DarkInnovaColors
    Box(
        modifier
            .fillMaxSize()
            .testTag("tv_fullscreen_surface")
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { visible = !visible },
    ) {
        if (visible) {
            Box(Modifier.fillMaxSize().background(dark.scrim.copy(alpha = 0.35f)))
            if (onToggleFullscreen != null) {
                OverlayIconButton(
                    PhoneIcons.FullscreenExit,
                    stringResource(R.string.phone_tv_fullscreen_exit),
                    onToggleFullscreen,
                    "tv_fullscreen_exit",
                    Modifier.align(Alignment.TopStart).padding(InnovaTheme.spacing.l),
                )
            }
            if (live) LiveBadge(Modifier.align(Alignment.TopEnd).padding(InnovaTheme.spacing.xl))
            PlayPauseButton(isPlaying = playing, onClick = onPlayPause, size = 72.dp, modifier = Modifier.align(Alignment.Center).testTag("tv_fullscreen_play"))
        }
    }
}

/** 56 dp icon button on a translucent dark disc, readable over any picture. */
@Composable
private fun OverlayIconButton(icon: ImageVector, label: String, onClick: () -> Unit, tag: String, modifier: Modifier = Modifier) {
    val dark = DarkInnovaColors
    // The tag sits on the clickable itself so it stays a separate node inside the tappable fullscreen surface.
    Box(modifier.size(56.dp).clip(CircleShape).background(dark.scrim), contentAlignment = Alignment.Center) {
        InnovaIconButton(icon, label, onClick, Modifier.testTag(tag), size = 56.dp, tint = dark.textPrimary)
    }
}

/** Official YouTube IFrame player (android-youtube-player). Released when it leaves composition. */
@Composable
fun PhoneYouTubePlayer(
    videoId: String,
    startSeconds: Float,
    modifier: Modifier = Modifier,
    onStart: () -> Unit = {},
    onProgress: (Float) -> Unit = {},
    onError: () -> Unit = {},
) {
    val context = LocalContext.current
    var ytPlayer by remember { mutableStateOf<YouTubePlayer?>(null) }
    var lastSecond by remember { mutableStateOf(startSeconds) }
    val latestProgress by rememberUpdatedState(onProgress)
    val latestError by rememberUpdatedState(onError)
    val view = remember { YouTubePlayerView(context).apply { enableAutomaticInitialization = false } }
    DisposableEffect(view) {
        val listener = object : AbstractYouTubePlayerListener() {
            override fun onReady(youTubePlayer: YouTubePlayer) { ytPlayer = youTubePlayer }
            override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) { lastSecond = second }
            override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) { latestError() }
        }
        view.initialize(listener, IFramePlayerOptions.Builder(context).controls(1).rel(0).ivLoadPolicy(3).build())
        onDispose {
            latestProgress(lastSecond)
            view.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { ytPlayer?.pause() }
    LaunchedEffect(ytPlayer, videoId) {
        val p = ytPlayer ?: return@LaunchedEffect
        onStart()
        p.loadVideo(videoId, startSeconds)
    }
    AndroidView(factory = { view }, modifier = modifier.clip(RoundedCornerShape(InnovaTheme.shapes.medium)))
}

/**
 * Shown instead of any video while the phone is connected to a car that is moving
 * (`SafetyState.videoAllowedOn(PHONE) == false`). The player is not composed, so it is released.
 */
@Composable
fun VideoLockedPanel(modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Box(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(colors.surface)
            .padding(InnovaTheme.spacing.l)
            .testTag("video_locked"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SoftIcon(InnovaIcons.Lock, tint = (AlertTone.WARNING).color(), size = 48.dp)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(stringResource(R.string.phone_video_locked_title), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary, textAlign = TextAlign.Center)
            Text(stringResource(R.string.phone_video_locked_body), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

