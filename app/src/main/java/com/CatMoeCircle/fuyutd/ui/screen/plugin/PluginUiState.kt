package com.CatMoeCircle.fuyutd.ui.screen.plugin

import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginInfo
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginState
import com.CatMoeCircle.fuyutd.data.kernel.KernelSkippedPlugin
import com.CatMoeCircle.fuyutd.data.plugin.InstalledPlugin
import com.CatMoeCircle.fuyutd.data.plugin.PluginDependency
import com.CatMoeCircle.fuyutd.data.plugin.PluginInfo
import com.CatMoeCircle.fuyutd.data.plugin.PluginVersion

/**
 * 插件商城索引的加载状态。
 */
enum class PluginLoadStatus { Loading, Success, Failed }

/**
 * 商城（仓库）列表中的一项：索引信息 + 本地安装状态 + 进行中的安装进度。
 */
data class RepoPluginItem(
    val info: PluginInfo,
    val installed: InstalledPlugin? = null,
    /** 安装进行中的进度 0..100；null 表示未在安装。 */
    val installProgress: Int? = null,
    /** 最近一次安装 / 卸载失败的错误描述；成功或未操作时为 null。 */
    val error: String? = null,
    /** 该插件是否支持当前设备。 */
    val deviceSupported: Boolean = true,
    /** 卡片是否展开（展示简介与安装按钮）。 */
    val expanded: Boolean = false,
)

/**
 * 本地已安装插件的一项：本地注册信息 + 从商城索引匹配到的展示信息。
 *
 * 本地注册表只存 id / 版本 / 文件名，名称与简介需要回查索引；
 * 索引里没有（例如旧版本下架）时 [info] 为 null，界面退回显示 id。
 */
data class InstalledPluginItem(
    val installed: InstalledPlugin,
    val info: PluginInfo? = null,
    /** 内核报告里与这个插件匹配到的条目；内核未运行 / 没匹配上为 null。 */
    val kernel: KernelPluginInfo? = null,
    /**
     * 卡片形态：内核把这张卡判成「加载失败」（[PluginCardKind.FAILED]）时置灰、开关显示为关闭；
     * 内核在加载阶段跳过这个文件（[PluginCardKind.SKIPPED]）时置灰、开关保持开启。
     */
    val kind: PluginCardKind = PluginCardKind.NORMAL,
    /** 内核跳过这个插件文件时报出的原因；没被跳过为 null。 */
    val skipped: KernelSkippedPlugin? = null,
    /**
     * 是否处于「已划掉、等待确认卸载」状态（仅内核停止时使用）。
     *
     * 此时卡片划掉、按钮变成「确认卸载」，点它才会弹出确认弹窗。
     */
    val confirmUninstall: Boolean = false,
    /**
     * 商城索引里比本地版本新、且按商店规则能在本机安装的版本；没有更新为 null。
     *
     * 由 PluginViewModel 选版后填入，界面据此显示「更新」。
     */
    val updateVersion: PluginVersion? = null,
    /** 更新安装进度 0..100；null 表示没在更新。 */
    val updateProgress: Int? = null,
    /** 最近一次更新失败的错误；成功或未操作时为 null。 */
    val updateError: String? = null,
    /** 已装且启用的插件里找不到的硬依赖（`depends`）；空表示都满足。 */
    val missingDepends: List<String> = emptyList(),
    /** 已装且启用的插件里找不到的软依赖（`optional_depends`）；空表示都满足。 */
    val missingOptionalDepends: List<String> = emptyList(),
)

/** 详情页路由参数前缀：已安装 / 内核跳过 / 内核已加载但本机注册表里没有 / 商城仓库。 */
const val PLUGIN_DETAIL_KEY_INSTALLED = "installed:"
const val PLUGIN_DETAIL_KEY_SKIPPED = "skipped:"
const val PLUGIN_DETAIL_KEY_KERNEL = "kernel:"
const val PLUGIN_DETAIL_KEY_REPO = "repo:"

/**
 * 插件页一张卡片的形态：决定是否置灰、开关的显示状态，以及点进详情后默认落在哪个标签。
 */
enum class PluginCardKind {
    /** 本地已装、内核正常加载（或内核没跑）：正常卡片。 */
    NORMAL,

    /** 内核加载失败：置灰、开关显示为关闭。 */
    FAILED,

    /** 内核在加载阶段跳过：置灰，但开关保持开启。 */
    SKIPPED,

    /** 内核已加载、本机注册表里没有（手工放进插件目录）：正常显示，但不可启停 / 卸载。 */
    ORPHAN,
    ;

    /** 是否按「出问题」的样子置灰显示。 */
    val grayed: Boolean get() = this == FAILED || this == SKIPPED
}

/** 已装插件卡片的详情页路由参数。 */
val InstalledPluginItem.detailKey: String get() = PLUGIN_DETAIL_KEY_INSTALLED + installed.id

