package com.rokib3101.msfiles.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rokib3101.msfiles.Clipboard
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.Page
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.Entry
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.Trash
import com.rokib3101.msfiles.core.Vault
import com.rokib3101.msfiles.core.SortBy
import com.rokib3101.msfiles.core.Sorting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** [entries] is null when the folder cannot be read. */
private data class Listing(val folder: File, val entries: List<Entry>?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(model: MainViewModel) {
    val directory = model.directory ?: return
    val settings = model.settings
    val revision by model.operations.revision.collectAsState()
    val order = model.sortFor(directory)
    val listing by produceState<Listing?>(null, directory, settings.showHidden, order, revision) {
        value = withContext(Dispatchers.IO) {
            val entries = directory.listFiles()?.filter {
                !it.name.startsWith(".msfiles-") && it.name != Trash.DIR && it.name != Vault.DIR && (settings.showHidden || !it.name.startsWith("."))
            }?.map { Entry.of(it) }
            Listing(directory, entries?.let { Sorting.sort(it, order.first, order.second) })
        }
        if (model.selection.any { !it.exists() }) {
            model.selection = model.selection.filter { it.exists() }.toSet()
        }
    }
    val current = listing?.takeIf { it.folder == directory }
    val selecting = model.selection.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        if (selecting) SelectionBar(model, current?.entries.orEmpty())
        else FolderBar(model, directory, current?.entries.orEmpty())
        if (model.folderTabs.size > 1) {
            ScrollableTabRow(selectedTabIndex = model.folderTab, edgePadding = 0.dp) {
                model.folderTabs.forEachIndexed { index, folder ->
                    val shown = if (index == model.folderTab) directory else folder
                    Tab(
                        selected = index == model.folderTab,
                        onClick = { model.switchTab(index) },
                        text = { Text(shown.name, maxLines = 1) }
                    )
                }
            }
        }
        Breadcrumbs(model, directory)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val entries = current?.entries
            when {
                current == null -> Loading()
                entries == null -> Message(R.string.cannot_read)
                entries.isEmpty() -> Message(R.string.empty_folder)
                else -> {
                    val state = model.scrollStates.getOrPut(directory.path) { LazyGridState() }
                    LazyVerticalGrid(
                        columns = when {
                            !settings.grid -> GridCells.Fixed(1)
                            settings.columns > 0 -> GridCells.Fixed(settings.columns)
                            else -> GridCells.Adaptive(LocalThumbs.current.column)
                        },
                        state = state,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(entries, key = { it.name }) { entry ->
                            val selected = entry.file in model.selection
                            val click = {
                                if (model.selection.isNotEmpty()) model.toggle(entry.file)
                                else model.open(entry.file)
                            }
                            val longClick = { model.toggle(entry.file) }
                            if (settings.grid) FileCell(entry, selected, click, longClick)
                            else FileRow(entry, selected, click, longClick, compact = settings.compact)
                        }
                    }
                }
            }
        }
        if (model.shared.isNotEmpty()) {
            BottomBar(
                stringResource(R.string.save_count, model.shared.size), R.string.save_here,
                onCancel = { model.shared = emptyList() }, onConfirm = { model.saveShared() }
            )
        }
        model.clipboard?.let { clip ->
            BottomBar(
                stringResource(R.string.selected, clip.files.size), R.string.paste,
                onCancel = { model.clipboard = null }, onConfirm = { model.paste() }
            )
        }
    }
}

@Composable
private fun BottomBar(label: String, confirm: Int, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Surface(tonalElevation = 4.dp) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(start = 8.dp))
            TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            Button(onClick = onConfirm) { Text(stringResource(confirm)) }
        }
    }
}

