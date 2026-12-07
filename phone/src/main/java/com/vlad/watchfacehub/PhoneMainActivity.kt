package com.vlad.watchfacehub

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

data class WatchFaceItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewAsset: String? = null,
    val previewUrl: String? = null,
    val apkAsset: String? = null,
    val apkUrl: String? = null,
    val tokenAsset: String? = null,
    val externalApkUri: Uri? = null,
    val inlineToken: String? = null
)

class PhoneMainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {

    private var watchReply by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bundled = loadCatalogFromAssets()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                HubScreen(
                    initialItems = bundled,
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

    private fun loadCatalogFromAssets(): List<WatchFaceItem> {
        return try {
            val json = assets.open("watchfaces/catalog.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                WatchFaceItem(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    subtitle = obj.getString("subtitle"),
                    previewAsset = obj.optString("previewAsset", null),
                    apkAsset = obj.optString("apkAsset", null),
                    tokenAsset = obj.optString("tokenAsset", null)
                )
            }
        } catch (_: Exception) {
            emptyList()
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
        WatchFaceItem(
            id = "gh_${obj.getString("id")}",
            title = obj.getString("title"),
            subtitle = obj.optString("subtitle", "GitHub"),
            previewUrl = obj.optString("previewUrl", null).takeIf { !it.isNullOrBlank() },
            apkUrl = obj.getString("apkUrl"),
            inlineToken = obj.getString("token").trim()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubScreen(
    initialItems: List<WatchFaceItem>,
    watchReply: String?,
    clearReply: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("wf_hub_prefs", Context.MODE_PRIVATE) }

    val items = remember { mutableStateListOf<WatchFaceItem>().apply { addAll(initialItems) } }
    var githubUrl by remember { mutableStateOf(prefs.getString("github_catalog_url", "") ?: "") }
    var watchName by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf("Выбери циферблат, обнови с GitHub или импортируй APK") }
    var isBusy by remember { mutableStateOf(false) }

    var showGithubDialog by remember { mutableStateOf(false) }
    var draftGithubUrl by remember { mutableStateOf(githubUrl) }

    var showImportDialog by remember { mutableStateOf(false) }
    var pendingApkUri by remember { mutableStateOf<Uri?>(null) }
    var importTitle by remember { mutableStateOf("") }
    var importToken by remember { mutableStateOf("") }

    val apkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingApkUri = uri
            importTitle = "Новый циферблат #${items.size + 1}"
            importToken = ""
            showImportDialog = true
        }
    }

    fun syncFromGithub(urlToLoad: String) {
        if (urlToLoad.isBlank()) {
            showGithubDialog = true
            return
        }
        scope.launch {
            isBusy = true
            statusBanner = "Загружаю каталог с GitHub..."
            try {
                val remote = fetchGithubCatalog(urlToLoad.trim())
                items.removeAll { it.id.startsWith("gh_") }
                items.addAll(0, remote)
                statusBanner = "GitHub обновлён: найдено ${remote.size} цифербл."
            } catch (e: Exception) {
                statusBanner = "Ошибка GitHub: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                isBusy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        watchName = WatchFaceSender.getConnectedWatchName(context)
        if (githubUrl.isNotBlank()) {
            syncFromGithub(githubUrl)
        }
    }

    LaunchedEffect(watchReply) {
        if (watchReply != null) {
            statusBanner = watchReply
            isBusy = false
            clearReply()
        }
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
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                containerColor = Color(0xFF0E6CCC),
                contentColor = Color.White
            ) {
                Text("+ Импорт APK")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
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
                        onPush = {
                            scope.launch {
                                isBusy = true
                                try {
                                    val token = when {
                                        !face.inlineToken.isNullOrBlank() -> face.inlineToken
                                        face.tokenAsset != null -> runCatching {
                                            context.assets.open(face.tokenAsset).bufferedReader().use { it.readText().trim() }
                                        }.getOrNull()
                                        else -> null
                                    }
                                    if (token.isNullOrBlank()) {
                                        isBusy = false
                                        statusBanner = "Нет validation token!"
                                        return@launch
                                    }

                                    val downloadedApkBytes: ByteArray? = if (!face.apkUrl.isNullOrBlank()) {
                                        statusBanner = "Скачиваю «${face.title}» с GitHub..."
                                        fetchUrlBytes(face.apkUrl)
                                    } else {
                                        null
                                    }

                                    statusBanner = "Отправляю «${face.title}» на часы..."
                                    val res = WatchFaceSender.pushWatchFace(
                                        context = context,
                                        apkStreamProvider = {
                                            when {
                                                downloadedApkBytes != null -> ByteArrayInputStream(downloadedApkBytes)
                                                face.externalApkUri != null -> context.contentResolver.openInputStream(face.externalApkUri)!!
                                                else -> context.assets.open(face.apkAsset!!)
                                            }
                                        },
                                        validationToken = token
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
                    )
                }
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "ChronoForge • Wear OS 6 Watch Face Hub",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF7A8794)
                        )
                        Text(
                            text = "Developed by Blacklavilas & Gemini",
                            fontSize = 11.sp,
                            color = Color(0xFF566370)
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Вставь Raw-ссылку на твой catalog.json:",
                        fontSize = 12.sp,
                        color = Color(0xFF9AA7B4)
                    )
                    OutlinedTextField(
                        value = draftGithubUrl,
                        onValueChange = { draftGithubUrl = it },
                        placeholder = { Text("https://raw.githubusercontent.com/user/repo/main/catalog.json", fontSize = 11.sp) },
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val clean = draftGithubUrl.trim()
                    githubUrl = clean
                    prefs.edit().putString("github_catalog_url", clean).apply()
                    showGithubDialog = false
                    if (clean.isNotBlank()) syncFromGithub(clean)
                }) {
                    Text("Сохранить и обновить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGithubDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showImportDialog && pendingApkUri != null) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Добавить циферблат") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = importTitle,
                        onValueChange = { importTitle = it },
                        label = { Text("Название") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = importToken,
                        onValueChange = { importToken = it },
                        label = { Text("Validation Token") },
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    items.add(
                        WatchFaceItem(
                            id = "ext_${System.currentTimeMillis()}",
                            title = importTitle.ifBlank { "Custom Face" },
                            subtitle = "Импортирован из памяти телефона",
                            externalApkUri = pendingApkUri,
                            inlineToken = importToken.trim()
                        )
                    )
                    showImportDialog = false
                }) {
                    Text("Добавить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
fun WatchFaceCard(
    item: WatchFaceItem,
    enabled: Boolean,
    onPush: () -> Unit
) {
    val context = LocalContext.current
    var previewBmp by remember(item.previewAsset, item.previewUrl) {
        mutableStateOf<Bitmap?>(
            item.previewAsset?.let { path ->
                runCatching { context.assets.open(path).use(BitmapFactory::decodeStream) }.getOrNull()
            }
        )
    }

    LaunchedEffect(item.previewUrl) {
        if (previewBmp == null && !item.previewUrl.isNullOrBlank()) {
            previewBmp = runCatching {
                val bytes = fetchUrlBytes(item.previewUrl)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF151920)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (previewBmp != null) {
                Image(
                    bitmap = previewBmp!!.asImageBitmap(),
                    contentDescription = item.title,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF252C36)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("WFF", color = Color(0xFF1FE3C6), fontWeight = FontWeight.Bold)
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(item.subtitle, fontSize = 12.sp, color = Color(0xFF9AA7B4))
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onPush,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E6CCC))
                ) {
                    Text("Отправить на часы", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}
