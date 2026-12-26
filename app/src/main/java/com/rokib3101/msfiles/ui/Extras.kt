package com.rokib3101.msfiles.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Organizer
import com.rokib3101.msfiles.core.Placement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Shows exactly what would move before anything happens. */
@Composable
fun OrganizeDialog(model: MainViewModel, folder: File, onDismiss: () -> Unit) {
    val plan by produceState<List<Placement>?>(null, folder) {
        value = withContext(Dispatchers.IO) { Organizer.plan(folder) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.organize)) },
        text = {
            val list = plan
            when {
                list == null -> CircularProgressIndicator()
                list.isEmpty() -> Text(stringResource(R.string.no_results))
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(list) {
                        Text(
                            it.file.name + " → " + it.target.parentFile?.name,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !plan.isNullOrEmpty(),
                onClick = { onDismiss(); plan?.let { model.organize(it) } }
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun TarPage(model: MainViewModel, file: File) {
    var picking by remember { mutableStateOf(false) }
    PageScaffold(file.name, onBack = { model.back() }) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.Archive, null, Modifier.size(72.dp))
            Text(sizeText(file.length()))
            Button(onClick = { model.extractTar(file) }) { Text(stringResource(R.string.extract_all)) }
            TextButton(onClick = { picking = true }) { Text(stringResource(R.string.extract_to)) }
        }
    }
    if (picking) {
        file.parentFile?.let { start ->
            FolderPicker(model, start, { picking = false }) { model.extractTar(file, it) }
        }
    }
}
