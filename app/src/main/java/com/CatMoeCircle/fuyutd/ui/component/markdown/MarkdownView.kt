package com.CatMoeCircle.fuyutd.ui.component.markdown

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.CatMoeCircle.fuyutd.ui.theme.isInDarkTheme
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

/**
 * 极简 Markdown 渲染：用 commonmark 把 Markdown 转成 HTML，再交给 WebView 展示。
 *
 * WebView 采用「有界高度 + 内部滚动」：测量到真实内容高度后，在 [minHeight]~[maxHeight]
 * 之间自适应伸缩——短内容用紧凑高度，长内容撑到上限后由 WebView 内部滚动。这样只有 WebView
 * 一个滚动源，不会和外层容器抢手势，也不会挤压外部按钮。内容始终可见，不做淡入，避免加载
 * 时序导致内容不可见。
 *
 * 高度测量不能只做一次：`onPageFinished` 触发时文档通常还没排版完，`contentHeight` 会等于
 * 当前视口高度，长正文因此会被压成 [minHeight] 那一小块；README 里的图片是网络资源，更会
 * 在 `onPageFinished` 之后才把文档撑高。改为在 [measureContentHeight] 里轮询一小段窗口，
 * 内容一变高就回报。
 *
 * @param maxHeight 内容撑开的上限，由调用方按可用空间动态给出。
 * @param baseUrl 正文自身的地址（例如 README 的 raw 地址）。README 里的图片多写成相对路径
 *   （`![预览](preview.png)`），只有给了 base URL，WebView 才能把它们解析成真实地址；
 *   null 表示正文没有来源地址（例如回落到纯文本描述）。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = 120.dp,
    maxHeight: Dp = 480.dp,
    baseUrl: String? = null,
) {
    val dark = isInDarkTheme()
    // 刻意不带 key：WebViewClient 只在 factory 里创建一次，若按 markdown 做 key，
    // 内容变化后 client 会写进旧的 state，新内容就永远停在 minHeight。
    var measuredHeight by remember { mutableStateOf<Dp?>(null) }
    // 新一轮测量会作废旧的一轮，避免多次轮询各写各的高度。
    val pollToken = remember { HeightPollToken() }
    // 正文变化时先回到 minHeight，等新内容测量完成再撑开。
    LaunchedEffect(markdown, baseUrl) { measuredHeight = null }

    val html = remember(markdown, dark) {
        val parser = Parser.builder()
            .extensions(
                listOf(
                    TablesExtension.create(),
                    StrikethroughExtension.builder().requireTwoTildes(true).build(),
                    AutolinkExtension.create(),
                )
            )
            .build()
        val renderer = HtmlRenderer.builder()
            .extensions(
                listOf(
                    TablesExtension.create(),
                    StrikethroughExtension.builder().requireTwoTildes(true).build(),
                    AutolinkExtension.create(),
                )
            )
            .escapeHtml(true)
            .build()
        val body = renderer.render(parser.parse(markdown))
        buildHtml(body, dark)
    }

    val upper = maxOf(minHeight, maxHeight)
    val height = (measuredHeight ?: minHeight).coerceIn(minHeight, upper)

    // 正文或来源地址变化时才重新装载，避免同一页被重复加载（图片会被拉两次）。
    val page = remember(html, baseUrl) { RenderedPage(html, baseUrl) }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                isVerticalScrollBarEnabled = true
                isHorizontalScrollBarEnabled = false
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.measureContentHeight(pollToken) { cssPx -> measuredHeight = cssPx.dp }
                    }
                }
                // baseUrl 决定相对图片路径能否解析成真实地址；正文没有来源地址时保持 null。
                // 先记下已装载的这一页，紧随其后的 update 就不会再重复加载一遍。
                tag = page
                loadDataWithBaseURL(page.baseUrl, page.html, "text/html", "utf-8", null)
            }
        },
        update = { webView ->
            if (webView.tag != page) {
                webView.tag = page
                webView.loadDataWithBaseURL(page.baseUrl, page.html, "text/html", "utf-8", null)
            }
        },
    )
}

/** 内容高度测量的取消令牌：新开一轮测量时让上一轮自己停下。 */
private class HeightPollToken {
    var generation = 0
}

