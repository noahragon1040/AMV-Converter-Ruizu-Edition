
package com.ruizu.amvconverter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.DocumentsContract
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConversionService : Service() {

    companion object {
        const val ACTION_START = "com.ruizu.amvconverter.START_CONVERSION"
        const val EXTRA_CONCURRENCY = "concurrency"

        private const val CHANNEL_ID = "amv_conversion_channel"
        private const val NOTIFICATION_ID = 4101
    }

    private lateinit var store: ConversionStore

    private val lock = Any()
    private val activeJobs = mutableSetOf<Long>()

    @Volatile
    private var maximumConcurrent = 2

    @Volatile
    private var serviceStopping = false

    override fun onCreate() {
        super.onCreate()
        store = ConversionStore(this)
        store.resetInterruptedJobs()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        maximumConcurrent = (
            intent?.getIntExtra(EXTRA_CONCURRENCY, 2) ?: 2
        ).coerceIn(1, 3)

        serviceStopping = false

        startForegroundSafely()
        startPendingJobs()

        return START_STICKY
    }

    private fun startForegroundSafely() {
        val notification = buildNotification("Preparing conversions...")

        if (Build.VERSION.SDK_INT >= 29) {
            val serviceType = if (Build.VERSION.SDK_INT >= 35) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }

            startForeground(
                NOTIFICATION_ID,
                notification,
                serviceType
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AMV Video Conversion",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows the progress of AMV video conversions."
                setShowBadge(false)
            }

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openAppIntent = Intent(
            this,
            MainActivity::class.java
        )

        val pendingIntent = PendingIntent.getActivity(
            this,
            4102,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("AMV Converter – Ruizu Edition")
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("AMV Converter – Ruizu Edition")
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        }
    }

    private fun updateNotification(message: String) {
        val manager = getSystemService(
            NotificationManager::class.java
        )

        manager.notify(
            NOTIFICATION_ID,
            buildNotification(message)
        )
    }

    private fun startPendingJobs() {
        synchronized(lock) {
            if (serviceStopping) return

            val waitingJobs = store.getAllJobs()
                .filter { it.status == ConversionStore.WAITING }
                .filter { it.id !in activeJobs }

            while (
                activeJobs.size < maximumConcurrent &&
                waitingJobs.isNotEmpty()
            ) {
                val job = waitingJobs.first()
                activeJobs.add(job.id)

                Thread {
                    try {
                        processJob(job)
                    } finally {
                        synchronized(lock) {
                            activeJobs.remove(job.id)
                        }

                        startPendingJobs()
                    }
                }.start()
            }

            if (activeJobs.isEmpty() && waitingJobs.isEmpty()) {
                serviceStopping = true

                updateNotification("All conversions finished.")

                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                updateNotification(
                    "${activeJobs.size} conversion(s) running"
                )
            }
        }
    }

    private fun processJob(job: ConversionJob) {
        var inputFile: File? = null
        var outputFile: File? = null

        try {
            store.updateJob(
                job.id,
                ConversionStore.PREPARING,
                0,
                0L
            )

            inputFile = File(
                cacheDir,
                "amv_input_${job.id}_${System.currentTimeMillis()}"
            )

            val inputUri = Uri.parse(job.inputUri)

            contentResolver.openInputStream(inputUri)?.use { input ->
                inputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw Exception("Could not read ${job.name}")

            val retriever = MediaMetadataRetriever()

            val hasAudio: Boolean
            val duration: Long

            try {
                retriever.setDataSource(inputFile.absolutePath)

                hasAudio = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
                ) == "yes"

                duration = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
            } finally {
                retriever.release()
            }

            store.updateJob(
                job.id,
                ConversionStore.CONVERTING,
                0,
                duration
            )

            outputFile = File(
                cacheDir,
                "amv_output_${job.id}_${System.currentTimeMillis()}.amv"
            )

            val videoFilter = when (job.sizingMode) {
                "fill" ->
                    "scale=300:240:force_original_aspect_ratio=increase," +
                    "crop=300:240," +
                    "pad=330:240:30:0:black,crop=300:240:0:0"

                "stretch" ->
                    "scale=300:240," +
                    "pad=330:240:30:0:black,crop=300:240:0:0"

                else ->
                    "scale=250:220:force_original_aspect_ratio=decrease," +
                    "setsar=1," +
                    "pad=300:240:(ow-iw)/2:(oh-ih)/2:black"
            }

            val inputPath = inputFile.absolutePath
            val outputPath = outputFile.absolutePath

            val command = if (hasAudio) {
                "-y -i \"$inputPath\" " +
                "-map 0:v:0 -map 0:a:0 " +
                "-vf \"$videoFilter\" " +
                "-r 15 -c:v amv -pix_fmt yuvj420p " +
                "-c:a adpcm_ima_amv -ar 22050 -ac 1 " +
                "-block_size 1470 -shortest " +
                "-f amv \"$outputPath\""
            } else {
                "-y -i \"$inputPath\" " +
                "-f lavfi -i anullsrc=channel_layout=mono:sample_rate=22050 " +
                "-map 0:v:0 -map 1:a:0 " +
                "-vf \"$videoFilter\" " +
                "-r 15 -c:v amv -pix_fmt yuvj420p " +
                "-c:a adpcm_ima_amv -ar 22050 -ac 1 " +
                "-block_size 1470 -shortest " +
                "-f amv \"$outputPath\""
            }

            val finished = CountDownLatch(1)
            var conversionSucceeded = false
            var conversionError: String? = null

            FFmpegKit.executeAsync(
                command,
                { session ->
                    conversionSucceeded = ReturnCode.isSuccess(
                        session.returnCode
                    )

                    if (!conversionSucceeded) {
                        conversionError = session.failStackTrace
                            ?: "FFmpeg conversion failed."
                    }

                    finished.countDown()
                },
                null,
                { statistics: Statistics ->
                    if (duration > 0L) {
                        val percent = (
                            statistics.time.toDouble() /
                            duration.toDouble() * 100.0
                        ).toInt().coerceIn(0, 99)

                        store.updateJob(
                            job.id,
                            ConversionStore.CONVERTING,
                            percent,
                            duration
                        )

                        updateNotification(
                            "Converting ${job.name}: $percent%"
                        )
                    }
                }
            )

            val completed = finished.await(
                24,
                TimeUnit.HOURS
            )

            if (!completed) {
                throw Exception("Conversion timed out.")
            }

            if (
                !conversionSucceeded ||
                !outputFile.exists() ||
                outputFile.length() == 0L
            ) {
                throw Exception(
                    conversionError ?: "The AMV output file is empty."
                )
            }

            store.updateJob(
                job.id,
                ConversionStore.SAVING,
                99,
                duration
            )

            saveOutput(job, outputFile)

            store.updateJob(
                job.id,
                ConversionStore.SAVED,
                100,
                duration
            )

        } catch (e: Exception) {
            val message = e.message ?: "Unknown conversion error."

            val current = store.getAllJobs()
                .firstOrNull { it.id == job.id }

            val failedStatus = if (
                current?.status == ConversionStore.SAVING
            ) {
                ConversionStore.SAVE_FAILED
            } else {
                ConversionStore.FAILED
            }

            store.updateJob(
                job.id,
                failedStatus,
                0,
                current?.durationMs ?: 0L,
                message.take(500)
            )

        } finally {
            inputFile?.delete()
            outputFile?.delete()
        }
    }

    private fun saveOutput(
        job: ConversionJob,
        outputFile: File
    ) {
        val folderUri = Uri.parse(job.outputTreeUri)
        val treeId = DocumentsContract.getTreeDocumentId(folderUri)

        val parentDocumentUri =
            DocumentsContract.buildDocumentUriUsingTree(
                folderUri,
                treeId
            )

        val baseName = job.name.substringBeforeLast(
            ".",
            job.name
        ).ifBlank {
            "Converted_Video"
        }

        val outputName = "${baseName}_${job.id}.amv"

        val destinationUri = DocumentsContract.createDocument(
            contentResolver,
            parentDocumentUri,
            "application/octet-stream",
            outputName
        ) ?: throw Exception(
            "Could not create the AMV file in the selected folder."
        )

        contentResolver.openOutputStream(
            destinationUri,
            "w"
        )?.use { output ->
            outputFile.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: throw Exception(
            "Could not write the AMV file."
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        store.close()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
