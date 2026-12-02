package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.CatMoeCircle.fuyutd.R
import com.CatMoeCircle.fuyutd.data.kernel.KernelPluginState
import com.CatMoeCircle.fuyutd.data.plugin.PluginVersion
import com.CatMoeCircle.fuyutd.data.plugin.assetForDevice
import com.CatMoeCircle.fuyutd.data.plugin.isAbiCompatible
import com.CatMoeCircle.fuyutd.data.plugin.isUsable
import com.CatMoeCircle.fuyutd.data.plugin.platformDisplayName
import com.CatMoeCircle.fuyutd.ui.LocalUiMode
import com.CatMoeCircle.fuyutd.ui.UiMode
import com.CatMoeCircle.fuyutd.ui.navigation3.LocalNavigator
import com.CatMoeCircle.fuyutd.ui.viewmodel.LocalPluginViewModel

/** 详情页三个标签的下标，与 Miuix / Material 实现里的标签顺序一致。 */
internal const val PLUGIN_DETAIL_TAB_README = 0
internal const val PLUGIN_DETAIL_TAB_VERSION = 1
internal const val PLUGIN_DETAIL_TAB_RUNTIME = 2

/** 详情页里一行「标签 + 值」；[emphasized] 用错误色显示失败原因这类信息。 */
internal data class PluginDetailRow(
    val label: String,
    val value: String,
    val emphasized: Boolean = false,
)

/**
 * 插件详情页：自述文件 / 版本信息 / 运行信息。
 *
 * 三种插件共用这一个页面：注册表里的已装插件、内核在加载阶段跳过的候选、
 * 内核已加载但本机注册表里没有的插件。失败 / 跳过的插件点进来先看「运行信息」，
 * 正常的插件先看「自述文件」。
 *
 * [key] 是插件页卡片的路由参数，数据从 [com.CatMoeCircle.fuyutd.ui.viewmodel.PluginViewModel]
 * 的当前状态里按它回查。
 */
@Composable
fun PluginDetailScreen(
    key: String,
    isRunning: Boolean,
) {
    val context = LocalContext.current
    val viewModel = LocalPluginViewModel.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current

    LaunchedEffect(key) {
        viewModel.bind(context, kernelRunning = isRunning)
        viewModel.openPluginDetail(key)
    }
    LaunchedEffect(isRunning) {
        viewModel.setKernelRunning(isRunning)
    }
    // 离开详情页时把详情数据收起，回到列表再点别的插件不会闪上一张卡的内容。
    DisposableEffect(key) {
        onDispose { viewModel.closePluginDetail() }
    }

    val detail = uiState.pluginDetail?.takeIf { it.key == key }
    val onBack = { navigator.pop() }
    // 商城模式与插件页共用一个页面：只是没有「运行信息」，版本信息页底部多「安装 / 卸载」。
    val repoMode = key.startsWith(PLUGIN_DETAIL_KEY_REPO)
    val onInstall = {
        viewModel.installFromDetail(key)
        navigator.pop()
    }
    val onUninstall = {
        viewModel.uninstallFromDetail(key)
        navigator.pop()
    }
    // 商城模式的版本选择器：改选后版本信息与安装按钮都跟着换。
    val onSelectVersion: (String) -> Unit = { version ->
        viewModel.selectDetailVersion(key, version)
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> PluginDetailMiuix(
            detail = detail,
            repoMode = repoMode,
            onBack = onBack,
            onInstall = onInstall,
            onUninstall = onUninstall,
            onSelectVersion = onSelectVersion,
        )

        UiMode.Material -> PluginDetailMaterial(
            detail = detail,
            repoMode = repoMode,
            onBack = onBack,
            onInstall = onInstall,
            onUninstall = onUninstall,
            onSelectVersion = onSelectVersion,
        )
    }
}

/** 失败 / 跳过优先定位到运行信息；正常插件优先展示自述文件。 */
internal fun initialDetailTab(kind: PluginCardKind?): Int = when (kind) {
    PluginCardKind.FAILED, PluginCardKind.SKIPPED -> PLUGIN_DETAIL_TAB_RUNTIME
    else -> PLUGIN_DETAIL_TAB_README
}