/** 已装载的一页：正文 HTML + 它的来源地址，两者都没变就不用重新加载。 */
private data class RenderedPage(val html: String, val baseUrl: String?)

/**
 * 在一小段窗口内反复采样 `contentHeight`，每次变大就回报一次。
 *
 * `contentHeight` 是 CSS 像素、且与视口宽度有关的文档高度；`onPageFinished` 时它往往还是
 * 视口高度，排版与图片撑开发生在之后的若干帧里，所以必须多采几次。只回报变高的值：正文与
 * 图片只会把文档撑高，用偏小的高度去缩弹窗会把已经排好的内容挤回滚动区。
 */
private fun WebView.measureContentHeight(token: HeightPollToken, onMeasured: (Int) -> Unit) {
    val generation = ++token.generation
    var attempt = 0
    var reported = 0

    fun sample() {
        if (generation != token.generation) return
        val height = contentHeight
        if (height > reported) {
            reported = height
            onMeasured(height)
        }
        if (++attempt >= CONTENT_HEIGHT_MAX_ATTEMPTS) return
        postDelayed({ sample() }, CONTENT_HEIGHT_POLL_MS)
    }

    sample()
}

/** 采样总次数上限，约 [CONTENT_HEIGHT_MAX_ATTEMPTS] × [CONTENT_HEIGHT_POLL_MS]。 */
private const val CONTENT_HEIGHT_MAX_ATTEMPTS = 30

private const val CONTENT_HEIGHT_POLL_MS = 120L

private fun buildHtml(body: String, dark: Boolean): String {
    val bg = if (dark) "transparent" else "transparent"
    val fg = if (dark) "#e6e6e6" else "#1f1f1f"
    val muted = if (dark) "#9a9a9a" else "#6b6b6b"
    val codeBg = if (dark) "#2a2a2a" else "#f2f2f2"
    val border = if (dark) "#3a3a3a" else "#e0e0e0"
    val link = if (dark) "#7cb8ff" else "#0b57d0"

    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>
            :root {
                color-scheme: ${if (dark) "dark" else "light"};
            }
            html, body {
                margin: 0;
                padding: 0;
                background: $bg;
                color: $fg;
                font-family: -apple-system, "Segoe UI", Roboto, "Noto Sans CJK SC", sans-serif;
                font-size: 14px;
                line-height: 1.6;
                word-wrap: break-word;
            }
            body { padding: 2px 4px; }
            h1, h2, h3, h4, h5, h6 { margin: 16px 0 8px; font-weight: 600; }
            h1 { font-size: 1.4em; border-bottom: 1px solid $border; padding-bottom: 6px; }
            h2 { font-size: 1.25em; border-bottom: 1px solid $border; padding-bottom: 4px; }
            p { margin: 8px 0; }
            a { color: $link; text-decoration: none; }
            code {
                background: $codeBg;
                padding: 1px 5px;
                border-radius: 4px;
                font-family: ui-monospace, "Cascadia Code", Consolas, monospace;
                font-size: 0.9em;
            }
            pre {
                background: $codeBg;
                padding: 10px 12px;
                border-radius: 8px;
                overflow-x: auto;
            }
            pre code { background: transparent; padding: 0; }
            blockquote {
                margin: 8px 0;
                padding: 2px 12px;
                border-left: 3px solid $border;
                color: $muted;
            }
            table { border-collapse: collapse; margin: 8px 0; display: block; overflow-x: auto; }
            th, td { border: 1px solid $border; padding: 6px 10px; }
            th { background: $codeBg; font-weight: 600; }
            img { max-width: 100%; height: auto; vertical-align: middle; }
            ul, ol { padding-left: 24px; margin: 8px 0; }
            hr { border: none; border-top: 1px solid $border; margin: 16px 0; }
            del { color: $muted; }
        </style>
        </head>
        <body>
        <main class="markdown-body">$body</main>
        </body>
        </html>
    """.trimIndent()
}
