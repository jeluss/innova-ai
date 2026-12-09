package com.innova.drive.di

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * TEMPORARY (integration stage): the multimedia modules are still being implemented.
 * These bindings return explicit "not available in this build" errors — never fake content —
 * so the rest of the app can be built and tested. Delete this file when :data:tv, :data:youtube,
 * :data:spotify and :data:localmedia provide their own bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class PendingMultimediaModule {
    @Binds abstract fun tv(impl: PendingTv): TvRepository
    @Binds abstract fun youtube(impl: PendingYouTube): YouTubeRepository
    @Binds abstract fun spotify(impl: PendingSpotify): SpotifyController
    @Binds abstract fun local(impl: PendingLocalMedia): LocalMediaRepository
}

private val notInBuild = AppError.Unsupported("Bu sürümde henüz yok")

class PendingTv @Inject constructor() : TvRepository {
    override val playlists: Flow<List<Playlist>> = flowOf(emptyList())
    override fun channels(group: ChannelGroup?, query: String?): Flow<List<TvChannel>> = flowOf(emptyList())
    override val favorites: Flow<List<TvChannel>> = flowOf(emptyList())
    override suspend fun importPlaylist(name: String, uri: String, epgUrl: String?): DataResult<Playlist> = DataResult.Error(notInBuild)
    override suspend fun refreshPlaylist(id: Long): DataResult<Playlist> = DataResult.Error(notInBuild)
    override suspend fun deletePlaylist(id: Long) = Unit
    override suspend fun setFavorite(channelId: String, favorite: Boolean) = Unit
    override suspend fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?> = null to null
    override suspend fun refreshEpg(playlistId: Long): DataResult<Int> = DataResult.Error(notInBuild)
}

class PendingYouTube @Inject constructor() : YouTubeRepository {
    override suspend fun searchVideos(query: String, liveOnly: Boolean, pageToken: String?): DataResult<Pair<List<YouTubeVideo>, String?>> = DataResult.Error(notInBuild)
    override suspend fun searchChannels(query: String): DataResult<List<YouTubeChannel>> = DataResult.Error(notInBuild)
    override suspend fun channelVideos(channelId: String): DataResult<List<YouTubeVideo>> = DataResult.Error(notInBuild)
    override val recents: Flow<List<YouTubeVideo>> = flowOf(emptyList())
    override val favorites: Flow<List<YouTubeVideo>> = flowOf(emptyList())
    override suspend fun markWatched(video: YouTubeVideo, positionSeconds: Float) = Unit
    override suspend fun setFavorite(video: YouTubeVideo, favorite: Boolean) = Unit
    override suspend fun lastPosition(videoId: String): Float = 0f
}

class PendingSpotify @Inject constructor() : SpotifyController {
    override val connectionState: Flow<SpotifyConnectionState> = flowOf(SpotifyConnectionState.NOT_CONFIGURED)
    override val playerState: Flow<SpotifyPlayerState?> = flowOf(null)
    override suspend fun connect(): DataResult<Unit> = DataResult.Error(notInBuild)
    override fun disconnect() = Unit
    override suspend fun play(uri: String) = Unit
    override suspend fun resume() = Unit
    override suspend fun pause() = Unit
    override suspend fun skipNext() = Unit
    override suspend fun skipPrevious() = Unit
    override suspend fun seekTo(positionMs: Long) = Unit
    override suspend fun toggleShuffle() = Unit
    override suspend fun toggleRepeat() = Unit
    override suspend fun setSaved(trackUri: String, saved: Boolean) = Unit
    override suspend fun recommendedRoot(): DataResult<List<SpotifyContentItem>> = DataResult.Error(notInBuild)
    override suspend fun children(item: SpotifyContentItem): DataResult<List<SpotifyContentItem>> = DataResult.Error(notInBuild)
    override suspend fun loadImage(imageUri: String): ByteArray? = null
}

class PendingLocalMedia @Inject constructor() : LocalMediaRepository {
    override val folders: Flow<List<LocalFolder>> = flowOf(emptyList())
    override suspend fun addFolder(treeUri: String): DataResult<LocalFolder> = DataResult.Error(notInBuild)
    override suspend fun removeFolder(treeUri: String) = Unit
    override suspend fun items(folderUri: String, kind: LocalMediaKind?): DataResult<List<LocalMediaItem>> = DataResult.Error(notInBuild)
    override suspend fun folderOf(itemUri: String): LocalFolder? = null
    override suspend fun rescan(): DataResult<Int> = DataResult.Error(notInBuild)
    override suspend fun savePosition(uri: String, positionMs: Long) = Unit
    override suspend fun lastPosition(uri: String): Long = 0L
}
