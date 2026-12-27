package com.rokib3101.msfiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.Tab
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.app_name)) },
            actions = {
                Action(Icons.Filled.Settings, R.string.settings) { model.tab = Tab.SETTINGS; model.selection = emptySet() }
            }
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(model.volumes) { volume ->
                val space = remember(volume, revision) { volume.root.totalSpace to volume.root.usableSpace }
                val (total, free) = space
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable { model.openFolder(volume.root) }
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (volume.removable) Icons.Filled.SdCard else Icons.Filled.Storage, null)
                            Spacer(Modifier.width(12.dp))
                            Text(volume.label, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(10.dp))
                        val used = if (total > 0) (total - free).toFloat() / total else 0f
                        LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.storage_used, sizeText(total - free), sizeText(total)))
                        Text(stringResource(R.string.storage_free, sizeText(free)))
                    }
                }
            }
            item {
                val root = model.volumes.firstOrNull()?.root
                val quick = remember(root, revision) {
                    if (root == null) emptyList() else listOf(
                        R.string.downloads to listOf("Download"),
                        R.string.camera to listOf("DCIM/Camera"),
                        R.string.screenshots to listOf("Pictures/Screenshots", "DCIM/Screenshots"),
                        R.string.bluetooth to listOf("Download/Bluetooth", "Bluetooth")
                    ).mapNotNull { (label, paths) ->
                        paths.map { File(root, it) }.firstOrNull { it.isDirectory }?.let { label to it }
                    }
                }
                val whatsapp = remember(root, revision) {
                    root?.let { File(it, "Android/media/com.whatsapp/WhatsApp/Media") }?.takeIf { it.isDirectory }
                }
                if (model.settings.showQuick) Chips {
                    whatsapp?.let { media ->
                        SuggestionChip(
                            onClick = { model.showSizes(media) },
                            label = { Text(stringResource(R.string.whatsapp_media)) }
                        )
                    }
                    quick.forEach { (label, folder) ->
                        SuggestionChip(
                            onClick = { model.openFolder(folder) },
                            label = { Text(stringResource(label)) }
                        )
                    }
                }
            }
            if (model.settings.showCategories) {
                item {
                    Chips {
                        Category.entries.filter { it != Category.OTHER }.forEach { category ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    model.volumes.firstOrNull()?.let { model.pages.add(Page.Search(it.root, category)) }
                                },
                                label = { Text(stringResource(categoryLabel(category))) }
                            )
                        }
                    }
                }
            }
            item {
                Chips {
                    AssistChip(
                        onClick = { model.pages.add(Page.Recent); model.scan() },
                        label = { Text(stringResource(R.string.recent_files)) },
                        leadingIcon = { Icon(Icons.Filled.History, null) }
                    )
                    AssistChip(
                        onClick = { model.pages.add(Page.Large); model.scan() },
                        label = { Text(stringResource(R.string.large_files)) },
                        leadingIcon = { Icon(Icons.Filled.DataUsage, null) }
                    )
                    AssistChip(
                        onClick = { model.scan() },
                        label = { Text(stringResource(R.string.analyze)) },
                        leadingIcon = { Icon(Icons.Filled.PieChart, null) }
                    )
                    AssistChip(
                        onClick = { model.pages.add(Page.DuplicateFiles) },
                        label = { Text(stringResource(R.string.duplicates)) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }
                    )
                    AssistChip(
                        onClick = { model.pages.add(Page.LockedFolder) },
                        label = { Text(stringResource(R.string.locked_folder)) },
                        leadingIcon = { Icon(Icons.Filled.Lock, null) }
                    )
                    AssistChip(
                        onClick = { model.pages.add(Page.Cleanup) },
                        label = { Text(stringResource(R.string.cleanup)) },
                        leadingIcon = { Icon(Icons.Filled.CleaningServices, null) }
                    )
                    AssistChip(
                        onClick = { model.volumes.firstOrNull()?.let { model.showSizes(it.root) } },
                        label = { Text(stringResource(R.string.folder_sizes)) },
                        leadingIcon = { Icon(Icons.Filled.BarChart, null) }
                    )
                    AssistChip(
                        onClick = { model.pages.add(Page.RecycleBin) },
                        label = { Text(stringResource(R.string.recycle_bin)) },
                        leadingIcon = { Icon(Icons.Filled.RestoreFromTrash, null) }
                    )
                }
            }
            val lastRead = model.reading.last()?.let { File(it) }?.takeIf { it.isFile }
            if (lastRead != null) {
                item {
                    ListItem(
                        modifier = Modifier.clickable { model.read(lastRead) },
                        leadingContent = { Icon(Icons.Filled.MenuBook, null) },
                        headlineContent = { Text(stringResource(R.string.continue_reading)) },
                        supportingContent = { Text(lastRead.name) }
                    )
                }
            }
            if (model.scanning) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
            }
            model.report?.let { report ->
                items(Category.entries) { category ->
                    ListItem(
                        headlineContent = { Text(stringResource(categoryLabel(category))) },
                        trailingContent = { Text(sizeText(report.categorySizes[category] ?: 0L)) }
                    )
                }
                item {
                    Text(
                        stringResource(R.string.estimated),
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (model.settings.showFavorites) {
                item {
                    Text(
                        stringResource(R.string.favorites),
                        Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium
                    )
                }
                val favorites = model.settings.favorites.map { File(it) }.sortedBy { it.name.lowercase() }
                if (favorites.isEmpty()) {
                    item { Text(stringResource(R.string.no_favorites), Modifier.padding(horizontal = 16.dp)) }
                }
                items(favorites) { folder ->
                    ListItem(
                        modifier = Modifier.clickable {
                            if (folder.isDirectory) model.openFolder(folder) else model.say(R.string.cannot_read)
                        },
                        leadingContent = { Icon(Icons.Filled.Folder, null) },
                        headlineContent = { Text(folder.name) },
                        supportingContent = { Text(folder.path) },
                        trailingContent = {
                            Action(Icons.Filled.Close, R.string.remove_favorite) {
                                model.update { it.copy(favorites = it.favorites - folder.path) }
                            }
                        }
                    )
                }
            }
        }
    }
}
