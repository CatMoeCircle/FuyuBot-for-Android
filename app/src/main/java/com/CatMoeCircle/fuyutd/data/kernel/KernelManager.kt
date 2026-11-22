package com.CatMoeCircle.fuyutd.data.kernel

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.os.Build
import androidx.core.content.edit
import com.CatMoeCircle.fuyutd.data.AppPrefs
import com.CatMoeCircle.fuyutd.data.FuyuBotConfigRepository
import com.CatMoeCircle.fuyutd.data.plugin.PluginStore
import com.CatMoeCircle.fuyutd.data.update.CURRENT_KERNEL_VERSION
import com.CatMoeCircle.fuyutd.data.update.compareVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.file.Files

/**
 * 内置内核（Fuyu-Bot 运行时）的本地安装管理。
 *
 * 内核以 **JNI 动态库**形式分发（`libfuyubotjni.so` + `libtdjson.so` + `plugins/` 下的内置插件），
 * 而不是可执行文件——Android 10+ 的 W^X 限制禁止执行应用私有目录下的二进制，
 * 但允许 `System.load()` 加载同一目录下的 `.so`，所以这条路线不需要 root。
 *
 * 内核文件随 App 打包在 `assets/fuyubot-kernel/`，**不再从网络下载，也不再压成 zip**：
 * 打开 App 时由 [ensureCurrent] 判断——未安装（新装）或版本落后于 [CURRENT_KERNEL_VERSION]
 * （App 升级内置了新内核）时，自动从资产复制安装，其余情况跳过。
 *
 * 安装产物放在 `filesDir/fuyubot-kernel/`，**只放内核本体**（升级时整个目录会被清空）：
 * ```
 * libfuyubotjni.so      ← 主运行时
 * libtdjson.so          ← TDLib，必须与前者同 ABI
 * include/ README.txt   ← 随内核分发的文档
 * kernel-version        ← 本次安装的版本号
 * ```
 *
 * 运行期数据、日志与插件放在应用专属外置存储（`Android/data/<包名>/files/`），
 * 用户可以通过文件管理器直接查看和调整，内核升级也不会丢：
 * - `fuyubot-data/`     ← TDLib 数据库（登录态）
 * - `fuyubot-plugins/`  ← 用户可编辑的插件目录（官方插件也装到这里，APK 更新后按资产覆盖）
 * - `logs/`             ← 运行日志
 *
 * 外置目录里的动态库不能直接交给内核加载，所以启动前会把插件同步到
 * `filesDir/fuyubot-runtime-plugins/` 的私有只读副本；外置插件目录始终是源目录。
 *
 * 旧版把这些都塞在内核安装目录里，[migrateLegacyLayout] 会一次性把它们搬出来。
 */
object KernelManager {

    private const val ASSET_DIR = "fuyubot-kernel"
    private const val KERNEL_DIR = "fuyubot-kernel"
    private const val VERSION_FILE = "kernel-version"
    private const val MAIN_LIBRARY = "libfuyubotjni.so"
    private const val TDLIB_LIBRARY = "libtdjson.so"

    /** 读 ELF 头前 20 字节：魔数 4 + EI_CLASS + … + e_machine（offset 18，小端）。 */
    private const val ELF_HEADER_BYTES = 20

    /** ELF `e_machine`：AArch64（arm64-v8a）与 x86-64。 */
    private const val ELF_MACHINE_AARCH64 = 183
    private const val ELF_MACHINE_X86_64 = 62

    /** 用户插件目录名：放在应用专属外置存储根目录下。 */
    const val PLUGIN_DIR_NAME = "fuyubot-plugins"

    /** TDLib 数据目录名：放在应用专属外置存储根目录下。 */
    const val DATA_DIR_NAME = "fuyubot-data"

    /** 日志目录名：`<外置 files>/logs`。 */
    private const val LOG_DIR = "logs"

    /** 内核实际加载的私有插件副本目录，避免从外置存储 `dlopen`。 */
    private const val RUNTIME_PLUGIN_DIR = "fuyubot-runtime-plugins"

