package com.mangaflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.data.network.ActiveBrowserLoginHandle
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.ui.components.CompactTopBar
import com.mangaflow.app.ui.theme.MintSuccess

private val LIB_IDS = setOf("mangalib", "ranobelib", "hentailib", "slashlib")

/**
 * One-click automatic browser login screen.
 * Launches an isolated Edge/Chrome popup window directly on the site's login page and automatically
 * captures cookies + Bearer tokens via Chrome DevTools Protocol once sign-in finishes.
 */
@Composable
fun WebLoginScreen(
    sourceId: String,
    repository: MangaRepository,
    onLoginSuccess: () -> Unit = {},
    onBack: () -> Unit
) {
    val source = remember(sourceId) { repository.sourceRegistry.getById(sourceId) }
    val sourceInfo = source?.info
    val loginUrl = sourceInfo?.loginUrl ?: "https://mangalib.me/ru/auth/login"
    val domains = remember(sourceId) { source?.cookieDomains() ?: listOf(loginUrl) }

    var attemptKey by remember { mutableIntStateOf(0) }
    var isRunning by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("Подготовка окна входа...") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeHandle by remember { mutableStateOf<ActiveBrowserLoginHandle?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeHandle?.requestCancel()
        }
    }

    LaunchedEffect(sourceId, attemptKey) {
        val handle = ActiveBrowserLoginHandle()
        activeHandle = handle
        isRunning = true
        errorMsg = null
        statusText = "Открываем окно браузера..."

        val res = repository.browserAuth.runInteractiveLogin(
            sourceId = sourceId,
            loginUrl = loginUrl,
            cookieDomains = domains,
            handle = handle,
            onStatus = { msg -> statusText = msg }
        )

        isRunning = false
        if (res.isSuccess) {
            val capture = res.getOrThrow()
            repository.saveBrowserAuthCapture(sourceId, capture)
            onLoginSuccess()
        } else {
            val err = res.exceptionOrNull()
            if (handle.isCancelRequested()) {
                onBack()
            } else {
                errorMsg = err?.message ?: "Не удалось завершить вход. Попробуйте ещё раз."
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTopBar(
            title = "Вход: ${sourceInfo?.name ?: sourceId}",
            leading = {
                IconButton(
                    onClick = {
                        activeHandle?.requestCancel()
                        onBack()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(20.dp))
                }
            }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Вход на ${sourceInfo?.name ?: sourceId}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = loginUrl,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isRunning) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.4.dp
                                )
                                Text(
                                    text = statusText,
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Text(
                        text = "Войдите в свой аккаунт в открывшемся окне браузера (работают логин/пароль, VK, Google, Telegram и 2FA). Копировать cookies или токены вручную не нужно — приложение само сохранит сессию и закроет окно.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (sourceId in LIB_IDS) {
                        Surface(
                            color = MintSuccess.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Один вход автоматически подключит MangaLib, RanobeLib, HentaiLib и SlashLib, а в Библиотеке сразу заработает импорт ваших закладок.",
                                fontSize = 12.5.sp,
                                color = MintSuccess,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMsg!!,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                    ) {
                        if (isRunning) {
                            OutlinedButton(
                                onClick = {
                                    activeHandle?.requestCancel()
                                    onBack()
                                }
                            ) {
                                Text("Отмена")
                            }
                            Button(
                                onClick = { activeHandle?.requestFinishNow() }
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Я вошёл — завершить")
                            }
                        } else {
                            OutlinedButton(onClick = onBack) {
                                Text("Назад")
                            }
                            Button(
                                onClick = { attemptKey++ }
                            ) {
                                Icon(
                                    imageVector = if (errorMsg != null) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Открыть окно входа снова")
                            }
                        }
                    }
                }
            }
        }
    }
}
