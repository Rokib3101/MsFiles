package com.rokib3101.msfiles.data

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.rokib3101.msfiles.OperationService
import android.media.MediaScannerConnection
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.Conflict
import com.rokib3101.msfiles.core.FailReason
import com.rokib3101.msfiles.core.FileOps
import com.rokib3101.msfiles.core.OpResult
import com.rokib3101.msfiles.core.Organizer
import com.rokib3101.msfiles.core.Placement
import com.rokib3101.msfiles.core.Trash
import com.rokib3101.msfiles.core.TrashItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File

data class Progress(val current: String = "", val fraction: Float? = null)

data class Notice(val text: String, val undo: (() -> Unit)? = null)

data class ConflictRequest(
    val name: String,
    val answer: CompletableDeferred<Pair<Conflict, Boolean>>
)

/** Runs one file operation at a time and reports its state to the screen. */
class OperationManager(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress = _progress.asStateFlow()
    private val _conflict = MutableStateFlow<ConflictRequest?>(null)
    val conflict = _conflict.asStateFlow()
    private val _message = MutableStateFlow<Notice?>(null)
    val message = _message.asStateFlow()
    /** Increases after every change so lists know to reload. */
    private val _revision = MutableStateFlow(0)
    val revision = _revision.asStateFlow()

    @Volatile private var cancelled = false

    val busy get() = _progress.value != null

    /** Outcome of the latest job, for the "finished" notification. */
    @Volatile var lastResult: String? = null
        private set

    fun notify(text: String, undo: (() -> Unit)? = null) {
        if (busy) lastResult = text
        _message.value = Notice(text, undo)
    }

    /** Puts moved items back, unless something else has taken their old place. */
    fun undoMoves(moves: List<Placement>) = run { _, _ ->
        val done = Organizer.undo(moves)
        scanMedia(moves.flatMap { listOf(it.file, it.target) })
        notify(context.getString(R.string.result, done, 0, moves.size - done))
    }
    fun messageShown() { _message.value = null }
    fun changed() { _revision.value++ }

    fun cancel() {
        cancelled = true
        _conflict.value?.answer?.complete(Conflict.CANCEL to false)
    }

    /** Returns false if another operation is already running. */
    @Synchronized
    fun run(block: (isCancelled: () -> Boolean, progress: (String, Float?) -> Unit) -> Unit): Boolean {
        if (busy) return false
        cancelled = false
        lastResult = null
        _progress.value = Progress()
        try {
            ContextCompat.startForegroundService(context, Intent(context, OperationService::class.java))
        } catch (e: RuntimeException) {
            // Android refused; the job still runs while the app is open.
        }
        scope.launch {
            var last = 0L
            try {
                block({ cancelled }) { name, fraction ->
                    val now = System.currentTimeMillis()
                    if (now - last > 80) {
                        last = now
                        _progress.value = Progress(name, fraction)
                    }
                }
            } catch (e: Exception) {
                notify(context.getString(R.string.error_generic))
            } finally {
                _conflict.value = null
                _progress.value = null
                changed()
            }
        }
        return true
    }

    fun transfer(sources: List<File>, destination: File, move: Boolean) =
        run { isCancelled, progress ->
            var forAll: Conflict? = null
            val ops = FileOps(
                isCancelled = isCancelled,
                onProgress = { done, total, name ->
                    progress(name, if (total > 0) done.toFloat() / total else null)
                },
                onConflict = { _, target ->
                    forAll ?: runBlocking {
                        val request = ConflictRequest(target.name, CompletableDeferred())
                        _conflict.value = request
                        if (isCancelled()) request.answer.complete(Conflict.CANCEL to false)
                        val (choice, all) = request.answer.await()
                        _conflict.value = null
                        if (all) forAll = choice
                        choice
                    }
                }
            )
            report(if (move) ops.move(sources, destination) else ops.copy(sources, destination))
        }

    fun delete(files: List<File>) = run { isCancelled, progress ->
        val ops = FileOps(
            isCancelled = isCancelled,
            onProgress = { done, total, name -> progress(name, done.toFloat() / total) }
        )
        report(ops.delete(files))
    }

    /** [volumeOf] gives the storage root whose recycle bin a file belongs to. */
    fun trash(files: List<File>, volumeOf: (File) -> File?) = run { isCancelled, progress ->
        var done = 0
        var failed = 0
        val binned = ArrayList<TrashItem>()
        for (file in files) {
            if (isCancelled()) break
            progress(file.name, (done + failed).toFloat() / files.size)
            val volume = volumeOf(file)
            if (volume != null && Trash.moveToTrash(file, volume)) {
                done++
                Trash.list(volume).firstOrNull { it.originalPath == file.absolutePath }?.let { binned.add(it) }
            } else failed++
        }
        scanMedia(files)
        // Never fall back to permanent deletion on our own.
        notify(
            if (failed > 0) context.getString(R.string.trash_failed, failed)
            else context.getString(R.string.trash_done, done),
            if (binned.isEmpty()) null else ({ restore(binned); Unit })
        )
    }

    fun restore(items: List<TrashItem>) = run { isCancelled, progress ->
        var done = 0
        var failed = 0
        for (item in items) {
            if (isCancelled()) break
            progress(item.file.name, null)
            val restored = Trash.restore(item)
            if (restored != null) { done++; scanMedia(listOf(restored)) } else failed++
        }
        notify(context.getString(R.string.result, done, 0, failed))
    }

    fun purge(items: List<TrashItem>) = run { isCancelled, progress ->
        var done = 0
        var failed = 0
        for (item in items) {
            if (isCancelled()) break
            progress(item.file.name, null)
            if (Trash.remove(item)) done++ else failed++
        }
        notify(context.getString(R.string.result, done, 0, failed))
    }

    fun scanMedia(files: List<File>) {
        if (files.isEmpty()) return
        MediaScannerConnection.scanFile(context, files.map { it.path }.toTypedArray(), null, null)
    }

    private fun report(result: OpResult) {
        scanMedia(result.touched)
        val reason = result.failures.firstOrNull()?.reason
        val moves = result.moved.toList()
        notify(
            when {
                reason == FailReason.NO_SPACE -> context.getString(R.string.error_no_space)
                reason == FailReason.INTO_ITSELF -> context.getString(R.string.error_into_itself)
                result.cancelled -> context.getString(R.string.op_cancelled)
                else -> context.getString(
                    R.string.result, result.done, result.skipped, result.failures.size
                )
            },
            if (moves.isEmpty()) null else ({ undoMoves(moves); Unit })
        )
    }
}
