package com.mangaflow.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.data.update.AppUpdateManager
import com.mangaflow.app.data.update.UpdateUiState
import kotlinx.coroutines.launch

@Composable
fun AppUpdateDialogHost(
    updateManager: AppUpdateManager
) {
    val state by updateManager.state.collectAsState()
    val scope = rememberCoroutineScope()

    when (val s = state) {
        UpdateUiState.Idle, UpdateUiState.Checking -> Unit

        is UpdateUiState.UpToDate -> {
            AlertDialog(
                onDismissRequest = { updateManager.dismissDialog() },
                title = { Text("У вас последняя версия") },
                text = {
                    Text("Установлена актуальная версия KomaDrift PC v${s.currentVersion}.")
                },
                confirmButton = {
                    TextButton(onClick = { updateManager.dismissDialog() }) {
                        Text("ОК")
                    }
                }
            )
        }

        is UpdateUiState.Available -> {
            val rel = s.release
            val sizeText = if (rel.sizeBytes > 0L) {
                " • %.1f МБ".format(rel.sizeBytes / (1024.0 * 1024.0))
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = { updateManager.dismissDialog() },
                title = { Text("Доступно обновление ${rel.tagName}") },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "Текущая: v${BuildConfig.VERSION_NAME} → Новая: v${rel.versionName}$sizeText",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (rel.fileName.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Файл: ${rel.fileName}",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = rel.changelog,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (rel.htmlUrl.isNotBlank()) {
                            OutlinedButton(onClick = { updateManager.openReleasePage(rel.htmlUrl) }) {
                                Text("GitHub")
                            }
                        }
                        Button(onClick = { scope.launch { updateManager.downloadUpdate(rel) } }) {
                            Text("Скачать и установить")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updateManager.dismissDialog() }) {
                        Text("Позже")
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            val dlMb = s.downloadedBytes / (1024.0 * 1024.0)
            val totalMb = s.totalBytes / (1024.0 * 1024.0)
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Загрузка ${s.release.tagName}") },
                text = {
                    Column {
                        if (s.totalBytes > 0L) {
                            Text(
                                text = "%.1f / %.1f МБ (%d%%)".format(dlMb, totalMb, (s.progress * 100).toInt()),
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { s.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text("Скачивание установщика ${s.release.fileName}...", fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            val isZip = s.installerFile.name.endsWith(".zip", ignoreCase = true)
            val canAutoPortable = isZip && updateManager.canAutoApplyPortableZip()
            AlertDialog(
                onDismissRequest = { updateManager.dismissDialog() },
                title = { Text("Обновление скачано") },
                text = {
                    Text(
                        text = when {
                            canAutoPortable -> "Портативный архив ${s.installerFile.name} скачан. Нажмите «Обновить сейчас» — приложение закроется, автоматически заменит файлы новой версией и перезапустится."
                            isZip -> "Архив ${s.installerFile.name} скачан. Нажмите «Открыть папку», чтобы распаковать новую портативную версию."
                            else -> "Установщик ${s.installerFile.name} готов к запуску. Приложение закроется и запустит мастер обновления Windows."
                        },
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(onClick = { updateManager.launchInstallerAndExit(s.installerFile) }) {
                        Text(
                            when {
                                canAutoPortable -> "Обновить сейчас"
                                isZip -> "Открыть папку"
                                else -> "Установить сейчас"
                            }
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { updateManager.dismissDialog() }) {
                        Text("Позже")
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = { updateManager.dismissDialog() },
                title = { Text("Обновление") },
                text = { Text(s.message, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = { updateManager.dismissDialog() }) {
                        Text("Закрыть")
                    }
                }
            )
        }
    }
}
