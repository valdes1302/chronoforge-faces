package com.vlad.watchfacehub

import android.content.Context
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.InputStream

object WatchFaceSender {

    suspend fun getConnectedWatchName(context: Context): String? = withContext(Dispatchers.IO) {
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        nodes.firstOrNull()?.displayName
    }

    /**
     * Отправляет [tokenLength + tokenUtf8 + apkBytes] на первые подключённые Wear OS часы.
     */
    suspend fun pushWatchFace(
        context: Context,
        apkStreamProvider: () -> InputStream,
        validationToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val node = Wearable.getNodeClient(context).connectedNodes.await().firstOrNull()
                ?: return@withContext Result.failure(IllegalStateException("Часы не подключены по Bluetooth/Wi-Fi"))

            val channelClient = Wearable.getChannelClient(context)
            val channel = channelClient.openChannel(node.id, "/watchface_push").await()
            val outStream = channelClient.getOutputStream(channel).await()

            DataOutputStream(outStream).use { dos ->
                val tokenBytes = validationToken.trim().toByteArray(Charsets.UTF_8)
                dos.writeInt(tokenBytes.size)
                dos.write(tokenBytes)
                apkStreamProvider().use { apkIn ->
                    apkIn.copyTo(dos)
                }
                dos.flush()
            }
            channelClient.close(channel).await()
            Result.success(node.displayName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
