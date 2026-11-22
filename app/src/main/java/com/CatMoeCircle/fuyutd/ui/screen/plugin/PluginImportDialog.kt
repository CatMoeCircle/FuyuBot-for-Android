package com.CatMoeCircle.fuyutd.ui.screen.plugin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.CatMoeCircle.fuyutd.R
import com.CatMoeCircle.fuyutd.ui.LocalUiMode
import com.CatMoeCircle.fuyutd.ui.UiMode
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 本地导入 zip 插件失败时的提示框。
 *
 * 导入与商城安装共用同一套清单校验，失败原因（缺少 plugin.json、id 不合法、ABI 过高…）
 * 原样显示在这里；导入成功不弹窗，列表会自动刷新并就地显示「重启后生效」等提示。
 *
 * [error] 为 null 表示没有要提示的错误，此时不渲染任何内容。
 */
@Composable
fun PluginImportDialog(
    error: String?,
    onDismiss: () -> Unit,
) {
    if (error == null) return
    when (LocalUiMode.current) {
        UiMode.Miuix -> MiuixImportDialog(error = error, onDismiss = onDismiss)
        UiMode.Material -> MaterialImportDialog(error = error, onDismiss = onDismiss)
    }
}

@Composable
private fun MiuixImportDialog(
    error: String,
    onDismiss: () -> Unit,
) {
    WindowDialog(
        show = true,
        title = stringResource(R.string.plugin_import_title),
        onDismissRequest = onDismiss,
        content = {
            Column {
                MiuixText(
                    text = stringResource(R.string.plugin_import_failed, error),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Row {
                    MiuixTextButton(
                        text = stringResource(android.R.string.ok),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}

@Composable
private fun MaterialImportDialog(
    error: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plugin_import_title)) },
        text = { Text(stringResource(R.string.plugin_import_failed, error)) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        },
    )
}