@Composable
private fun Breadcrumbs(model: MainViewModel, directory: File) {
    val volume = model.volumeOf(directory)
    if (model.volumes.size > 1) {
        Chips {
            model.volumes.forEach {
                FilterChip(
                    selected = it == volume,
                    onClick = { model.openFolder(it.root) },
                    label = { Text(it.label) }
                )
            }
        }
    }
    val trail = generateSequence(directory) { if (it == volume?.root) null else it.parentFile }
        .toList().reversed()
    Chips {
        trail.forEach { folder ->
            TextButton(onClick = { model.openFolder(folder) }) {
                Text(if (folder == volume?.root) volume.label else folder.name)
            }
            if (folder != directory) Text("›")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderBar(model: MainViewModel, directory: File, entries: List<Entry>) {
    val settings = model.settings
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf<Boolean?>(null) } // true = folder
    val favorite = directory.path in settings.favorites
    val order = model.sortFor(directory)
    var goTo by remember { mutableStateOf(false) }
    var organizing by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            val volume = model.volumeOf(directory)
            Text(
                if (volume?.root == directory) volume.label else directory.name,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = { Action(Icons.AutoMirrored.Filled.ArrowBack, R.string.back) { model.back() } },
        actions = {
            Action(Icons.Filled.Search, R.string.search) { model.pages.add(Page.Search(directory)) }
            Action(
                if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (favorite) R.string.remove_favorite else R.string.add_favorite
            ) {
                model.update {
                    it.copy(favorites = if (favorite) it.favorites - directory.path else it.favorites + directory.path)
                }
            }
            Box {
                Action(Icons.Filled.Sort, R.string.sort) { sortMenu = true }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    listOf(
                        SortBy.NAME to R.string.sort_name, SortBy.DATE to R.string.sort_date,
                        SortBy.SIZE to R.string.sort_size, SortBy.TYPE to R.string.sort_type
                    ).forEach { (by, label) ->
                        MenuItem(label, checked = order.first == by) {
                            sortMenu = false; model.setSort(directory, by, order.second)
                        }
                    }
                    HorizontalDivider()
                    MenuItem(R.string.ascending, checked = order.second) {
                        sortMenu = false; model.setSort(directory, order.first, !order.second)
                    }
                    MenuItem(R.string.only_this_folder, checked = directory.path in settings.folderSorts) {
                        sortMenu = false; model.toggleFolderSort(directory)
                    }
                }
            }
            Box {
                Action(Icons.Filled.MoreVert, R.string.more) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    MenuItem(R.string.new_folder) { menu = false; create = true }
                    MenuItem(R.string.new_file) { menu = false; create = false }
                    MenuItem(if (settings.grid) R.string.list_view else R.string.grid_view) {
                        menu = false; model.update { it.copy(grid = !it.grid) }
                    }
                    MenuItem(R.string.compact_list, checked = settings.compact) {
                        menu = false; model.update { it.copy(compact = !it.compact, grid = false) }
                    }
                    MenuItem(R.string.add_to_home_screen) { menu = false; model.pinFolder(directory) }
                    MenuItem(R.string.open_new_tab) { menu = false; model.newTab(directory) }
                    if (model.folderTabs.size > 1) {
                        MenuItem(R.string.close_tab) { menu = false; model.closeTab() }
                    }
                    MenuItem(R.string.go_to_path) { menu = false; goTo = true }
                    MenuItem(R.string.start_folder, checked = settings.startFolder == directory.path) {
                        menu = false
                        model.update {
                            it.copy(startFolder = if (it.startFolder == directory.path) "" else directory.path)
                        }
                    }
                    if (model.volumes.none { it.root == directory }) {
                        MenuItem(R.string.organize) { menu = false; organizing = true }
                    }
                    MenuItem(R.string.show_hidden, checked = settings.showHidden) {
                        menu = false; model.update { it.copy(showHidden = !it.showHidden) }
                    }
                    MenuItem(R.string.select_all) {
                        menu = false; model.selection = entries.map { it.file }.toSet()
                    }
                }
            }
        }
    )
    create?.let { isFolder ->
        NameDialog(
            if (isFolder) R.string.new_folder else R.string.new_file,
            if (isFolder) "" else ".txt",
            onDismiss = { create = null }
        ) { model.create(it, isFolder) }
    }
    if (goTo) NameDialog(R.string.go_to_path, directory.path, onDismiss = { goTo = false }) { model.goTo(it) }
    if (organizing) OrganizeDialog(model, directory) { organizing = false }
}

