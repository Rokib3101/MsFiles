package com.rokib3101.msfiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Cleanup
import com.rokib3101.msfiles.core.Entry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

private const val DAY = 24L * 60 * 60 * 1000

/** Lists empty folders (days = 0) or files not changed for [days]. Nothing is pre-selected. */
@Composable
fun CleanupPage(model: MainViewModel) {
    var days by remember { mutableStateOf(0) }
    var chosen by remember { mutableStateOf(setOf<File>()) }
    var deleting by remember { mutableStateOf(false) }
    val revision by model.operations.revision.collectAsState()
    val found by produceState<Pair<Int, List<File>>?>(null, days, revision, model.volumes) {
        value = null
        val roots = model.volumes.map { it.root }
        value = days to withContext(Dispatchers.IO) {
            if (days == 0) roots.flatMap { root -> Cleanup.emptyFolders(root) { !isActive } }
            else {
                val before = System.currentTimeMillis() - days * DAY
                roots.flatMap { root -> Cleanup.oldFiles(root, before) { !isActive } }.map { it.file }
            }
        }
    }
    val files = found?.takeIf { it.first == days }?.second
    val selected = files.orEmpty().filter { it in chosen }

    PageScaffold(
        stringResource(R.string.cleanup),
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.Delete, R.string.delete, enabled = selected.isNotEmpty()) { deleting = true }
        }
    ) {
        Column {
            Chips {
                listOf(0, 180, 365).forEach { value ->
                    FilterChip(days == value, { days = value; chosen = emptySet() }, {
                        Text(
                            if (value == 0) stringResource(R.string.empty_folders)
                            else stringResource(R.string.older_than, value)
                        )
                    })
                }
            }
            when {
                files == null -> Loading()
                files.isEmpty() -> Message(R.string.no_results)
                else -> {
                    TextButton(onClick = { chosen = files.toSet() }) { Text(stringResource(R.string.select_all)) }
                    LazyColumn {
                        items(files, key = { it.path }) { file ->
                            ListItem(
                                modifier = Modifier.clickable {
                                    chosen = if (file in chosen) chosen - file else chosen + file
                                },
                                leadingContent = { Checkbox(file in chosen, null) },
                                headlineContent = { Text(file.name) },
                                supportingContent = {
                                    Column {
                                        Text(file.parent.orEmpty())
                                        if (days > 0) Text(sizeText(file.length()) + " · " + dateText(file.lastModified()))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    if (deleting) {
        DeleteDialog(selected.size, { deleting = false }) { permanent ->
            // A folder may have received a file since it was listed.
            val safe = if (days == 0) selected.filter { Cleanup.isEmptyTree(it) } else selected
            if (safe.isNotEmpty()) model.delete(safe, permanent)
            chosen = emptySet()
        }
    }
}

/** Shows which folders use the most space. Tap a folder to look inside. */
@Composable
fun SizesPage(model: MainViewModel, root: File) {
    var folder by remember(root) { mutableStateOf(root) }
    val revision by model.operations.revision.collectAsState()
    val result by produceState<Pair<File, List<Entry>>?>(null, folder, revision) {
        value = withContext(Dispatchers.IO) { folder to Cleanup.sizes(folder) { !isActive } }
    }
    val entries = result?.takeIf { it.first == folder }?.second
    fun up() {
        if (folder == root) model.back() else folder = folder.parentFile ?: root
    }
    androidx.activity.compose.BackHandler { up() }

    PageScaffold(stringResource(R.string.folder_sizes), onBack = { up() }) {
        Column {
            Chips {
                model.volumes.forEach { volume ->
                    FilterChip(volume.root == root, { model.showSizes(volume.root) }, { Text(volume.label) })
                }
            }
            Text(folder.path, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            if (entries == null) {
                Loading()
            } else {
                val largest = entries.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
                LazyColumn {
                    items(entries, key = { it.name }) { entry ->
                        ListItem(
                            modifier = Modifier.clickable {
                                if (entry.isDirectory) folder = entry.file else model.open(entry.file)
                            },
                            leadingContent = {
                                if (entry.isDirectory) Icon(Icons.Filled.Folder, null) else FileIcon(entry, 24.dp)
                            },
                            headlineContent = { Text(entry.name) },
                            supportingContent = {
                                LinearProgressIndicator(
                                    progress = { entry.size.toFloat() / largest },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            trailingContent = { Text(sizeText(entry.size)) }
                        )
                    }
                }
            }
        }
    }
}
