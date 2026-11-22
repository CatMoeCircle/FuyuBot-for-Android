package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.CatMoeCircle.fuyutd.R
import com.CatMoeCircle.fuyutd.ui.LocalUiMode
import com.CatMoeCircle.fuyutd.ui.UiMode
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 安装依赖确认框：列出目标版本依赖的插件，让用户选「只装当前」还是「一键安装」。
 *
 * 依赖名在商城里找不到（或商城离线）时只列出来并提示，不提供「一键安装」。
 */
@Composable
fun PluginInstallDependencyDialog(
    state: InstallDependencyDialogState?,
    onDismiss: () -> Unit,
    onInstallOnly: () -> Unit,
    onInstallAll: () -> Unit,
) {
    if (state == null) return
    when (LocalUiMode.current) {
        UiMode.Miuix -> MiuixInstallDependencyDialog(state, onDismiss, onInstallOnly, onInstallAll)
        UiMode.Material -> MaterialInstallDependencyDialog(state, onDismiss, onInstallOnly, onInstallAll)
    }
}

/**
 * 内核运行中卸载「被别的插件依赖」的插件时的提示框。
 *
 * 只提示并列出依赖方，确认后仍走「待卸载 + 撤销」流程；不提供「连依赖一起卸载」。
 */
@Composable
fun PluginUninstallDependencyDialog(
    state: UninstallDependencyDialogState?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (state == null) return
    when (LocalUiMode.current) {
        UiMode.Miuix -> MiuixUninstallDependencyDialog(state, onDismiss, onConfirm)
        UiMode.Material -> MaterialUninstallDependencyDialog(state, onDismiss, onConfirm)
    }
}

@Composable
private fun MiuixInstallDependencyDialog(
    state: InstallDependencyDialogState,
    onDismiss: () -> Unit,
    onInstallOnly: () -> Unit,
    onInstallAll: () -> Unit,
) {
    WindowDialog(
        show = true,
        title = stringResource(R.string.plugin_dependency_install_title),
        onDismissRequest = onDismiss,
        content = {
            Column {
                MiuixText(
                    text = stringResource(
                        R.string.plugin_dependency_target,
                        state.target.info.name,
                        state.version.version,
                    ),
                    fontSize = 14.sp,
                )
                MiuixText(
                    text = stringResource(R.string.plugin_dependency_install_message),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Column(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.dependencies.forEach { dependency ->
                        DependencyRowMiuix(
                            name = dependency.info.name.ifBlank { dependency.info.id },
                            version = dependency.version.version,
                        )
                    }
                    if (state.unresolved.isNotEmpty()) {
                        MiuixText(
                            text = stringResource(
                                R.string.plugin_dependency_unresolved,
                                state.unresolved.joinToString("、"),
                            ),
                            fontSize = 12.sp,
                            color = colorScheme.error,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        MiuixText(
                            text = stringResource(R.string.plugin_dependency_unresolved_hint),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (state.dependencies.isNotEmpty()) {
                    MiuixText(
                        text = stringResource(
                            R.string.plugin_dependency_install_hint,
                            state.target.info.name,
                        ),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                // 主操作独占一行，两个次要操作放下一行：三个按钮挤一行在窄屏上会明显拥挤。
                val canInstallAll = state.dependencies.isNotEmpty()
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    MiuixButton(
                        onClick = onInstallAll,
                        enabled = canInstallAll,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        MiuixText(
                            text = stringResource(R.string.plugin_dependency_install_all),
                            fontSize = 15.sp,
                            color = if (canInstallAll) {
                                colorScheme.onPrimary
                            } else {
                                colorScheme.disabledOnPrimaryButton
                            },
                        )
                    }
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        MiuixTextButton(
                            text = stringResource(R.string.plugin_dependency_install_only),
                            onClick = onInstallOnly,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        MiuixTextButton(
                            text = stringResource(android.R.string.cancel),
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun DependencyRowMiuix(name: String, version: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiuixText(
            text = name,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        MiuixText(
            text = version,
            fontSize = 12.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun MaterialInstallDependencyDialog(
    state: InstallDependencyDialogState,
    onDismiss: () -> Unit,
    onInstallOnly: () -> Unit,
    onInstallAll: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plugin_dependency_install_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(
                        R.string.plugin_dependency_target,
                        state.target.info.name,
                        state.version.version,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.plugin_dependency_install_message),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Column(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.dependencies.forEach { dependency ->
                        DependencyRowMaterial(
                            name = dependency.info.name.ifBlank { dependency.info.id },
                            version = dependency.version.version,
                        )
                    }
                    if (state.unresolved.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.plugin_dependency_unresolved,
                                state.unresolved.joinToString("、"),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            text = stringResource(R.string.plugin_dependency_unresolved_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (state.dependencies.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.plugin_dependency_install_hint,
                            state.target.info.name,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onInstallAll,
                enabled = state.dependencies.isNotEmpty(),
            ) {
                Text(stringResource(R.string.plugin_dependency_install_all))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onInstallOnly) {
                    Text(stringResource(R.string.plugin_dependency_install_only))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

@Composable
private fun DependencyRowMaterial(name: String, version: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = version,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MiuixUninstallDependencyDialog(
    state: UninstallDependencyDialogState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    WindowDialog(
        show = true,
        title = stringResource(R.string.plugin_dependency_uninstall_title),
        onDismissRequest = onDismiss,
        content = {
            Column {
                MiuixText(
                    text = stringResource(
                        R.string.plugin_dependency_uninstall_message,
                        state.displayName,
                    ),
                    fontSize = 14.sp,
                )
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.dependents.forEach { dependent ->
                        DependentRowMiuix(dependent)
                    }
                }
                MiuixText(
                    text = stringResource(R.string.plugin_dependency_uninstall_hint),
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(modifier = Modifier.padding(top = 16.dp)) {
                    MiuixTextButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(20.dp))
                    MiuixTextButton(
                        text = stringResource(R.string.plugin_dependency_uninstall_anyway),
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}

@Composable
private fun DependentRowMiuix(dependent: DependentItem) {
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiuixText(
                text = dependent.name,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            MiuixText(
                text = stringResource(
                    if (dependent.hard) {
                        R.string.plugin_dependency_hard
                    } else {
                        R.string.plugin_dependency_soft
                    },
                ),
                fontSize = 12.sp,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        MiuixText(
            text = stringResource(
                R.string.plugin_dependency_via,
                dependent.via.joinToString("、"),
            ),
            fontSize = 12.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun MaterialUninstallDependencyDialog(
    state: UninstallDependencyDialogState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plugin_dependency_uninstall_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(
                        R.string.plugin_dependency_uninstall_message,
                        state.displayName,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.dependents.forEach { dependent ->
                        DependentRowMaterial(dependent)
                    }
                }
                Text(
                    text = stringResource(R.string.plugin_dependency_uninstall_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.plugin_dependency_uninstall_anyway),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun DependentRowMaterial(dependent: DependentItem) {
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = dependent.name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (dependent.hard) {
                        R.string.plugin_dependency_hard
                    } else {
                        R.string.plugin_dependency_soft
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(
                R.string.plugin_dependency_via,
                dependent.via.joinToString("、"),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
