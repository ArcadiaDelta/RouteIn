package com.routein.app.data.offline

import android.content.Context
import android.os.StatFs
import com.routein.app.config.RouteInConfig
import com.routein.app.ui.state.OfflineMapStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class OfflineMapManager(private val context: Context) {

    private val _status = MutableStateFlow<OfflineMapStatus>(OfflineMapStatus.NotDownloaded)
    val status: StateFlow<OfflineMapStatus> = _status.asStateFlow()

    private val okHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getOfflineMapFile(): File {
        val mapsDir = File(context.filesDir, "maps")
        if (!mapsDir.exists()) mapsDir.mkdirs()
        return File(mapsDir, RouteInConfig.OFFLINE_FILENAME)
    }

    fun isOfflineMapAvailable(): Boolean {
        val file = getOfflineMapFile()
        return file.exists() && file.length() > 1_000_000L
    }

    fun updateStatus() {
        val file = getOfflineMapFile()
        if (file.exists() && file.length() > 1_000_000L) {
            val sizeMb = file.length() / (1024f * 1024f)
            _status.value = OfflineMapStatus.Downloaded(sizeMb, "Ready")
        } else {
            _status.value = OfflineMapStatus.NotDownloaded
        }
    }

    suspend fun downloadOfflineMap() = withContext(Dispatchers.IO) {
        val targetFile = getOfflineMapFile()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

        try {
            // Check disk space (250 MB)
            val stat = StatFs(context.filesDir.absolutePath)
            val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
            if (availableBytes < 250 * 1024 * 1024L) {
                _status.value = OfflineMapStatus.Error("Insufficient storage space (<250 MB)")
                return@withContext
            }

            val request = Request.Builder()
                .url(RouteInConfig.OFFLINE_MAP_DOWNLOAD_URL)
                .build()

            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                _status.value = OfflineMapStatus.Error("HTTP error: ${response.code}")
                return@withContext
            }

            val body = response.body ?: run {
                _status.value = OfflineMapStatus.Error("Empty response body")
                return@withContext
            }

            val totalBytes = body.contentLength()
            val totalMb = totalBytes / (1024f * 1024f)

            body.byteStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    var downloadedBytes = 0L
                    var lastReportTime = 0L

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val now = System.currentTimeMillis()
                        if (now - lastReportTime > 200 || downloadedBytes == totalBytes) {
                            lastReportTime = now
                            val progress = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f
                            val downloadedMb = downloadedBytes / (1024f * 1024f)
                            _status.value = OfflineMapStatus.Downloading(progress, downloadedMb, totalMb)
                        }
                    }
                    output.flush()
                }
            }

            if (tmpFile.exists() && tmpFile.length() > 1_000_000L) {
                if (targetFile.exists()) targetFile.delete()
                tmpFile.renameTo(targetFile)
                val sizeMb = targetFile.length() / (1024f * 1024f)
                _status.value = OfflineMapStatus.Downloaded(sizeMb, "Ready")
            } else {
                _status.value = OfflineMapStatus.Error("Downloaded file incomplete")
            }
        } catch (e: CancellationException) {
            if (tmpFile.exists()) tmpFile.delete()
            _status.value = OfflineMapStatus.NotDownloaded
            throw e
        } catch (e: Exception) {
            if (tmpFile.exists()) tmpFile.delete()
            _status.value = OfflineMapStatus.Error(e.localizedMessage ?: "Download failed")
        }
    }

    fun deleteOfflineMap(): Boolean {
        val file = getOfflineMapFile()
        val deleted = if (file.exists()) file.delete() else true
        if (deleted) {
            _status.value = OfflineMapStatus.NotDownloaded
        }
        return deleted
    }
}