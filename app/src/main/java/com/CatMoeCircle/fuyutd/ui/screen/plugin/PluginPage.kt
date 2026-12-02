package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.CatMoeCircle.fuyutd.ui.LocalUiMode
import com.CatMoeCircle.fuyutd.ui.UiMode
import com.CatMoeCircle.fuyutd.ui.navigation3.LocalNavigator
import com.CatMoeCircle.fuyutd.ui.navigation3.Route
import com.CatMoeCircle.fuyutd.ui.viewmodel.LocalPluginViewModel

/**
 * 插件页：本地已安装插件（带启用开关 / 卸载 / 重启）。
 *
 * [isRunning] 表示内核是否在运行，决定增删 / 启停后是否需要「重启生效」标记；
 * [onRebootKernel] 由外部（HomeViewModel）提供，点击顶部「重启内核」时调用。
 * 顶栏左侧的下载图标跳转到独立的「插件仓库」页（[PluginRepoScreen]）。
 */
@Composable
fun PluginPage(
    isRunning: Boolean,
    bottomInnerPadding: Dp,
    onRebootKernel: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel = LocalPluginViewModel.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current

    LaunchedEffect(Unit) {
        viewModel.bind(context, isRunning)
    }
    LaunchedEffect(isRunning) {
        viewModel.setKernelRunning(isRunning)
    }

    // 右下角「＋」：只负责让用户选文件，校验与解压交给安装器（与商城安装同一套）。
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importFrom(context, uri)
    }

    val actions = PluginScreenActions(
        onQueryChange = viewModel::setQuery,
        onRefresh = viewModel::reload,
        onReboot = onRebootKernel,
        onOpenRepo = { navigator.push(Route.PluginRepo) },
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
        // 插件页不展示商城卡片，商城详情由仓库页自己的卡片跳转。
        onOpenDetail = {},
        onDismissInstallDependency = viewModel::dismissInstallDependencyDialog,
        onInstallOnlyTarget = viewModel::installOnlyTarget,
        onInstallWithDependencies = viewModel::installWithDependencies,
        onDismissUninstallDependency = viewModel::dismissUninstallDependencyDialog,
        onConfirmUninstallDependency = viewModel::confirmUninstallDependency,
        onImportZip = {
            // 只让选择器列出 zip：OpenDocument 把这里填进 EXTRA_MIME_TYPES，选择器据此过滤。
            // 个别文件管理器会忽略该过滤、把全部文件都列出来，那就由安装器的清单校验兜底。
            importLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                ),
            )
        },
    )

    // 点卡片进详情页：正常插件看自述文件，失败 / 跳过的直接定位到运行信息。
    val onOpenDetail: (String) -> Unit = { key -> navigator.push(Route.PluginDetail(key)) }

    when (LocalUiMode.current) {
        UiMode.Miuix -> PluginPageMiuix(uiState, actions, bottomInnerPadding, onOpenDetail)
        UiMode.Material -> PluginPageMaterial(uiState, actions, bottomInnerPadding, onOpenDetail)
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

    // 内核运行中卸载被依赖的插件：先提示依赖方，确认后再走「待卸载」。
    PluginUninstallDependencyDialog(
        state = uiState.uninstallDependencyDialog,
        onDismiss = viewModel::dismissUninstallDependencyDialog,
        onConfirm = viewModel::confirmUninstallDependency,
    )

    // 本地导入失败：清单缺失 / id 不合法 / ABI 过高这类原因直接显示在弹窗里。
    PluginImportDialog(
        error = uiState.importError,
        onDismiss = viewModel::dismissImportError,
    )
}
