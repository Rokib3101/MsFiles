package com.rokib3101.msfiles.ui

import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.Vault
import com.rokib3101.msfiles.core.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** [bytes] stays in memory only; nothing readable is written to storage. */
private class Preview(val name: String, val bytes: ByteArray)

@Composable
fun VaultPage(model: MainViewModel) {
    // Keeps the contents out of screenshots and the recent-apps picture.
    val activity = LocalContext.current as ComponentActivity
    DisposableEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val session = model.vaultSession
    PageScaffold(
        stringResource(R.string.locked_folder),
        onBack = { model.back() },
        actions = {
            if (session != null) Action(Icons.Filled.Lock, R.string.lock_now) { model.lockVault() }
        }
    ) {
        if (session == null) UnlockForm(model) else Contents(model)
    }
}

@Composable
private fun UnlockForm(model: MainViewModel) {
    val exists = remember(model.vaultSession) { model.vault()?.exists() == true }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }

    @Composable
    fun Field(value: String, label: Int, onChange: (String) -> Unit) {
        OutlinedTextField(
            value, onChange, label = { Text(stringResource(label)) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth()
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.Lock, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        if (!exists) Text(stringResource(R.string.vault_warning), textAlign = TextAlign.Center)
        Field(password, R.string.password) { password = it }
        if (!exists) {
            Field(again, R.string.password_again) { again = it }
            Text(stringResource(R.string.password_rule, Vault.MIN_PASSWORD), style = MaterialTheme.typography.bodySmall)
        }
        val ready = if (exists) password.isNotEmpty()
        else password.length >= Vault.MIN_PASSWORD && password == again
        Button(
            enabled = ready && !model.vaultWorking,
            onClick = {
                model.openVault(password.toCharArray(), create = !exists)
                password = ""
                again = ""
            }
        ) { Text(stringResource(if (exists) R.string.unlock else R.string.create_vault)) }
        if (model.vaultWorking) CircularProgressIndicator()
    }
}

@Composable
private fun Contents(model: MainViewModel) {
    val session = model.vaultSession ?: return
    val revision by model.operations.revision.collectAsState()
    val items by produceState<List<VaultItem>?>(null, session, revision) {
        value = withContext(Dispatchers.IO) { session.list() }
    }
    var chosen by remember { mutableStateOf<VaultItem?>(null) }
    var removing by remember { mutableStateOf<VaultItem?>(null) }
    var preview by remember(session) { mutableStateOf<Preview?>(null) }

    val shown = preview
    if (shown != null) {
        BackHandler { preview = null }
        PreviewScreen(shown) { preview = null }
        return
    }
    val list = items
    when {
        list == null -> Loading()
        list.isEmpty() -> Message(R.string.vault_empty)
        else -> LazyColumn {
            items(list, key = { it.file.name }) { item ->
                ListItem(
                    modifier = Modifier.clickable { chosen = item },
                    leadingContent = { Icon(Icons.Filled.LockOpen, null) },
                    headlineContent = { Text(item.name) },
                    supportingContent = { Text(sizeText(item.size)) },
                    trailingContent = { Action(Icons.Filled.Delete, R.string.delete) { removing = item } }
                )
            }
        }
    }
    chosen?.let { item ->
        val category = FileTypes.category(item.name)
        val viewable = category == Category.IMAGE || FileTypes.isText(File(item.name))
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(item.name) },
            text = { Text(stringResource(R.string.restore_note)) },
            confirmButton = {
                TextButton(onClick = { chosen = null; model.restoreFromVault(item) }) {
                    Text(stringResource(R.string.restore))
                }
            },
            dismissButton = {
                if (viewable) {
                    TextButton(onClick = {
                        chosen = null
                        model.readFromVault(item) { bytes -> preview = Preview(item.name, bytes) }
                    }) { Text(stringResource(R.string.view)) }
                }
            }
        )
    }
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(item.name) },
            text = { Text(stringResource(R.string.delete_warning)) },
            confirmButton = {
                TextButton(onClick = { removing = null; model.deleteFromVault(item) }) {
                    Text(stringResource(R.string.delete_forever), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun PreviewScreen(preview: Preview, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
        if (FileTypes.category(preview.name) == Category.IMAGE) {
            val bitmap = remember(preview) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
                BitmapFactory.decodeByteArray(
                    preview.bytes, 0, preview.bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
            if (bitmap == null) Message(R.string.error_open)
            else Image(bitmap.asImageBitmap(), preview.name, Modifier.fillMaxSize())
        } else {
            val lines = remember(preview) { String(preview.bytes, Charsets.UTF_8).split('\n') }
            LazyColumn(Modifier.padding(horizontal = 16.dp)) {
                items(lines) {
                    Text(
                        it, Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                    )
                }
            }
        }
    }
}