    /** 交给内核的私有 root 入口，指向用户可访问的外置存储目录。 */
    private const val RUNTIME_ROOT_DIR = "fuyubot-runtime"

    /** 资产里插件所在子目录（`assets/fuyubot-kernel/plugins/`，平铺 `.so` 或 `<id>/plugin.json` 目录包）。 */
    private const val ASSET_PLUGIN_DIR = "plugins"

    /** 官方插件同步标记：记录上次把资产插件写进插件目录时的 APK 安装时间。 */
    private const val BUNDLED_PLUGINS_STAMP = "bundled_plugins_stamp"

    /** 旧布局：这些子目录原先都塞在内核安装目录里。 */
    private const val LEGACY_DATA_DIR = "data"
    private const val LEGACY_PLUGIN_DIR = "plugins"

    /**
     * 内核运行期用到的目录。
     *
     * - [root]：应用专属外置存储根目录，TDLib 数据、日志和配置文件都放在这里；
     * - [pluginDir]：内核实际加载的私有插件副本，启动前从用户插件目录同步；
     * - [dataDir]：TDLib 数据库目录；
     * - [libDir]：内核 `.so` 的私有安装目录，升级时会被清空。
     */
    data class KernelPaths(
        val root: String,
        val pluginDir: String,
        val dataDir: String,
        val libDir: String,
    )

    fun kernelDir(context: Context): File = File(context.filesDir, KERNEL_DIR)

    /**
     * 用户可访问的存储根目录。
     *
     * 优先使用 `getExternalFilesDir(null)`，即
     * `/storage/emulated/0/Android/data/<包名>/files`；外置存储不可用时退回
     * 应用私有 `filesDir`，保证内核仍能启动。
     */
    fun storageDir(context: Context): File =
        context.getExternalFilesDir(null) ?: context.filesDir

    /** 内核使用的私有 root 路径；外置存储不可用时退回私有 `filesDir`。 */
    private fun runtimeRoot(context: Context): File =
        if (context.getExternalFilesDir(null) == null) {
            context.filesDir
        } else {
            File(context.filesDir, RUNTIME_ROOT_DIR)
        }

    /** 当前布局的目录集合；见 [KernelPaths]。 */
    fun paths(context: Context): KernelPaths {
        val storageDir = storageDir(context)
        return KernelPaths(
            root = runtimeRoot(context).absolutePath,
            pluginDir = runtimePluginDir(context).absolutePath,
            dataDir = File(storageDir, DATA_DIR_NAME).absolutePath,
            libDir = File(context.filesDir, KERNEL_DIR).absolutePath,
        )
    }

    /** 内核日志目录（`Android/data/<包名>/files/logs`）。 */
    fun logDir(context: Context): File = File(storageDir(context), LOG_DIR)

    fun isInstalled(context: Context): Boolean =
        File(kernelDir(context), MAIN_LIBRARY).isFile

    /**
     * 已安装内核的版本号；未安装返回 null。
     *
     * 版本号缺失时（例如用户手工把内核文件放进了目录）回落到
     * [CURRENT_KERNEL_VERSION]，也就是随 App 源码维护的默认版本。
     */
    fun installedVersion(context: Context): String? {
        if (!isInstalled(context)) return null
        val recorded = File(kernelDir(context), VERSION_FILE)
            .takeIf { it.exists() }
            ?.readText()
            ?.trim()
            .orEmpty()
        return recorded.ifEmpty { CURRENT_KERNEL_VERSION }
    }

    /** 内核主库的绝对路径，供 `System.load()` 使用；未安装返回 null。 */
    fun mainLibraryPath(context: Context): String? =
        File(kernelDir(context), MAIN_LIBRARY).takeIf { it.isFile }?.absolutePath

    /** TDLib 的绝对路径，供 `System.load()` 使用；未安装返回 null。 */
    fun tdlibPath(context: Context): String? =
        File(kernelDir(context), TDLIB_LIBRARY).takeIf { it.isFile }?.absolutePath

