package com.CatMoeCircle.fuyutd.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.CatMoeCircle.fuyutd.data.FuyuBotConfigRepository
import com.CatMoeCircle.fuyutd.data.kernel.FuyuBotRuntime
import com.CatMoeCircle.fuyutd.data.kernel.KernelManager
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginInfo
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginReport
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginState
import com.CatMoeCircle.fuyutd.data.kernel.KernelSkippedPlugin
import com.CatMoeCircle.fuyutd.data.plugin.CURRENT_PLUGIN_ABI
import com.CatMoeCircle.fuyutd.data.plugin.InstalledPlugin
import com.CatMoeCircle.fuyutd.data.plugin.PluginDependency
import com.CatMoeCircle.fuyutd.data.plugin.PluginDependencyPlan
import com.CatMoeCircle.fuyutd.data.plugin.PluginInfo
import com.CatMoeCircle.fuyutd.data.plugin.PluginInstaller
import com.CatMoeCircle.fuyutd.data.plugin.PluginRepository
import com.CatMoeCircle.fuyutd.data.plugin.PluginStore
import com.CatMoeCircle.fuyutd.data.plugin.PluginVersion
import com.CatMoeCircle.fuyutd.data.plugin.assetForDevice
import com.CatMoeCircle.fuyutd.data.plugin.findDependents
import com.CatMoeCircle.fuyutd.data.plugin.isAbiCompatible
import com.CatMoeCircle.fuyutd.data.plugin.isUsable
import com.CatMoeCircle.fuyutd.data.plugin.providerOf
import com.CatMoeCircle.fuyutd.data.plugin.selectVersion
import com.CatMoeCircle.fuyutd.data.plugin.supportsDevice
import com.CatMoeCircle.fuyutd.data.update.compareVersion
import com.CatMoeCircle.fuyutd.ui.screen.plugin.DependentItem
import com.CatMoeCircle.fuyutd.ui.screen.plugin.InstallDependencyDialogState
import com.CatMoeCircle.fuyutd.ui.screen.plugin.InstalledPluginItem
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PLUGIN_DETAIL_KEY_INSTALLED
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PLUGIN_DETAIL_KEY_KERNEL
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PLUGIN_DETAIL_KEY_REPO
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PLUGIN_DETAIL_KEY_SKIPPED
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginCardKind
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginDetailState
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginExtraEntry
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginLoadStatus
import com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginUiState
import com.CatMoeCircle.fuyutd.ui.screen.plugin.RepoPluginItem
import com.CatMoeCircle.fuyutd.ui.screen.plugin.UninstallDependencyDialogState
import com.CatMoeCircle.fuyutd.ui.screen.plugin.detailKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 插件页的状态中枢：本地已安装插件（模块页）+ 商城插件（仓库页）。
 *
 * 状态来源：
 * 1. 远程索引（[PluginRepository]）——商城插件的 id / 名称 / 简介 / 版本 / 平台；
 * 2. 本地注册表（[PluginStore]）——哪些已安装、是否启用、是否需重启生效。
 *
 * 内核在运行时做增删 / 启停都只改磁盘并标记「待重启」，由 [HomeViewModel.stop]
 * 在停稳后真正删除「待卸载」文件并清掉「待重启」标记；下次内核启动即按当前文件加载。
 */