/** 内核状态对应的中文文案。 */
@Composable
internal fun kernelStateText(state: KernelPluginState): String = stringResource(
    when (state) {
        KernelPluginState.ACTIVE -> R.string.plugin_kernel_state_active
        KernelPluginState.PENDING -> R.string.plugin_kernel_state_pending
        KernelPluginState.ACTIVATING -> R.string.plugin_kernel_state_activating
        KernelPluginState.FAILED -> R.string.plugin_kernel_state_failed
        KernelPluginState.UNKNOWN -> R.string.plugin_kernel_state_unknown
    }
)

/**
 * 版本选择抽屉里的一行：版本本身 + 能不能选 + 是否已装 / 是否推荐。
 *
 * [selectable] = ABI 与内核严格一致 + 未下架 + 有本平台包（比 [isUsable] 更严：
 * 插件 ABI 和内核是硬匹配，低 ABI 的版本同样加载不了）。不可选的版本在版本号后挂「不兼容当前版本」。
 */
internal data class PluginVersionChoice(
    val version: PluginVersion,
    val selectable: Boolean,
    val installed: Boolean,
    val recommended: Boolean,
)

/** 把版本表转成选择抽屉要的行（新 → 旧）。 */
@Composable
internal fun pluginVersionChoices(detail: PluginDetailState): List<PluginVersionChoice> =
    detail.info?.versions.orEmpty().asReversed().map { version ->
        PluginVersionChoice(
            version = version,
            selectable = version.isAbiCompatible() &&
                version.isUsable() &&
                version.assetForDevice() != null,
            installed = version.version == detail.installed?.version,
            recommended = version.version == detail.recommendedVersion,
        )
    }

/** 「版本信息」标签的行：注册信息 + 商城索引里的补充信息，没有的字段显示占位。 */
@Composable
internal fun pluginVersionRows(detail: PluginDetailState): List<PluginDetailRow> {
    val empty = stringResource(R.string.plugin_detail_value_empty)
    fun listText(values: List<String>): String =
        values.filter { it.isNotBlank() }.joinToString("、").ifBlank { empty }

    return buildList {
        add(PluginDetailRow(stringResource(R.string.plugin_detail_name), detail.name.ifBlank { empty }))
        add(PluginDetailRow(stringResource(R.string.plugin_detail_id), detail.id.ifBlank { empty }))
        if (detail.repoMode) {
            // 商城页：「选中的版本」由信息卡里的版本行显示（默认推荐版，可在三点列表里换），
            // 这里只列这个版本的细节，避免同一个版本号在页面上出现两次。
            // 没有与内核 ABI 一致的版本时退回商城最新版，至少把它的 ABI 写清楚。
            val version = detail.repoVersion
                ?: detail.info?.versions?.firstOrNull { it.version == detail.info.latest }
            if (version != null) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_version_abi),
                        version.abi.toString(),
                    ),
                )
                version.assetForDevice()?.let { (platform, asset) ->
                    add(
                        PluginDetailRow(
                            stringResource(R.string.plugin_detail_version_asset),
                            "${platformDisplayName(platform)} · ${formatPluginSize(asset.size)}",
                        ),
                    )
                }
                if (version.depends.isNotEmpty()) {
                    add(
                        PluginDetailRow(
                            stringResource(R.string.plugin_detail_depends),
                            listText(version.depends),
                        ),
                    )
                }
            }
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_installed_version),
                    detail.installed?.version?.ifBlank { empty }
                        ?: stringResource(R.string.plugin_detail_not_installed),
                ),
            )
        } else {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_local_version),
                    detail.version.ifBlank { detail.info?.latest.orEmpty() }.ifBlank { empty },
                ),
            )
            detail.info?.latest?.takeIf { it.isNotBlank() }?.let { latest ->
                add(PluginDetailRow(stringResource(R.string.plugin_detail_latest_version), latest))
            }
        }
        detail.installed?.let { installed ->
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_enabled),
                    stringResource(
                        if (installed.enabled) {
                            R.string.plugin_detail_enabled_on
                        } else {
                            R.string.plugin_detail_enabled_off
                        }
                    ),
                ),
            )
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_install_file),
                    installed.fileName.ifBlank { empty },
                ),
            )
        }
        detail.info?.abis?.takeIf { it.isNotEmpty() }?.let { abis ->
            add(PluginDetailRow(stringResource(R.string.plugin_detail_abi), abis.joinToString(", ")))
        }
        detail.info?.supportedPlatforms?.takeIf { it.isNotEmpty() }?.let { platforms ->
            add(PluginDetailRow(stringResource(R.string.plugin_detail_platforms), listText(platforms)))
        }
        if (!detail.repoMode) {
            // 商城的版本表已经单独列出依赖了，这边只补本地注册表声明的依赖，避免重复。
            val depends = detail.installed?.depends.orEmpty() + detail.info?.versions
                ?.flatMap { it.depends }.orEmpty()
            if (depends.isNotEmpty()) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_depends),
                        listText(depends.distinct()),
                    ),
                )
            }
        }
        val optionalDepends = detail.installed?.optionalDepends.orEmpty()
        if (optionalDepends.isNotEmpty()) {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_optional_depends),
                    listText(optionalDepends),
                ),
            )
        }
        detail.installed?.provides?.takeIf { it.isNotEmpty() }?.let { provides ->
            add(PluginDetailRow(stringResource(R.string.plugin_detail_provides), listText(provides)))
        }
        detail.info?.license?.takeIf { it.isNotBlank() }?.let { license ->
            add(PluginDetailRow(stringResource(R.string.plugin_detail_license), license))
        }
        detail.info?.homepage?.takeIf { it.isNotBlank() }?.let { homepage ->
            add(PluginDetailRow(stringResource(R.string.plugin_detail_homepage), homepage))
        }
    }
}

