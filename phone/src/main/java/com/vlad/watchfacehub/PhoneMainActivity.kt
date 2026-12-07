package com.vlad.watchfacehub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

private const val DEFAULT_CATALOG_URL =
    "https://raw.githubusercontent.com/valdes1302/chronoforge-faces/main/catalog.json"

data class WatchFaceVariant(
    val name: String,
    val previewUrl: String
)

data class WatchFaceItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewUrl: String?,
    val apkUrl: String,
    val token: String,
    val variants: List<WatchFaceVariant> = emptyList()
)

class PhoneMainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {

    private var watchReply by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HubScreen(
                    watchReply = watchReply,
                    clearReply = { watchReply = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Wearable.getMessageClient(this).addListener(this)
    }

    override fun onPause() {
        super.onPause()
        Wearable.getMessageClient(this).removeListener(this)
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == "/watchface_status") {
            val payload = String(event.data, Charsets.UTF_8)
            watchReply = if (payload.startsWith("OK:")) {
                "Установлено на часы: ${payload.removePrefix("OK:")}"
            } else {
                "Ошибка на часах: ${payload.removePrefix("ERR:")}"
            }
        }
    }
}

private suspend fun fetchUrlBytes(urlStr: String): ByteArray = withContext(Dispatchers.IO) {
    val conn = URL(urlStr).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 25_000
    conn.instanceFollowRedirects = true
    conn.inputStream.use { it.readBytes() }
}

private suspend fun fetchGithubCatalog(catalogUrl: String): List<WatchFaceItem> = withContext(Dispatchers.IO) {
    val text = String(fetchUrlBytes(catalogUrl), Charsets.UTF_8)
    val arr = JSONArray(text)
    List(arr.length()) { i ->
        val obj = arr.getJSONObject(i)
        val vArr = obj.optJSONArray("variants")
        val variants = if (vArr != null) {
            List(vArr.length()) { j ->
                val v = vArr.getJSONObject(j)
                WatchFaceVariant(
                    name = v.getString("name"),
                    previewUrl = v.getString("previewUrl")
                )
            }
        } else {
            emptyList()
        }
        WatchFaceItem(
            id = obj.getString("id"),
            title = obj.getString("title"),
            subtitle = obj.optString("subtitle", ""),
            previewUrl = obj.optString("previewUrl", null).takeIf { !it.isNullOrBlank() },
            apkUrl = obj.getString("apkUrl"),
            token = obj.getString("token").trim(),
            variants = variants
        )
    }
}

