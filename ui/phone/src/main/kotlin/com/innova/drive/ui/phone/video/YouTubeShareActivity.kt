package com.innova.drive.ui.phone.video

import com.innova.drive.ui.phone.components.PhoneTheme
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.MessageView
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneTopBar
import com.innova.drive.ui.phone.media.rememberPhonePlayback
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * "Paylaş → INNOVA Drive" target: accepts a YouTube link shared as text (youtu.be, watch, shorts, live) and plays
 * it in the official IFrame player under the normal phone video rule (blocked while connected to a moving car).
 * The car screen is not involved: the video is added to "Son izlenenler", where the car UI shows it behind its own
 * VideoGate.
 */
@AndroidEntryPoint
class YouTubeShareActivity : ComponentActivity() {

    private val viewModel: SharedVideoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) viewModel.open(sharedText(intent))
        setContent {
            InnovaTheme(surface = InnovaSurface.PHONE) {
                SharedVideoScreen(viewModel, onClose = ::finish)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.open(sharedText(intent))
    }

    companion object {
        /** Text of an ACTION_SEND (text/plain) or ACTION_VIEW intent; never logged. */
        fun sharedText(intent: Intent?): String? = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
    }
}

sealed interface SharedVideoState {
    data object Resolving : SharedVideoState
    data class Ready(val video: YouTubeVideo, val startSeconds: Float) : SharedVideoState
    data class Failed(val error: AppError) : SharedVideoState
}

@HiltViewModel
class SharedVideoViewModel @Inject constructor(
    private val youtube: YouTubeRepository,
    safety: SafetyController,
) : ViewModel() {

    val gate: StateFlow<VideoGate> = safety.state.toGate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VideoGate(true, MotionState.UNKNOWN))

    private val _state = MutableStateFlow<SharedVideoState>(SharedVideoState.Resolving)
    val state: StateFlow<SharedVideoState> = _state.asStateFlow()

    private var job: Job? = null

    fun open(text: String?) {
        job?.cancel()
        if (text.isNullOrBlank() || YouTubeLinks.videoId(text) == null) {
            _state.value = SharedVideoState.Failed(AppError.Parse(YouTubeLinks.NOT_A_LINK))
            return
        }
        _state.value = SharedVideoState.Resolving
        job = viewModelScope.launch {
            _state.value = when (val r = safeCall { youtube.videoFromLink(text) }) {
                is DataResult.Success -> {
                    val pos = runCatching { youtube.lastPosition(r.data.videoId) }.getOrDefault(0f)
                    SharedVideoState.Ready(r.data, pos)
                }
                is DataResult.Error -> SharedVideoState.Failed(r.error)
            }
        }
    }

    fun onProgress(video: YouTubeVideo, seconds: Float) {
        viewModelScope.launch { safeRun { youtube.markWatched(video, seconds) } }
    }
}

@Composable
fun SharedVideoScreen(viewModel: SharedVideoViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val gate by viewModel.gate.collectAsStateWithLifecycle()
    val playback = rememberPhonePlayback()
    var playerError by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
        PhoneTopBar(stringResource(R.string.phone_share_title), onBack = onClose)
        Box(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxWidth().padding(InnovaTheme.spacing.l)) {
                when (val s = state) {
                    SharedVideoState.Resolving -> InlineLoading(text = stringResource(R.string.phone_share_resolving))
                    is SharedVideoState.Failed -> MessageView(
                        InnovaIcons.Warning,
                        sharedErrorText(s.error),
                        tone = AlertTone.WARNING,
                        modifier = Modifier.height(320.dp).testTag("share_error"),
                        action = { SecondaryButton(stringResource(R.string.phone_share_close), onClose, icon = InnovaIcons.Close) },
                    )
                    is SharedVideoState.Ready -> {
                        val v = s.video
                        if (gate.allowed) {
                            PhoneYouTubePlayer(
                                videoId = v.videoId,
                                startSeconds = s.startSeconds,
                                onStart = {
                                    playerError = false
                                    playback.pause()
                                },
                                onProgress = { viewModel.onProgress(v, it) },
                                onError = { playerError = true },
                                modifier = Modifier.videoBox(),
                            )
                        } else {
                            VideoLockedPanel(Modifier.videoBox())
                        }
                        Text(
                            v.title,
                            style = PhoneTheme.typography.titleSmall,
                            color = InnovaTheme.colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = InnovaTheme.spacing.s),
                        )
                        if (v.channelTitle.isNotBlank()) {
                            Text(v.channelTitle, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textSecondary)
                        }
                        if (playerError) {
                            Text(stringResource(R.string.phone_yt_player_error), style = PhoneTheme.typography.caption, color = InnovaTheme.colors.warning)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sharedErrorText(error: AppError): String = when {
    error is AppError.Parse && error.detail == YouTubeLinks.NOT_A_LINK -> stringResource(R.string.phone_share_no_link)
    error is AppError.Unsupported && error.reason == "not_embeddable" -> stringResource(R.string.phone_yt_not_embeddable)
    else -> appErrorMessage(error)
}
