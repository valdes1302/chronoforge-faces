package com.vlad.watchfacehub

import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.wear.watchfacepush.WatchFacePushManager
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Принимает поток [tokenLength + tokenUtf8 + apkBytes] по Wear OS ChannelClient
 * и устанавливает/обновляет циферблат через Wear OS 6 WatchFacePushManager.
 */
class WatchFaceReceiverService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (!channel.path.startsWith("/watchface_push")) return
        val sourceNodeId = channel.nodeId

        scope.launch {
            val tempApk = File(cacheDir, "incoming_wf_${System.currentTimeMillis()}.apk")
            try {
                val channelClient = Wearable.getChannelClient(this@WatchFaceReceiverService)
                val inputStream = channelClient.getInputStream(channel).await()

                val validationToken: String
                DataInputStream(inputStream).use { dis ->
                    val tokenLen = dis.readInt()
                    val tokenBytes = ByteArray(tokenLen)
                    dis.readFully(tokenBytes)
                    validationToken = String(tokenBytes, Charsets.UTF_8)

                    FileOutputStream(tempApk).use { fos ->
                        dis.copyTo(fos)
                    }
                }
                channelClient.close(channel).await()

                val pushManager = WatchFacePushManagerFactory.createWatchFacePushManager(this@WatchFaceReceiverService)
                val existing = pushManager.listWatchFaces().installedWatchFaceDetails.firstOrNull()

                val slot = ParcelFileDescriptor.open(tempApk, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    if (existing == null) {
                        pushManager.addWatchFace(pfd, validationToken)
                    } else {
                        pushManager.updateWatchFace(existing.slotId, pfd, validationToken)
                    }
                }

                // Пробуем сразу активировать циферблат, если пользователь выдал разрешение
                val canSetActive = ContextCompat.checkSelfPermission(
                    this@WatchFaceReceiverService,
                    WearMainActivity.PERM_SET_ACTIVE
                ) == PackageManager.PERMISSION_GRANTED

                if (canSetActive && !pushManager.isWatchFaceActive(slot.packageName)) {
                    try {
                        pushManager.setWatchFaceAsActive(slot.slotId)
                    } catch (e: WatchFacePushManager.SetWatchFaceAsActiveException) {
                        Log.w("WatchFaceHub", "Не удалось авто-активировать: ${e.message}")
                    }
                }

                sendStatus(sourceNodeId, "OK:${slot.packageName.substringAfterLast('.')}")
            } catch (e: Exception) {
                Log.e("WatchFaceHub", "Ошибка установки циферблата", e)
                sendStatus(sourceNodeId, "ERR:${e.message ?: e.javaClass.simpleName}")
            } finally {
                tempApk.delete()
            }
        }
    }

    private suspend fun sendStatus(nodeId: String, msg: String) {
        try {
            Wearable.getMessageClient(this@WatchFaceReceiverService)
                .sendMessage(nodeId, "/watchface_status", msg.toByteArray(Charsets.UTF_8))
                .await()
        } catch (e: Exception) {
            Log.e("WatchFaceHub", "Не удалось отправить статус на телефон", e)
        }
    }
}
