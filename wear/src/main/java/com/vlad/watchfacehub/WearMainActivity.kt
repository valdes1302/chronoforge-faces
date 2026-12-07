package com.vlad.watchfacehub

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import kotlinx.coroutines.launch

class WearMainActivity : ComponentActivity() {

    companion object {
        const val PERM_SET_ACTIVE = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"
    }

    private var statusText by mutableStateOf("Готов принимать циферблаты с телефона")
    private var hasActivePerm by mutableStateOf(false)

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasActivePerm = granted
        statusText = if (granted) "Авто-активация разрешена" else "Выбирай циферблат вручную после пуша"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasActivePerm = ContextCompat.checkSelfPermission(this, PERM_SET_ACTIVE) == PackageManager.PERMISSION_GRANTED
        refreshSlotStatus()

        setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "ChronoForge",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1FE3C6)
                        )
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            color = Color.LightGray,
                            textAlign = TextAlign.Center
                        )
                        if (!hasActivePerm) {
                            Button(
                                onClick = { permLauncher.launch(PERM_SET_ACTIVE) },
                                modifier = Modifier.fillMaxWidth(0.85f)
                            ) {
                                Text("Разрешить авто-смену", fontSize = 11.sp, textAlign = TextAlign.Center)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Blacklavilas & Gemini",
                            fontSize = 10.sp,
                            color = Color(0xFF6B7785),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    private fun refreshSlotStatus() {
        lifecycleScope.launch {
            try {
                val mgr = WatchFacePushManagerFactory.createWatchFacePushManager(this@WearMainActivity)
                val installed = mgr.listWatchFaces().installedWatchFaceDetails
                statusText = if (installed.isEmpty()) {
                    "Слот пуст.\nОтправь циферблат с телефона."
                } else {
                    val pkg = installed.first().packageName.substringAfterLast('.')
                    "Установлен:\n$pkg"
                }
            } catch (e: Exception) {
                statusText = "Ожидание подключения...\n(${e.message ?: "OK"})"
            }
        }
    }
}
