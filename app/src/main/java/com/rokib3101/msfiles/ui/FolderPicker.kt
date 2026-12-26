package com.rokib3101.msfiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FolderPicker(
    model: MainViewModel,
    start: File,
    onDismiss: () -> Unit,
    confirm: Int = R.string.extract_here,
    onPick: (File) -> Unit
) {
    var folder by remember { mutableStateOf(start) }
    val children by produceState(emptyList<File>(), folder) {
        value = withContext(Dispatchers.IO) {
            folder.listFiles { f: File -> f.isDirectory && !f.name.startsWith(".") }.orEmpty()
                .sortedBy { it.name.lowercase() }
        }
    }
    val atRoot = model.volumes.any { it.root == folder }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_folder)) },
        text = {
            Column {
                if (model.volumes.size > 1) {
                    Chips {
                        model.volumes.forEach {
                            AssistChip(onClick = { folder = it.root }, label = { Text(it.label) })
                        }
                    }
                }
                Text(folder.path, style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    if (!atRoot) {
                        item {
                            ListItem(
                                modifier = Modifier.clickable { folder.parentFile?.let { folder = it } },
                                headlineContent = { Text("..") }
                            )
                        }
                    }
                    items(children, key = { it.name }) { child ->
                        ListItem(
                            modifier = Modifier.clickable { folder = child },
                            leadingContent = { Icon(Icons.Filled.Folder, null) },
                            headlineContent = { Text(child.name) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onPick(folder) }) {
                Text(stringResource(confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
