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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.data.repository.MangaRepository
import com.mangaflow.app.ui.components.CompactTopBar
import java.awt.Desktop
import java.net.URI

/**
 * Desktop Browser & Session Import login screen.
 * Opens the site's login page in the user's real browser (passing 2FA / OAuth / Cloudflare natively)
 * and lets the user import Cookies and/or Bearer Token into KomaDrift PC's persistent CookieJar.
 */
@Composable
fun WebLoginScreen(
    sourceId: String,
    repository: MangaRepository,
    onBack: () -> Unit
) {
    val source = remember(sourceId) { repository.sourceRegistry.getById(sourceId) }
    val sourceInfo = source?.info
    val loginUrl = sourceInfo?.loginUrl ?: "https://mangalib.me"

    var cookiesText by remember { mutableStateOf("") }
    var tokenText by remember { mutableStateOf("") }
    var accountLabel by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun openInBrowser() {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(loginUrl))
            }
        } catch (e: Exception) {
            errorMsg = "Не удалось открыть браузер: ${e.message}"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactTopBar(
            title = "Вход через браузер: ${sourceInfo?.name ?: sourceId}",
            leading = {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(20.dp))
                }
            }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Шаг 1. Войдите на сайте в обычном браузере",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Откройте страницу входа в Chrome / Edge / Firefox, пройдите авторизацию (включая 2FA, VK/Google или Cloudflare). Ссылка: $loginUrl",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { openInBrowser() }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Открыть ${sourceInfo?.name ?: sourceId} в браузере")
                        }
                    }
                }

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Шаг 2. Импортируйте Cookies или Bearer-токен",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Откройте DevTools (F12) → вкладка Network → выберите любой запрос к сайту → скопируйте значение заголовка Cookie (или Authorization: Bearer ...) и вставьте ниже:",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = cookiesText,
                            onValueChange = {
                                cookiesText = it
                                errorMsg = null
                            },
                            label = { Text("Заголовок Cookie (name1=value1; name2=value2)") },
                            leadingIcon = { Icon(Icons.Rounded.Cookie, contentDescription = null) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (sourceInfo?.supportsTokenAuth == true || sourceId in setOf("mangalib", "hentailib", "slashlib", "ranobelib", "remanga", "mangadex")) {
                            OutlinedTextField(
                                value = tokenText,
                                onValueChange = {
                                    tokenText = it
                                    errorMsg = null
                                },
                                label = { Text("Bearer Token (необязательно, если есть в localStorage/Authorization)") },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = accountLabel,
                            onValueChange = { accountLabel = it },
                            label = { Text("Имя аккаунта для отображения (необязательно)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (!errorMsg.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMsg!!,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Button(
                                onClick = {
                                    val cleanToken = tokenText.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
                                    val imported = repository.importCookiesLogin(
                                        sourceId = sourceId,
                                        rawCookieHeader = cookiesText,
                                        bearerToken = cleanToken,
                                        label = accountLabel.trim()
                                    )
                                    if (imported == 0 && cleanToken.isBlank()) {
                                        errorMsg = "Вставьте строку Cookies (формат key=value; ...) или Bearer-токен."
                                    } else {
                                        onBack()
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Сохранить сессию")
                            }
                        }
                    }
                }
            }
        }
    }
}
