package com.rokib3101.msfiles.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.rokib3101.msfiles.MainViewModel
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.FileTypes
import com.rokib3101.msfiles.core.TextLoader
import com.rokib3101.msfiles.core.TextPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Calm reading of the user's own text and PDF files: right to left, large text,
 * and it returns to where you stopped. No religious text is bundled with the app.
 */
@Composable
fun ReaderPage(model: MainViewModel, file: File) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    if (FileTypes.isPdf(file)) PdfReader(model, file) else TextReader(model, file)
}

@Composable
private fun TextReader(model: MainViewModel, file: File) {
    val loaded by produceState(initialValue = Result.success<TextPreview?>(null), file) {
        value = withContext(Dispatchers.IO) { runCatching { TextLoader.load(file, maxBytes = 4_000_000) } }
    }
    val size = model.settings.readerFontSize
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val paper = if (darkTheme) MaterialTheme.colorScheme.background else Color(0xFFFBF5E6)

    val list = rememberLazyListState(model.reading.position(file.path))
    val scope = rememberCoroutineScope()
    PageScaffold(
        file.name,
        onBack = { model.back() },
        actions = {
            BookmarkActions(model, file, { list.firstVisibleItemIndex }) { scope.launch { list.scrollToItem(it) } }
            Action(Icons.Filled.TextDecrease, R.string.text_smaller, enabled = size > 16) {
                model.update { it.copy(readerFontSize = size - 2) }
            }
            Action(Icons.Filled.TextIncrease, R.string.text_bigger, enabled = size < 48) {
                model.update { it.copy(readerFontSize = size + 2) }
            }
        }
    ) {
        val text = loaded.getOrNull()
        when {
            loaded.isFailure -> Message(R.string.error_open)
            text == null -> Loading()
            else -> {
                DisposableEffect(file) {
                    onDispose { model.reading.save(file.path, list.firstVisibleItemIndex) }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize().background(paper)) {
                        if (text.truncated) item { Text(stringResource(R.string.truncated), Modifier.padding(16.dp)) }
                        items(text.lines) { line ->
                            Text(
                                line,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = size.sp,
                                    lineHeight = (size * 2.1f).sp,
                                    textAlign = TextAlign.Start,
                                    textDirection = TextDirection.ContentOrRtl
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfReader(model: MainViewModel, file: File) {
    val document = remember(file) { runCatching { PdfDocument(file) }.getOrNull() }
    DisposableEffect(document) { onDispose { document?.close() } }
    var page by remember(file) { mutableStateOf(model.reading.position(file.path)) }
    var jump by remember(file) { mutableStateOf<Int?>(null) }
    PageScaffold(
        file.name,
        onBack = { model.back() },
        actions = { BookmarkActions(model, file, { page }) { jump = it } }
    ) {
        if (document == null || document.pageCount == 0) {
            Message(R.string.error_open)
            return@PageScaffold
        }
        val start = model.reading.position(file.path).coerceIn(0, document.pageCount - 1)
        val pager = rememberPagerState(initialPage = start) { document.pageCount }
        LaunchedEffect(pager.currentPage) {
            page = pager.currentPage
            model.reading.save(file.path, pager.currentPage)
        }
        LaunchedEffect(jump) {
            jump?.let { pager.scrollToPage(it.coerceIn(0, document.pageCount - 1)) }
            jump = null
        }
        var zoomed by remember(pager.currentPage) { mutableStateOf(false) }
        Column {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val pixels = with(LocalDensity.current) { maxWidth.roundToPx() }.times(2).coerceIn(1, 2400)
                // Reversed so that the next page is to the left, as in an Arabic book.
                HorizontalPager(
                    pager, reverseLayout = true, userScrollEnabled = !zoomed,
                    modifier = Modifier.fillMaxSize()
                ) { index ->
                    val bitmap by produceState<Bitmap?>(null, index, pixels) {
                        value = withContext(Dispatchers.IO) {
                            runCatching { document.render(index, pixels) }.getOrNull()
                        }
                    }
                    val shown = bitmap
                    if (shown == null) {
                        Loading()
                    } else {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            ZoomableImage(shown, 0f) { if (index == pager.currentPage) zoomed = it }
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.page_of, pager.currentPage + 1, document.pageCount),
                Modifier.fillMaxWidth().padding(8.dp), textAlign = TextAlign.Center
            )
        }
    }
}

/** Bookmark the current line or page, or jump to a saved one. */
@Composable
private fun BookmarkActions(model: MainViewModel, file: File, current: () -> Int, onJump: (Int) -> Unit) {
    var showing by remember { mutableStateOf(false) }
    var version by remember { mutableStateOf(0) }
    Action(Icons.Filled.BookmarkAdd, R.string.bookmark) {
        model.reading.toggleBookmark(file.path, current())
        version++
        showing = true
    }
    Action(Icons.Filled.Bookmarks, R.string.bookmarks) { showing = true }
    if (showing) {
        val marks = remember(version) { model.reading.bookmarks(file.path) }
        AlertDialog(
            onDismissRequest = { showing = false },
            title = { Text(stringResource(R.string.bookmarks)) },
            text = {
                LazyColumn {
                    if (marks.isEmpty()) item { Text(stringResource(R.string.no_results)) }
                    items(marks) { mark ->
                        TextButton(onClick = { showing = false; onJump(mark) }) {
                            Text(stringResource(R.string.position_number, mark + 1))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showing = false }) { Text(stringResource(R.string.close)) } }
        )
    }
}
