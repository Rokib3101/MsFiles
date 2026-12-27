package com.rokib3101.msfiles.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.Sorting
import com.rokib3101.msfiles.core.TextLoader
import com.rokib3101.msfiles.core.ZipOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun FileActions(model: MainViewModel, file: File) {
    var details by remember { mutableStateOf(false) }
    Action(Icons.Filled.Share, R.string.share) { model.share(listOf(file)) }
    Action(Icons.Filled.OpenInNew, R.string.open_with) { model.openExternally(file) }
    Action(Icons.Filled.Info, R.string.details) { details = true }
    if (FileTypes.isPdf(file) || FileTypes.isText(file)) {
        Action(Icons.Filled.MenuBook, R.string.reading_mode) { model.read(file) }
    }
    if (details) DetailsDialog(file) { details = false }
}

@Composable
fun ImageViewer(model: MainViewModel, start: File) {
    val images by produceState<List<File>?>(null, start) {
        value = withContext(Dispatchers.IO) {
            val entries = start.parentFile?.listFiles().orEmpty()
                .filter { it.isFile && FileTypes.category(it.name) == Category.IMAGE }
                .filter { it == start || !it.name.startsWith(".") || model.settings.showHidden }
                .map { Entry.of(it) }
            Sorting.sort(entries, model.settings.sortBy, model.settings.ascending).map { it.file }
                .ifEmpty { listOf(start) }
        }
    }
    val list = images
    if (list == null) {
        Loading()
        return
    }
    val pager = rememberPagerState(initialPage = list.indexOf(start).coerceAtLeast(0)) { list.size }
    var rotation by remember(pager.currentPage) { mutableStateOf(0f) }
    var zoomed by remember(pager.currentPage) { mutableStateOf(false) }
    val file = list[pager.currentPage]
    PageScaffold(
        file.name,
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.RotateRight, R.string.rotate) { rotation += 90f }
            FileActions(model, file)
        }
    ) {
        HorizontalPager(pager, userScrollEnabled = !zoomed, modifier = Modifier.fillMaxSize()) { index ->
            val active = index == pager.currentPage
            ZoomableImage(list[index], if (active) rotation else 0f) { if (active) zoomed = it }
        }
    }
}

