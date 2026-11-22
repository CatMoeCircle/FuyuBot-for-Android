package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.CatMoeCircle.fuyutd.ui.LocalUiMode
import com.CatMoeCircle.fuyutd.ui.UiMode
import com.CatMoeCircle.fuyutd.ui.navigation3.LocalNavigator
import com.CatMoeCircle.fuyutd.ui.navigation3.Route
import com.CatMoeCircle.fuyutd.ui.viewmodel.LocalPluginViewModel
import com.CatMoeCircle.fuyutd.ui.viewmodel.PluginViewModel

/**
 * 插件仓库页：商城插件（点击展开详情 + 安装），由插件页顶栏的下载图标进入。
 *
 * 与 [PluginPage] 共用 MainActivity 下发的同一个 [PluginViewModel]，
 * 因此已安装状态与安装进度保持一致。
 */
@Composable
fun PluginRepoScreen(
    isRunning: Boolean,
) {
    val context = LocalContext.current
    val viewModel = LocalPluginViewModel.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current

    LaunchedEffect(Unit) {
        viewModel.bind(context, kernelRunning = isRunning)
    }
    LaunchedEffect(isRunning) {
        viewModel.setKernelRunning(isRunning)
    }

    val actions = PluginScreenActions(
        onQueryChange = viewModel::setQuery,
        onRefresh = viewModel::reload,
        onReboot = {},
        onOpenRepo = {},
        onToggleEnabled = viewModel::setEnabled,
        onUninstall = viewModel::uninstall,
        onRequestConfirmUninstall = viewModel::requestUninstallConfirm,
        onRestoreUninstall = viewModel::restoreUninstall,
        onUndoUninstall = viewModel::undoUninstall,
        onUpdate = viewModel::update,
        onToggleExpanded = viewModel::toggleExpanded,
        onInstall = viewModel::install,
        onToggleRepoOnlySupported = viewModel::toggleRepoOnlySupported,
        onToggleRepoSortByName = viewModel::toggleRepoSortByName,
        onOpenDetail = viewModel::openDetail,
        onDismissDetail = viewModel::dismissDetail,
        onDismissInstallDependency = viewModel::dismissInstallDependencyDialog,
        onInstallOnlyTarget = viewModel::installOnlyTarget,
        onInstallWithDependencies = viewModel::installWithDependencies,
        onDismissUninstallDependency = viewModel::dismissUninstallDependencyDialog,
        onConfirmUninstallDependency = viewModel::confirmUninstallDependency,
    )
    val onBack = { navigator.pop() }
    val onOpenVersions: (RepoPluginItem) -> Unit = { item ->
        // 版本页自己会按需拉分片。
        navigator.push(Route.PluginVersions(item.info.id))
    }

    when (LocalUiMode.current) {
        UiMode.Miuix -> PluginRepoScreenMiuix(uiState, actions, onBack, onOpenVersions)
        UiMode.Material -> PluginRepoScreenMaterial(uiState, actions, onBack, onOpenVersions)
    }

    val detailItem = uiState.detailItem
    if (detailItem != null) {
        PluginRepoDetailDialog(
            item = detailItem,
            markdown = uiState.detailMarkdown,
            markdownBaseUrl = uiState.detailMarkdownBaseUrl,
            installed = detailItem.installed,
            onDismiss = actions.onDismissDetail,
            onInstall = {
                actions.onInstall(detailItem)
                actions.onDismissDetail()
            },
            onUninstall = {
                detailItem.installed?.let { plugin ->
                    actions.onUninstall(plugin)
                    // 停止时没有卡片可点「确认卸载」，直接接着弹确认窗（等价于划掉后再确认）。
                    if (!isRunning) viewModel.requestUninstallConfirm(plugin.id)
                }
                actions.onDismissDetail()
            },
        )
    }

    // 内核停止时删除不可恢复：先划掉，再点「确认卸载」弹窗确认；运行中删除走「待卸载 + 撤销」。
    val uninstallTarget = uiState.uninstallDialogId?.let { id ->
        uiState.installed.firstOrNull { it.installed.id == id }?.installed
    }
    PluginUninstallDialog(
        pending = uninstallTarget,
        visible = uninstallTarget != null,
        dependents = uiState.uninstallDialogDependents,
        onDismiss = viewModel::dismissUninstallDialog,
        onConfirm = viewModel::confirmUninstall,
    )

    // 安装依赖确认：列出依赖插件，可选「只装当前」或「一键安装」。
    PluginInstallDependencyDialog(
        state = uiState.installDependencyDialog,
        onDismiss = actions.onDismissInstallDependency,
        onInstallOnly = actions.onInstallOnlyTarget,
        onInstallAll = actions.onInstallWithDependencies,
    )

    // 内核运行中卸载被依赖的插件：先提示依赖方，确认后再走「待卸载」。
    PluginUninstallDependencyDialog(
        state = uiState.uninstallDependencyDialog,
        onDismiss = actions.onDismissUninstallDependency,
        onConfirm = actions.onConfirmUninstallDependency,
    )
}
