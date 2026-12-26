package com.rokib3101.msfiles.ui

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
    var days by remember { mutableStateOf(0) }
    var results by remember { mutableStateOf<List<Entry>?>(null) }
    var searching by remember { mutableStateOf(false) }
    val revision by model.operations.revision.collectAsState()
    val hidden = model.settings.showHidden

    LaunchedEffect(query, category, minSize, days, hidden, revision) {
        if (query.isBlank() && category == null && minSize == 0L && days == 0) {
            results = null
            searching = false
            return@LaunchedEffect
        }
        delay(300) // wait until typing pauses
        searching = true
        results = withContext(Dispatchers.IO) {
            val after = if (days == 0) 0L else System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
            val found = Scanner.search(root, query.trim(), category, minSize, hidden, modifiedAfter = after) { !isActive }
            if (query.isBlank()) found.sortedByDescending { it.modified } else found
        }
        searching = false
    }

    PageScaffold(stringResource(R.string.search), onBack = { model.back() }) {
        Column {
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { model.remember(query) })
            )
            val recent = model.settings.recentSearches
            if (query.isBlank() && recent.isNotEmpty()) {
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
    var deleting by remember { mutableStateOf(false) }
    val files = remember(model.report, revision) { model.report?.largeFiles.orEmpty().filter { it.file.exists() } }
    val selected = chosen.filter { file -> files.any { it.file == file } }

    fun toggle(file: File) {
        chosen = if (file in chosen) chosen - file else chosen + file
    }

    PageScaffold(
        stringResource(R.string.large_files),
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.Delete, R.string.delete, enabled = selected.isNotEmpty()) { deleting = true }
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
    if (deleting) {
        DeleteDialog(selected.size, { deleting = false }) { model.delete(selected, it); chosen = emptySet() }
    }
}
