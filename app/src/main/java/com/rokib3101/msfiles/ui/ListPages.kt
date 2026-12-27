package com.rokib3101.msfiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.Scanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

private const val MB = 1024L * 1024

@Composable
fun SearchPage(model: MainViewModel, root: File, initial: Category? = null) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(initial) }
    var minSize by remember { mutableStateOf(0L) }
    var maxSize by remember { mutableStateOf(0L) }
    var extensionText by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<List<Entry>?>(null) }
    var searching by remember { mutableStateOf(false) }
    val revision by model.operations.revision.collectAsState()
    val hidden = model.settings.showHidden
    val smart = model.settings.smartSearch
    val focus = remember { FocusRequester() }
    // Opened from the search bar or a folder: ready to type. Opened from a category: show the list.
    LaunchedEffect(Unit) { if (initial == null) runCatching { focus.requestFocus() } }

    val extensions = extensionText.split(',', ' ', ';').map { it.trim().trimStart('.').lowercase() }.filter { it.isNotEmpty() }.toSet()
    LaunchedEffect(query, category, minSize, maxSize, extensions, days, hidden, smart, revision) {
        if (query.isBlank() && category == null && minSize == 0L && maxSize == 0L && extensions.isEmpty() && days == 0) {
            results = null
            searching = false
            return@LaunchedEffect
        }
        delay(300) // wait until typing pauses
        searching = true
        results = withContext(Dispatchers.IO) {
            val after = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
            val found = Scanner.search(
                root, query.trim(), category, minSize, maxSize, extensions, hidden, modifiedAfter = after, content = smart
            ) { !isActive }
            if (query.isBlank()) found.sortedByDescending { it.modified } else found
        }
        searching = false
    }

    PageScaffold(stringResource(R.string.search), onBack = { model.back() }) {
        Column {
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                modifier = Modifier.fillMaxWidth().padding(12.dp).focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { model.remember(query) })
            )
            val recent = model.settings.recentSearches
            if (!model.settings.pauseHistory && query.isBlank() && recent.isNotEmpty()) {
                Chips {
                    recent.forEach { text -> SuggestionChip({ query = text }, { Text(text) }) }
                    TextButton(onClick = { model.update { it.copy(recentSearches = emptyList()) } }) {
                        Text(stringResource(R.string.clear_history))
                    }
                }
            }
            Chips {
                FilterChip(category == null, { category = null }, { Text(stringResource(R.string.all_types)) })
                Category.entries.forEach {
                    FilterChip(category == it, { category = it }, { Text(stringResource(categoryLabel(it))) })
                }
            }
            Chips {
                listOf(0L, MB, 10 * MB, 100 * MB).forEach { size ->
                    FilterChip(minSize == size, { minSize = size }, {
                        Text(
                            if (size == 0L) stringResource(R.string.any_size)
                            else stringResource(R.string.min_size, sizeText(size))
                        )
                    })
                }
            }
            Chips {
                listOf(0L, MB, 10 * MB, 100 * MB).forEach { size ->
                    FilterChip(maxSize == size, { maxSize = size }, {
                        Text(
                            if (size == 0L) stringResource(R.string.no_max_size)
                            else stringResource(R.string.max_size, sizeText(size))
                        )
                    })
                }
            }
            OutlinedTextField(
                extensionText, { extensionText = it }, singleLine = true,
                label = { Text(stringResource(R.string.extension_filter)) },
                placeholder = { Text("pdf, jpg, mp4") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            )
            Chips {
                listOf(0, 1, 7, 30, 365).forEach { value ->
                    FilterChip(days == value, { days = value }, {
                        Text(
                            if (value == 0) stringResource(R.string.any_date)
                            else stringResource(R.string.last_days, value)
                        )
                    })
                }
            }
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            val found = results
            if (found != null && found.isEmpty()) Message(R.string.no_results)
            val open = { entry: Entry -> model.remember(query); model.open(entry.file) }
            val reveal = { entry: Entry -> entry.file.parentFile?.let { model.openFolder(it) }; Unit }
            if (model.settings.grid) {
                LazyVerticalGrid(GridCells.Adaptive(LocalThumbs.current.column)) {
                    items(found.orEmpty().size) { index ->
                        val entry = found.orEmpty()[index]
                        FileCell(entry, false, { open(entry) }, { reveal(entry) })
                    }
                }
            } else {
                LazyColumn {
                    items(found.orEmpty(), key = { it.file.path }) { entry ->
                        FileRow(
                            entry, selected = false, onClick = { open(entry) },
                            onLongClick = { reveal(entry) }, showPath = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentPage(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    val files = remember(model.report, revision) { model.report?.recentFiles.orEmpty().filter { it.file.exists() } }
    PageScaffold(stringResource(R.string.recent_files), onBack = { model.back() }) {
        when {
            model.scanning -> Loading()
            files.isEmpty() -> Message(R.string.no_results)
            else -> LazyColumn {
                items(files, key = { it.file.path }) { entry ->
                    FileRow(
                        entry, selected = false, onClick = { model.open(entry.file) },
                        onLongClick = { entry.file.parentFile?.let { model.openFolder(it) } }, showPath = true
                    )
                }
            }
        }
    }
}

/** Tap a file to open it. Long-press to select files for deletion. */
@Composable
fun LargeFilesPage(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    var chosen by remember { mutableStateOf(setOf<File>()) }
    val files = remember(model.report, revision) { model.report?.largeFiles.orEmpty().filter { it.file.exists() } }
    val selected = chosen.filter { file -> files.any { it.file == file } }

    fun toggle(file: File) {
        chosen = if (file in chosen) chosen - file else chosen + file
    }

    PageScaffold(
        stringResource(R.string.large_files),
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.Delete, R.string.delete, enabled = selected.isNotEmpty()) {
                model.delete(selected, permanent = false); chosen = emptySet()
            }
        }
    ) {
        Column {
            Chips {
                listOf(10 * MB, 50 * MB, 100 * MB, 500 * MB).forEach { size ->
                    FilterChip(model.largeThreshold == size, { chosen = emptySet(); model.scan(size) }, {
                        Text(stringResource(R.string.larger_than, sizeText(size)))
                    })
                }
            }
            when {
                model.scanning -> Loading()
                files.isEmpty() -> Message(R.string.no_results)
                else -> LazyColumn {
                    items(files, key = { it.file.path }) { entry ->
                        FileRow(
                            entry, selected = entry.file in chosen,
                            onClick = { if (selected.isEmpty()) model.open(entry.file) else toggle(entry.file) },
                            onLongClick = { toggle(entry.file) }, showPath = true
                        )
                    }
                }
            }
        }
    }
}

/** Starred folders. */
@Composable
fun StarredPage(model: MainViewModel) {
    val folders = model.settings.favorites.map { File(it) }.sortedBy { it.name.lowercase() }
    PageScaffold(stringResource(R.string.starred), onBack = { model.back() }) {
        if (folders.isEmpty()) {
            Message(R.string.no_favorites)
        } else {
            LazyColumn {
                items(folders, key = { it.path }) { folder ->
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
