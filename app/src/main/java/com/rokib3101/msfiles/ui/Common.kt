package com.rokib3101.msfiles.ui

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.text.format.Formatter
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.rokib3101.msfiles.core.Checksum
import kotlinx.coroutines.isActive
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.FileOps
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.data.Device
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

fun dateText(time: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

fun categoryLabel(category: Category): Int = when (category) {
    Category.IMAGE -> R.string.cat_image
    Category.VIDEO -> R.string.cat_video
    Category.AUDIO -> R.string.cat_audio
    Category.DOCUMENT -> R.string.cat_document
    Category.ARCHIVE -> R.string.cat_archive
    Category.APK -> R.string.cat_apk
    Category.OTHER -> R.string.cat_other
}

private fun iconFor(entry: Entry): ImageVector = if (entry.isDirectory) Icons.Filled.Folder else
    when (FileTypes.category(entry.name)) {
        Category.IMAGE -> Icons.Filled.Image
        Category.VIDEO -> Icons.Filled.Movie
        Category.AUDIO -> Icons.Filled.AudioFile
        Category.DOCUMENT -> Icons.Filled.Description
        Category.ARCHIVE -> Icons.Filled.Archive
        Category.APK -> Icons.Filled.Android
        Category.OTHER -> Icons.Filled.InsertDriveFile
    }

data class ThumbStyle(val enabled: Boolean = true, val level: Int = 1) {
    val cell: Dp get() = listOf(56.dp, 72.dp, 96.dp)[level]
    val row: Dp get() = listOf(32.dp, 40.dp, 56.dp)[level]
    val column: Dp get() = listOf(88.dp, 104.dp, 128.dp)[level]
}

val LocalThumbs = compositionLocalOf { ThumbStyle() }

val LocalFolderColors = compositionLocalOf { emptyMap<String, Int>() }

val FolderPalette = listOf(
    Color(0xFFC98A00), Color(0xFF2E7D32), Color(0xFF1565C0), Color(0xFF7B1FA2), Color(0xFFC62828)
)

@Composable
fun FileIcon(entry: Entry, size: Dp) {
    val fallback = @Composable {
        Icon(
            iconFor(entry), contentDescription = null, modifier = Modifier.size(size),
            tint = if (entry.isDirectory) LocalFolderColors.current[entry.file.path]
                ?.let { FolderPalette.getOrNull(it) } ?: MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val category = FileTypes.category(entry.name)
    if (LocalThumbs.current.enabled && !entry.isDirectory && (category == Category.IMAGE || category == Category.VIDEO)) {
        SubcomposeAsyncImage(
            model = entry.file,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(MaterialTheme.shapes.small),
            loading = { fallback() },
            error = { fallback() }
        )
    } else {
        fallback()
    }
}

@Composable
private fun subtitle(entry: Entry): String =
    (if (entry.isDirectory) stringResource(R.string.items, entry.childCount) else sizeText(entry.size)) +
        " · " + dateText(entry.modified)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    entry: Entry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    showPath: Boolean = false,
    compact: Boolean = false
) {
    if (compact) {
        Surface(
            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileIcon(entry, 24.dp)
                Text(
                    entry.name, Modifier.weight(1f).padding(horizontal = 12.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (!entry.isDirectory) Text(sizeText(entry.size), style = MaterialTheme.typography.bodySmall)
                if (selected) Icon(Icons.Filled.CheckCircle, null, Modifier.padding(start = 8.dp))
            }
        }
        return
    }
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface
        ),
        leadingContent = { FileIcon(entry, LocalThumbs.current.row) },
        headlineContent = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(subtitle(entry))
                if (showPath) Text(entry.file.parent.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingContent = if (selected) {
            { Icon(Icons.Filled.CheckCircle, contentDescription = null) }
        } else null
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileCell(entry: Entry, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(4.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            FileIcon(entry, LocalThumbs.current.cell)
            Text(
                entry.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun Action(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = stringResource(label))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { Action(Icons.AutoMirrored.Filled.ArrowBack, R.string.back, onClick = onBack) },
            actions = { actions() }
        )
    }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) { content() }
    }
}

@Composable
fun Message(text: Int) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(text), textAlign = TextAlign.Center)
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun Chips(content: @Composable () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

@Composable
fun NameDialog(
    title: Int,
    initial: String,
    onDismiss: () -> Unit,
    warnExtension: Boolean = false,
    onDone: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                if (warnExtension && FileTypes.extension(name) != FileTypes.extension(initial)) {
                    Text(stringResource(R.string.extension_warning), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name); onDismiss() }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** [onConfirm] receives true for permanent deletion, false for the recycle bin. */
@Composable
fun DeleteDialog(count: Int, onDismiss: () -> Unit, onConfirm: (permanent: Boolean) -> Unit) {
    var permanent by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_title, count)) },
        text = {
            Column {
                Text(stringResource(if (permanent) R.string.delete_warning else R.string.trash_note))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(permanent, { permanent = it })
                    Text(stringResource(R.string.delete_forever))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm(permanent) }) {
                Text(
                    stringResource(if (permanent) R.string.delete_forever else R.string.move_to_bin),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun DetailsDialog(file: File, onDismiss: () -> Unit) {
    val size by produceState<Long?>(null, file) {
        value = withContext(Dispatchers.IO) { FileOps.sizeOf(file) }
    }
    val dimensions by produceState<String?>(null, file) {
        value = withContext(Dispatchers.IO) { dimensionsOf(file) }
    }
    var wantHash by remember(file) { mutableStateOf(false) }
    val hash by produceState<String?>(null, file, wantHash) {
        if (wantHash) {
            value = withContext(Dispatchers.IO) {
                runCatching { Checksum.sha256(file) { !isActive } }.getOrNull() ?: "—"
            }
        }
    }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val app by produceState<Pair<String, String>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            if (FileTypes.category(file.name) != Category.APK) null else runCatching {
                context.packageManager.getPackageArchiveInfo(file.path, 0)
                    ?.let { it.packageName to it.versionName.orEmpty() }
            }.getOrNull()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Detail(R.string.name, file.name)
                Detail(R.string.path, file.path)
                Detail(R.string.size, size?.let { sizeText(it) } ?: "…")
                if (file.isFile) Detail(R.string.type, Device.mimeType(file))
                Detail(R.string.modified, dateText(file.lastModified()))
                dimensions?.let { Detail(R.string.dimensions, it) }
                app?.let {
                    Detail(R.string.package_name, it.first)
                    Detail(R.string.app_version, it.second)
                }
                if (file.isFile) {
                    val value = hash
                    when {
                        !wantHash -> TextButton(onClick = { wantHash = true }) {
                            Text(stringResource(R.string.show_checksum))
                        }
                        value == null -> CircularProgressIndicator()
                        else -> {
                            Detail(R.string.checksum, value)
                            TextButton(onClick = { clipboard.setText(AnnotatedString(value)) }) {
                                Text(stringResource(R.string.copy))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun Detail(label: Int, value: String) {
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
        Text(value)
    }
}

private fun dimensionsOf(file: File): String? = runCatching {
    when (FileTypes.category(file.name)) {
        Category.IMAGE -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth > 0) "${bounds.outWidth} × ${bounds.outHeight}" else null
        }
        Category.VIDEO -> {
            val media = MediaMetadataRetriever()
            try {
                media.setDataSource(file.path)
                val width = media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val height = media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (width != null && height != null) "$width × $height" else null
            } finally {
                media.release()
            }
        }
        else -> null
    }
}.getOrNull()
