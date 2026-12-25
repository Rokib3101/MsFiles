package com.rokib3101.msfiles.ui

import android.content.ComponentName
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.PlaybackService
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.Sorting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun mediaItem(file: File): MediaItem {
    val uri = Uri.fromFile(file)
    return MediaItem.Builder()
        .setMediaId(file.path)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(file.name).build())
        .build()
}

/** Controls the background player. Leaving this screen does not stop playback. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun AudioViewer(model: MainViewModel, start: File) {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var failed by remember(start) { mutableStateOf(false) }
    var title by remember(start) { mutableStateOf(start.name) }
    var speed by remember { mutableStateOf(1f) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { if (!future.isCancelled) controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context)
        )
        onDispose {
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    val player = controller
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.mediaMetadata?.title?.let { title = it.toString() }
            }
        }
        player?.addListener(listener)
        player?.let { speed = it.playbackParameters.speed }
        onDispose { player?.removeListener(listener) }
    }

    LaunchedEffect(player, start) {
        if (player == null) return@LaunchedEffect
        // Already on this file: keep the current place.
        if (player.currentMediaItem?.mediaId == start.path) return@LaunchedEffect
        val tracks = withContext(Dispatchers.IO) {
            val entries = start.parentFile?.listFiles().orEmpty()
                .filter { it.isFile && FileTypes.category(it.name) == Category.AUDIO }
                .filter { it == start || !it.name.startsWith(".") }
                .map { Entry.of(it) }
            Sorting.sort(entries, model.settings.sortBy, model.settings.ascending).map { it.file }
        }.ifEmpty { listOf(start) }
        player.setMediaItems(tracks.map { mediaItem(it) }, tracks.indexOf(start).coerceAtLeast(0), 0L)
        player.prepare()
        player.play()
    }

    PageScaffold(title, onBack = { model.back() }, actions = {
        Action(androidx.compose.material.icons.Icons.Filled.Share, R.string.share) { model.share(listOf(start)) }
    }) {
        when {
            failed -> Message(R.string.error_open)
            player == null -> Loading()
            else -> Column {
                AndroidView(
                    factory = { PlayerView(it) },
                    update = {
                        it.player = player
                        // Album art often shows people, so it is not displayed.
                        it.setArtworkDisplayMode(PlayerView.ARTWORK_DISPLAY_MODE_OFF)
                        it.controllerShowTimeoutMs = 0
                        it.controllerHideOnTouch = false
                        it.showController()
                    },
                    onRelease = { it.player = null },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                Chips {
                    Text(stringResource(R.string.speed))
                    listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                        FilterChip(speed == value, { speed = value; player.setPlaybackSpeed(value) }, {
                            Text("${value}×")
                        })
                    }
                }
            }
        }
    }
}