/**
 * 内核报告里有、本机注册表里没有的插件卡：跳过（没进内核）与「野」插件（进了内核但没注册）。
 *
 * 这类条目没有注册信息，不能启停也不能卸载，只用于展示内核给出的状态与错误。
 */
data class PluginExtraEntry(
    val key: String,
    val detailKey: String,
    val name: String,
    val version: String,
    val summary: String,
    val kind: PluginCardKind,
    /** 已加载的「野」插件的内核状态；跳过条目为 null。 */
    val state: KernelPluginState? = null,
)

/**
 * 插件详情页（自述文件 / 版本信息 / 运行信息）的数据。
 *
 * 三种来源共用一个页面：注册表里的已装插件、内核跳过（没进内核）的候选、
 * 内核已加载但本机注册表里没有的插件，字段按实际有的数据填，缺的显示成占位。
 */
data class PluginDetailState(
    /** 稳定的卡片标识，和路由参数一一对应。 */
    val key: String,
    val kind: PluginCardKind,
    val name: String,
    /** 注册表 id；跳过 / 未注册条目回退到文件路径。 */
    val id: String,
    val version: String,
    val summary: String,
    val installed: InstalledPlugin? = null,
    val info: PluginInfo? = null,
    val kernel: KernelPluginInfo? = null,
    val skipped: KernelSkippedPlugin? = null,
    /** 已装且启用的插件里找不到的硬依赖；空表示都满足。 */
    val missingDepends: List<String> = emptyList(),
    /** 已装且启用的插件里找不到的软依赖；空表示都满足。 */
    val missingOptionalDepends: List<String> = emptyList(),
    /** 自述文件正文；正在拉取 / 拉取失败时是简介这类保底内容。 */
    val readme: String? = null,
    /** 自述文件的来源地址，用来解析正文里的相对图片。 */
    val readmeBaseUrl: String? = null,
    val readmeLoading: Boolean = false,
    /** 自述文件拉取失败：界面提示当前展示的只是简介。 */
    val readmeFailed: Boolean = false,
    /**
     * 从商城仓库进来的详情：与插件页共用同一个页面，但去掉「运行信息」标签，
     * 版本信息里同时给出「安装按钮会装的那个版本」和当前已装状态，并在标签页底部放安装 / 卸载按钮。
     */
    val repoMode: Boolean = false,
    /** 商城模式下当前选中的版本（默认是商店推荐的那个）；版本表还没拉到时为 null。 */
    val repoVersion: PluginVersion? = null,
    /** 商城模式下按商店规则推荐的版本号：选择器上标「推荐」，用户可改选别的版本。 */
    val recommendedVersion: String? = null,
    /** 商城模式下当前设备能不能装这个插件：不能装时隐藏安装按钮、提示支持平台。 */
    val deviceSupported: Boolean = true,
)

/**
 * 安装依赖确认框的内容。
 *
 * [target] 是这次要装的插件（更新时是升级后的新版本）；[updateOf] 非 null 表示这是更新，
 * 依赖装完后按更新流程替换它。「只装当前」只装 [target]，「一键安装」先装 [dependencies]
 * 再装 [target]；[unresolved] 是商城里找不到对应插件的依赖名。
 */
data class InstallDependencyDialogState(
    val target: RepoPluginItem,
    val version: PluginVersion,
    val dependencies: List<PluginDependency>,
    val unresolved: List<String>,
    val updateOf: InstalledPlugin? = null,
)

/** 卸载提示框里列出的「依赖它的插件」。 */
data class DependentItem(
    val id: String,
    val name: String,
    /** 命中的依赖名（插件 id 或服务名）。 */
    val via: List<String>,
    /** true = 硬依赖（`depends`），false = 软依赖（`optional_depends`）。 */
    val hard: Boolean,
)

/** 内核运行中卸载前弹出的「被依赖」提示框内容。 */
data class UninstallDependencyDialogState(
    val target: InstalledPlugin,
    val displayName: String,
    val dependents: List<DependentItem>,
)

/**
 * 插件页状态。
 *
 * 分两段：
 * - [installed]：本地已安装插件（带启用开关 / 卸载 / 重启）；
 * - [repoItems]：商城插件（点击展开详情 + 安装）。
 */
