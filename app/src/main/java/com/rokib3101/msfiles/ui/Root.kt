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
import com.rokib3101.msfiles.data.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFF0B5D4E),
    primaryContainer = Color(0xFFB7F0DF),
    secondaryContainer = Color(0xFFD3E8E0),
    tertiary = Color(0xFF7A5900)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD8C1),
    primaryContainer = Color(0xFF00513F),
    secondaryContainer = Color(0xFF334B43),
    tertiary = Color(0xFFE8C15A)
)

@Composable
fun MsFilesRoot(model: MainViewModel) {
    val dark = when (model.settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val activity = LocalContext.current as ComponentActivity
    LaunchedEffect(dark) {
        val style = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        Surface(Modifier.fillMaxSize()) {
            if (model.hasAccess) Main(model) else PermissionScreen(model)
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
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            model.operations.messageShown()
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
                is Page.Media -> MediaViewer(model, page.file, page.audio)
                is Page.Pdf -> PdfViewer(model, page.file)
                is Page.Text -> TextViewer(model, page.file)
                is Page.Zip -> ZipViewer(model, page.file)
                is Page.Search -> SearchPage(model, page.root)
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
