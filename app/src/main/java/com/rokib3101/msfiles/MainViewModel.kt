package com.rokib3101.msfiles

import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import android.net.Uri
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rokib3101.msfiles.core.FileOps
import com.rokib3101.msfiles.core.BatchRename
import com.rokib3101.msfiles.core.Category
import com.rokib3101.msfiles.core.DuplicateGroup
import com.rokib3101.msfiles.core.Duplicates
import com.rokib3101.msfiles.core.RenameStep
import com.rokib3101.msfiles.core.Organizer
import com.rokib3101.msfiles.core.Placement
import com.rokib3101.msfiles.core.SortBy
import com.rokib3101.msfiles.core.TarOps
import com.rokib3101.msfiles.core.Trash
import com.rokib3101.msfiles.core.TrashItem
import com.rokib3101.msfiles.core.Sorting
import com.rokib3101.msfiles.core.Vault
import com.rokib3101.msfiles.core.VaultItem
import com.rokib3101.msfiles.core.VaultSession
import com.rokib3101.msfiles.data.ImageTools
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.ScanReport
import com.rokib3101.msfiles.core.Scanner
import com.rokib3101.msfiles.core.ZipOps
import com.rokib3101.msfiles.data.Device
import com.rokib3101.msfiles.data.Prefs
import com.rokib3101.msfiles.data.ReadingPositions
import com.rokib3101.msfiles.data.VideoPositions
import com.rokib3101.msfiles.data.Settings
import com.rokib3101.msfiles.data.Volume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Tab { HOME, BROWSE, SETTINGS }

/** A full-screen page shown on top of the tabs. */
sealed interface Page {
    data class Image(val file: File) : Page
    data class Media(val file: File, val audio: Boolean) : Page
    data class Pdf(val file: File) : Page
    data class Text(val file: File) : Page
    data class Zip(val file: File) : Page
    data class Search(val root: File, val category: Category? = null) : Page
    data class Tar(val file: File) : Page
    data object Large : Page
    data object Recent : Page
    data class Reader(val file: File) : Page
    data object RecycleBin : Page
    data object DuplicateFiles : Page
    data object LockedFolder : Page
    /** The Clean page: suggestions that lead to the tools below. */
    data object Clean : Page
    /** Empty folders (days = 0) or files not changed for [days] days. */
    data class Cleanup(val days: Int = 0) : Page
    data object Starred : Page
    data object HiddenSuggestions : Page
    data class Sizes(val root: File) : Page
}

