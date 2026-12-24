package com.rokib3101.msfiles.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.rokib3101.msfiles.BuildConfig
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.data.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(model: MainViewModel) {
    val context = LocalContext.current
    Column {
        TopAppBar(title = { Text(stringResource(R.string.settings)) })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.theme), Modifier.padding(16.dp))
            Chips {
                listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark
                ).forEach { (mode, label) ->
                    FilterChip(
                        model.settings.theme == mode,
                        { model.update { it.copy(theme = mode) } },
                        { Text(stringResource(label)) }
                    )
                }
            }
            Toggle(R.string.show_hidden, model.settings.showHidden) { on -> model.update { it.copy(showHidden = on) } }
            Toggle(R.string.grid_view, model.settings.grid) { on -> model.update { it.copy(grid = on) } }
            ListItem(
                headlineContent = { Text(stringResource(R.string.clear_cache)) },
                modifier = Modifier.clickable {
                    context.imageLoader.memoryCache?.clear()
                    context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                    model.say(R.string.cache_cleared)
                }
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.privacy)) },
                supportingContent = { Text(stringResource(R.string.privacy_text)) }
            )
            ListItem(headlineContent = { Text(stringResource(R.string.version, BuildConfig.VERSION_NAME)) })
        }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        trailingContent = { Switch(checked, onChange) }
    )
}