@Composable
private fun MenuItem(label: Int, checked: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = onClick,
        trailingIcon = if (checked) {
            { Icon(Icons.Filled.Check, null) }
        } else null
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(model: MainViewModel, entries: List<Entry>) {
    val files = model.selection.toList()
    val single = files.singleOrNull()
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var batch by remember { mutableStateOf<List<File>?>(null) }
    var locking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf<Boolean?>(null) } // true = move
    var coloring by remember { mutableStateOf<File?>(null) }
    var details by remember { mutableStateOf<File?>(null) }

    fun hold(move: Boolean) {
        model.clipboard = Clipboard(files, move)
        model.selection = emptySet()
    }

    TopAppBar(
        title = { Text(files.size.toString()) },
        navigationIcon = { Action(Icons.Filled.Close, R.string.close) { model.selection = emptySet() } },
        actions = {
            Action(Icons.Filled.ContentCopy, R.string.copy) { hold(false) }
            Action(Icons.Filled.ContentCut, R.string.cut) { hold(true) }
            // The recycle bin makes this safe: it moves at once, and the message offers Undo.
            Action(Icons.Filled.Delete, R.string.delete) { model.delete(files, permanent = false) }
            Action(Icons.Filled.SelectAll, R.string.select_all) { model.selection = entries.map { it.file }.toSet() }
            Box {
                Action(Icons.Filled.MoreVert, R.string.more) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    MenuItem(R.string.invert_selection) {
                        menu = false
                        model.selection = entries.map { it.file }.toSet() - model.selection
                    }
                    MenuItem(R.string.delete_forever) { menu = false; deleting = true }
                    MenuItem(R.string.copy_to) { menu = false; sending = false }
                    MenuItem(R.string.move_to) { menu = false; sending = true }
                    if (single?.isDirectory == true) {
                        MenuItem(R.string.folder_color) { menu = false; coloring = single }
                        MenuItem(R.string.open_new_tab) { menu = false; model.newTab(single) }
                    }
                    if (files.any { it.isFile }) {
                        MenuItem(R.string.share) { menu = false; model.share(files) }
                    }
                    MenuItem(R.string.compress) { menu = false; model.compress(files) }
                    if (files.all { it.isFile }) {
                        MenuItem(R.string.move_to_vault) { menu = false; locking = true }
                    }
                    if (files.all { it.isFile && FileTypes.category(it.name) == Category.IMAGE }) {
                        MenuItem(R.string.make_pdf) { menu = false; model.makePdf(files) }
                        MenuItem(R.string.smaller_copy) { menu = false; model.smallerCopies(files) }
                    }
                    if (files.size > 1) {
                        MenuItem(R.string.batch_rename) { menu = false; batch = files }
                    }
                    if (single != null) {
                        MenuItem(R.string.rename) { menu = false; renaming = single }
                        if (single.isFile) {
                            MenuItem(R.string.open_with) { menu = false; model.openExternally(single) }
                        }
                        if (FileTypes.isPdf(single) || FileTypes.isText(single)) {
                            MenuItem(R.string.reading_mode) {
                                menu = false; model.selection = emptySet(); model.read(single)
                            }
                        }
                        MenuItem(R.string.details) { menu = false; details = single }
                        MenuItem(R.string.copy_path) {
                            menu = false; clipboard.setText(AnnotatedString(single.path))
                        }
                    }
                }
            }
        }
    )
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_title, files.size)) },
            text = { Text(stringResource(R.string.delete_warning)) },
            confirmButton = {
                TextButton(onClick = { deleting = false; model.delete(files, permanent = true) }) {
                    Text(stringResource(R.string.delete_forever), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    batch?.let { BatchRenameDialog(model, it) { batch = null } }
    if (locking) {
        AlertDialog(
            onDismissRequest = { locking = false },
            title = { Text(stringResource(R.string.move_to_vault)) },
            text = { Text(stringResource(R.string.move_to_vault_note)) },
            confirmButton = {
                TextButton(onClick = { locking = false; model.moveToVault(files) }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = { locking = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    renaming?.let { file ->
        NameDialog(
            R.string.rename, file.name, onDismiss = { renaming = null }, warnExtension = file.isFile
        ) { model.rename(file, it) }
    }
    sending?.let { move ->
        model.directory?.let { start ->
            FolderPicker(model, start, { sending = null }, R.string.choose_this) { model.transferTo(files, it, move) }
        }
    }
    coloring?.let { folder ->
        AlertDialog(
            onDismissRequest = { coloring = null },
            title = { Text(stringResource(R.string.folder_color)) },
            text = {
                Row {
                    FolderPalette.forEachIndexed { index, color ->
                        IconButton(onClick = {
                            model.update { it.copy(folderColors = it.folderColors + (folder.path to index)) }
                            coloring = null
                        }) { Icon(Icons.Filled.Folder, "${index + 1}", tint = color) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.update { it.copy(folderColors = it.folderColors - folder.path) }
                    coloring = null
                }) { Text(stringResource(R.string.default_color)) }
            }
        )
    }
    details?.let { DetailsDialog(it) { details = null } }
}