    /** 用户插件目录，由 `fuyubot.toml` 的 `[plugins].dir` 决定。 */
    fun pluginDir(context: Context): File =
        FuyuBotConfigRepository(context).pluginSourceDir()

    /** 内核启动时实际加载的私有插件副本。 */
    fun runtimePluginDir(context: Context): File =
        File(context.filesDir, RUNTIME_PLUGIN_DIR)

    /**
     * 准备运行期目录，并把旧版保存在应用私有目录中的数据迁到用户可访问目录。
     */
    fun prepareRuntime(context: Context): Result<Unit> = runCatching {
        val storageDir = storageDir(context)
        require(storageDir.isDirectory || storageDir.mkdirs()) {
            "无法创建存储目录：${storageDir.absolutePath}"
        }
        if (context.getExternalFilesDir(null) != null) {
            val runtimeRoot = File(context.filesDir, RUNTIME_ROOT_DIR)
            if (Files.isSymbolicLink(runtimeRoot.toPath())) {
                Files.delete(runtimeRoot.toPath())
            } else if (runtimeRoot.exists()) {
                runtimeRoot.deleteRecursively()
            }
            Files.createSymbolicLink(runtimeRoot.toPath(), storageDir.toPath())
        }
        migrateLegacyLayout(context)
        // 内核 run 每 500ms 读 <root>/.fuyubot/log-level；桌面 CLI 起新实例会清掉它，
        // JNI 路径没人清，残留会把 fuyubot.toml 的 [plugins].log_level 静默盖掉。
        LogRepository.runtimeLevelFile(context).delete()
    }

    /**
     * 把用户插件目录同步到内核可加载的私有副本。
     *
     * 每次启动内核前整体重建，确保用户手工增删 / 替换的插件会被完整带过去；
     * 副本按 targetSdk 34+ 的要求设为只读。
     */
    fun syncRuntimePlugins(
        context: Context,
        source: File = pluginDir(context),
    ): Result<Unit> = runCatching {
        val target = runtimePluginDir(context)
        if (target.exists()) target.deleteRecursively()
        if (source.isDirectory) {
            target.parentFile?.mkdirs()
            source.copyRecursively(target, overwrite = true)
            target.walkTopDown()
                .filter { it.isFile }
                .forEach { it.setReadOnly() }
        } else {
            target.mkdirs()
        }
    }

    /**
     * 已安装的本地插件数量：旧形态的 `.so`（含 `.so.disable`）+ 目录包
     * （`plugins/<id>/` 与 `plugins/.disabled/<id>/`）。
     *
     * 内核未安装时返回 null 表示「未知」；已安装但没有插件目录按 0 处理。
     */
    fun pluginCount(context: Context): Int? {
        if (!isInstalled(context)) return null
        val dir = pluginDir(context)
        if (!dir.isDirectory) return 0
        val legacy = dir.listFiles().orEmpty().count { file ->
            file.isFile && (file.name.endsWith(".so", ignoreCase = true) ||
                    file.name.endsWith(".so" + PluginStore.DISABLE_SUFFIX, ignoreCase = true))
        }
        val bundles = dir.listFiles().orEmpty().count { child ->
            child.isDirectory && File(child, PluginStore.MANIFEST_FILE).isFile
        }
        val disabledBundles = File(dir, PluginStore.DISABLED_DIR).listFiles().orEmpty().count { child ->
            child.isDirectory && File(child, PluginStore.MANIFEST_FILE).isFile
        }
        return legacy + bundles + disabledBundles
    }

