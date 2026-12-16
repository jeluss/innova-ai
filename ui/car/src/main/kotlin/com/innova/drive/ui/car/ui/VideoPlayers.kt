package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.PlayPauseButton
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.VideoScale
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay

private const val MaxStreamRetries = 5

/**
 * ExoPlayer video for TV streams and local video (never the media session). Own player instance,
 * retried with exponential backoff on stream errors, released when it leaves composition (e.g. when the
 * safety gate locks). [onStart] lets the caller pause the audio session first.
 */
@Composable
internal fun StreamVideoPlayer(
    url: String,
    modifier: Modifier = Modifier,
    headers: Map<String, String> = emptyMap(),
    live: Boolean = true,
    startPositionMs: Long = 0,
    onStart: () -> Unit = {},
    onPosition: (Long) -> Unit = {},
    /** Picture shape: rounded in a pane, square corners full screen. */
    rounded: Boolean = true,
    /** Fit the whole picture (black bars) or fill the area (edges cropped). */
    scale: VideoScale = VideoScale.FIT,
    /**
     * Controls drawn over the whole player area. Null = default (play/pause bottom-start, LIVE top-end).
     * Receives whether the stream is playing and a play/pause toggle.
     */
    overlay: (@Composable androidx.compose.foundation.layout.BoxScope.(playing: Boolean, togglePlay: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = InnovaTheme.colors
    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .build()
    }
    val latestPosition by rememberUpdatedState(onPosition)
    DisposableEffect(player) {
        onDispose {
            if (!live) latestPosition(player.currentPosition)
            player.release()
        }
    }

    var attempt by remember(url) { mutableIntStateOf(0) }
    var errored by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    var buffering by remember(url) { mutableStateOf(true) }
    var playing by remember(url) { mutableStateOf(false) }
    var lastError by remember(url) { mutableStateOf<StreamError?>(null) }
    // Display aspect of the decoded picture (4:3 SD news channels exist): 16:9 until the first frame says otherwise.
    var aspect by remember(url) { mutableFloatStateOf(DefaultVideoAspect) }

    DisposableEffect(player, url) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val e = StreamErrors.from(error)
                lastError = e
                // 403/404/TLS/format: retrying cannot help, explain at once.
                if (e.permanent) failed = true else errored = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (isPlaying) attempt = 0
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                aspect = videoAspect(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(url) {
        onStart()
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
        if (ua != null) http.setUserAgent(ua)
        http.setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) })
        val source = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)).createMediaSource(MediaItem.fromUri(url))
        player.setMediaSource(source, if (live) C.TIME_UNSET else startPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    // Retry with backoff on stream errors.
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

    // Periodic position save for resumable (non-live) media.
    if (!live) {
        LaunchedEffect(playing) {
            while (playing) {
                delay(5_000)
                latestPosition(player.currentPosition)
            }
        }
    }

    val shape = RoundedCornerShape(if (rounded) InnovaTheme.shapes.small else 0.dp)
    // Black canvas (not the theme background): bars around the picture must not read as a grey frame, day or night.
    Box(modifier.clip(shape).background(colors.videoCanvas), contentAlignment = Alignment.Center) {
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
            // The picture at its real aspect, centred: FIT = largest whole picture (bars), FILL = covers the area
            // (cropped by the clip above). Never stretched.
            PlayerSurface(
                player = player,
                modifier = Modifier.videoFrame(aspect, scale),
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            )
            if (buffering || errored) {
                InlineLoading(
                    text = if (errored || attempt > 0) {
                        stringResource(R.string.car_tv_stream_retrying, attempt + 1, MaxStreamRetries)
                    } else {
                        stringResource(com.innova.drive.core.design.R.string.innova_loading)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(InnovaTheme.shapes.small))
                        .background(colors.scrim)
                        .padding(InnovaTheme.spacing.s),
                )
            }
            val toggle = { if (player.isPlaying) player.pause() else player.play() }
            if (overlay != null) {
                overlay(playing, toggle)
            } else {
                if (live) LiveBadge(Modifier.align(Alignment.TopEnd).padding(InnovaTheme.spacing.m).then(VideoOverlayLabel))
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(InnovaTheme.spacing.s)) {
                    PlayPauseButton(isPlaying = playing, onClick = toggle, size = InnovaTheme.sizes.minTouch)
                }
            }
        }
    }
}

/**
 * YouTube IFrame player (android-youtube-player) in an AndroidView. Manual initialisation, released when it
 * leaves composition. Reports the last position through [onProgress] when disposed.
 */
@Composable
internal fun YouTubeVideoPlayer(
    videoId: String,
    startSeconds: Float,
    modifier: Modifier = Modifier,
    onStart: () -> Unit = {},
    onProgress: (Float) -> Unit = {},
    onError: () -> Unit = {},
    /** Rounded in a pane, square corners full screen. */
    rounded: Boolean = true,
) {
    val context = LocalContext.current
    var ytPlayer by remember { mutableStateOf<YouTubePlayer?>(null) }
    var lastSecond by remember { mutableStateOf(startSeconds) }
    val latestProgress by rememberUpdatedState(onProgress)
    val latestError by rememberUpdatedState(onError)
    val view = remember { YouTubePlayerView(context).apply { enableAutomaticInitialization = false } }
    DisposableEffect(view) {
        val listener = object : AbstractYouTubePlayerListener() {
            override fun onReady(youTubePlayer: YouTubePlayer) {
                ytPlayer = youTubePlayer
            }

            override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                lastSecond = second
            }

            override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                latestError()
            }
        }
        val options = IFramePlayerOptions.Builder(context).controls(1).rel(0).ivLoadPolicy(3).build()
        view.initialize(listener, options)
        onDispose {
            latestProgress(lastSecond)
            view.release()
        }
    }
    LaunchedEffect(ytPlayer, videoId) {
        val p = ytPlayer ?: return@LaunchedEffect
        onStart()
        p.loadVideo(videoId, startSeconds)
    }
    AndroidView(
        factory = { view },
        modifier = modifier
            .clip(RoundedCornerShape(if (rounded) InnovaTheme.shapes.small else 0.dp))
            .background(InnovaTheme.colors.videoCanvas),
    )
}

/** Backing for a small label drawn over video (legible on any frame): `background` at 82 %, radius 8. */
internal val VideoOverlayLabel: Modifier
    @androidx.compose.runtime.Composable get() = Modifier
        .background(InnovaTheme.colors.background.copy(alpha = 0.82f), RoundedCornerShape(InnovaTheme.shapes.small))
        .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xs)
