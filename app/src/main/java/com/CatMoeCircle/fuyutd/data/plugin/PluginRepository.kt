package com.CatMoeCircle.fuyutd.data.plugin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 插件 README 的正文 + 它自己的地址。
 *
 * README 里的图片通常写成相对路径（`![预览](preview.png)`），界面层需要 README 的地址
 * 才能把这些路径解析成 raw.githubusercontent 上的真实地址。
 */
data class PluginReadme(
    val markdown: String,
    val url: String,
)

/**
 * 读取插件商城索引 `index.json` 与每个插件的明细分片。
 *
 * schema 2 是「轻索引 + 明细分片」：主文件只有列表字段，选中插件时再拉
 * `detail` 指向的分片拿版本表与描述。解析宽容：字段缺失只当空值，避免上游改格式后整页报错。
 */
class PluginRepository {

    suspend fun fetchIndex(url: String): Result<List<PluginInfo>> =
        withContext(Dispatchers.IO) { runCatching { parsePluginIndex(request(url)) } }

    /**
     * 拉取单个插件的明细分片。
     *
     * [detail] 来自索引项，按 [indexUrl] 解析相对路径；只接受 HTTPS 且不许带 `..`
     * （与上游商店的索引规则一致）。
     */
    suspend fun fetchDetail(indexUrl: String, detail: String): Result<PluginInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                parsePluginDetail(request(resolveDetailUrl(indexUrl, detail)))
                    ?: error("插件详情格式不正确")
            }
        }

    /**
     * 拉取**插件自己的** README（不是仓库首页那份统一介绍）。
     *
     * 一个仓库有多个插件时，文档在插件目录下（例如 `crates/fuyubot-plugin-adblock/README.md`）：
     * 优先用索引 `homepage` 指向的目录（`…/tree/<ref>/<path>`），没有目录信息时按插件 id
     * 的末段猜常见布局（`fuyubot.adblock` → `crates/fuyubot-plugin-adblock`）。
     * 全部取不到返回 null，调用方回落到分片里的 `description`。
     *
     * 返回正文的同时带上命中地址：[PluginReadme.url] 是 README 自己的 raw 地址，界面层拿
     * 它当 base URL，README 里的相对图片路径才能正确解析。
     */
    suspend fun fetchPluginReadme(info: PluginInfo): PluginReadme? = withContext(Dispatchers.IO) {
        for (url in pluginReadmeUrls(info)) {
            val text = runCatching { request(url) }.getOrNull()
            if (!text.isNullOrBlank()) return@withContext PluginReadme(text, url)
        }
        null
    }

    /** 插件 README 的候选地址：先 `homepage` 指的目录，再按 id 末段猜的目录；每个目录试两种大小写。 */
    private fun pluginReadmeUrls(info: PluginInfo): List<String> {
        val repo = info.repo.trim().trimEnd('/')
        if (repo.isEmpty() || !repo.contains('/')) return emptyList()
        val name = info.id.substringAfterLast('.').ifBlank { info.id }
        val dirs = buildList {
            homepageDir(info.homepage, repo)?.let(::add)
            add("crates/fuyubot-plugin-$name")
            add("crates/$name")
        }.distinct()
        return dirs.flatMap { dir ->
            listOf(
                "https://raw.githubusercontent.com/$repo/HEAD/$dir/README.md",
                "https://raw.githubusercontent.com/$repo/HEAD/$dir/readme.md",
            )
        }
    }

    /** `https://github.com/<owner>/<repo>/tree/<ref>/<path>` → `<path>`；不是目录地址返回 null。 */
    private fun homepageDir(homepage: String, repo: String): String? {
        val prefix = "https://github.com/$repo/tree/"
        if (!homepage.startsWith(prefix, ignoreCase = true)) return null
        return homepage.substring(prefix.length).substringAfter('/', "").trim('/').ifEmpty { null }
    }

    /** 分片地址相对索引地址解析；绝对地址必须是 HTTPS。 */
    private fun resolveDetailUrl(indexUrl: String, detail: String): String {
        require(detail.split('/').none { it == ".." }) { "插件详情地址非法：$detail" }
        val target = if (detail.startsWith("https://")) {
            detail
        } else {
            URI(indexUrl).resolve(detail).toString()
        }
        require(target.startsWith("https://")) { "插件详情地址不是 HTTPS：$target" }
        return target
    }

    private fun request(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "fuyuTD")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
    }
}