@Composable
private fun rememberRemoteBitmap(url: String?): Bitmap? {
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        if (!url.isNullOrBlank()) {
            bmp = runCatching {
                val bytes = fetchUrlBytes(url)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }
    return bmp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubScreen(
    watchReply: String?,
    clearReply: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("wf_hub_prefs", Context.MODE_PRIVATE) }

    val items = remember { mutableStateListOf<WatchFaceItem>() }
    var githubUrl by remember {
        mutableStateOf(prefs.getString("github_catalog_url", DEFAULT_CATALOG_URL).orEmpty().ifBlank { DEFAULT_CATALOG_URL })
    }
    var watchName by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf("Загрузка каталога...") }
    var isBusy by remember { mutableStateOf(false) }

    var selectedFace by remember { mutableStateOf<WatchFaceItem?>(null) }
    var showGithubDialog by remember { mutableStateOf(false) }
    var draftGithubUrl by remember { mutableStateOf(githubUrl) }

    fun syncFromGithub(urlToLoad: String) {
        scope.launch {
            isBusy = true
            statusBanner = "Обновляю каталог с GitHub..."
            try {
                val remote = fetchGithubCatalog(urlToLoad.trim())
                items.clear()
                items.addAll(remote)
                statusBanner = "Доступно циферблатов: ${remote.size}. Нажми на карточку для предпросмотра."
            } catch (e: Exception) {
                statusBanner = "Ошибка GitHub: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                isBusy = false
            }
        }
    }

    fun pushToWatch(face: WatchFaceItem) {
        scope.launch {
            isBusy = true
            try {
                if (face.token.isBlank()) {
                    isBusy = false
                    statusBanner = "Нет validation token!"
                    return@launch
                }
                statusBanner = "Скачиваю «${face.title}»..."
                val apkBytes = fetchUrlBytes(face.apkUrl)
                statusBanner = "Отправляю «${face.title}» на часы..."
                val res = WatchFaceSender.pushWatchFace(
                    context = context,
                    apkStreamProvider = { ByteArrayInputStream(apkBytes) },
                    validationToken = face.token
                )
                res.onFailure { err ->
                    isBusy = false
                    statusBanner = "Ошибка отправки: ${err.message}"
                }
            } catch (e: Exception) {
                isBusy = false
                statusBanner = "Ошибка загрузки: ${e.message}"
            }
        }
    }

    LaunchedEffect(Unit) {
        watchName = WatchFaceSender.getConnectedWatchName(context)
        syncFromGithub(githubUrl)
    }

    LaunchedEffect(watchReply) {
        if (watchReply != null) {
            statusBanner = watchReply
            isBusy = false
            clearReply()
        }
    }

    if (selectedFace != null) {
        BackHandler { selectedFace = null }
        WatchFacePreviewScreen(
            face = selectedFace!!,
            statusBanner = statusBanner,
            isBusy = isBusy,
            onBack = { selectedFace = null },
            onPush = { pushToWatch(selectedFace!!) }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ChronoForge", fontWeight = FontWeight.Bold)
                        Text(
                            text = watchName?.let { "Подключено: $it" } ?: "Часы не найдены (проверь Bluetooth)",
                            fontSize = 12.sp,
                            color = if (watchName != null) Color(0xFF1FE3C6) else Color(0xFFFF8A65)
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { syncFromGithub(githubUrl) },
                        enabled = !isBusy
                    ) {
                        Text("Обновить", color = Color(0xFF1FE3C6))
                    }
                    TextButton(
                        onClick = {
                            draftGithubUrl = githubUrl
                            showGithubDialog = true
                        },
                        enabled = !isBusy
                    ) {
                        Text("GitHub", color = Color(0xFF90CAF9))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1E24)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                    Text(statusBanner, fontSize = 13.sp, color = Color(0xFFD8E2EC))
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { face ->
                    WatchFaceCard(
                        item = face,
                        enabled = !isBusy,
                        onOpenPreview = { selectedFace = face },
                        onPush = { pushToWatch(face) }
                    )
                }
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Developed by Blacklavilas & Gemini",
                            fontSize = 11.sp,
                            color = Color(0xFF606E7C)
                        )
                    }
                }
            }
        }
    }

    if (showGithubDialog) {
        AlertDialog(
            onDismissRequest = { showGithubDialog = false },
            title = { Text("Ссылка на catalog.json (GitHub)") },
            text = {
                OutlinedTextField(
                    value = draftGithubUrl,
                    onValueChange = { draftGithubUrl = it },
                    maxLines = 4
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = draftGithubUrl.trim().ifBlank { DEFAULT_CATALOG_URL }
                    githubUrl = clean
                    prefs.edit().putString("github_catalog_url", clean).apply()
                    showGithubDialog = false
                    syncFromGithub(clean)
                }) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGithubDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchFacePreviewScreen(
    face: WatchFaceItem,
    statusBanner: String,
    isBusy: Boolean,
    onBack: () -> Unit,
    onPush: () -> Unit
) {
    val allVariants = remember(face) {
        if (face.variants.isNotEmpty()) {
            face.variants
        } else if (!face.previewUrl.isNullOrBlank()) {
            listOf(WatchFaceVariant("Основной", face.previewUrl))
        } else {
            emptyList()
        }
    }
    var selectedIdx by remember(face.id) { mutableIntStateOf(0) }
    val activeVariant = allVariants.getOrNull(selectedIdx)
    val mainBmp = rememberRemoteBitmap(activeVariant?.previewUrl ?: face.previewUrl)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(face.title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("← Назад", color = Color(0xFF1FE3C6))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Большой круглый предпросмотр в корпусе часов
                Box(
                    modifier = Modifier
                        .size(250.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF20252C))
                        .border(4.dp, Color(0xFF4D5866), CircleShape)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (mainBmp != null) {
                        Image(
                            bitmap = mainBmp.asImageBitmap(),
                            contentDescription = face.title,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        CircularProgressIndicator(color = Color(0xFF1FE3C6))
                    }
                }

                if (activeVariant != null) {
                    Text(
                        text = "Тема: ${activeVariant.name}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1FE3C6)
                    )
                }

                if (face.subtitle.isNotBlank()) {
                    Text(
                        text = face.subtitle,
                        fontSize = 13.sp,
                        color = Color(0xFF9AA7B4),
                        textAlign = TextAlign.Center
                    )
                }

                // Горизонтальная лента всех вариантов расцветок
                if (allVariants.size > 1) {
                    Text(
                        text = "Доступные расцветки (${allVariants.size}):",
                        fontSize = 12.sp,
                        color = Color(0xFF7B8896)
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        itemsIndexed(allVariants) { idx, variant ->
                            val thumbBmp = rememberRemoteBitmap(variant.previewUrl)
                            val isSel = idx == selectedIdx
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(74.dp)
                                    .clickable { selectedIdx = idx }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1C2128))
                                        .border(
                                            width = if (isSel) 2.5.dp else 1.dp,
                                            color = if (isSel) Color(0xFF1FE3C6) else Color(0xFF3A434F),
                                            shape = CircleShape
                                        )
                                        .padding(3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (thumbBmp != null) {
                                        Image(
                                            bitmap = thumbBmp.asImageBitmap(),
                                            contentDescription = variant.name,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = variant.name,
                                    fontSize = 10.sp,
                                    color = if (isSel) Color.White else Color(0xFF8C99A6),
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(statusBanner, fontSize = 12.sp, color = Color(0xFFB6C2CE), textAlign = TextAlign.Center)
                Button(
                    onClick = onPush,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E6CCC)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text("Установить на часы", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun WatchFaceCard(
    item: WatchFaceItem,
    enabled: Boolean,
    onOpenPreview: () -> Unit,
    onPush: () -> Unit
) {
    val previewBmp = rememberRemoteBitmap(item.previewUrl)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF151920)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPreview() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF222831))
                    .border(1.5.dp, Color(0xFF3E4856), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = item.title,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    Text("WFF", color = Color(0xFF1FE3C6), fontWeight = FontWeight.Bold)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(3.dp))
                Text(item.subtitle, fontSize = 12.sp, color = Color(0xFF9AA7B4))
                if (item.variants.size > 1) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${item.variants.size} вариантов • Нажми для просмотра",
                        fontSize = 11.sp,
                        color = Color(0xFF1FE3C6)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenPreview,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Обзор", color = Color(0xFFD8E2EC), fontSize = 12.sp)
                    }
                    Button(
                        onClick = onPush,
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E6CCC)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("На часы", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
