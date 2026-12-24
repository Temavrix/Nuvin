package com.temavrix.nuvin

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.roundToInt
import android.graphics.Color as AndroidColor

private enum class ReaderTheme(val label: String, val bg: String, val fg: String) {
    LIGHT("Light", "#FFFFFF", "#222222"),
    SEPIA("Sepia", "#F4ECD8", "#514331"),
    DARK("Dark", "#171717", "#E5E5E5")
}

private class ReaderBridge(
    private val view: WebView,
    private val page: (Int, Int) -> Unit,
    private val turnChapter: (Int) -> Unit,
    private val tap: () -> Unit
) {
    @JavascriptInterface fun onPage(current: Int, total: Int) { view.post { page(current, total) } }
    @JavascriptInterface fun onChapter(direction: Int) { view.post { turnChapter(direction) } }
    @JavascriptInterface fun onTap() { view.post { tap() } }
}

/** Paging and gestures run inside the page. Pages move with a transform, not by scrolling. */
private val PAGER_JS = """
window.nuvin = window.nuvin || (function() {
    var pager = document.createElement('div');
    pager.id = 'nuvin-pager';
    while (document.body.firstChild) pager.appendChild(document.body.firstChild);
    var images = pager.querySelectorAll('img, image');
    if (images.length === 1 && pager.textContent.replace(/\s/g, '').length < 40) {
        var source = images[0].getAttribute('src') ||
            images[0].getAttribute('href') ||
            images[0].getAttributeNS('http://www.w3.org/1999/xlink', 'href');
        if (source) {
            var cover = document.createElement('img');
            cover.id = 'nuvin-cover';
            cover.src = source;
            while (pager.firstChild) pager.removeChild(pager.firstChild);
            pager.appendChild(cover);
        }
    }
    var end = document.createElement('span');
    pager.appendChild(end);
    document.body.appendChild(pager);

    var style = document.createElement('style');
    (document.head || document.documentElement).appendChild(style);
    var meta = document.querySelector('meta[name="viewport"]');
    if (!meta) {
        meta = document.createElement('meta');
        meta.name = 'viewport';
        (document.head || document.documentElement).appendChild(meta);
    }
    meta.content = 'width=device-width, initial-scale=1, maximum-scale=1';

    var page = 0, total = 1, width = 1, position = 0, look = null;

    function go(target, animate) {
        page = Math.max(0, Math.min(total - 1, target));
        position = total > 1 ? page / (total - 1) : 0;
        pager.style.transition = animate ? 'transform 250ms ease-out' : 'none';
        pager.style.transform = 'translateX(' + (-page * width) + 'px)';
        NuvinBridge.onPage(page, total);
    }

    function layout() {
        if (!look) return;
        width = window.innerWidth;
        var w = width - 48, h = window.innerHeight - 56;
        if (w <= 0 || h <= 0) return;
        style.textContent =
            'html,body{margin:0!important;padding:0!important;width:100%!important;' +
            'height:100%!important;max-width:none!important;overflow:hidden!important;' +
            'background:' + look[0] + '!important;-webkit-text-size-adjust:100%!important}' +
            '#nuvin-pager{margin:24px 24px 32px!important;padding:0!important;' +
            'width:' + w + 'px!important;height:' + h + 'px!important;max-width:none!important;' +
            'column-width:' + w + 'px!important;column-gap:48px!important;column-fill:auto!important;' +
            'font-size:' + look[2] + 'px!important;line-height:1.7!important;color:' + look[1] + '!important}' +
            '#nuvin-pager *{color:' + look[1] + '!important;background-color:transparent!important;' +
            'max-width:100%!important;white-space:normal!important;overflow-wrap:break-word!important}' +
            '#nuvin-pager pre,#nuvin-pager pre *{white-space:pre-wrap!important}' +
            '#nuvin-pager img,#nuvin-pager svg,#nuvin-pager video{max-height:' + h + 'px!important;' +
            'height:auto!important;break-inside:avoid!important}';
        pager.style.transition = 'none';
        pager.style.transform = 'none';
        var byWidth = Math.round((pager.scrollWidth + 48) / width);
        var byEnd = Math.floor((end.getBoundingClientRect().left -
            pager.getBoundingClientRect().left) / width) + 1;
        total = Math.max(1, byWidth, byEnd);
        var keep = position;
        go(Math.round(keep * (total - 1)), false);
        position = keep;
    }

    function turn(d) {
        var target = page + d;
        if (target < 0 || target >= total) {
            go(page, true);
            NuvinBridge.onChapter(d);
        } else go(target, true);
    }

    var x = 0, y = 0, time = 0, dragging = false;
    window.addEventListener('touchstart', function(e) {
        x = e.touches[0].clientX;
        y = e.touches[0].clientY;
        time = Date.now();
        dragging = false;
    });
    window.addEventListener('touchmove', function(e) {
        e.preventDefault();
        var dx = e.touches[0].clientX - x;
        if (Math.abs(dx) > 10 || Math.abs(e.touches[0].clientY - y) > 10) dragging = true;
        pager.style.transition = 'none';
        pager.style.transform = 'translateX(' + (dx - page * width) + 'px)';
    }, { passive: false });
    window.addEventListener('touchend', function(e) {
        var t = e.changedTouches[0], dx = t.clientX - x;
        if (dragging) {
            var flick = Math.abs(dx) > 30 && Date.now() - time < 300;
            if (flick || Math.abs(dx) > width * 0.25) turn(dx < 0 ? 1 : -1);
            else go(page, true);
        } else if (!(e.target.closest && e.target.closest('a'))) {
            if (t.clientX < width * 0.25) turn(-1);
            else if (t.clientX > width * 0.75) turn(1);
            else NuvinBridge.onTap();
        }
    });
    window.addEventListener('touchcancel', function() { go(page, true); });
    window.addEventListener('resize', layout);
    window.addEventListener('scroll', function() { window.scrollTo(0, 0); });

    return {
        go: go,
        seek: function(p) { position = p; go(Math.round(p * (total - 1)), false); position = p; },
        style: function(bg, fg, size, start) {
            var next = [bg, fg, size];
            if (start !== null) position = start;
            else if (String(next) === String(look)) return;
            look = next;
            layout();
        }
    };
})();
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpubReaderScreen(book: Book, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nuvin_reader", Context.MODE_PRIVATE) }
    val markChapterKey = "bookmark_chapter_${book.id}"
    val markKey = "bookmark_position_${book.id}"

    var document by remember(book.id) { mutableStateOf<EpubDocument?>(null) }
    var error by remember(book.id) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(book.id) { mutableIntStateOf(0) }
    var startAt by remember(book.id) { mutableFloatStateOf(0f) }
    var page by remember(book.id) { mutableIntStateOf(0) }
    var total by remember(book.id) { mutableIntStateOf(1) }
    var showBars by remember(book.id) { mutableStateOf(false) }
    var showChapters by remember(book.id) { mutableStateOf(false) }
    var fontSize by remember(book.id) { mutableIntStateOf(18) }
    var theme by remember(book.id) {
        val saved = prefs.getString("theme", null)
        mutableStateOf(ReaderTheme.values().firstOrNull { it.name == saved } ?: ReaderTheme.LIGHT)
    }
    var hasBookmark by remember(book.id) { mutableStateOf(prefs.contains(markKey)) }
    var webView by remember(book.id) { mutableStateOf<WebView?>(null) }

    LaunchedEffect(book.id) {
        try {
            val loaded = EpubReaderRepository.loadBook(context, book)
            check(loaded.chapters.isNotEmpty()) { "This book contains no readable chapters." }
            chapterIndex = prefs.getInt("progress_${book.id}", 0).coerceIn(0, loaded.chapters.lastIndex)
            startAt = prefs.getFloat("position_${book.id}", 0f)
            document = loaded
        } catch (e: Exception) {
            error = e.message ?: "Unable to open this book."
        }
    }

    fun run(script: String) { webView?.evaluateJavascript(script, null) }

    fun open(index: Int, position: Float) {
        val last = document?.chapters?.lastIndex ?: return
        if (index !in 0..last) return
        if (index == chapterIndex) run("window.nuvin && nuvin.seek($position)")
        else {
            startAt = position
            page = 0
            total = 1
            chapterIndex = index
        }
    }

    fun position() = if (total > 1) page.toFloat() / (total - 1) else 0f

    val background = Color(AndroidColor.parseColor(theme.bg))
    val foreground = Color(AndroidColor.parseColor(theme.fg))
    val accent = when (theme) {
        ReaderTheme.LIGHT -> Color(0xFF526B9A)
        ReaderTheme.SEPIA -> Color(0xFF806548)
        ReaderTheme.DARK -> Color(0xFFB0C7FF)
    }
    val base = if (theme == ReaderTheme.DARK) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = accent,
        background = background, surface = background,
        onBackground = foreground, onSurface = foreground,
        secondaryContainer = accent.copy(alpha = 0.25f)
    )

    MaterialTheme(colorScheme = colors) {
        Box(Modifier.fillMaxSize().background(background)) {
            val chapter = document?.chapters?.getOrNull(chapterIndex)

            if (chapter != null) key(chapterIndex) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            alpha = 0f
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = true
                            addJavascriptInterface(
                                ReaderBridge(
                                    this,
                                    page = { current, count ->
                                        page = current
                                        total = count
                                        prefs.edit().putInt("progress_${book.id}", chapterIndex).putFloat("position_${book.id}", position()).apply()
                                    },
                                    // Going back lands on the previous chapter's last page.
                                    turnChapter = { d -> open(chapterIndex + d, if (d < 0) 1f else 0f) },
                                    tap = { showBars = !showBars }
                                ),
                                "NuvinBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    view.evaluateJavascript(PAGER_JS, null)
                                    view.evaluateJavascript(
                                        "nuvin.style('${theme.bg}','${theme.fg}',$fontSize,$startAt)"
                                    ) { view.alpha = 1f }
                                }

                                // Links inside the book switch chapters here.
                                override fun shouldOverrideUrlLoading(
                                    view: WebView, request: WebResourceRequest
                                ): Boolean {
                                    val path = request.url.path ?: return true
                                    val target = File(path).canonicalPath
                                    val index = document?.chapters?.indexOfFirst { it.file.canonicalPath == target } ?: -1
                                    open(index, 0f)
                                    return true
                                }
                            }
                            webView = this
                            loadUrl(chapter.file.toURI().toString())
                        }
                    },
                    update = { view ->
                        view.setBackgroundColor(AndroidColor.parseColor(theme.bg))
                        view.evaluateJavascript(
                            "window.nuvin && nuvin.style('${theme.bg}','${theme.fg}',$fontSize,null)",
                            null
                        )
                    }
                )
            } else if (error != null) {
                Text("Unable to open book:\n$error", Modifier.align(Alignment.Center).padding(24.dp))
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }

            if (!showBars && chapter != null) {
                Text(
                    "${page + 1} / $total",
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 6.dp),
                    style = MaterialTheme.typography.labelSmall
                )
            }

            // The bars float over the page, so showing them doesn't reflow the text.
            if (showBars) {
                TopAppBar(
                    modifier = Modifier.align(Alignment.TopCenter),
                    title = { Text(book.title, maxLines = 1) },
                    navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                    actions = {
                        TextButton(onClick = {
                            prefs.edit().putInt(markChapterKey, chapterIndex)
                                .putFloat(markKey, position()).apply()
                            hasBookmark = true
                        }) { Text("Mark") }
                        TextButton(enabled = hasBookmark, onClick = {
                            open(prefs.getInt(markChapterKey, 0), prefs.getFloat(markKey, 0f))
                        }) { Text("Go") }
                        TextButton(onClick = { showChapters = true }) { Text("Chapters") }
                    }
                )

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(background)
                        .navigationBarsPadding().padding(horizontal = 16.dp)
                ) {
                    Text("${chapter?.title ?: ""}  •  ${page + 1} / $total", color = MaterialTheme.colorScheme.primary, maxLines = 1)
                    if (total > 1) {
                        Slider(
                            value = page.toFloat(),
                            onValueChange = { run("nuvin.go(${it.roundToInt()}, false)") },
                            valueRange = 0f..(total - 1).toFloat()
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(12) }) { Text("A-") }
                        ReaderTheme.values().forEach {
                            TextButton(onClick = {
                                theme = it
                                prefs.edit().putString("theme", it.name).apply()
                            }) { Text(it.label) }
                        }
                        TextButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(32) }) { Text("A+") }
                    }
                }
            }
        }

        val chapters = document?.chapters
        if (showChapters && chapters != null) {
            AlertDialog(
                onDismissRequest = { showChapters = false },
                title = { Text("Chapters") },
                text = {
                    Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                        chapters.forEachIndexed { index, item ->
                            TextButton(
                                onClick = {
                                    open(index, 0f)
                                    showChapters = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("${index + 1}. ${item.title}", Modifier.fillMaxWidth()) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showChapters = false }) { Text("Close") } }
            )
        }
    }
}