    /**
     * 把旧版布局（数据 / 日志 / 插件在内核安装目录或应用私有目录）搬到外置目录。
     *
     * 旧版内核把 TDLib 数据库放在 `<kernelDir>/data`、日志放在 `<kernelDir>/logs`、
     * 插件放在 `<kernelDir>/plugins`；而 [ensureCurrent] 升级内核时会清空整个安装目录，
     * 登录态、日志、用户插件会一起丢。这里在升级前先把三者搬出去：
     * - `data` / `logs`：新位置还没有同名目录时才移动（已经有新数据就以新数据为准）；
     * - `plugins`：合并进新插件目录，同名文件不覆盖（保留用户自己装的插件）。
     *
     * 每一步都各自兜住异常：迁移失败不应阻断内核启动，最多是旧目录随后被升级清掉。
     */
    fun migrateLegacyLayout(context: Context) {
        val legacyRoot = kernelDir(context)
        val paths = paths(context)
        runCatching {
            if (legacyRoot.isDirectory) {
                moveDirectoryIfAbsent(File(legacyRoot, LEGACY_DATA_DIR), File(paths.dataDir))
                moveDirectoryIfAbsent(File(legacyRoot, LOG_DIR), logDir(context))
                mergeDirectory(File(legacyRoot, LEGACY_PLUGIN_DIR), pluginDir(context))
            }
            moveDirectoryIfAbsent(File(context.filesDir, DATA_DIR_NAME), File(paths.dataDir))
            moveDirectoryIfAbsent(File(context.filesDir, LOG_DIR), logDir(context))
            mergeDirectory(File(context.filesDir, PLUGIN_DIR_NAME), pluginDir(context))
        }
    }

    /** 移动目录；目标已存在时保持原状（说明新布局已经有数据，旧数据不再搬）。 */
    private fun moveDirectoryIfAbsent(source: File, target: File) {
        if (!source.isDirectory || target.exists()) return
        if (source.absoluteFile == target.absoluteFile) return
        target.parentFile?.mkdirs()
        if (!source.renameTo(target)) {
            source.copyRecursively(target, overwrite = false)
            source.deleteRecursively()
        }
    }

    /** 把旧插件目录合并进新插件目录：同名文件 / 目录保留目标已有的，不覆盖。 */
    private fun mergeDirectory(source: File, target: File) {
        if (!source.isDirectory || source.absoluteFile == target.absoluteFile) return
        target.mkdirs()
        source.listFiles().orEmpty().forEach { child ->
            val dest = File(target, child.name)
            if (dest.exists()) return@forEach
            if (!child.renameTo(dest)) {
                child.copyRecursively(dest, overwrite = false)
                child.deleteRecursively()
            }
        }
        source.deleteRecursively()
    }