data class Clipboard(val files: List<File>, val move: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    val operations = (app as MsFilesApp).operations

    var settings by mutableStateOf(prefs.load())
        private set
    var hasAccess by mutableStateOf(false)
        private set
    var volumes by mutableStateOf(listOf<Volume>())
        private set
    var tab by mutableStateOf(Tab.HOME)
    var directory by mutableStateOf<File?>(null)
        private set
    var selection by mutableStateOf(setOf<File>())
    var clipboard by mutableStateOf<Clipboard?>(null)
    var shared by mutableStateOf(listOf<Uri>())
    val pages = mutableStateListOf<Page>()
    val scrollStates = HashMap<String, LazyGridState>()

    var report by mutableStateOf<ScanReport?>(null)
        private set
    var scanning by mutableStateOf(false)
        private set
    /** The file-change revision the current [report] was made for. */
    var reportRevision = -1
    var largeThreshold by mutableStateOf(50L * 1024 * 1024)
        private set
    private var scanJob: Job? = null

    var trashItems by mutableStateOf(listOf<TrashItem>())
        private set
    var duplicates by mutableStateOf<List<DuplicateGroup>?>(null)
        private set
    var duplicateProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    private var duplicateJob: Job? = null
    val reading = ReadingPositions(app)

    fun update(change: (Settings) -> Settings) {
        settings = change(settings)
        prefs.save(settings)
    }

    fun refreshAccess() {
        val context = getApplication<Application>()
        hasAccess = Device.hasAccess(context)
        if (!hasAccess) return
        volumes = Device.volumes(context)
        val current = directory
        if (current == null || !current.isDirectory) {
            val start = File(settings.startFolder)
            directory = if (settings.startFolder.isNotEmpty() && start.isDirectory) start else volumes.first().root
        }
        openPendingFolder()
        val days = settings.trashDays
        if (days > 0 && !operations.busy) {
            val roots = volumes.map { it.root }
            viewModelScope.launch(Dispatchers.IO) { roots.forEach { Trash.purge(it, days) } }
        }
    }

    fun volumeOf(file: File): Volume? =
        volumes.filter { FileOps.isInside(file, it.root) }.maxByOrNull { it.root.path.length }

    fun openFolder(folder: File) {
        directory = folder
        selection = emptySet()
        lockVault()
        pages.clear()
        tab = Tab.BROWSE
    }

    /** True if the back press was used inside the app. */
    fun back(): Boolean {
        if (pages.isNotEmpty()) {
            // Leaving the locked folder locks it.
            if (pages.removeAt(pages.lastIndex) == Page.LockedFolder) lockVault()
            return true
        }
        if (selection.isNotEmpty()) { selection = emptySet(); return true }
        val current = directory
        if (tab == Tab.BROWSE && current != null && volumes.none { it.root == current }) {
            current.parentFile?.let { directory = it; return true }
        }
        if (tab != Tab.HOME) { tab = Tab.HOME; return true }
        return false
    }

    fun toggle(file: File) {
        selection = if (file in selection) selection - file else selection + file
    }

    fun open(file: File) {
        if (!file.exists()) { operations.changed(); return }
        if (file.isDirectory) { openFolder(file); return }
        val page = when {
            FileTypes.category(file.name) == Category.IMAGE -> Page.Image(file)
            FileTypes.category(file.name) == Category.VIDEO -> Page.Media(file, audio = false)
            FileTypes.category(file.name) == Category.AUDIO -> Page.Media(file, audio = true)
            FileTypes.isPdf(file) -> Page.Pdf(file)
            FileTypes.isZip(file) -> Page.Zip(file)
            TarOps.isTar(file.name) -> Page.Tar(file)
            FileTypes.isText(file) -> Page.Text(file)
            else -> null
        }
        if (page != null) pages.add(page) else openExternally(file)
    }

    fun openExternally(file: File) {
        if (!Device.openWith(getApplication(), file)) say(R.string.no_app)
    }

    fun share(files: List<File>) {
        if (!Device.share(getApplication(), files)) say(R.string.no_app)
    }

    fun say(id: Int, vararg args: Any) {
        operations.notify(getApplication<Application>().getString(id, *args))
    }

    fun create(name: String, isFolder: Boolean) {
        val folder = directory ?: return
        val target = File(folder, name.trim())
        val ok = FileOps.isValidName(name.trim()) && !target.exists() &&
            runCatching { if (isFolder) target.mkdir() else target.createNewFile() }.getOrDefault(false)
        if (ok) { operations.scanMedia(listOf(target)); operations.changed() } else say(R.string.error_name)
    }

    fun rename(file: File, name: String) {
        val renamed = FileOps.renameTo(file, name.trim())
        if (renamed == null) {
            say(R.string.error_name)
        } else {
            operations.scanMedia(listOf(file, renamed))
            if (file.path in settings.favorites) {
                update { it.copy(favorites = it.favorites - file.path + renamed.path) }
            }
            selection = emptySet()
            operations.changed()
            operations.notify(getApplication<Application>().getString(R.string.renamed)) {
                if (FileOps.renameTo(renamed, file.name) == null) say(R.string.error_name)
                else {
                    operations.scanMedia(listOf(file, renamed))
                    operations.changed()
                }
            }
        }
    }

    fun paste() {
        val clip = clipboard ?: return
        val folder = directory ?: return
        if (operations.transfer(clip.files, folder, clip.move)) clipboard = null
    }

    /** Permanent deletes add to the "saved" total in the menu, counting only what is really gone. */
    fun delete(files: List<File>, permanent: Boolean) {
        if (permanent) { deleteAndCount(files); return }
        val roots = volumes.map { it.root }
        val started = if (permanent) {
            operations.delete(files)
        } else {
            operations.trash(files) { file ->
                roots.filter { FileOps.isInside(file, it) }.maxByOrNull { it.path.length }
            }
        }
        if (started) selection = emptySet()
    }

    private fun deleteAndCount(files: List<File>) {
        viewModelScope.launch {
            val measured = withContext(Dispatchers.IO) { files.map { it to Scanner.sizeOf(it) } }
            if (!operations.delete(files)) return@launch
            selection = emptySet()
            while (operations.busy) delay(250)
            val freed = withContext(Dispatchers.IO) { measured.filter { !it.first.exists() }.sumOf { it.second } }
            if (freed > 0) update { it.copy(freedBytes = it.freedBytes + freed) }
        }
    }

    /** Empties items from the recycle bin for good; the freed space counts as "saved". */
    fun purge(items: List<com.rokib3101.msfiles.core.TrashItem>): Boolean {
        val measured = items.map { it to Scanner.sizeOf(it.file) }
        if (!operations.purge(items)) return false
        viewModelScope.launch {
            while (operations.busy) delay(250)
            val freed = withContext(Dispatchers.IO) {
                measured.filter { !it.first.file.exists() }.sumOf { it.second }
            }
            if (freed > 0) update { it.copy(freedBytes = it.freedBytes + freed) }
        }
        return true
    }

    fun loadTrash() {
        val roots = volumes.map { it.root }
        viewModelScope.launch {
            trashItems = withContext(Dispatchers.IO) {
                roots.flatMap { Trash.list(it) }.sortedByDescending { it.deletedAt }
            }
        }
    }

    fun findDuplicates(volume: File) {
        duplicateJob?.cancel()
        duplicates = null
        duplicateProgress = 0 to 0
        duplicateJob = viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                Duplicates.find(volume, { !isActive }) { done, total -> duplicateProgress = done to total }
            }
            ensureActive()
            duplicates = found
            duplicateProgress = null
        }
    }

    fun cancelDuplicates() {
        duplicateJob?.cancel()
        duplicateProgress = null
    }

    /** Re-checks the files on disk first, so the last copy of anything is never removed. */
    fun deleteDuplicates(selected: Set<File>, permanent: Boolean) {
        val groups = duplicates ?: return
        viewModelScope.launch {
            val safe = withContext(Dispatchers.IO) { Duplicates.safeToDelete(groups, selected) }
            if (safe.size < selected.size) say(R.string.keep_one)
            if (safe.isNotEmpty()) delete(safe.toList(), permanent)
        }
    }

    fun batchRename(steps: List<RenameStep>) {
        val context = getApplication<Application>()
        val started = operations.run { _, _ ->
            val renamed = BatchRename.apply(steps)
            if (renamed == null) {
                operations.notify(context.getString(R.string.error_name))
            } else {
                operations.scanMedia(steps.map { it.file } + renamed)
                val back = steps.filter { it.newName != it.file.name }.zip(renamed)
                    .map { (step, file) -> RenameStep(file, step.file.name, true) }
                operations.notify(context.getString(R.string.result, renamed.size, 0, 0)) { batchRename(back) }
            }
        }
        if (started) selection = emptySet()
    }

    var vaultSession by mutableStateOf<VaultSession?>(null)
        private set
    var vaultWorking by mutableStateOf(false)
        private set

    fun vault(): Vault? = volumes.firstOrNull()?.let { Vault(File(it.root, Vault.DIR)) }

    fun openVault(password: CharArray, create: Boolean) {
        val vault = vault() ?: return
        vaultWorking = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { if (create) vault.create(password) else vault.unlock(password) }
            }
            password.fill(' ')
            vaultWorking = false
            val session = result.getOrNull()
            when {
                result.isFailure -> say(R.string.error_generic)
                session == null -> say(R.string.wrong_password)
                // The user may have left the page while the key was being worked out.
                Page.LockedFolder !in pages -> session.close()
                else -> {
                    vaultSession = session
                    val files = waitingForVault
                    waitingForVault = emptyList()
                    if (files.isNotEmpty()) encrypt(session, files)
                }
            }
        }
    }

    fun lockVault() {
        vaultSession?.close()
        vaultSession = null
        waitingForVault = emptyList()
    }

    private var waitingForVault = listOf<File>()

    /** The user unlocks (or creates) the folder first, then the confirmed move runs. */
    fun moveToVault(files: List<File>) {
        lockVault()
        waitingForVault = files
        say(R.string.unlock_first)
        pages.add(Page.LockedFolder)
    }

    private fun encrypt(session: VaultSession, files: List<File>) {
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            var done = 0
            var failed = 0
            for (file in files) {
                if (isCancelled()) break
                progress(file.name, (done + failed).toFloat() / files.size)
                if (session.add(file, isCancelled)) done++ else failed++
            }
            operations.scanMedia(files)
            operations.notify(context.getString(R.string.result, done, 0, failed))
        }
        if (started) selection = emptySet()
    }

    fun restoreFromVault(item: VaultItem) {
        val session = vaultSession ?: return
        val root = volumes.firstOrNull()?.root ?: return
        val context = getApplication<Application>()
        operations.run { _, progress ->
            progress(item.name, null)
            val folder = File(root, "MsFiles Restored").apply { mkdirs() }
            val file = session.export(item, folder)
            if (file == null) {
                operations.notify(context.getString(R.string.error_generic))
            } else {
                operations.scanMedia(listOf(file))
                operations.notify(context.getString(R.string.restored_to, file.parentFile?.name.orEmpty()))
            }
        }
    }

    fun readFromVault(item: VaultItem, show: (ByteArray) -> Unit) {
        val session = vaultSession ?: return
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { session.read(item, 20 * 1024 * 1024) }
            if (vaultSession !== session) return@launch
            if (bytes == null) say(R.string.error_open) else show(bytes)
        }
    }

    fun deleteFromVault(item: VaultItem) {
        if (vaultSession?.delete(item) == true) operations.changed() else say(R.string.error_generic)
    }

    fun makePdf(images: List<File>) {
        val folder = directory ?: return
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            try {
                val names = Sorting.nameComparator()
                val ordered = images.sortedWith { a, b -> names.compare(a.name, b.name) }
                val pdf = ImageTools.makePdf(ordered, File(folder, "Images.pdf"), isCancelled) { progress(it, null) }
                if (pdf != null) {
                    operations.scanMedia(listOf(pdf))
                    operations.notify(context.getString(R.string.archive_saved, pdf.name))
                }
            } catch (e: OutOfMemoryError) {
                operations.notify(context.getString(R.string.error_generic))
            }
        }
        if (started) selection = emptySet()
    }

    fun smallerCopies(images: List<File>) {
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            var done = 0
            var failed = 0
            for (image in images) {
                if (isCancelled()) break
                progress(image.name, (done + failed).toFloat() / images.size)
                try {
                    operations.scanMedia(listOf(ImageTools.smallerCopy(image)))
                    done++
                } catch (e: Exception) {
                    failed++
                } catch (e: OutOfMemoryError) {
                    failed++
                }
            }
            operations.notify(context.getString(R.string.result, done, 0, failed))
        }
        if (started) selection = emptySet()
    }

    fun showSizes(root: File) {
        pages.removeAll { it is Page.Sizes }
        pages.add(Page.Sizes(root))
    }

    val videos = VideoPositions(app)
    private var askedNotifications = false

    fun shouldAskNotifications(): Boolean {
        if (askedNotifications) return false
        askedNotifications = true
        return true
    }

    /** Set from a home-screen shortcut; applied once storage access is confirmed. */
    var pendingFolder: String? = null

    private fun openPendingFolder() {
        val path = pendingFolder ?: return
        pendingFolder = null
        goTo(path)
    }

    /** Only ordinary folders on the device's storage; the path may come from another app. */
    fun goTo(path: String) {
        val folder = File(path.trim())
        val allowed = folder.isDirectory && volumes.any { volume ->
            FileOps.isInside(folder, volume.root) &&
                !FileOps.isInside(folder, File(volume.root, Vault.DIR)) &&
                !FileOps.isInside(folder, Trash.dir(volume.root))
        }
        if (allowed) openFolder(folder.canonicalFile) else say(R.string.cannot_read)
    }

    /** Folders held by the tab strip. The current tab's folder is [directory]. */
    var folderTabs by mutableStateOf(listOf<File>())
        private set
    var folderTab by mutableStateOf(0)
        private set

    private fun savedTabs(): List<File> {
        val current = directory ?: return folderTabs
        if (folderTabs.isEmpty()) return listOf(current)
        return folderTabs.mapIndexed { i, folder -> if (i == folderTab) current else folder }
    }

    fun newTab(folder: File) {
        val tabs = savedTabs() + folder
        folderTabs = tabs
        folderTab = tabs.lastIndex
        openFolder(folder)
    }

    fun switchTab(index: Int) {
        val tabs = savedTabs()
        val folder = tabs.getOrNull(index) ?: return
        folderTabs = tabs
        folderTab = index
        openFolder(folder)
    }

    fun closeTab() {
        val tabs = savedTabs().filterIndexed { i, _ -> i != folderTab }
        if (tabs.isEmpty()) return
        folderTab = folderTab.coerceAtMost(tabs.lastIndex)
        folderTabs = if (tabs.size == 1) emptyList() else tabs
        openFolder(tabs[folderTab])
        if (tabs.size == 1) folderTab = 0
    }

    fun sortFor(folder: File): Pair<SortBy, Boolean> =
        settings.folderSorts[folder.path] ?: (settings.sortBy to settings.ascending)

    fun setSort(folder: File, by: SortBy, ascending: Boolean) = update {
        if (folder.path in it.folderSorts) it.copy(folderSorts = it.folderSorts + (folder.path to (by to ascending)))
        else it.copy(sortBy = by, ascending = ascending)
    }

    fun toggleFolderSort(folder: File) {
        val current = sortFor(folder)
        update {
            if (folder.path in it.folderSorts) it.copy(folderSorts = it.folderSorts - folder.path)
            else it.copy(folderSorts = it.folderSorts + (folder.path to current))
        }
    }

    fun remember(query: String) {
        val text = query.trim()
        if (text.isEmpty() || settings.pauseHistory) return
        update { it.copy(recentSearches = (listOf(text) + (it.recentSearches - text)).take(8)) }
    }

    fun transferTo(files: List<File>, folder: File, move: Boolean) {
        if (operations.transfer(files, folder, move)) selection = emptySet()
    }

    fun organize(placements: List<Placement>) {
        val context = getApplication<Application>()
        operations.run { isCancelled, _ ->
            val done = Organizer.apply(placements, isCancelled)
            operations.scanMedia(done.flatMap { listOf(it.file, it.target) })
            operations.notify(
                context.getString(R.string.result, done.size, 0, placements.size - done.size),
                if (done.isEmpty()) null else ({ operations.undoMoves(done); Unit })
            )
        }
    }

    fun extractTar(archive: File, destination: File? = null) {
        val parent = destination ?: archive.parentFile ?: return
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            try {
                val folder = TarOps.extract(archive, parent, isCancelled = isCancelled) { progress(it, null) }
                if (folder != null) {
                    operations.scanMedia(folder.walkTopDown().filter { it.isFile }.take(500).toList())
                    operations.notify(context.getString(R.string.archive_saved, folder.name))
                }
            } catch (e: Exception) {
                operations.notify(context.getString(R.string.error_archive))
            }
        }
        if (started) openFolder(parent)
    }

    fun pinFolder(folder: File) {
        val context = getApplication<Application>()
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            say(R.string.shortcut_unsupported)
            return
        }
        val name = if (volumeOf(folder)?.root == folder) context.getString(R.string.internal_storage) else folder.name
        val shortcut = ShortcutInfoCompat.Builder(context, "folder:" + folder.path)
            .setShortLabel(name)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .putExtra(MainActivity.EXTRA_FOLDER, folder.path)
            )
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    fun read(file: File) {
        if (file.isFile) pages.add(Page.Reader(file)) else say(R.string.error_open)
    }

    fun compress(files: List<File>) {
        val folder = directory ?: return
        val base = if (files.size == 1) files[0].nameWithoutExtension.ifBlank { "archive" } else "archive"
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            val made = ZipOps.create(files, File(folder, "$base.zip"), isCancelled) { progress(it, null) }
            if (made != null) {
                operations.scanMedia(listOf(made))
                operations.notify(context.getString(R.string.archive_saved, made.name))
            }
        }
        if (started) selection = emptySet()
    }

    fun extract(zip: File, entries: Set<String>?, destination: File? = null) {
        val parent = destination ?: zip.parentFile ?: return
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            try {
                val folder = ZipOps.extract(zip, parent, entries, isCancelled = isCancelled) {
                    progress(it, null)
                }
                if (folder != null) {
                    operations.scanMedia(folder.walkTopDown().filter { it.isFile }.take(500).toList())
                    operations.notify(context.getString(R.string.archive_saved, folder.name))
                }
            } catch (e: Exception) {
                operations.notify(context.getString(R.string.error_archive))
            }
        }
        if (started) { pages.clear(); openFolder(parent) }
    }

    fun saveShared() {
        val folder = directory ?: return
        val uris = shared
        val context = getApplication<Application>()
        val started = operations.run { isCancelled, progress ->
            var done = 0
            var failed = 0
            uris.forEach { uri ->
                if (isCancelled()) return@forEach
                runCatching { Device.saveShared(context, uri, folder, isCancelled) }
                    .onSuccess { file -> if (file != null) { done++; progress(file.name, null); operations.scanMedia(listOf(file)) } }
                    .onFailure { failed++ }
            }
            operations.notify(context.getString(R.string.result, done, 0, failed))
        }
        if (started) shared = emptyList()
    }

    fun scan(threshold: Long = largeThreshold) {
        largeThreshold = threshold
        val roots = volumes.map { it.root }
        if (roots.isEmpty()) return
        scanJob?.cancel()
        scanning = true
        scanJob = viewModelScope.launch {
            // Every storage (internal and SD card) counts, so the sizes add up.
            report = withContext(Dispatchers.IO) {
                Scanner.merge(roots.map { Scanner.scan(it, threshold) { !isActive } }).also { ensureActive() }
            }
            scanning = false
        }
    }
}
