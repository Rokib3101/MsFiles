package com.rokib3101.msfiles.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.Tab
import com.rokib3101.msfiles.core.Conflict
import com.rokib3101.msfiles.data.Accent
import com.rokib3101.msfiles.data.ThemeMode

private class Shades(val light: Color, val lightContainer: Color, val dark: Color, val darkContainer: Color)

private fun shades(accent: Accent) = when (accent) {
    Accent.TEAL -> Shades(Color(0xFF0B5D4E), Color(0xFFD3E8E0), Color(0xFF7FD8C1), Color(0xFF334B43))
    Accent.BLUE -> Shades(Color(0xFF1D5A96), Color(0xFFD5E3F7), Color(0xFFA2C9FF), Color(0xFF31455E))
    Accent.PURPLE -> Shades(Color(0xFF66478F), Color(0xFFE9DDF8), Color(0xFFD5BBFF), Color(0xFF483C59))
    Accent.BROWN -> Shades(Color(0xFF7A5230), Color(0xFFF6DEC8), Color(0xFFF0BC90), Color(0xFF554130))
    Accent.SLATE -> Shades(Color(0xFF46606F), Color(0xFFD6E4EC), Color(0xFFB4CAD9), Color(0xFF39474F))
}

private fun scheme(accent: Accent, theme: ThemeMode, dark: Boolean): ColorScheme {
    val c = shades(accent)
    if (!dark) {
        return lightColorScheme(
            primary = c.light, primaryContainer = c.lightContainer, secondaryContainer = c.lightContainer
        )
    }
    val scheme = darkColorScheme(
        primary = c.dark, primaryContainer = c.darkContainer, secondaryContainer = c.darkContainer
    )
    // True black saves power on AMOLED screens.
    return if (theme != ThemeMode.AMOLED) scheme else scheme.copy(
        background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF0E0E0E),
        surfaceContainerLow = Color(0xFF0A0A0A), surfaceContainerHigh = Color(0xFF161616)
    )
}

@Composable
fun MsFilesRoot(model: MainViewModel) {
    val dark = when (model.settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val activity = LocalContext.current as ComponentActivity
    LaunchedEffect(dark) {
        val style = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    var colors = scheme(model.settings.accent, model.settings.theme, dark)
    if (model.settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Material You: colours taken from the phone's wallpaper (Android 12 and newer).
        val system = if (dark) dynamicDarkColorScheme(activity) else dynamicLightColorScheme(activity)
        colors = if (model.settings.theme != ThemeMode.AMOLED) system
        else system.copy(background = Color.Black, surface = Color.Black)
    }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalThumbs provides ThumbStyle(model.settings.thumbnails, model.settings.thumbnailSize),
            LocalFolderColors provides model.settings.folderColors
        ) {
            Surface(Modifier.fillMaxSize()) {
                if (model.hasAccess) Main(model) else PermissionScreen(model)
            }
        }
    }
}

@Composable
private fun PermissionScreen(model: MainViewModel) {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.refreshAccess()
        // Permanently denied: the only way left is the system settings page.
        if (!model.hasAccess) {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.FolderOpen, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.permission_title),
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.permission_body), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                } catch (e: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                legacy.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        }) { Text(stringResource(R.string.grant)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Main(model: MainViewModel) {
    val snackbar = remember { SnackbarHostState() }
    val message by model.operations.message.collectAsState()
    val undoLabel = stringResource(R.string.undo)
    LaunchedEffect(message) {
        message?.let { notice ->
            val result = snackbar.showSnackbar(
                notice.text,
                actionLabel = if (notice.undo != null) undoLabel else null,
                duration = if (notice.undo != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            model.operations.messageShown()
            if (result == SnackbarResult.ActionPerformed) notice.undo?.invoke()
        }
    }
    BackHandler(model.pages.isNotEmpty() || model.selection.isNotEmpty() || model.tab != Tab.HOME) {
        model.back()
    }

    Box(Modifier.fillMaxSize()) {
        val page = model.pages.lastOrNull()
        if (page != null) {
            when (page) {
                is Page.Image -> ImageViewer(model, page.file)
                is Page.Media ->
                    if (page.audio) AudioViewer(model, page.file) else VideoViewer(model, page.file)
                is Page.Reader -> ReaderPage(model, page.file)
                Page.RecycleBin -> RecycleBinPage(model)
                Page.DuplicateFiles -> DuplicatesPage(model)
                Page.LockedFolder -> VaultPage(model)
                Page.Cleanup -> CleanupPage(model)
                is Page.Sizes -> SizesPage(model, page.root)
                is Page.Pdf -> PdfViewer(model, page.file)
                is Page.Text -> TextViewer(model, page.file)
                is Page.Zip -> ZipViewer(model, page.file)
                is Page.Search -> SearchPage(model, page.root, page.category)
                is Page.Tar -> TarPage(model, page.file)
                Page.Large -> LargeFilesPage(model)
                Page.Recent -> RecentPage(model)
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar {
                        listOf(
                            Triple(Tab.HOME, Icons.Filled.Home, R.string.home),
                            Triple(Tab.BROWSE, Icons.Filled.Folder, R.string.browse),
                            Triple(Tab.SETTINGS, Icons.Filled.Settings, R.string.settings)
                        ).forEach { (tab, icon, label) ->
                            NavigationBarItem(
                                selected = model.tab == tab,
                                onClick = { model.tab = tab; model.selection = emptySet() },
                                icon = { Icon(icon, null) },
                                label = { Text(stringResource(label)) }
                            )
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                    when (model.tab) {
                        Tab.HOME -> HomeScreen(model)
                        Tab.BROWSE -> BrowseScreen(model)
                        Tab.SETTINGS -> SettingsScreen(model)
                    }
                }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp)
        )
    }
    OperationDialogs(model)
}

@Composable
private fun OperationDialogs(model: MainViewModel) {
    val progress by model.operations.progress.collectAsState()
    val conflict by model.operations.conflict.collectAsState()
    val view = LocalView.current
    val busy = progress != null
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(busy) {
        if (busy && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && model.shouldAskNotifications()) {
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    val request = conflict
    if (request != null) {
        var all by remember(request) { mutableStateOf(false) }
        fun answer(choice: Conflict) { request.answer.complete(choice to all) }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.conflict_title)) },
            text = {
                Column {
                    Text(request.name)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(all, { all = it })
                        Text(stringResource(R.string.apply_all))
                    }
                    TextButton(onClick = { answer(Conflict.KEEP_BOTH) }) { Text(stringResource(R.string.keep_both)) }
                    TextButton(onClick = { answer(Conflict.REPLACE) }) { Text(stringResource(R.string.replace)) }
                    TextButton(onClick = { answer(Conflict.SKIP) }) { Text(stringResource(R.string.skip)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { model.operations.cancel() }) { Text(stringResource(R.string.cancel)) }
            }
        )
    } else {
        progress?.let { p ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.working)) },
                text = {
                    Column {
                        Text(p.current, maxLines = 2)
                        Spacer(Modifier.height(12.dp))
                        val fraction = p.fraction
                        if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = { model.operations.cancel() }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
    }
}