    /**
     * 确保内置内核就绪：
     * - 已安装且版本不落后于 [CURRENT_KERNEL_VERSION] → 直接成功（幂等），**不回调进度**。
     * - 未安装（新装）或版本过低（App 升级）→ 从 assets 重新复制安装，
     *   期间逐段回调 0..100 进度。
     *
     * 替换安装目录前先做一次旧布局迁移，见 [migrateLegacyLayout]。
     */
    suspend fun ensureCurrent(
        context: Context,
        onProgress: (Int) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            migrateLegacyLayout(context)
            if (isInstalled(context) &&
                compareVersion(installedVersion(context).orEmpty(), CURRENT_KERNEL_VERSION) >= 0
            ) {
                // 内核没变，但 APK 可能是覆盖安装的新版本：官方插件接口随内核走，
                // 旧文件不换掉会被新内核当成加载失败的插件，所以这里单独再同步一次。
                syncBundledPlugins(context)
                return@runCatching
            }
            installFromAssets(context, onProgress)
        }
    }

    /**
     * 从 `assets/fuyubot-kernel/` 复制安装内置内核。
     *
     * 先复制到缓存目录并校验主库存在，成功后再替换现有安装目录，
     * 这样复制中途失败不会破坏已经装好的内核。
     */
    private fun installFromAssets(context: Context, onProgress: (Int) -> Unit) {
        val staging = File(context.cacheDir, "fuyubot-kernel-staging")
        try {
            onProgress(0)
            val assetFiles = listAssetFiles(context.assets, ASSET_DIR)
            require(assetFiles.isNotEmpty()) { "资产中缺少内核目录：assets/$ASSET_DIR" }

            staging.deleteRecursively()
            staging.mkdirs()
            val canonicalRoot = staging.canonicalFile
            var packagedPlugins = 0

            assetFiles.forEachIndexed { index, assetPath ->
                val path = assetPath.removePrefix("$ASSET_DIR/")
                require(path.isNotEmpty() && path.split('/').none { it == ".." }) {
                    "内核资产中存在非法路径：$assetPath"
                }
                // 内置插件既可能是旧版平铺的 `<name>.so`，也可能是目录包
                // （`plugins/<id>/plugin.json` + `bin/`，内核 0.1.7 起），统一按「plugins/ 下有文件」计数。
                if (path.startsWith("$ASSET_PLUGIN_DIR/")) {
                    packagedPlugins++
                }
                // 防目录穿越：归一化后的路径必须落在目标目录内。
                val output = File(staging, path)
                require(
                    output.canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
                ) {
                    "内核资产中存在非法路径：$assetPath"
                }
                output.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    output.outputStream().buffered().use { out -> input.copyTo(out) }
                }
                // 资产里的文件大多被 APK 压缩，读不到原始大小，按文件数推进进度。
                onProgress(((index + 1) * 100 / assetFiles.size).coerceAtMost(99))
            }

            require(File(staging, MAIN_LIBRARY).isFile) { "内核资产中缺少 $MAIN_LIBRARY" }
            require(File(staging, TDLIB_LIBRARY).isFile) { "内核资产中缺少 $TDLIB_LIBRARY" }
            // 资产按 ABI 分开打包（`fuyubot-<版本>-<abi>.apk`），装错包时
            // System.load() 只报「dlopen failed」，看不出是 ABI 不对，这里按 ELF 头提前拦住。
            verifyKernelAbi(File(staging, MAIN_LIBRARY))
            // 内置插件装到安装目录**之外**的新插件目录，再把 staging 里的插件目录删掉，
            // 保证安装目录只剩内核本体，内核升级时不会连带清掉插件。
            val installedPlugins = installPackagedPlugins(File(staging, ASSET_PLUGIN_DIR), pluginDir(context))
            // 资产里有插件就必须落到 plugins/ 下；一个都没认出来说明资产内的目录结构异常，
            // 与其装成一个「插件全丢」的内核，不如当场失败。
            if (packagedPlugins > 0) {
                require(installedPlugins > 0) {
                    "插件未落到 $ASSET_PLUGIN_DIR 目录，请检查内核资产内的目录结构" +
                        "（$ASSET_PLUGIN_DIR/<id>/${PluginStore.MANIFEST_FILE} 目录包或平铺的 .so）"
                }
            }
            File(staging, ASSET_PLUGIN_DIR).deleteRecursively()
            recordBundledPluginsStamp(context)

            File(staging, VERSION_FILE).writeText(CURRENT_KERNEL_VERSION)

            val target = kernelDir(context)
            target.deleteRecursively()
            target.parentFile?.mkdirs()
            if (!staging.renameTo(target)) {
                staging.copyRecursively(target, overwrite = true)
                staging.deleteRecursively()
            }
            onProgress(100)
        } finally {
            staging.deleteRecursively()
        }
    }

    /**
     * 把官方插件从 [source]（资产解压出来的目录）写进插件目录。
     *
     * 认两种落盘形态：
     * - 旧版平铺：`plugins/<name>.so`，按文件复制；
     * - 目录包（内核 0.1.7 起上游内置插件的标准形态）：`plugins/<id>/plugin.json` + `bin/<entry>.so`，
     *   整包复制到 `plugins/<id>/`，用户停用过的继续留在 `plugins/.disabled/<id>/`。
     *
     * 官方插件与内核是同一份 ABI，旧文件在新内核里会加载失败，所以内容一律覆盖：
     * 这些文件只可能来自 App 资产，用户从插件商店装的是 `plugins/<id>/` 目录包，
     * 不会被这里碰到。用户停用过的官方插件保持在停用位置，只换内容，不擅自替用户重新启用。
     *
     * 平铺形态先写 `<name>.so.new` 再改名，避免复制中途失败留下半截 `.so` 让内核加载崩溃。
     *
     * @return 实际装进去的插件个数（平铺文件 + 目录包）。
     */
    private fun installPackagedPlugins(source: File, target: File): Int {
        if (!source.isDirectory) return 0
        target.mkdirs()
        var installed = 0
        source.listFiles().orEmpty().forEach { child ->
            when {
                child.isFile -> {
                    val dest = bundledPluginDestination(target, child.name)
                    val temp = File(target, child.name + ".new")
                    child.copyTo(temp, overwrite = true)
                    if (!temp.renameTo(dest)) {
                        temp.copyTo(dest, overwrite = true)
                        temp.delete()
                    }
                    installed++
                }
                child.isDirectory && File(child, PluginStore.MANIFEST_FILE).isFile -> {
                    installBundledPluginDir(child, target)
                    installed++
                }
            }
        }
        return installed
    }

    /**
     * 装一个目录包：整包替换到启用位置；用户停用过的继续放在 `plugins/.disabled/<id>/`。
     *
     * 停用状态有两个来源：目录包形态的 `plugins/.disabled/<id>/`，以及旧版平铺形态的
     * `<entry>.so.disable`——从旧内核升级上来时，用户的停用选择要跟着带到目录包形态。
     * 装完删掉旧版平铺的同名入口（`<entry>.so` / `<entry>.so.disable`），
     * 否则内核会把同一个内置插件当成两个候选加载。
     *
     * 目录名必须与 `plugin.json` 的 id 一致（内核会校验包名与清单），资产里的包名即 id。
     */
    private fun installBundledPluginDir(source: File, target: File) {
        val id = source.name
        val entryName = readBundleEntry(source)?.substringAfterLast('/')?.ifEmpty { null }
        val disabled = File(File(target, PluginStore.DISABLED_DIR), id)
        val legacyDisabled = entryName != null &&
            File(target, entryName + ".so" + PluginStore.DISABLE_SUFFIX).isFile
        val destination = if (disabled.isDirectory || legacyDisabled) disabled else File(target, id)
        destination.deleteRecursively()
        destination.parentFile?.mkdirs()
        source.copyRecursively(destination, overwrite = true)
        if (entryName != null) {
            File(target, entryName + ".so").delete()
            File(target, entryName + ".so" + PluginStore.DISABLE_SUFFIX).delete()
        }
    }

    /** 目录包清单里的入口路径（相对包根，如 `bin/fuyubot_plugin_start.so`）；读不到返回 null。 */
    private fun readBundleEntry(source: File): String? = runCatching {
        JSONObject(File(source, PluginStore.MANIFEST_FILE).readText())
            .optString("entry")
            .takeIf { it.isNotBlank() }
    }.getOrNull()

    /** 官方插件的落盘位置：用户停用过的保持在 `.so.disable`，否则用启用位置。 */
    private fun bundledPluginDestination(target: File, name: String): File {
        val enabled = File(target, name)
        if (enabled.exists()) return enabled
        val disabled = File(target, name + PluginStore.DISABLE_SUFFIX)
        return if (disabled.exists()) disabled else enabled
    }

    /**
     * APK 覆盖安装 / 升级后，把资产里的官方插件重写进插件目录。
     *
     * [ensureCurrent] 在「内核版本已经是最新」时会直接返回，不再走 [installFromAssets]；
     * 而官方插件是随 APK 换的，接口变更后旧文件会让内核加载失败。这里以 APK 的安装时间
     * （`PackageInfo.lastUpdateTime`）为标记，标记变了就同步一次，没变就什么都不做。
     *
     * 失败不抛出：插件没同步上最多是这轮仍用旧文件，不能把内核安装 / 启动拦下来。
     */
    internal fun syncBundledPlugins(context: Context) {
        runCatching {
            val stamp = apkInstallStamp(context)
            if (stamp == 0L) return
            val prefs = AppPrefs.prefs()
            if (prefs.getLong(BUNDLED_PLUGINS_STAMP, 0L) == stamp) return
            val staging = File(context.cacheDir, "fuyubot-plugins-staging")
            try {
                staging.deleteRecursively()
                staging.mkdirs()
                // 目录包必须保留 `<id>/plugin.json` + `bin/` 的相对结构，不能拍平成文件名。
                val assetsRoot = "$ASSET_DIR/$ASSET_PLUGIN_DIR"
                listAssetFiles(context.assets, assetsRoot).forEach { assetPath ->
                    val output = File(staging, assetPath.removePrefix("$assetsRoot/"))
                    output.parentFile?.mkdirs()
                    context.assets.open(assetPath).use { input ->
                        output.outputStream().buffered().use { input.copyTo(it) }
                    }
                }
                installPackagedPlugins(staging, pluginDir(context))
                prefs.edit { putLong(BUNDLED_PLUGINS_STAMP, stamp) }
            } finally {
                staging.deleteRecursively()
            }
        }
    }

    /** 记录本次 APK 安装时间，避免下次启动重复同步官方插件。 */
    private fun recordBundledPluginsStamp(context: Context) {
        runCatching {
            val stamp = apkInstallStamp(context)
            if (stamp != 0L) {
                AppPrefs.prefs().edit { putLong(BUNDLED_PLUGINS_STAMP, stamp) }
            }
        }
    }

    /** APK 本次安装 / 更新时间；查询失败时返回 0，表示不触发同步。 */
    private fun apkInstallStamp(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0L),
        ).lastUpdateTime
    }.getOrDefault(0L)

    /**
     * 递归列出资产目录下的全部文件，返回相对 assets 根的路径
     * （如 `fuyubot-kernel/libtdjson.so`）。
     *
     * [AssetManager] 没有「是否目录」的查询：对目录调 [AssetManager.list] 返回子项，
     * 对文件返回空数组，因此按「有子项即目录」递归。内核资产里没有空目录。
     */
    private fun listAssetFiles(assets: AssetManager, dir: String): List<String> =
        assets.list(dir).orEmpty().flatMap { name ->
            val path = "$dir/$name"
            val children = assets.list(path).orEmpty()
            if (children.isEmpty()) listOf(path) else listAssetFiles(assets, path)
        }

    /**
     * 校验内核主库的 ELF `e_machine` 是否落在设备支持的 ABI 内。
     *
     * 读不到 ELF 头（不是 ELF 或读取失败）时不拦，交给 `System.load()` 报真正的错；
     * 读得到就必须命中，否则装上去也只会在加载时崩溃。
     */
    private fun verifyKernelAbi(library: File) {
        val machine = elfMachine(library) ?: return
        val supported = supportedElfMachines()
        require(machine in supported) {
            "内核 ABI 与设备不匹配：$MAIN_LIBRARY 的 e_machine=$machine，" +
                "设备支持的 ABI=${Build.SUPPORTED_ABIS.joinToString()}"
        }
    }

    /**
     * 读 [file] 的 ELF `e_machine`。
     *
     * 只接受 64 位 ELF（`EI_CLASS == 2`）；`e_machine` 在 offset 18、按小端合成。
     * 不是 ELF / 读取不足 20 字节 / 不是 64 位时返回 null。
     */
    private fun elfMachine(file: File): Int? = runCatching {
        val header = ByteArray(ELF_HEADER_BYTES)
        file.inputStream().use { input ->
            if (input.read(header) != header.size) return@runCatching null
        }
        val isElf = header[0] == 0x7f.toByte() &&
            header[1] == 'E'.code.toByte() &&
            header[2] == 'L'.code.toByte() &&
            header[3] == 'F'.code.toByte()
        if (!isElf || (header[4].toInt() and 0xff) != 2) return@runCatching null
        (header[18].toInt() and 0xff) or ((header[19].toInt() and 0xff) shl 8)
    }.getOrNull()

    /** 当前设备支持的 ELF `e_machine` 集合：arm64* → 183（AArch64），x86_64 → 62。 */
    private fun supportedElfMachines(): Set<Int> {
        val machines = mutableSetOf<Int>()
        Build.SUPPORTED_ABIS.forEach { abi ->
            when {
                abi.startsWith("arm64") -> machines += ELF_MACHINE_AARCH64
                abi == "x86_64" -> machines += ELF_MACHINE_X86_64
            }
        }
        return machines
    }
}