data class PluginUiState(
    val loading: Boolean = true,
    val loadStatus: PluginLoadStatus = PluginLoadStatus.Loading,
    /** 索引加载失败的错误；加载成功后为 null。 */
    val loadError: String? = null,
    /** `[plugins].registry_url` 被显式留空时为 true：内核侧商城关闭，这里也不去联网。 */
    val storeDisabled: Boolean = false,
    val query: String = "",
    /** 本地已安装插件。 */
    val installed: List<InstalledPluginItem> = emptyList(),
    /**
     * 内核报告里有、本机注册表里没有的插件（跳过的候选 + 已加载的「野」插件）。
     * 跟在已装插件卡片后面一起排进同一个列表；内核未运行 / 还没拿到报告时为空。
     */
    val kernelExtras: List<PluginExtraEntry> = emptyList(),
    /** 当前打开的插件详情页；null 表示没开。 */
    val pluginDetail: PluginDetailState? = null,
    /** 商城插件（已过滤）。 */
    val repoItems: List<RepoPluginItem> = emptyList(),
    /** 是否只看支持当前设备的插件。 */
    val repoOnlySupported: Boolean = false,
    /** 是否按名称排序（否则按索引原始顺序）。 */
    val repoSortByName: Boolean = false,
    /** 是否有本地插件因增删/启停而需要重启内核生效。 */
    val rebootNeeded: Boolean = false,
    /**
     * 内核停止时已点过「卸载」、等待确认删除的插件 id 集合（可以同时划掉多个）。
     *
     * 与运行中的 [InstalledPlugin.pendingUninstall] 不同：这里只是界面上的待确认状态，
     * 不会落盘，也不参与「内核停止后自动删除」；只有点「确认卸载」弹窗里的「确认」才会真正删除。
     */
    val uninstallPendingIds: Set<String> = emptySet(),
    /** 正在显示「确认卸载」弹窗的插件 id；null 表示弹窗没开。 */
    val uninstallDialogId: String? = null,
    /** 安装前弹出的依赖确认框；null 表示没开。 */
    val installDependencyDialog: InstallDependencyDialogState? = null,
    /** 内核运行中卸载前弹出的「被依赖」提示框；null 表示没开。 */
    val uninstallDependencyDialog: UninstallDependencyDialogState? = null,
    /** 「确认卸载」弹窗里列出的、依赖它的已装插件（内核停止流程）。 */
    val uninstallDialogDependents: List<DependentItem> = emptyList(),
    /**
     * 「所有版本」页当前展示的插件；null 表示没打开版本页。
     *
     * 轻索引里这个对象只有摘要，版本表要等明细分片回来才补齐。
     */
    val versionsInfo: PluginInfo? = null,
    /** 「所有版本」页是否正在拉明细分片。 */
    val versionsLoading: Boolean = false,
    /** 「所有版本」页的加载 / 安装错误；成功或未操作时为 null。 */
    val versionsError: String? = null,
    /** 「所有版本」页对应插件的本地安装信息；未安装为 null。 */
    val versionsInstalled: InstalledPlugin? = null,
    /** 「所有版本」页的安装进度 0..100；null 表示没在安装。 */
    val versionsProgress: Int? = null,
    /** 「所有版本」页正在安装的版本号；null 表示没在安装。 */
    val versionsInstallingVersion: String? = null,
    /** 本地导入（右下角「＋」选包后）正在解压安装；导入中「＋」不再响应点击。 */
    val importing: Boolean = false,
    /** 本地导入失败的错误；成功或未操作时为 null。 */
    val importError: String? = null,
)

/**
 * 插件页的动作集合，两套主题共用。
 */
data class PluginScreenActions(
    val onQueryChange: (String) -> Unit,
    val onRefresh: () -> Unit,
    val onReboot: () -> Unit,
    val onOpenRepo: () -> Unit,
    val onToggleEnabled: (InstalledPlugin, Boolean) -> Unit,
    val onUninstall: (InstalledPlugin) -> Unit,
    /** 内核停止时，已划掉的插件点「确认卸载」：按插件 id 弹出确认弹窗。 */
    val onRequestConfirmUninstall: (String) -> Unit,
    /** 内核停止时，把划掉的卡片还原回正常状态。 */
    val onRestoreUninstall: (String) -> Unit,
    val onUndoUninstall: (InstalledPlugin) -> Unit,
    /** 本地插件有新版时点「更新」：升级到 [InstalledPluginItem.updateVersion]。 */
    val onUpdate: (InstalledPluginItem) -> Unit,
    val onToggleExpanded: (RepoPluginItem) -> Unit,
    val onInstall: (RepoPluginItem) -> Unit,
    val onToggleRepoOnlySupported: () -> Unit,
    val onToggleRepoSortByName: () -> Unit,
    val onOpenDetail: (RepoPluginItem) -> Unit,
    /** 关掉安装依赖确认框。 */
    val onDismissInstallDependency: () -> Unit,
    /** 安装依赖确认框里点「只装当前」。 */
    val onInstallOnlyTarget: () -> Unit,
    /** 安装依赖确认框里点「一键安装」。 */
    val onInstallWithDependencies: () -> Unit,
    /** 关掉卸载「被依赖」提示框。 */
    val onDismissUninstallDependency: () -> Unit,
    /** 卸载「被依赖」提示框里点「仍然卸载」。 */
    val onConfirmUninstallDependency: () -> Unit,
    /** 插件页右下角「＋」：选择本地 zip 插件包导入（仓库页不使用）。 */
    val onImportZip: () -> Unit = {},
)
