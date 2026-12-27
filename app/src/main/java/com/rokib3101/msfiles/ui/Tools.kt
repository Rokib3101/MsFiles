package com.rokib3101.msfiles.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.BatchRename
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.RenameOptions
import com.rokib3101.msfiles.core.Sorting
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecycleBinPage(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf<List<com.rokib3101.msfiles.core.TrashItem>?>(null) }
    LaunchedEffect(revision) { model.loadTrash() }
    val binned = model.trashItems
    val selected = binned.filter { it.id in chosen }

    PageScaffold(
        stringResource(R.string.recycle_bin),
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.RestoreFromTrash, R.string.restore, enabled = selected.isNotEmpty()) {
                if (model.operations.restore(selected)) chosen = emptySet()
            }
            Action(Icons.Filled.DeleteForever, R.string.delete_forever, enabled = selected.isNotEmpty()) {
                confirm = selected
            }
        }
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.items, binned.size), Modifier.weight(1f))
                TextButton(onClick = { chosen = binned.map { it.id }.toSet() }, enabled = binned.isNotEmpty()) {
                    Text(stringResource(R.string.select_all))
                }
                TextButton(onClick = { confirm = binned }, enabled = binned.isNotEmpty()) {
                    Text(stringResource(R.string.empty_bin))
                }
            }
            if (binned.isEmpty()) Message(R.string.bin_empty)
            LazyColumn {
                items(binned, key = { it.volume.path + it.id }) { item ->
                    val toggle = { chosen = if (item.id in chosen) chosen - item.id else chosen + item.id }
                    ListItem(
                        modifier = Modifier.combinedClickable(onClick = toggle, onLongClick = toggle),
                        leadingContent = { Checkbox(item.id in chosen, { toggle() }) },
                        headlineContent = { Text(item.file.name) },
                        supportingContent = {
                            Column {
                                Text(item.originalPath)
                                Text(stringResource(R.string.deleted_on, dateText(item.deletedAt)))
                            }
                        }
                    )
                }
            }
        }
    }
    confirm?.let { list ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.delete_title, list.size)) },
            text = { Text(stringResource(R.string.delete_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (model.operations.purge(list)) chosen = emptySet()
                }) { Text(stringResource(R.string.delete_forever), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun DuplicatesPage(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    var chosen by remember { mutableStateOf(setOf<File>()) }
    var deleting by remember { mutableStateOf(false) }
    val groups = remember(model.duplicates, revision) {
        model.duplicates?.map { group -> group.copy(copies = group.copies.filter { it.file.exists() }) }
            ?.filter { it.copies.size > 1 }
    }
    val selected = chosen.filter { file -> groups.orEmpty().any { g -> g.copies.any { it.file == file } } }.toSet()

    PageScaffold(
        stringResource(R.string.duplicates),
        onBack = { model.back() },
        actions = {
            Action(Icons.Filled.Delete, R.string.delete, enabled = selected.isNotEmpty()) { deleting = true }
        }
    ) {
        Column {
            Chips {
                model.volumes.forEach { volume ->
                    AssistChip(
                        onClick = { chosen = emptySet(); model.findDuplicates(volume.root) },
                        label = { Text(stringResource(R.string.scan_volume, volume.label)) }
                    )
                }
            }
            val progress = model.duplicateProgress
            when {
                progress != null -> Column(Modifier.padding(16.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.checking, progress.first, progress.second))
                    TextButton(onClick = { model.cancelDuplicates() }) { Text(stringResource(R.string.cancel)) }
                }
                groups == null -> Message(R.string.duplicates_hint)
                groups.isEmpty() -> Message(R.string.no_results)
                else -> LazyColumn {
                    groups.forEach { group ->
                        item(key = "header-" + group.copies.first().file.path) {
                            HorizontalDivider()
                            Text(
                                stringResource(R.string.copies_of, group.copies.size, sizeText(group.size)),
                                Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall
                            )
                        }
                        items(group.copies, key = { it.file.path }) { copy ->
                            ListItem(
                                leadingContent = {
                                    Checkbox(copy.file in chosen, { on ->
                                        chosen = if (on) chosen + copy.file else chosen - copy.file
                                    })
                                },
                                headlineContent = { Text(copy.file.name) },
                                supportingContent = {
                                    Column {
                                        Text(copy.file.parent.orEmpty())
                                        Text(dateText(copy.modified))
                                    }
                                },
                                trailingContent = {
                                    Action(Icons.Filled.OpenInNew, R.string.open_with) { model.open(copy.file) }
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
            model.deleteDuplicates(selected, permanent)
            chosen = emptySet()
        }
    }
}

@Composable
fun BatchRenameDialog(model: MainViewModel, files: List<File>, onDismiss: () -> Unit) {
    val ordered = remember(files) {
        val names = Sorting.nameComparator()
        files.sortedWith { a, b -> names.compare(a.name, b.name) }
    }
    var newName by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var numbering by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf("1") }
    var digits by remember { mutableStateOf(2) }
    val steps = remember(newName, prefix, suffix, numbering, start, digits) {
        BatchRename.plan(
            ordered,
            RenameOptions(newName, prefix, suffix, numbering, start.toIntOrNull() ?: 1, digits)
        )
    }
    val ready = steps.all { it.ok } && steps.any { it.newName != it.file.name }

    @Composable
    fun Field(value: String, label: Int, onChange: (String) -> Unit) {
        OutlinedTextField(value, onChange, label = { Text(stringResource(label)) }, singleLine = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.batch_rename)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field(newName, R.string.new_name_optional) { newName = it }
                Field(prefix, R.string.prefix) { prefix = it }
                Field(suffix, R.string.suffix) { suffix = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(numbering, { numbering = it })
                    Text(stringResource(R.string.numbering))
                }
                if (numbering) {
                    OutlinedTextField(
                        start, { value -> start = value.filter { it.isDigit() }.take(6) },
                        label = { Text(stringResource(R.string.start_number)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Chips {
                        (1..4).forEach { n ->
                            FilterChip(digits == n, { digits = n }, { Text("1".padStart(n, '0')) })
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.preview), style = MaterialTheme.typography.titleSmall)
                steps.take(20).forEach { step ->
                    Text(
                        step.file.name + " → " + step.newName,
                        color = if (step.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (steps.size > 20) Text("…")
                if (steps.any { !it.ok }) {
                    Text(stringResource(R.string.error_name), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = { onDismiss(); model.batchRename(steps) }) {
                Text(stringResource(R.string.rename))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