/** 「运行信息」标签的行：内核报告里关于这个插件的一切，失败 / 跳过的原因都在这里。 */
@Composable
internal fun pluginRuntimeRows(detail: PluginDetailState): List<PluginDetailRow> {
    val empty = stringResource(R.string.plugin_detail_value_empty)
    fun listText(values: List<String>): String =
        values.filter { it.isNotBlank() }.joinToString("、").ifBlank { empty }

    return buildList {
        val skipped = detail.skipped
        if (skipped != null) {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_runtime_state),
                    stringResource(R.string.plugin_kernel_state_skipped),
                ),
            )
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_skip_reason),
                    skipped.reason.ifBlank { empty },
                    emphasized = true,
                ),
            )
            add(PluginDetailRow(stringResource(R.string.plugin_detail_runtime_path), skipped.path))
            return@buildList
        }

        val kernel = detail.kernel
        if (kernel == null) {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_runtime_state),
                    stringResource(R.string.plugin_detail_kernel_no_entry),
                ),
            )
        } else {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_runtime_state),
                    kernelStateText(kernel.state),
                    emphasized = kernel.state == KernelPluginState.FAILED,
                ),
            )
            if (kernel.reason.isNotBlank()) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_runtime_reason),
                        kernel.reason,
                        emphasized = true,
                    ),
                )
            }
            if (kernel.missing.isNotEmpty()) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_runtime_missing),
                        listText(kernel.missing),
                    ),
                )
            }
            if (kernel.inject.isNotEmpty()) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_runtime_inject),
                        listText(kernel.inject),
                    ),
                )
            }
            if (kernel.softInject.isNotEmpty()) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_runtime_soft_inject),
                        listText(kernel.softInject),
                    ),
                )
            }
            add(PluginDetailRow(stringResource(R.string.plugin_detail_runtime_file), kernel.file))
            add(PluginDetailRow(stringResource(R.string.plugin_detail_runtime_path), kernel.path))
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_runtime_abi),
                    kernel.abiVersion.toString(),
                ),
            )
        }
        detail.installed?.let { installed ->
            if (installed.pendingUninstall || installed.pendingRestart) {
                add(
                    PluginDetailRow(
                        stringResource(R.string.plugin_detail_runtime_pending),
                        stringResource(
                            if (installed.pendingUninstall) {
                                R.string.plugin_pending_uninstall
                            } else {
                                R.string.plugin_restart_needed
                            }
                        ),
                        emphasized = installed.pendingUninstall,
                    ),
                )
            }
        }
        if (detail.missingDepends.isNotEmpty()) {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_missing_depends),
                    listText(detail.missingDepends),
                    emphasized = true,
                ),
            )
        }
        if (detail.missingOptionalDepends.isNotEmpty()) {
            add(
                PluginDetailRow(
                    stringResource(R.string.plugin_detail_missing_optional_depends),
                    listText(detail.missingOptionalDepends),
                ),
            )
        }
    }
}

