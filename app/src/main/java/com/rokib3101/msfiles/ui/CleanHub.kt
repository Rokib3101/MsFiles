package com.rokib3101.msfiles.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.R

private class Suggestion(val id: String, val icon: ImageVector, val title: Int, val text: Int, val open: (MainViewModel) -> Unit)

private val suggestions = listOf(
    Suggestion("large", Icons.Filled.DataUsage, R.string.large_files, R.string.large_files_text) {
        it.pages.add(Page.Large); it.scan()
    },
    Suggestion("duplicates", Icons.Filled.ContentCopy, R.string.duplicates, R.string.duplicates_text) {
        it.pages.add(Page.DuplicateFiles)
    },
    Suggestion("empty", Icons.Filled.FolderOff, R.string.empty_folders, R.string.empty_folders_text) {
        it.pages.add(Page.Cleanup(0))
    },
    Suggestion("old", Icons.Filled.History, R.string.old_files, R.string.old_files_text) {
        it.pages.add(Page.Cleanup(180))
    },
    Suggestion("sizes", Icons.Filled.BarChart, R.string.folder_sizes, R.string.folder_sizes_text) { model ->
        model.volumes.firstOrNull()?.let { model.showSizes(it.root) }
    }
)

/** Suggestions that open the clean-up tools. Each can be hidden and shown again in Settings. */
@Composable
fun CleanHubPage(model: MainViewModel) {
    val visible = suggestions.filter { it.id !in model.settings.hiddenSuggestions }
    PageScaffold(stringResource(R.string.clean), onBack = { model.back() }) {
        if (visible.isEmpty()) {
            Message(R.string.no_suggestions)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(visible, key = { it.id }) { item ->
                    var menu by remember { mutableStateOf(false) }
                    Surface(
                        onClick = { item.open(model) },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(item.icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Text(stringResource(item.title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(item.text), style = MaterialTheme.typography.bodySmall)
                            }
                            Box {
                                IconButton(onClick = { menu = true }) {
                                    Icon(Icons.Filled.MoreVert, stringResource(R.string.more))
                                }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.hide_suggestion)) },
                                        onClick = {
                                            menu = false
                                            model.update { it.copy(hiddenSuggestions = it.hiddenSuggestions + item.id) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HiddenSuggestionsPage(model: MainViewModel) {
    val hidden = suggestions.filter { it.id in model.settings.hiddenSuggestions }
    PageScaffold(stringResource(R.string.hidden_suggestions), onBack = { model.back() }) {
        if (hidden.isEmpty()) {
            Message(R.string.no_hidden_suggestions)
        } else {
            LazyColumn {
                items(hidden, key = { it.id }) { item ->
                    ListItem(
                        leadingContent = { Icon(item.icon, null) },
                        headlineContent = { Text(stringResource(item.title)) },
                        supportingContent = { Text(stringResource(item.text)) },
                        trailingContent = {
                            TextButton(onClick = {
                                model.update { it.copy(hiddenSuggestions = it.hiddenSuggestions - item.id) }
                            }) { Text(stringResource(R.string.show_again)) }
                        }
                    )
                }
            }
        }
    }
}
