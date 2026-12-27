package com.rokib3101.msfiles.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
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
import com.rokib3101.msfiles.data.Accent
import com.rokib3101.msfiles.data.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(model: MainViewModel, onHome: (() -> Unit)? = null) {
    val context = LocalContext.current
    Column {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
            navigationIcon = {
                if (onHome != null) IconButton(onClick = onHome) {
                    Icon(Icons.Filled.Home, stringResource(R.string.home))
                }
            }
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.theme), Modifier.padding(16.dp))
            Chips {
                listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark,
                    ThemeMode.AMOLED to R.string.theme_amoled
                ).forEach { (mode, label) ->
                    FilterChip(
                        model.settings.theme == mode,
                        { model.update { it.copy(theme = mode) } },
                        { Text(stringResource(label)) }
                    )
                }
            }
            Text(stringResource(R.string.accent), Modifier.padding(16.dp))
            Chips {
                listOf(
                    Accent.TEAL to R.string.accent_teal, Accent.BLUE to R.string.accent_blue,
                    Accent.PURPLE to R.string.accent_purple, Accent.BROWN to R.string.accent_brown,
                    Accent.SLATE to R.string.accent_slate
                ).forEach { (accent, label) ->
                    FilterChip(
                        model.settings.accent == accent,
                        { model.update { it.copy(accent = accent) } },
                        { Text(stringResource(label)) }
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle(R.string.dynamic_color, model.settings.dynamicColor) { on ->
                    model.update { it.copy(dynamicColor = on) }
                }
            }
            Toggle(R.string.section_quick, model.settings.showQuick) { on -> model.update { it.copy(showQuick = on) } }
            Toggle(R.string.section_categories, model.settings.showCategories) { on ->
                model.update { it.copy(showCategories = on) }
            }
            Toggle(R.string.favorites, model.settings.showFavorites) { on -> model.update { it.copy(showFavorites = on) } }
            Text(stringResource(R.string.grid_columns), Modifier.padding(16.dp))
            Chips {
                listOf(0, 2, 3, 4, 5, 6).forEach { count ->
                    FilterChip(
                        model.settings.columns == count,
                        { model.update { it.copy(columns = count) } },
                        { Text(if (count == 0) stringResource(R.string.automatic) else count.toString()) }
                    )
                }
            }
            Toggle(R.string.compact_list, model.settings.compact) { on ->
                model.update { it.copy(compact = on, grid = if (on) false else it.grid) }
            }
            Toggle(R.string.show_thumbnails, model.settings.thumbnails) { on -> model.update { it.copy(thumbnails = on) } }
            Text(stringResource(R.string.thumbnail_size), Modifier.padding(16.dp))
            Chips {
                listOf(R.string.size_small, R.string.size_medium, R.string.size_large).forEachIndexed { level, label ->
                    FilterChip(
                        model.settings.thumbnailSize == level,
                        { model.update { it.copy(thumbnailSize = level) } },
                        { Text(stringResource(label)) }
                    )
                }
            }
            Text(stringResource(R.string.auto_empty), Modifier.padding(16.dp))
            Chips {
                listOf(0, 7, 30, 90).forEach { days ->
                    FilterChip(
                        model.settings.trashDays == days,
                        { model.update { it.copy(trashDays = days) } },
                        {
                            Text(
                                if (days == 0) stringResource(R.string.never)
                                else stringResource(R.string.after_days, days)
                            )
                        }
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