class PluginViewModel(
    private val repository: PluginRepository = PluginRepository(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(PluginUiState())
    val uiState: StateFlow<PluginUiState> = _uiState.asStateFlow()

    private var appContext: Context? = null
    private var kernelRunning = false
    private var loaded = false

    /** 内核最近一次的插件报告；null = 内核未运行 / 还没拿到报告。 */
    private var kernelReport: KernelPluginReport? = null

    private var allPlugins: List<PluginInfo> = emptyList()

    /** 当前索引地址；分片相对它解析。 */
    private var registryUrl: String? = null

    /** 已拉到的明细分片（轻索引本身没有版本表）。 */
    private val detailCache = mutableMapOf<String, PluginInfo>()

    /** 已安装插件在商城里的可更新版本（id → 目标版本）；没算出更新的 id 不在表里。 */
    private var updateTargets: Map<String, PluginVersion> = emptyMap()

    private val activeJobs = mutableMapOf<String, Job>()

    init {
        // 内核报告随运行时状态发布（`onPlugins` 推送 + 就绪后主动拉一次），
        // 这里只跟着最新报告重建列表；内核没跑时它是 null，界面保持原样。
        viewModelScope.launch {
            FuyuBotRuntime.instance().state
                .map { it.pluginReport }
                .distinctUntilChanged()
                .collect { report ->
                    if (kernelReport == report) return@collect
                    kernelReport = report
                    if (loaded) rebuildItems()
                }
        }

        // 注册表被别处改写时跟着重建：内核停止 / 重启后由 [HomeViewModel] 清掉「待重启」标记，
        // 界面必须同步消失，否则会一直显示已经失效的「重启后生效」。
        viewModelScope.launch {
            PluginStore.revision.collect {
                if (loaded) rebuildItems()
            }
        }
    }

    /** 进入页面 / 回到前台时调用。 */
    fun bind(context: Context, kernelRunning: Boolean) {
        appContext = context.applicationContext
        this.kernelRunning = kernelRunning
        if (!loaded) {
            loaded = true
            reload()
        } else {
            rebuildItems()
            // 从仓库页装完 / 隔一会儿回来时补一次更新检查。
            refreshUpdateInfo()
        }
    }

    /** 内核状态变化时由外部通知。 */
    fun setKernelRunning(running: Boolean) {
        if (kernelRunning == running) return
        kernelRunning = running
        if (loaded) rebuildItems()
    }

    /**
     * 打开插件详情页（自述文件 / 版本信息 / 运行信息）。
     *
     * [key] 是插件页卡片的 [com.CatMoeCircle.fuyutd.ui.screen.plugin.PluginExtraEntry.key]
     * 或 [InstalledPluginItem] 的 detailKey，也可以是商城仓库条目的 `repo:<id>`——
     * 商城页和插件页共用这个页面，只是商城模式不展示「运行信息」、版本信息里多一份「要装的版本」。
     * 已装插件与商城条目都会顺手补一份商城里的自述文件；跳过 / 未注册条目没有可拉的自述文件。
     */
    fun openPluginDetail(key: String) {
        if (_uiState.value.pluginDetail?.key == key) return
        val detail = resolvePluginDetail(key) ?: return
        _uiState.update { it.copy(pluginDetail = detail) }
        if (detail.repoMode) {
            // 商城列表是轻索引：先补一次分片，版本表与 README 都等它回来再拉。
            val info = detail.info ?: return
            ensureDetail(
                info = info,
                onLoaded = { full ->
                    _uiState.update { state ->
                        val current = state.pluginDetail ?: return@update state
                        if (current.key != key) return@update state
                        state.copy(
                            pluginDetail = current.copy(
                                name = full.name.ifBlank { current.name },
                                version = current.installed?.version
                                    ?: full.latest.ifBlank { current.version },
                                summary = full.description.ifBlank { current.summary },
                                info = full,
                                repoVersion = full.selectCompatibleVersion(),
                                recommendedVersion = full.selectCompatibleVersion()?.version,
                                deviceSupported = full.supportsDevice(),
                                readme = current.readme
                                    ?: full.description.takeIf { it.isNotBlank() },
                            ),
                        )
                    }
                    loadDetailReadme(key, full)
                },
                onError = { loadDetailReadme(key, info) },
            )
        } else {
            loadDetailReadme(key, detail.info)
        }
    }

    /**
     * 商城详情页里「选版本」：只改当前选中的版本，安装按钮与版本信息跟着变。
     *
     * 参数是版本号（[PluginVersion.version]）；版本表里找不到就保持原选择。
     */
    fun selectDetailVersion(key: String, version: String) {
        _uiState.update { state ->
            val current = state.pluginDetail ?: return@update state
            if (current.key != key) return@update state
            val picked = current.info?.versions?.firstOrNull { it.version == version }
                ?: return@update state
            state.copy(pluginDetail = current.copy(repoVersion = picked))
        }
    }

    /** 商城详情页里点「安装」：装当前选中的版本，走版本页同一套依赖确认与安装流程。 */
    fun installFromDetail(key: String) {
        val detail = _uiState.value.pluginDetail?.takeIf { it.key == key } ?: return
        val info = detail.info ?: return
        val id = info.id
        if (activeJobs[id]?.isActive == true) return
        val version = detail.repoVersion ?: info.selectCompatibleVersion() ?: return
        if (!version.isAbiCompatible() || !version.isUsable() || version.assetForDevice() == null) {
            // 选中的版本装不了：原因写回仓库卡片，页面返回后在卡片上能看到。
            setItemError(
                id,
                when {
                    !version.isAbiCompatible() -> "这个版本的 ABI 与当前内核不兼容"
                    !version.isUsable() -> "这个版本不能装在本机（已下架或 ABI 高于内核）"
                    else -> "这个版本没有本平台的包"
                },
            )
            return
        }
        if (_uiState.value.installDependencyDialog?.target?.info?.id == id) return
        viewModelScope.launch {
            val target = RepoPluginItem(info = info, installed = detail.installed)
            val plan = resolveInstallDependencies(info, version)
            if (plan.needsPrompt) {
                showInstallDependencyDialog(target, version, plan, updateOf = null)
            } else {
                startInstall(target, version, plan.plugins, fromVersionsPage = false)
            }
        }
    }

    /** 商城详情页里点「卸载」：走同一套卸载流程；内核停止时接着弹确认窗（页面已返回列表）。 */
    fun uninstallFromDetail(key: String) {
        val id = key.removePrefix(PLUGIN_DETAIL_KEY_REPO)
        val context = appContext ?: return
        val installed = _uiState.value.installed.firstOrNull { it.installed.id == id }?.installed
            ?: PluginStore.installed(context).firstOrNull { it.id == id }
            ?: return
        uninstall(installed)
        if (!kernelRunning) requestUninstallConfirm(installed.id)
    }

    /** 关掉插件详情页（返回键 / 离开页面时调用）。 */
    fun closePluginDetail() {
        _uiState.update { it.copy(pluginDetail = null) }
    }

    /** 按卡片标识回查当前列表，拼出详情页要用的完整数据；找不到返回 null。 */
    private fun resolvePluginDetail(key: String): PluginDetailState? {
        val state = _uiState.value
        if (key.startsWith(PLUGIN_DETAIL_KEY_REPO)) {
            val id = key.removePrefix(PLUGIN_DETAIL_KEY_REPO)
            val repoItem = state.repoItems.firstOrNull { it.info.id == id }
            val info = repoItem?.info ?: allPlugins.firstOrNull { it.id == id } ?: return null
            val installed = repoItem?.installed
                ?: state.installed.firstOrNull { it.installed.id == id }?.installed
                ?: appContext?.let { context ->
                    PluginStore.installed(context).firstOrNull { it.id == id }
                }
            val recommended = info.selectVersion()
            return PluginDetailState(
                key = key,
                kind = PluginCardKind.NORMAL,
                name = info.name.ifBlank { id },
                id = id,
                version = installed?.version?.ifBlank { info.latest } ?: info.latest,
                summary = info.description.ifBlank { info.summary },
                installed = installed,
                info = info,
                repoMode = true,
                repoVersion = recommended,
                recommendedVersion = recommended?.version,
                deviceSupported = info.supportsDevice(),
                readme = info.description.takeIf { it.isNotBlank() }
                    ?: info.summary.takeIf { it.isNotBlank() },
            )
        }
        state.installed.firstOrNull { it.detailKey == key }?.let { item ->
            val installed = item.installed
            val name = item.info?.name.orEmpty()
                .ifBlank { installed.name }
                .ifBlank { item.kernel?.displayName.orEmpty() }
                .ifBlank { installed.id }
            return PluginDetailState(
                key = key,
                kind = item.kind,
                name = name,
                id = installed.id,
                version = installed.version.ifBlank { item.info?.latest.orEmpty() },
                summary = item.info?.summary.orEmpty()
                    .ifBlank { installed.summary }
                    .ifBlank { item.kernel?.description.orEmpty() },
                installed = installed,
                info = item.info,
                kernel = item.kernel,
                skipped = item.skipped,
                missingDepends = item.missingDepends,
                missingOptionalDepends = item.missingOptionalDepends,
                readme = item.info?.description?.takeIf { it.isNotBlank() }
                    ?: installed.summary.takeIf { it.isNotBlank() },
            )
        }
        val report = kernelReport ?: return null
        if (key.startsWith(PLUGIN_DETAIL_KEY_SKIPPED)) {
            val skipped = report.skippedPlugins
                .firstOrNull { PLUGIN_DETAIL_KEY_SKIPPED + it.path == key }
                ?: return null
            return PluginDetailState(
                key = key,
                kind = PluginCardKind.SKIPPED,
                name = skipped.path.substringAfterLast('/').ifBlank { skipped.path },
                id = skipped.path,
                version = "",
                summary = skipped.reason,
                skipped = skipped,
            )
        }
        if (key.startsWith(PLUGIN_DETAIL_KEY_KERNEL)) {
            val kernel = report.plugins
                .firstOrNull { PLUGIN_DETAIL_KEY_KERNEL + it.path == key }
                ?: return null
            return PluginDetailState(
                key = key,
                kind = PluginCardKind.ORPHAN,
                name = kernel.displayName.ifBlank { kernel.name }.ifBlank { kernel.file },
                id = kernel.name.ifBlank { kernel.file },
                version = kernel.version,
                summary = kernel.description,
                kernel = kernel,
                readme = kernel.description.takeIf { it.isNotBlank() },
            )
        }
        return null
    }

    /**
     * 拉插件自己的 README 填到详情页的「自述文件」标签。
     *
     * 拉不到时保留索引里的 description 保底正文，并标记 [PluginDetailState.readmeFailed]，
     * 界面据此提示「当前展示的是简介」。页面已经切走（key 变了）时丢弃结果。
     */
    private fun loadDetailReadme(key: String, info: PluginInfo?) {
        info ?: return
        if (info.repo.isBlank()) return
        _uiState.update { state ->
            val current = state.pluginDetail ?: return@update state
            if (current.key != key) return@update state
            state.copy(pluginDetail = current.copy(readmeLoading = true))
        }
        viewModelScope.launch {
            val readme = repository.fetchPluginReadme(info)
            _uiState.update { state ->
                val current = state.pluginDetail ?: return@update state
                if (current.key != key) return@update state
                if (readme == null) {
                    state.copy(pluginDetail = current.copy(readmeLoading = false, readmeFailed = true))
                } else {
                    state.copy(
                        pluginDetail = current.copy(
                            readme = readme.markdown,
                            readmeBaseUrl = readme.url,
                            readmeLoading = false,
                            readmeFailed = false,
                        ),
                    )
                }
            }
        }
    }

    /**
     * 重新加载：本地优先，网络辅助。
     *
     * 先直接读磁盘上的插件（[PluginStore.installedIncludingSystem]）并出列表，
     * 不等待网络；远程索引只用来补全商城列表与本地插件的名称 / 简介。
     * 因此断网时页面仍有完整的本地插件，而不是一片空白。
     */
    fun reload() {
        val context = appContext ?: return
        // 重新拉索引前先收起旧的「更新」标记，避免网络失败后界面还提示能更新。
        updateTargets = emptyMap()
        _uiState.update {
            it.copy(loading = true, loadStatus = PluginLoadStatus.Loading, loadError = null)
        }
        // 本地立即出结果：断网 / 网络超时都只影响商城列表，不影响本地插件。
        PluginStore.reconcile(context)
        rebuildItems()
        // 本地数据已经出来了，刷新指示器停掉；远程索引继续在后台补全，不阻塞页面。
        _uiState.update { it.copy(loading = false) }
        // 商城地址跟 `fuyubot.toml` 的 [plugins].registry_url 走；显式留空 = 关闭商城。
        val registry = runCatching {
            FuyuBotConfigRepository(context).pluginRegistryUrl()
        }
        registry.exceptionOrNull()?.let { error ->
            allPlugins = emptyList()
            registryUrl = null
            detailCache.clear()
            _uiState.update {
                it.copy(
                    loadStatus = PluginLoadStatus.Failed,
                    loadError = error.message ?: error.javaClass.simpleName,
                    storeDisabled = false,
                    repoItems = emptyList(),
                )
            }
            return
        }
        val registryUrl = registry.getOrNull()
        this.registryUrl = registryUrl
        detailCache.clear()
        if (registryUrl == null) {
            allPlugins = emptyList()
            _uiState.update {
                it.copy(
                    loadStatus = PluginLoadStatus.Success,
                    loadError = null,
                    storeDisabled = true,
                    repoItems = emptyList(),
                )
            }
            return
        }
        _uiState.update { it.copy(storeDisabled = false) }
        viewModelScope.launch {
            repository.fetchIndex(registryUrl).fold(
                onSuccess = { plugins ->
                    allPlugins = plugins
                    PluginStore.reconcile(context)
                    _uiState.update {
                        it.copy(loadStatus = PluginLoadStatus.Success, loadError = null)
                    }
                    rebuildItems()
                    refreshUpdateInfo()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            loadStatus = PluginLoadStatus.Failed,
                            loadError = error.message ?: error.javaClass.simpleName,
                            repoItems = emptyList(),
                        )
                    }
                },
            )
        }
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        rebuildItems()
    }

    /** 切换「只看支持当前设备的插件」过滤。 */
    fun toggleRepoOnlySupported() {
        _uiState.update { it.copy(repoOnlySupported = !it.repoOnlySupported) }
        rebuildItems()
    }

    /** 切换「按名称排序」。 */
    fun toggleRepoSortByName() {
        _uiState.update { it.copy(repoSortByName = !it.repoSortByName) }
        rebuildItems()
    }

    /** 展开 / 收起一张商城插件卡。 */
    fun toggleExpanded(item: RepoPluginItem) {
        _uiState.update { state ->
            state.copy(
                repoItems = state.repoItems.map {
                    if (it.info.id == item.info.id) it.copy(expanded = !it.expanded) else it
                },
            )
        }
    }

    /**
     * 下载 + 校验 + 安装一个商城插件，版本按商店规则自动选：
     * 未下架 + 插件 ABI ≤ 宿主 ABI + 有本平台包里最新的那个。
     *
     * 轻索引没有版本表，安装前先补一次明细分片；版本声明了依赖时先弹依赖确认框，
     * 由用户选「只装当前」还是「一键安装」。
     */
    fun install(item: RepoPluginItem) {
        val id = item.info.id
        if (activeJobs[id]?.isActive == true) return
        if (_uiState.value.installDependencyDialog?.target?.info?.id == id) return

        viewModelScope.launch {
            val detail = resolveDetail(item.info)
            if (detail == null) {
                setItemError(id, "插件版本信息加载失败")
                setVersionsError(id, "插件版本信息加载失败")
                return@launch
            }
            val version = detail.selectVersion()
            if (version == null || version.assetForDevice() == null) {
                val message = "没有适配当前内核 ABI（" + CURRENT_PLUGIN_ABI + "）的版本"
                setItemError(id, message)
                setVersionsError(id, message)
                return@launch
            }
            val target = item.copy(info = detail)
            val plan = resolveInstallDependencies(detail, version)
            if (plan.needsPrompt) {
                showInstallDependencyDialog(target, version, plan, updateOf = null)
            } else {
                startInstall(target, version, plan.plugins, fromVersionsPage = false)
            }
        }
    }

    /**
     * 点本地插件卡片上的「更新」：把 [InstalledPluginItem.updateVersion] 装到本机。
     *
     * 复用商城的下载 / 校验 / 安装流程；内核运行中安装会标记「待重启」，
     * 卡片上的「重启后生效」与顶栏重启按钮沿现有逻辑提示。更新完重新做一次
     * 更新检查，按钮随即消失。用户停用过的插件更新后保持停用。
     */
    fun update(item: InstalledPluginItem) {
        val installed = item.installed
        val id = installed.id
        if (activeJobs[id]?.isActive == true) return
        val version = item.updateVersion ?: return
        if (_uiState.value.installDependencyDialog?.target?.info?.id == id) return

        viewModelScope.launch {
            val info = item.info ?: allPlugins.firstOrNull { it.id == id }
            if (info == null) {
                setUpdateError(id, "插件已不在索引里")
                return@launch
            }
            val plan = resolveInstallDependencies(info, version)
            if (plan.needsPrompt) {
                showInstallDependencyDialog(
                    target = RepoPluginItem(info = info, installed = installed),
                    version = version,
                    plan = plan,
                    updateOf = installed,
                )
            } else {
                startUpdate(installed, version, plan.plugins)
            }
        }
    }

    /**
     * 打开「所有版本」页：先把轻索引里缺的版本表补上。
     *
     * 分片已在缓存里时同步出结果，不闪加载态。
     */
    fun loadVersions(id: String) {
        val info = allPlugins.firstOrNull { it.id == id }
        if (info == null) {
            _uiState.update {
                it.copy(
                    versionsInfo = null,
                    versionsInstalled = null,
                    versionsProgress = null,
                    versionsLoading = false,
                    versionsError = "插件已不在索引里",
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                versionsInfo = info,
                versionsInstalled = appContext?.let { context -> PluginStore.find(context, id) },
                versionsProgress = null,
                versionsInstallingVersion = null,
                versionsLoading = info.versions.isEmpty() && info.detail.isNotBlank(),
                versionsError = null,
            )
        }
        ensureDetail(
            info = info,
            onLoaded = { detail ->
                _uiState.update { state ->
                    if (state.versionsInfo?.id != detail.id) return@update state
                    state.copy(versionsInfo = detail, versionsLoading = false)
                }
            },
            onError = { message -> setVersionsError(id, message) },
        )
    }

    /** 在「所有版本」页安装指定版本（已下架 / ABI 不兼容的版本会被拒绝）。 */
    fun installVersion(version: PluginVersion) {
        val info = _uiState.value.versionsInfo ?: return
        val id = info.id
        if (activeJobs[id]?.isActive == true) return
        if (!version.isUsable()) {
            setVersionsError(id, "这个版本不能装在本机（已下架或 ABI 高于内核）")
            return
        }
        if (version.assetForDevice() == null) {
            setVersionsError(id, "这个版本没有本平台的包")
            return
        }
        if (_uiState.value.installDependencyDialog?.target?.info?.id == id) return

        viewModelScope.launch {
            val target = RepoPluginItem(info = info, installed = _uiState.value.versionsInstalled)
            val plan = resolveInstallDependencies(info, version)
            if (plan.needsPrompt) {
                showInstallDependencyDialog(target, version, plan, updateOf = null)
            } else {
                startInstall(target, version, plan.plugins, fromVersionsPage = true)
            }
        }
    }

    /** 弹出安装依赖确认框。 */
    private fun showInstallDependencyDialog(
        target: RepoPluginItem,
        version: PluginVersion,
        plan: PluginDependencyPlan,
        updateOf: InstalledPlugin?,
    ) {
        _uiState.update {
            it.copy(
                installDependencyDialog = InstallDependencyDialogState(
                    target = target,
                    version = version,
                    dependencies = plan.plugins,
                    unresolved = plan.unresolved,
                    updateOf = updateOf,
                ),
            )
        }
    }

    /** 关掉安装依赖确认框（取消安装）。 */
    fun dismissInstallDependencyDialog() {
        _uiState.update { it.copy(installDependencyDialog = null) }
    }

    /** 依赖确认框里点「只装当前」：不装依赖，只装目标插件。 */
    fun installOnlyTarget() = confirmInstallDependencies(withDependencies = false)

    /** 依赖确认框里点「一键安装」：先装依赖，再装目标插件。 */
    fun installWithDependencies() = confirmInstallDependencies(withDependencies = true)

    private fun confirmInstallDependencies(withDependencies: Boolean) {
        val dialog = _uiState.value.installDependencyDialog ?: return
        _uiState.update { it.copy(installDependencyDialog = null) }
        val dependencies = if (withDependencies) dialog.dependencies else emptyList()
        val updateOf = dialog.updateOf
        if (updateOf != null) {
            startUpdate(updateOf, dialog.version, dependencies)
        } else {
            startInstall(
                target = dialog.target,
                version = dialog.version,
                dependencies = dependencies,
                fromVersionsPage = _uiState.value.versionsInfo?.id == dialog.target.info.id,
            )
        }
    }

    /** 真正开始装（可选先装依赖）。 */
    private fun startInstall(
        target: RepoPluginItem,
        version: PluginVersion,
        dependencies: List<PluginDependency>,
        fromVersionsPage: Boolean,
    ) {
        val context = appContext ?: return
        val id = target.info.id
        if (activeJobs[id]?.isActive == true) return
        val asset = version.assetForDevice()?.second
        if (asset == null) {
            val message = "这个版本没有本平台的包"
            setItemError(id, message)
            setVersionsError(id, message)
            return
        }

        setItemProgress(id, 0, error = null)
        if (fromVersionsPage) {
            _uiState.update { it.copy(versionsInstallingVersion = version.version) }
        }
        activeJobs[id] = viewModelScope.launch {
            installDependencies(context, dependencies)?.let { failure ->
                activeJobs.remove(id)
                setItemError(id, failure)
                setVersionsError(id, failure)
                return@launch
            }
            PluginInstaller.install(
                context = context,
                id = id,
                asset = asset,
                kernelRunning = kernelRunning,
                onProgress = { progress -> setItemProgress(id, progress, error = null) },
            ).fold(
                onSuccess = { installed ->
                    activeJobs.remove(id)
                    _uiState.update { state ->
                        state.copy(
                            repoItems = state.repoItems.map {
                                if (it.info.id == id) {
                                    it.copy(installed = installed, installProgress = null, error = null)
                                } else {
                                    it
                                }
                            },
                        )
                    }
                    rebuildItems()
                    clearVersionsProgress(id)
                },
                onFailure = { error ->
                    activeJobs.remove(id)
                    setItemError(id, error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    /** 真正开始更新（可选先装依赖）；更新完保持原来的启用 / 停用状态。 */
    private fun startUpdate(
        installed: InstalledPlugin,
        version: PluginVersion,
        dependencies: List<PluginDependency>,
    ) {
        val context = appContext ?: return
        val id = installed.id
        if (activeJobs[id]?.isActive == true) return
        val asset = version.assetForDevice()?.second
        if (asset == null) {
            setUpdateError(id, "这个版本没有本平台的包")
            return
        }

        setUpdateProgress(id, 0)
        activeJobs[id] = viewModelScope.launch {
            installDependencies(context, dependencies)?.let { failure ->
                activeJobs.remove(id)
                setUpdateError(id, failure)
                return@launch
            }
            PluginInstaller.install(
                context = context,
                id = id,
                asset = asset,
                kernelRunning = kernelRunning,
                onProgress = { progress -> setUpdateProgress(id, progress) },
            ).fold(
                onSuccess = { updated ->
                    activeJobs.remove(id)
                    setUpdateProgress(id, null)
                    // 目录包总是装到「启用」位置；原来停用的插件更新后要挪回停用位置。
                    if (!installed.enabled) {
                        PluginInstaller.setEnabled(context, updated, enabled = false, kernelRunning)
                    }
                    rebuildItems()
                    refreshUpdateInfo()
                },
                onFailure = { error ->
                    activeJobs.remove(id)
                    setUpdateError(id, error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    /**
     * 依次安装依赖；成功返回 null，失败返回给用户看的错误说明（依赖卡片上也会标出来）。
     */
    private suspend fun installDependencies(
        context: Context,
        dependencies: List<PluginDependency>,
    ): String? {
        if (dependencies.isEmpty()) return null
        for (dependency in dependencies) {
            val depId = dependency.info.id
            if (activeJobs[depId]?.isActive == true) {
                return "依赖「" + dependency.info.name + "」正在安装，请稍后再试"
            }
            val asset = dependency.version.assetForDevice()?.second
                ?: return "依赖「" + dependency.info.name + "」没有本平台的包"
            setItemProgress(depId, 0, error = null)
            val failure = PluginInstaller.install(
                context = context,
                id = depId,
                asset = asset,
                kernelRunning = kernelRunning,
                onProgress = { progress -> setItemProgress(depId, progress, error = null) },
            ).exceptionOrNull()
            if (failure != null) {
                val message = "依赖「" + dependency.info.name + "」安装失败：" +
                    (failure.message ?: failure.javaClass.simpleName)
                setItemError(depId, message)
                return message
            }
            clearRepoInstallProgress(depId)
        }
        // 依赖装好后立刻刷新列表：依赖卡片的状态 / 「待重启」提示不用等目标插件装完。
        rebuildItems()
        return null
    }

    /**
     * 解析某个版本要装的依赖。
     *
     * `depends` 里可能是插件 id，也可能是服务名（按索引条目的 `provides` 匹配）；
     * 已装的（或已装插件声明提供该服务的）直接跳过；依赖自己的依赖也会递归带上，
     * 返回顺序即安装顺序。
     */
    private suspend fun resolveInstallDependencies(
        info: PluginInfo,
        version: PluginVersion,
    ): PluginDependencyPlan {
        val context = appContext ?: return PluginDependencyPlan()
        val installed = PluginStore.installedIncludingSystem(context)
        val plugins = mutableListOf<PluginDependency>()
        val unresolved = mutableListOf<String>()
        val seen = mutableSetOf(info.id)

        suspend fun visit(current: PluginInfo, currentVersion: PluginVersion) {
            for (name in currentVersion.depends.distinct()) {
                if (installed.any { it.id == name || name in it.provides }) continue
                val provider = allPlugins.providerOf(name)
                if (provider == null) {
                    if (name !in unresolved) unresolved += name
                    continue
                }
                if (!seen.add(provider.id)) continue
                val detail = resolveDetail(provider) ?: provider
                val depVersion = detail.selectVersion()
                if (depVersion == null) {
                    if (provider.id !in unresolved) unresolved += provider.id
                    continue
                }
                visit(detail, depVersion)
                if (plugins.none { it.info.id == detail.id }) {
                    plugins += PluginDependency(detail, depVersion)
                }
            }
        }

        visit(info, version)
        return PluginDependencyPlan(plugins, unresolved)
    }

    /**
     * 点插件卡片上的「卸载」。
     *
     * - 内核运行中：先看有没有别的插件依赖它，有就弹提示；确认后标记「待卸载」并把插件
     *   挪到停用位置——重启内核后不会再加载它，文件等内核停止后再删，界面可「撤销」；
     * - 内核未运行：先把卡片划掉、按钮变成「确认卸载」（[uninstallPendingIds]），
     *   可以同时划掉多个；真正删除要等用户点「确认卸载」并在弹窗里再确认一次，
     *   弹窗里会列出依赖它的插件。
     */
    fun uninstall(installed: InstalledPlugin) {
        val id = installed.id
        if (activeJobs[id]?.isActive == true) return
        // 已经是待卸载 / 待确认状态，重复点「卸载」不应覆盖原状态（例如仓库页详情）。
        if (installed.pendingUninstall || id in _uiState.value.uninstallPendingIds) return

        if (!kernelRunning) {
            _uiState.update {
                it.copy(
                    uninstallPendingIds = it.uninstallPendingIds + id,
                    uninstallDialogId = null,
                    uninstallDialogDependents = emptyList(),
                )
            }
            // 重新算一遍列表，让卡片立刻变成「划掉 + 确认卸载」。
            rebuildItems()
            return
        }

        // 内核运行中：被别的插件依赖时先提示，确认后再走「待卸载」。
        val dependents = dependentsOf(installed)
        if (dependents.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    uninstallDependencyDialog = UninstallDependencyDialogState(
                        target = installed,
                        displayName = pluginDisplayName(installed),
                        dependents = dependents,
                    ),
                )
            }
            return
        }
        performRunningUninstall(installed)
    }

    /** 关掉卸载「被依赖」提示框（取消卸载）。 */
    fun dismissUninstallDependencyDialog() {
        _uiState.update { it.copy(uninstallDependencyDialog = null) }
    }

    /** 卸载「被依赖」提示框里点「仍然卸载」：继续走内核运行中的「待卸载」流程。 */
    fun confirmUninstallDependency() {
        val dialog = _uiState.value.uninstallDependencyDialog ?: return
        _uiState.update { it.copy(uninstallDependencyDialog = null) }
        performRunningUninstall(dialog.target)
    }

    private fun performRunningUninstall(installed: InstalledPlugin) {
        val context = appContext ?: return
        viewModelScope.launch {
            PluginInstaller.uninstall(context, installed, kernelRunning = true).fold(
                onSuccess = { rebuildItems() },
                onFailure = { error ->
                    setItemError(installed.id, error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    /** 本机已装插件里依赖 [target] 的那些，转成界面用的行。 */
    private fun dependentsOf(target: InstalledPlugin): List<DependentItem> {
        val context = appContext ?: return emptyList()
        val installed = PluginStore.installedIncludingSystem(context)
        return findDependents(target, installed).map { dependent ->
            val info = allPlugins.firstOrNull { it.id == dependent.plugin.id }
            DependentItem(
                id = dependent.plugin.id,
                name = dependent.plugin.name.ifBlank { info?.name.orEmpty() }
                    .ifBlank { dependent.plugin.id },
                via = dependent.via,
                hard = dependent.hard,
            )
        }
    }

    private fun pluginDisplayName(installed: InstalledPlugin): String =
        installed.name
            .ifBlank { allPlugins.firstOrNull { it.id == installed.id }?.name.orEmpty() }
            .ifBlank { installed.id }

    /** 点「确认卸载」：为指定的、已划掉的插件弹出确认弹窗，并带上依赖它的插件列表。 */
    fun requestUninstallConfirm(id: String) {
        if (id !in _uiState.value.uninstallPendingIds) return
        val installed = _uiState.value.installed.firstOrNull { it.installed.id == id }?.installed
        _uiState.update {
            it.copy(
                uninstallDialogId = id,
                uninstallDialogDependents = installed?.let(::dependentsOf).orEmpty(),
            )
        }
    }

    /** 关掉「确认卸载」弹窗；已划掉的状态保留，可稍后再点「确认卸载」。 */
    fun dismissUninstallDialog() {
        _uiState.update {
            it.copy(uninstallDialogId = null, uninstallDialogDependents = emptyList())
        }
    }

    /** 点「还原」：只取消这个插件的划掉/待确认状态，其它已划掉的插件保持不变。 */
    fun restoreUninstall(id: String) {
        if (id !in _uiState.value.uninstallPendingIds) return
        _uiState.update {
            it.copy(
                uninstallPendingIds = it.uninstallPendingIds - id,
                uninstallDialogId = it.uninstallDialogId?.takeIf { dialogId -> dialogId != id },
                uninstallDialogDependents = if (it.uninstallDialogId == id) {
                    emptyList()
                } else {
                    it.uninstallDialogDependents
                },
            )
        }
        rebuildItems()
    }

    /**
     * 确认删除：内核未运行时真正删掉插件目录与注册信息。
     *
     * 确认期间内核若已经被启动，则退回「待卸载」流程，等内核停止后再删。
     */
    fun confirmUninstall() {
        val context = appContext ?: return
        val id = _uiState.value.uninstallDialogId ?: return
        val installed = _uiState.value.installed
            .firstOrNull { it.installed.id == id }
            ?.installed
            ?: return
        _uiState.update {
            it.copy(
                uninstallPendingIds = it.uninstallPendingIds - id,
                uninstallDialogId = null,
                uninstallDialogDependents = emptyList(),
            )
        }
        // 先恢复卡片（万一下面的删除失败，界面也不会一直停在「确认卸载」）。
        rebuildItems()

        viewModelScope.launch {
            PluginInstaller.uninstall(context, installed, kernelRunning).fold(
                onSuccess = { rebuildItems() },
                onFailure = {
                    setItemError(installed.id, it.message ?: it.javaClass.simpleName)
                },
            )
        }
    }

    /** 撤销「待卸载」：把插件挪回启用位置；内核运行中若已不再加载它，需要重启才生效。 */
    fun undoUninstall(installed: InstalledPlugin) {
        val context = appContext ?: return
        val pluginDirPath = KernelManager.runtimePluginDir(context).absolutePath
        // 卸载时插件已被挪走；如果内核报告里还有它，说明当前会话仍加载着它，撤销不需要重启。
        val stillLoaded = kernelReport?.plugins
            ?.any { it.matches(pluginDirPath, installed) } == true
        viewModelScope.launch {
            PluginInstaller.undoUninstall(
                context = context,
                installed = installed,
                kernelRunning = kernelRunning && !stillLoaded,
            ).fold(
                onSuccess = { rebuildItems() },
                onFailure = { },
            )
        }
    }

    /** 启用 / 停用插件（`.so` ↔ `.so.disable` 改名）。 */
    fun setEnabled(installed: InstalledPlugin, enabled: Boolean) {
        val context = appContext ?: return
        val id = installed.id
        if (activeJobs[id]?.isActive == true) return

        viewModelScope.launch {
            PluginInstaller.setEnabled(context, installed, enabled, kernelRunning).fold(
                onSuccess = { rebuildItems() },
                onFailure = { error -> setItemError(id, error.message ?: error.javaClass.simpleName) },
            )
        }
    }

    /**
     * 导入本地 zip 插件包（插件页右下角「＋」选中的文件）。
     *
     * 与商城安装共用同一套清单校验与解压流程，只是没有下载与 sha256 校验；
     * 内核运行中导入会标记「待重启」，卡片上的提示沿用现有逻辑。
     */
    fun importFrom(context: Context, uri: Uri) {
        if (_uiState.value.importing) return
        _uiState.update { it.copy(importing = true, importError = null) }
        viewModelScope.launch {
            PluginInstaller.installFromUri(
                context = context.applicationContext,
                uri = uri,
                kernelRunning = kernelRunning,
                onProgress = { },
            ).fold(
                onSuccess = {
                    _uiState.update { state -> state.copy(importing = false) }
                    rebuildItems()
                    refreshUpdateInfo()
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            importing = false,
                            importError = error.message ?: error.javaClass.simpleName,
                        )
                    }
                },
            )
        }
    }

    /** 关掉导入失败的提示框。 */
    fun dismissImportError() {
        _uiState.update { it.copy(importError = null) }
    }

    private fun rebuildItems() {
        val context = appContext ?: return
        val state = _uiState.value
        val query = state.query.trim()
        val installedById = PluginStore.installed(context).associateBy { it.id }
        val transientById = state.repoItems.associateBy { it.info.id }

        val pluginById = allPlugins.associateBy { it.id }

        val repoItems = allPlugins
            .map { plugin ->
                val previous = transientById[plugin.id]
                RepoPluginItem(
                    info = plugin,
                    installed = installedById[plugin.id],
                    installProgress = previous?.installProgress,
                    error = previous?.error,
                    deviceSupported = plugin.supportsDevice(),
                    expanded = previous?.expanded ?: false,
                )
            }
            .filter { item ->
                query.isEmpty() ||
                        item.info.name.contains(query, ignoreCase = true) ||
                        item.info.summary.contains(query, ignoreCase = true) ||
                        item.info.id.contains(query, ignoreCase = true) ||
                        item.info.tags.any { it.contains(query, ignoreCase = true) }
            }
            .let { items ->
                if (state.repoOnlySupported) items.filter { it.deviceSupported } else items
            }
            .let { items ->
                if (state.repoSortByName) {
                    items.sortedBy { it.info.name.lowercase() }
                } else {
                    items
                }
            }

        // 本地已安装插件：注册表里的商城插件 + 磁盘上的系统 / 内置插件，
        // 用索引回填名称/简介（系统插件索引里没有，界面回退显示 id）。
        // 同时把内核报告里的条目按文件名 / 路径前缀匹配上来，供界面叠加真实状态。
        val kernelPlugins = kernelReport?.plugins.orEmpty()
        val pluginDirPath = KernelManager.runtimePluginDir(context).absolutePath
        val matchedKernel = mutableSetOf<KernelPluginInfo>()
        val stagedIds = state.uninstallPendingIds
        val previousInstalled = state.installed.associateBy { it.installed.id }
        val allInstalled = PluginStore.installedIncludingSystem(context)
        // 内核报告里「扫描到但没进内核」的候选；能用文件名对上已装插件的会在下面被合并掉。
        val skippedCandidates = kernelReport?.skippedPlugins.orEmpty()
        val matchedSkipped = mutableSetOf<KernelSkippedPlugin>()
        // 只有「启用中」的已装插件才算满足依赖：停用的插件内核不会加载，依赖它的插件会变「待依赖」。
        val provided = buildSet {
            for (plugin in allInstalled) {
                if (!plugin.enabled) continue
                add(plugin.id)
                addAll(plugin.provides)
            }
        }
        val installedItems = allInstalled.map { registered ->
            val kernelInfo = kernelPlugins
                .firstOrNull { it !in matchedKernel && it.matches(pluginDirPath, registered) }
                ?.also { matchedKernel += it }
            // 内核在扫描阶段跳过的文件也按文件名对上，卡片同样置灰，不再额外重复一张卡。
            val skipped = skippedCandidates
                .firstOrNull { it !in matchedSkipped && it.matches(registered) }
                ?.also { matchedSkipped += it }
            val previous = previousInstalled[registered.id]
            InstalledPluginItem(
                installed = registered,
                info = pluginById[registered.id],
                kernel = kernelInfo,
                // 内核明确报了 failed 才算加载失败：内核没跑 / 没匹配上时卡片保持正常样式。
                kind = when {
                    kernelInfo?.state == KernelPluginState.FAILED -> PluginCardKind.FAILED
                    skipped != null -> PluginCardKind.SKIPPED
                    else -> PluginCardKind.NORMAL
                },
                skipped = skipped,
                confirmUninstall = registered.id in stagedIds,
                // 目标版本仍要高于本地版本才算更新：刚升级完按钮会立刻消失。
                updateVersion = updateTargets[registered.id]
                    ?.takeIf { compareVersion(it.version, registered.version) > 0 },
                updateProgress = previous?.updateProgress,
                updateError = previous?.updateError,
                missingDepends = registered.depends.filterNot { it in provided }.distinct(),
                missingOptionalDepends = registered.optionalDepends
                    .filterNot { it in provided }
                    .distinct(),
            )
        }
        // 内核里有、注册表里对应不上的条目：不再单列区块，改成同样的插件卡片排在列表末尾，
        // 点进去在详情页的「运行信息」里看内核给的错误。
        val kernelOrphans = kernelPlugins.filterNot { it in matchedKernel }
        val extraEntries = buildList {
            skippedCandidates.filterNot { it in matchedSkipped }.forEach { skipped ->
                val fileName = skipped.path.substringAfterLast('/')
                add(
                    PluginExtraEntry(
                        key = PLUGIN_DETAIL_KEY_SKIPPED + skipped.path,
                        detailKey = PLUGIN_DETAIL_KEY_SKIPPED + skipped.path,
                        name = fileName.ifBlank { skipped.path },
                        version = "",
                        summary = skipped.reason,
                        kind = PluginCardKind.SKIPPED,
                    ),
                )
            }
            kernelOrphans.forEach { plugin ->
                add(
                    PluginExtraEntry(
                        key = PLUGIN_DETAIL_KEY_KERNEL + plugin.path,
                        detailKey = PLUGIN_DETAIL_KEY_KERNEL + plugin.path,
                        name = plugin.displayName.ifBlank { plugin.name }.ifBlank { plugin.file },
                        version = plugin.version,
                        summary = plugin.description,
                        kind = PluginCardKind.ORPHAN,
                        state = plugin.state,
                    ),
                )
            }
        }

        val rebootNeeded = installedItems.any { it.installed.pendingRestart || it.installed.pendingUninstall }

        // 划掉待确认的插件跟着最新注册表刷新：已经不在列表里（例如别处删掉了）的自动移出待确认。
        val uninstallPendingIds = installedItems.asSequence()
            .filter { it.confirmUninstall }
            .map { it.installed.id }
            .toSet()
        val uninstallDialogId = state.uninstallDialogId?.takeIf { it in uninstallPendingIds }

        _uiState.update {
            it.copy(
                installed = installedItems,
                kernelExtras = extraEntries,
                repoItems = repoItems,
                rebootNeeded = rebootNeeded,
                uninstallPendingIds = uninstallPendingIds,
                uninstallDialogId = uninstallDialogId,
                // 版本页开着时跟着最新列表 / 注册表刷新，安装完能立刻显示新版本号。
                versionsInfo = state.versionsInfo?.let { info -> pluginById[info.id] ?: info },
                versionsInstalled = state.versionsInfo?.let { info -> installedById[info.id] },
            )
        }
    }

    /**
     * 已安装插件的更新检查：对索引里的插件补齐版本表，挑出比本地新且本机可装的版本。
     *
     * 轻索引（schema 2）没有版本表，按需拉明细分片；结果写回 [updateTargets]，
     * 由 [rebuildItems] 挂到卡片上。断网 / 分片缺失只是不提示更新，不影响其它功能。
     */
    private fun refreshUpdateInfo() {
        val context = appContext ?: return
        viewModelScope.launch {
            val targets = mutableMapOf<String, PluginVersion>()
            PluginStore.installed(context).forEach { installed ->
                val info = allPlugins.firstOrNull { it.id == installed.id } ?: return@forEach
                val detail = resolveDetail(info) ?: return@forEach
                val target = detail.selectVersion() ?: return@forEach
                if (compareVersion(target.version, installed.version) > 0) {
                    targets[installed.id] = target
                }
            }
            updateTargets = targets
            if (loaded) rebuildItems()
        }
    }

    /**
     * 轻索引补版本表：已有版本或没有分片地址时直接回调，否则拉一次分片并写回索引缓存。
     *
     * 成功后重建列表，让 [PluginInfo] 换成带版本表的版本；每个调用方各自拿到结果
     * （同一插件可能同时被详情弹窗与版本页打开，重复一次请求比回调丢失更简单可控）。
     */
    private fun ensureDetail(
        info: PluginInfo,
        onLoaded: (PluginInfo) -> Unit,
        onError: (String) -> Unit = {},
    ) {
        if (info.versions.isNotEmpty() || info.detail.isBlank()) {
            onLoaded(info)
            return
        }
        detailCache[info.id]?.let {
            onLoaded(it)
            return
        }
        val base = registryUrl ?: return
        viewModelScope.launch {
            repository.fetchDetail(base, info.detail).fold(
                onSuccess = { detail ->
                    detailCache[detail.id] = detail
                    allPlugins = allPlugins.map { if (it.id == detail.id) detail else it }
                    rebuildItems()
                    onLoaded(detail)
                },
                onFailure = { error ->
                    onError(error.message ?: error.javaClass.simpleName)
                },
            )
        }
    }

    /** 安装前取带版本表的 [PluginInfo]（轻索引要补一次分片）；失败返回 null。 */
    private suspend fun resolveDetail(info: PluginInfo): PluginInfo? {
        if (info.versions.isNotEmpty() || info.detail.isBlank()) return info
        detailCache[info.id]?.let { return it }
        val base = registryUrl ?: return null
        val detail = repository.fetchDetail(base, info.detail).getOrNull() ?: return null
        detailCache[detail.id] = detail
        allPlugins = allPlugins.map { if (it.id == detail.id) detail else it }
        return detail
    }

    /**
     * 内核报告里的这一项是不是这个已安装插件。
     *
     * - 目录包：内核报的 `path` 是 `<pluginDir>/<注册表 fileName>/bin/lib….so`，按路径前缀认；
     * - 旧形态：`path` 就是 `<pluginDir>/<fileName>`，按路径相等或文件名相等认。
     */
    private fun KernelPluginInfo.matches(
        pluginDirPath: String,
        installed: InstalledPlugin,
    ): Boolean {
        val fileName = installed.fileName
        if (fileName.isBlank()) return false
        val base = "$pluginDirPath/$fileName"
        return path == base || path.startsWith("$base/") || file == fileName
    }

    /** 跳过条目只有路径：末段文件名与已装插件的文件名 / 包目录名一致，就视为同一个插件。 */
    private fun KernelSkippedPlugin.matches(installed: InstalledPlugin): Boolean {
        val fileName = installed.fileName
        if (fileName.isBlank()) return false
        return path.trimEnd('/').substringAfterLast('/') == fileName
    }

    /** 清掉仓库卡片上残留的安装进度（版本页安装不在仓库卡片上展示进度）。 */
    private fun clearRepoInstallProgress(id: String) {
        _uiState.update { state ->
            state.copy(
                repoItems = state.repoItems.map {
                    if (it.info.id == id) it.copy(installProgress = null) else it
                },
            )
        }
    }

    /** 只改某个已安装插件的更新进度，不重建整张列表。 */
    private fun setUpdateProgress(id: String, progress: Int?) {
        _uiState.update { state ->
            state.copy(
                installed = state.installed.map {
                    if (it.installed.id == id) it.copy(updateProgress = progress, updateError = null) else it
                },
            )
        }
    }

    /** 记录一次更新失败；卡片上显示原因，可以进行中的进度一并清掉。 */
    private fun setUpdateError(id: String, message: String) {
        _uiState.update { state ->
            state.copy(
                installed = state.installed.map {
                    if (it.installed.id == id) it.copy(updateProgress = null, updateError = message) else it
                },
            )
        }
    }

    private fun setItemProgress(id: String, progress: Int, error: String?) {
        _uiState.update { state ->
            val onVersionsPage = state.versionsInfo?.id == id
            state.copy(
                repoItems = state.repoItems.map {
                    if (it.info.id == id) it.copy(installProgress = progress, error = error) else it
                },
                versionsProgress = if (onVersionsPage) progress else state.versionsProgress,
                versionsError = if (onVersionsPage) error else state.versionsError,
            )
        }
    }

    private fun setVersionsError(id: String, message: String) {
        _uiState.update { state ->
            if (state.versionsInfo?.id != id) {
                state
            } else {
                state.copy(
                    versionsProgress = null,
                    versionsError = message,
                    versionsInstallingVersion = null,
                )
            }
        }
    }

    private fun clearVersionsProgress(id: String) {
        _uiState.update { state ->
            if (state.versionsInfo?.id != id) {
                state
            } else {
                state.copy(
                    versionsProgress = null,
                    versionsError = null,
                    versionsInstallingVersion = null,
                )
            }
        }
    }

    private fun setItemError(id: String, message: String) {
        _uiState.update { state ->
            val onVersionsPage = state.versionsInfo?.id == id
            state.copy(
                repoItems = state.repoItems.map {
                    if (it.info.id == id) it.copy(installProgress = null, error = message) else it
                },
                versionsProgress = if (onVersionsPage) null else state.versionsProgress,
                versionsError = if (onVersionsPage) message else state.versionsError,
            )
        }
    }
}

/**
 * 详情页默认选的版本：版本表里 ABI 与内核严格一致、未下架且有本平台包的最新一版。
 *
 * 和 [selectVersion] 的区别是 ABI 必须相等——低 ABI 的插件在新内核里同样加载不了，
 * 商店「abi ≤ 宿主即可装」的规则对详情页的版本选择太松。
 */
private fun PluginInfo.selectCompatibleVersion(): PluginVersion? =
    versions.lastOrNull { it.isAbiCompatible() && it.isUsable() && it.assetForDevice() != null }
