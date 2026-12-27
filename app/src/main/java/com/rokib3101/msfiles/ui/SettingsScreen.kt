package com.rokib3101.msfiles.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.rokib3101.msfiles.BuildConfig
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.data.Accent
import com.rokib3101.msfiles.data.ThemeMode
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(model: MainViewModel) {
    val context = LocalContext.current
    val s = model.settings
    var about by remember { mutableStateOf(false) }
    var learnMore by remember { mutableStateOf(false) }
    val language = remember {
        Locale.getDefault().let { it.getDisplayName(it).replaceFirstChar { c -> c.uppercase(it) } }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.settings)) },
            navigationIcon = { Action(Icons.AutoMirrored.Filled.ArrowBack, R.string.back) { model.back() } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SettingRow(Icons.Filled.Translate, stringResource(R.string.language), language) {
                openLanguage(context) { model.say(R.string.no_app) }
            }

            Section(R.string.search)
            SettingRow(
                Icons.Filled.Delete, stringResource(R.string.clear_search_history),
                stringResource(R.string.clear_search_history_text)
            ) {
                model.update { it.copy(recentSearches = emptyList()) }
                model.say(R.string.search_history_cleared)
            }
            SettingRow(
                Icons.Filled.PauseCircleOutline, stringResource(R.string.pause_history),
                stringResource(R.string.pause_history_text),
                trailing = { Switch(s.pauseHistory, { on -> model.update { it.copy(pauseHistory = on) } }) }
            ) { model.update { it.copy(pauseHistory = !it.pauseHistory) } }
            SettingRow(
                Icons.Filled.AutoAwesome, stringResource(R.string.smart_search), null,
                supporting = {
                    Column {
                        Text(stringResource(R.string.smart_search_text))
                        Text(
                            stringResource(R.string.learn_more),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { learnMore = true }.padding(vertical = 4.dp)
                        )
                    }
                },
                trailing = { Switch(s.smartSearch, { on -> model.update { it.copy(smartSearch = on) } }) }
            ) { model.update { it.copy(smartSearch = !it.smartSearch) } }

            Section(R.string.clean)
            SettingRow(Icons.Filled.VisibilityOff, stringResource(R.string.hidden_suggestions), null) {
                model.pages.add(Page.HiddenSuggestions)
            }

            Section(R.string.browse)
            SettingRow(
                Icons.Filled.Visibility, stringResource(R.string.show_hidden),
                stringResource(R.string.show_hidden_text),
                trailing = { Switch(s.showHidden, { on -> model.update { it.copy(showHidden = on) } }) }
            ) { model.update { it.copy(showHidden = !it.showHidden) } }
            SettingRow(Icons.Filled.Lock, stringResource(R.string.locked_folder), null) {
                model.pages.add(Page.LockedFolder)
            }

            Section(R.string.appearance)
            Label(R.string.theme)
            Chips {
                listOf(
                    ThemeMode.SYSTEM to R.string.theme_system,
                    ThemeMode.LIGHT to R.string.theme_light,
                    ThemeMode.DARK to R.string.theme_dark,
                    ThemeMode.AMOLED to R.string.theme_amoled
                ).forEach { (mode, label) ->
                    FilterChip(s.theme == mode, { model.update { it.copy(theme = mode) } }, { Text(stringResource(label)) })
                }
            }
            Label(R.string.accent)
            Chips {
                listOf(
                    Accent.TEAL to R.string.accent_teal, Accent.BLUE to R.string.accent_blue,
                    Accent.PURPLE to R.string.accent_purple, Accent.BROWN to R.string.accent_brown,
                    Accent.SLATE to R.string.accent_slate
                ).forEach { (accent, label) ->
                    FilterChip(s.accent == accent, { model.update { it.copy(accent = accent) } }, { Text(stringResource(label)) })
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingRow(
                    null, stringResource(R.string.dynamic_color), null,
                    trailing = { Switch(s.dynamicColor, { on -> model.update { it.copy(dynamicColor = on) } }) }
                ) { model.update { it.copy(dynamicColor = !it.dynamicColor) } }
            }

            Section(R.string.display)
            SettingRow(
                null, stringResource(R.string.grid_view), null,
                trailing = { Switch(s.grid, { on -> model.update { it.copy(grid = on) } }) }
            ) { model.update { it.copy(grid = !it.grid) } }
            Label(R.string.grid_columns)
            Chips {
                listOf(0, 2, 3, 4, 5, 6).forEach { count ->
                    FilterChip(
                        s.columns == count, { model.update { it.copy(columns = count) } },
                        { Text(if (count == 0) stringResource(R.string.automatic) else count.toString()) }
                    )
                }
            }
            SettingRow(
                null, stringResource(R.string.compact_list), null,
                trailing = {
                    Switch(s.compact, { on -> model.update { it.copy(compact = on, grid = if (on) false else it.grid) } })
                }
            ) { model.update { it.copy(compact = !it.compact, grid = if (!it.compact) false else it.grid) } }
            SettingRow(
                null, stringResource(R.string.show_thumbnails), null,
                trailing = { Switch(s.thumbnails, { on -> model.update { it.copy(thumbnails = on) } }) }
            ) { model.update { it.copy(thumbnails = !it.thumbnails) } }
            Label(R.string.thumbnail_size)
            Chips {
                listOf(R.string.size_small, R.string.size_medium, R.string.size_large).forEachIndexed { level, label ->
                    FilterChip(s.thumbnailSize == level, { model.update { it.copy(thumbnailSize = level) } }, { Text(stringResource(label)) })
                }
            }

            Section(R.string.recycle_bin)
            Label(R.string.auto_empty)
            Chips {
                listOf(0, 7, 30, 90).forEach { days ->
                    FilterChip(
                        s.trashDays == days, { model.update { it.copy(trashDays = days) } },
                        {
                            Text(
                                if (days == 0) stringResource(R.string.never)
                                else stringResource(R.string.after_days, days)
                            )
                        }
                    )
                }
            }

            Section(R.string.other_settings)
            SettingRow(Icons.Filled.DeleteSweep, stringResource(R.string.clear_cache), null) {
                context.imageLoader.memoryCache?.clear()
                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                model.say(R.string.cache_cleared)
            }
            SettingRow(Icons.Filled.Info, stringResource(R.string.about_app), null) { about = true }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }

    if (about) {
        AlertDialog(
            onDismissRequest = { about = false },
            title = { Text(stringResource(R.string.app_name)) },
            text = {
                Column {
                    Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.privacy_text))
                }
            },
            confirmButton = { TextButton(onClick = { about = false }) { Text(stringResource(R.string.ok)) } }
        )
    }
    if (learnMore) {
        AlertDialog(
            onDismissRequest = { learnMore = false },
            title = { Text(stringResource(R.string.smart_search)) },
            text = { Text(stringResource(R.string.smart_search_info)) },
            confirmButton = { TextButton(onClick = { learnMore = false }) { Text(stringResource(R.string.ok)) } }
        )
    }
}

/** Opens the app's own language screen (Android 13 and newer) or the system language list. */
private fun openLanguage(context: Context, failed: () -> Unit) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}"))
    } else {
        Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        failed()
    }
}

@Composable
private fun Section(title: Int) {
    HorizontalDivider()
    Text(
        stringResource(title),
        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun Label(text: Int) {
    Text(stringResource(text), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp))
}

/** One settings line: optional icon, title, optional text, optional switch. */
@Composable
private fun SettingRow(
    icon: ImageVector?,
    title: String,
    text: String?,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = if (icon != null) {
            { Icon(icon, null) }
        } else null,
        headlineContent = { Text(title) },
        supportingContent = when {
            supporting != null -> supporting
            text != null -> {
                { Text(text) }
            }
            else -> null
        },
        trailingContent = trailing
    )
}