@Composable
fun ZoomableImage(source: Any, rotation: Float, onZoom: (Boolean) -> Unit) {
    var scale by remember(source) { mutableStateOf(1f) }
    var offset by remember(source) { mutableStateOf(Offset.Zero) }
    val report by rememberUpdatedState(onZoom)
    AsyncImage(
        model = source,
        contentDescription = (source as? File)?.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().clipToBounds()
            .pointerInput(source) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on an unzoomed picture is left to the pager.
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                            val maxX = size.width * (scale - 1f) / 2f
                            val maxY = size.height * (scale - 1f) / 2f
                            val moved = offset + event.calculatePan()
                            offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                            report(scale > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
                rotationZ = rotation
            }
    )
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoViewer(model: MainViewModel, file: File) {
    val context = LocalContext.current
    var failed by remember(file) { mutableStateOf(false) }
    var speed by remember(file) { mutableStateOf(1f) }
    val player = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            val attributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
            setAudioAttributes(attributes, true)
            setHandleAudioBecomingNoisy(true)
            // A subtitle file with the same name as the video is shown automatically.
            val subtitles = listOf("srt" to MimeTypes.APPLICATION_SUBRIP, "vtt" to MimeTypes.TEXT_VTT)
                .mapNotNull { (extension, type) ->
                    val text = File(file.parentFile, "${file.nameWithoutExtension}.$extension")
                    if (!text.isFile) null else MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(text))
                        .setMimeType(type)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                }
            setMediaItem(
                MediaItem.Builder().setUri(Uri.fromFile(file)).setSubtitleConfigurations(subtitles).build()
            )
            prepare()
            val saved = model.videos.position(file)
            if (saved > 0) seekTo(saved)
            playWhenReady = true
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(player, owner) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                player.pause()
                model.videos.save(file, player.currentPosition, player.duration)
            }
        }
        player.addListener(listener)
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            if (!failed) model.videos.save(file, player.currentPosition, player.duration)
            player.release()
        }
    }
    PageScaffold(file.name, onBack = { model.back() }, actions = { FileActions(model, file) }) {
        if (failed) {
            Message(R.string.error_open)
        } else {
            Column {
                AndroidView(
                    factory = { PlayerView(it) },
                    update = {
                        it.player = player
                        it.keepScreenOn = true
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

class PdfDocument(file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private var closed = false
    val pageCount = renderer.pageCount

    /** PdfRenderer allows one open page at a time, hence the lock. */
    @Synchronized
    fun render(index: Int, width: Int): Bitmap? {
        if (closed) return null
        val page = renderer.openPage(index)
        try {
            val height = (width.toLong() * page.height / page.width).toInt().coerceIn(1, 4096)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        } finally {
            page.close()
        }
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        renderer.close()
        descriptor.close()
    }
}

@Composable
fun PdfViewer(model: MainViewModel, file: File) {
    // Password-protected and damaged files fail here.
    val document = remember(file) { runCatching { PdfDocument(file) }.getOrNull() }
    DisposableEffect(document) { onDispose { document?.close() } }
    var zoom by remember { mutableStateOf(1f) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    PageScaffold(
        file.name,
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.ZoomOut, R.string.zoom_out, enabled = zoom > 1f) { zoom -= 0.5f }
            Action(Icons.Filled.ZoomIn, R.string.zoom_in, enabled = zoom < 3f) { zoom += 0.5f }
            FileActions(model, file)
        }
    ) {
        if (document == null) {
            Message(R.string.error_open)
            return@PageScaffold
        }
        Column {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val width = maxWidth * zoom
                val pixels = with(LocalDensity.current) { width.roundToPx() }.coerceIn(1, 2400)
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    LazyColumn(state = list, modifier = Modifier.width(width).fillMaxHeight()) {
                        items(document.pageCount) { index ->
                            val bitmap by produceState<Bitmap?>(null, index, pixels) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching { document.render(index, pixels) }.getOrNull()
                                }
                            }
                            val shown = bitmap
                            if (shown == null) {
                                Box(Modifier.fillMaxWidth().height(400.dp), Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                Image(
                                    shown.asImageBitmap(), contentDescription = null,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                val current = list.firstVisibleItemIndex
                Action(Icons.Filled.KeyboardArrowUp, R.string.previous, enabled = current > 0) {
                    scope.launch { list.scrollToItem(current - 1) }
                }
                Text(stringResource(R.string.page_of, current + 1, document.pageCount))
                Action(Icons.Filled.KeyboardArrowDown, R.string.next, enabled = current < document.pageCount - 1) {
                    scope.launch { list.scrollToItem(current + 1) }
                }
            }
        }
    }
}

@Composable
fun TextViewer(model: MainViewModel, file: File) {
    val preview by produceState(initialValue = Result.success<com.rokib3101.msfiles.core.TextPreview?>(null), file) {
        value = withContext(Dispatchers.IO) { runCatching { TextLoader.load(file) } }
    }
    var fontSize by remember { mutableStateOf(15) }
    var wrap by remember { mutableStateOf(true) }
    PageScaffold(
        file.name,
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.TextDecrease, R.string.text_smaller, enabled = fontSize > 10) { fontSize -= 2 }
            Action(Icons.Filled.TextIncrease, R.string.text_bigger, enabled = fontSize < 35) { fontSize += 2 }
            Action(Icons.Filled.WrapText, R.string.word_wrap) { wrap = !wrap }
            Action(Icons.Filled.MenuBook, R.string.reading_mode) { model.read(file) }
            Action(Icons.Filled.OpenInNew, R.string.open_with) { model.openExternally(file) }
        }
    ) {
        val text = preview.getOrNull()
        when {
            preview.isFailure -> Message(R.string.error_open)
            text == null -> Loading()
            else -> Column {
                if (text.truncated) Text(stringResource(R.string.truncated), Modifier.padding(12.dp))
                // Each line takes its direction from its own content, so Arabic reads right to left.
                val style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.7f).sp,
                    textDirection = TextDirection.Content
                )
                SelectionContainer {
                    Box(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState())) {
                        LazyColumn(Modifier.padding(horizontal = 12.dp)) {
                            items(text.lines) { line ->
                                Text(
                                    line, style = style, softWrap = wrap,
                                    modifier = if (wrap) Modifier.fillMaxWidth() else Modifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ZipViewer(model: MainViewModel, file: File) {
    val contents by produceState(initialValue = Result.success<List<com.rokib3101.msfiles.core.ZipItem>?>(null), file) {
        value = withContext(Dispatchers.IO) { runCatching { ZipOps.list(file) } }
    }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var picking by remember { mutableStateOf(false) }
    var pickedEntries by remember { mutableStateOf<Set<String>?>(null) }
    PageScaffold(file.name, onBack = { model.back() }, actions = { FileActions(model, file) }) {
        val entries = contents.getOrNull()
        when {
            contents.isFailure -> Message(R.string.error_archive)
            entries == null -> Loading()
            else -> Column {
                LazyColumn(Modifier.weight(1f)) {
                    items(entries) { item ->
                        ListItem(
                            leadingContent = {
                                Checkbox(item.name in chosen, { on ->
                                    chosen = if (on) chosen + item.name else chosen - item.name
                                })
                            },
                            headlineContent = { Text(item.name) },
                            supportingContent = if (item.isDirectory) null else {
                                { Text(sizeText(item.size)) }
                            }
                        )
                    }
                }
                // Ticking a folder includes everything inside it.
                fun wanted(): Set<String>? = if (chosen.isEmpty()) null else entries.map { it.name }.filter { name ->
                    chosen.any { name == it || (it.endsWith("/") && name.startsWith(it)) }
                }.toSet()
                TextButton(
                    onClick = { pickedEntries = wanted(); picking = true },
                    modifier = Modifier.align(Alignment.End).padding(horizontal = 12.dp)
                ) { Text(stringResource(R.string.extract_to)) }
                Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(12.dp, Alignment.End)) {
                    OutlinedButton(
                        enabled = chosen.isNotEmpty(),
                        onClick = { model.extract(file, wanted()) }
                    ) { Text(stringResource(R.string.extract_selected)) }
                    Button(onClick = { model.extract(file, null) }) { Text(stringResource(R.string.extract_all)) }
                }
            }
        }
        if (picking) {
            FolderPicker(model, file.parentFile ?: model.volumes.first().root, { picking = false }) { folder ->
                model.extract(file, pickedEntries, folder)
            }
        }
    }
}
