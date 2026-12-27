package com.rokib3101.msfiles.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.Tab
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Scanner
import com.rokib3101.msfiles.core.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val ISSUES_URL = "https://github.com/Rokib3101/MsFiles/issues"

private class PlainTile(val icon: ImageVector, val title: String, val subtitle: String?, val onClick: () -> Unit)

/** A category card: [bytes] is null until the storage scan has finished. */
private class CategoryTile(val icon: ImageVector, val title: Int, val bytes: Long?, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(model: MainViewModel) {
    val revision by model.operations.revision.collectAsState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val settings = model.settings
    val root = model.volumes.firstOrNull()?.root

    // One scan feeds the category sizes and the recent files. It runs again only after files changed.
    LaunchedEffect(revision, model.volumes) {
        if (model.volumes.isNotEmpty() && (model.report == null || model.reportRevision != revision)) {
            delay(300)
            model.reportRevision = revision
            model.scan()
        }
    }
    val downloadsSize by produceState<Long?>(null, model.volumes, revision) {
        val roots = model.volumes.map { it.root }
        value = if (roots.isEmpty()) null else withContext(Dispatchers.IO) {
            roots.sumOf { Scanner.folderSize(File(it, "Download")) { !isActive } }
        }
    }
    val trashSize by produceState(0L, revision, model.volumes) {
        val roots = model.volumes.map { it.root }
        value = withContext(Dispatchers.IO) { roots.sumOf { Trash.size(it) } }
    }
    val recent = remember(model.report, revision) {
        model.report?.recentFiles.orEmpty().filter { it.file.exists() }.take(12)
    }

    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val pageColor = if (dark) colors.surfaceContainerLow else colors.surfaceContainerHigh
    val cardColor = if (dark) colors.surfaceContainerHigh else colors.surfaceContainerLowest

    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            HomeDrawer(model, settings.freedBytes, trashSize) { action ->
                scope.launch { drawer.close() }
                action()
            }
        }
    ) {
        val bars = WindowInsets.systemBars.asPaddingValues()
        LazyColumn(
            Modifier.fillMaxSize().background(pageColor),
            contentPadding = PaddingValues(
                top = bars.calculateTopPadding() + 8.dp,
                bottom = bars.calculateBottomPadding() + 24.dp
            )
        ) {
            item {
                Surface(
                    onClick = { root?.let { model.pages.add(Page.Search(it)) } },
                    shape = CircleShape,
                    color = cardColor,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(56.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { scope.launch { drawer.open() } }, Modifier.padding(start = 4.dp)) {
                            Icon(Icons.Filled.Menu, stringResource(R.string.menu))
                        }
                        Text(
                            stringResource(R.string.search_files),
                            Modifier.weight(1f).padding(start = 4.dp),
                            color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Filled.Search, null, Modifier.padding(end = 20.dp))
                    }
                }
            }

            if (recent.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionTitle(R.string.recent_files, Modifier.weight(1f))
                        TextButton(onClick = { model.pages.add(Page.Recent) }) {
                            Text(stringResource(R.string.view_all))
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recent, key = { it.file.path }) { entry ->
                            Surface(
                                onClick = { model.open(entry.file) },
                                shape = RoundedCornerShape(16.dp),
                                color = cardColor,
                                modifier = Modifier.width(112.dp)
                            ) {
                                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.height(72.dp), contentAlignment = Alignment.Center) {
                                        FileIcon(entry, 64.dp)
                                    }
                                    Text(
                                        entry.name, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionTitle(R.string.categories, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp))
                val sizes = model.report?.categorySizes
                fun sizeOf(category: Category): Long? = sizes?.let { it[category] ?: 0L }
                fun search(category: Category) = { root?.let { model.pages.add(Page.Search(it, category)) }; Unit }
                val tiles = listOf(
                    CategoryTile(Icons.Filled.Download, R.string.downloads, downloadsSize) {
                        val folder = root?.let { File(it, "Download") }
                        if (folder != null && folder.isDirectory) model.openFolder(folder)
                        else model.say(R.string.cannot_read)
                    },
                    CategoryTile(Icons.Filled.Image, R.string.cat_image, sizeOf(Category.IMAGE), search(Category.IMAGE)),
                    CategoryTile(Icons.Filled.Movie, R.string.cat_video, sizeOf(Category.VIDEO), search(Category.VIDEO)),
                    CategoryTile(Icons.Filled.AudioFile, R.string.cat_audio, sizeOf(Category.AUDIO), search(Category.AUDIO)),
                    CategoryTile(
                        Icons.Filled.Description, R.string.cat_document, sizeOf(Category.DOCUMENT),
                        search(Category.DOCUMENT)
                    ),
                    CategoryTile(Icons.Filled.Android, R.string.cat_apk, sizeOf(Category.APK), search(Category.APK))
                )
                TileGrid(tiles.size) { index, modifier ->
                    val tile = tiles[index]
                    HomeTile(
                        tile.icon, stringResource(tile.title),
                        tile.bytes?.let { sizeText(it) } ?: "…", modifier, cardColor, tile.onClick
                    )
                }
            }

            val lastRead = model.reading.last()?.let { File(it) }?.takeIf { it.isFile }
            if (settings.showFavorites || settings.showLocked || lastRead != null) {
                item {
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionTitle(R.string.collections, Modifier.weight(1f))
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.more))
                            }
                            DropdownMenu(menu, { menu = false }) {
                                ToggleMenuItem(R.string.starred, settings.showFavorites) {
                                    menu = false; model.update { it.copy(showFavorites = !it.showFavorites) }
                                }
                                ToggleMenuItem(R.string.locked_folder, settings.showLocked) {
                                    menu = false; model.update { it.copy(showLocked = !it.showLocked) }
                                }
                            }
                        }
                    }
                    val starred = stringResource(R.string.starred)
                    val locked = stringResource(R.string.locked_folder)
                    val reading = stringResource(R.string.continue_reading)
                    val tiles = buildList {
                        if (settings.showFavorites) {
                            add(PlainTile(Icons.Filled.StarBorder, starred, null) { model.pages.add(Page.Starred) })
                        }
                        if (settings.showLocked) {
                            add(PlainTile(Icons.Filled.Lock, locked, null) { model.pages.add(Page.LockedFolder) })
                        }
                        if (lastRead != null) {
                            add(PlainTile(Icons.Filled.MenuBook, reading, lastRead.name) { model.read(lastRead) })
                        }
                    }
                    TileGrid(tiles.size) { index, modifier ->
                        val tile = tiles[index]
                        HomeTile(tile.icon, tile.title, tile.subtitle, modifier, cardColor, tile.onClick)
                    }
                }
            }

            item {
                SectionTitle(R.string.all_storage, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp))
                TileGrid(model.volumes.size) { index, modifier ->
                    val volume = model.volumes[index]
                    val free = remember(volume, revision) { volume.root.usableSpace }
                    HomeTile(
                        if (volume.removable) Icons.Filled.SdCard else Icons.Filled.PhoneAndroid,
                        volume.label,
                        stringResource(R.string.storage_free, sizeText(free)),
                        modifier, cardColor
                    ) { model.openFolder(volume.root) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int, modifier: Modifier = Modifier) {
    Text(stringResource(text), modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** Lays [count] tiles out two to a row. */
@Composable
private fun TileGrid(count: Int, tile: @Composable (index: Int, modifier: Modifier) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (start in 0 until count step 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tile(start, Modifier.weight(1f))
                if (start + 1 < count) tile(start + 1, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HomeTile(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    modifier: Modifier,
    color: Color,
    onClick: () -> Unit
) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), color = color) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleMenuItem(label: Int, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = onClick,
        trailingIcon = if (checked) {
            { Icon(Icons.Filled.Check, null) }
        } else null
    )
}

/** The side menu: Clean, Recycle bin, Settings, Help and feedback. [go] closes it, then runs the action. */
@Composable
private fun HomeDrawer(model: MainViewModel, freedBytes: Long, trashBytes: Long, go: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    ModalDrawerSheet {
        Row(Modifier.padding(horizontal = 28.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.FolderOpen, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DrawerRow(Icons.Filled.CleaningServices, R.string.clean, stringResource(R.string.saved_size, sizeText(freedBytes))) {
            go { model.pages.add(Page.Clean) }
        }
        DrawerRow(Icons.Filled.Delete, R.string.recycle_bin, sizeText(trashBytes)) {
            go { model.pages.add(Page.RecycleBin) }
        }
        DrawerRow(Icons.Filled.Settings, R.string.settings, null) {
            go { model.selection = emptySet(); model.tab = Tab.SETTINGS }
        }
        DrawerRow(Icons.AutoMirrored.Filled.HelpOutline, R.string.help_feedback, null) {
            go { openUrl(context, ISSUES_URL) { model.say(R.string.no_app) } }
        }
    }
}

@Composable
private fun DrawerRow(icon: ImageVector, label: Int, badge: String?, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(stringResource(label), fontWeight = FontWeight.SemiBold) },
        selected = false,
        onClick = onClick,
        icon = { Icon(icon, null) },
        badge = if (badge != null) {
            { Text(badge, style = MaterialTheme.typography.labelLarge) }
        } else null,
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}

private fun openUrl(context: Context, url: String, failed: () -> Unit) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        failed()
    }
}
