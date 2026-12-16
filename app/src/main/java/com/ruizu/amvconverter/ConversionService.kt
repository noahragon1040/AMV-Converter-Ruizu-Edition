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
import android.os.PowerManager
import android.provider.DocumentsContract
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class ConversionService : Service() {

    companion object {
        const val ACTION_START =
            "com.ruizu.amvconverter.START_CONVERSION"

        const val EXTRA_CONCURRENCY = "concurrency"

        const val ACTION_CANCEL_JOB =
            "com.ruizu.amvconverter.CANCEL_JOB"

        const val EXTRA_JOB_ID = "job_id"

        private const val CHANNEL_ID = "amv_conversion_channel"
        private const val RESULT_CHANNEL_ID = "amv_conversion_results_v2"
        private const val NOTIFICATION_ID = 4101
    }

    private lateinit var store: ConversionStore

    private var cpuWakeLock: PowerManager.WakeLock? = null
    
    private val lock = Any()
    private val activeJobs = mutableSetOf<Long>()
    private val activeSessions = ConcurrentHashMap<Long, Long>()

    private val cancellationFlags =
        ConcurrentHashMap<Long, AtomicBoolean>()

    @Volatile
    private var maximumConcurrent = 5

    @Volatile
    private var serviceStopping = false

    private fun cancelActiveJob(jobId: Long) {
        val flag = cancellationFlags.computeIfAbsent(jobId) {
            AtomicBoolean(false)
        }

        flag.set(true)

        activeSessions[jobId]?.let { sessionId ->
            FFmpegKit.cancel(sessionId)
        }
    }

    private fun isJobCancelled(jobId: Long): Boolean {
        return cancellationFlags[jobId]?.get() == true
    }
    private fun sizingModeLabel(mode: String): String {
    return when (mode) {
        "fill" -> "Fill Screen"
        "stretch" -> "Stretch To Screen"
        else -> "Fit Entire Video"
    }
    }
    private fun acquireCpuWakeLock() {
    if (cpuWakeLock?.isHeld == true) return

    val powerManager =
        getSystemService(POWER_SERVICE) as PowerManager

    cpuWakeLock = powerManager.newWakeLock(
        PowerManager.PARTIAL_WAKE_LOCK,
        "$packageName:AMVConversion"
    ).apply {
        setReferenceCounted(false)
        acquire()
    }
}

private fun releaseCpuWakeLock() {
    cpuWakeLock?.let { wakeLock ->
        if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }

    cpuWakeLock = null
}
    
    override fun onCreate() {
        super.onCreate()

        store = ConversionStore(this)

        // Recover unfinished jobs if Android previously stopped the service.
        store.resetInterruptedJobs()

        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        if (intent?.action == ACTION_CANCEL_JOB) {
            val jobId = intent.getLongExtra(
                EXTRA_JOB_ID,
                -1L
            )

            if (jobId >= 0L) {
                cancelActiveJob(jobId)
            }

            return START_STICKY
        }

        maximumConcurrent = (
            intent?.getIntExtra(EXTRA_CONCURRENCY, 5) ?: 5
        ).coerceIn(1, 5)

        serviceStopping = false

        startForegroundSafely()
        acquireCpuWakeLock()
        startPendingJobs()

        return START_STICKY
    }

    private fun startForegroundSafely() {
        val notification =
            buildNotification("Preparing conversions...")

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(
                NOTIFICATION_ID,
                notification
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AMV Video Conversion",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description =
                    "Shows the progress of AMV video conversions."
                setShowBadge(false)
            }

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)

            val resultChannel = NotificationChannel(
    RESULT_CHANNEL_ID,
    "Conversion Results",
    NotificationManager.IMPORTANCE_HIGH
).apply {
    description =
        "Alerts you when individual video conversions succeed or fail."
    enableVibration(false)
    setShowBadge(true)
            }
            manager.createNotificationChannel(resultChannel)
        }
    }

    private fun buildNotification(
        message: String,
        progress: Int? = null
    ): Notification {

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

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("AMV Converter – Ruizu Edition")
            .setContentText(message)
            .setStyle(
                Notification.BigTextStyle().bigText(message)
            )
            .setProgress(100, progress ?: 0, progress == null)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(
        message: String,
        progress: Int? = null
    ) {
        val manager = getSystemService(
            NotificationManager::class.java
        )

        manager.notify(
            NOTIFICATION_ID,
            buildNotification(message, progress)
        )
    }

    private fun updateOngoingNotification() {
        val activeJobs = store.getAllJobs().filter {
            it.status == ConversionStore.PREPARING ||
                it.status == ConversionStore.CONVERTING ||
                it.status == ConversionStore.SAVING
        }

        if (activeJobs.isEmpty()) {
            updateNotification("Preparing conversions...")
            return
        }

        val details = activeJobs.map { job ->
            val stage = when (job.status) {
                ConversionStore.PREPARING -> "Preparing"
                ConversionStore.SAVING -> "Saving"
                else -> "Converting"
            }

            "$stage: ${job.name} — ${sizingModeLabel(job.sizingMode)} (${job.progress}%)"
        }

        val averageProgress = activeJobs
            .map { it.progress.coerceIn(0, 100) }
            .average()
            .toInt()

        updateNotification(
            details.joinToString("\n"),
            averageProgress
        )
    }

    private fun showResultNotification(
        job: ConversionJob,
        succeeded: Boolean,
        message: String? = null
    ) {
        val notificationId = (
            job.id.hashCode() and 0x7fffffff
        ).let {
            if (it == NOTIFICATION_ID) it + 1 else it
        }

        val title = if (succeeded) {
            "Conversion completed!"
        } else {
            "Conversion failed"
        }

        val details = if (succeeded) {
    "${job.name} — ${sizingModeLabel(job.sizingMode)} was successfully converted."
} else {
    "${job.name} — ${sizingModeLabel(job.sizingMode)}: ${message ?: "Unknown error."}"
        }

        val openAppIntent = Intent(
            this,
            MainActivity::class.java
        )

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, RESULT_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setSmallIcon(
                if (succeeded) {
                    android.R.drawable.stat_sys_download_done
                } else {
                    android.R.drawable.stat_notify_error
                }
            )
            .setContentTitle(title)
            .setContentText(job.name)
            .setStyle(
                Notification.BigTextStyle()
                    .bigText(details)
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(
            NotificationManager::class.java
        )

        manager.notify(notificationId, notification)
    }

    private fun startPendingJobs() {
        synchronized(lock) {
            if (serviceStopping) return

            val waitingJobs = store.getAllJobs()
                .filter {
                    it.status == ConversionStore.WAITING
                }
                .filter {
                    it.id !in activeJobs
                }

            // Give each available slot a different waiting job.
            for (job in waitingJobs) {
                if (activeJobs.size >= maximumConcurrent) {
                    break
                }

                if (!activeJobs.add(job.id)) {
                    continue
                }

                Thread {
                    try {
                        processJob(job)
                    } finally {
                        synchronized(lock) {
                            activeJobs.remove(job.id)
                        }

                        // Look for the next waiting video.
                        startPendingJobs()
                    }
                }.apply {
                    name = "AMV-Conversion-${job.id}"
                    start()
                }
            }

            val remainingWaiting = store.getAllJobs()
                .any {
                    it.status == ConversionStore.WAITING &&
                        it.id !in activeJobs
                }

            if (
                activeJobs.isEmpty() &&
                !remainingWaiting
            ) {
                serviceStopping = true

                updateNotification(
                    "All conversions finished."
                )

                releaseCpuWakeLock()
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
        val cancellationFlag = cancellationFlags.computeIfAbsent(job.id) {
            AtomicBoolean(false)
        }

        var inputFile: File? = null
        var outputFile: File? = null

        try {
            if (cancellationFlag.get()) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    0L
                )
                return
            }

            if (job.outputTreeUri.isNullOrBlank()) {
                throw Exception(
                    "Choose a save folder before converting."
                )
            }

            store.updateJob(
                job.id,
                ConversionStore.PREPARING,
                0,
                0L
            )
            updateOngoingNotification()

            inputFile = File(
                cacheDir,
                "amv_input_${job.id}_${System.currentTimeMillis()}"
            )

            val inputUri = Uri.parse(job.inputUri)

            contentResolver.openInputStream(inputUri)?.use { input ->
                inputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw Exception(
                "Could not read ${job.name}"
            )

            if (isJobCancelled(job.id)) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    0L
                )
                return
            }

            val retriever = MediaMetadataRetriever()

            val hasAudio: Boolean
            val duration: Long

            try {
                retriever.setDataSource(
                    inputFile.absolutePath
                )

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
            updateOngoingNotification()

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
        "scale=245:160," +
        "setsar=1," +
        "pad=270:240:(ow-iw)/2:(oh-ih)/2:black," +
        "pad=350:240:45:0:black,crop=300:240:0:0"

    else ->
        "scale=245:218:force_original_aspect_ratio=decrease," +
        "setsar=1," +
        "pad=270:240:(ow-iw)/2:(oh-ih)/2:black," +
        "pad=350:240:45:0:black,crop=300:240:0:0"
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

            if (isJobCancelled(job.id)) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    duration
                )
                return
            }

            val finished = CountDownLatch(1)

            var conversionSucceeded = false
            var conversionError: String? = null

            val ffmpegSession = FFmpegKit.executeAsync(
                command,
                { session ->
                    conversionSucceeded =
                        ReturnCode.isSuccess(session.returnCode)

                    if (!conversionSucceeded) {
                        conversionError =
                            session.failStackTrace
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

                        updateOngoingNotification()
                    }
                }
            )

            activeSessions[job.id] = ffmpegSession.sessionId

            if (cancellationFlag.get()) {
                FFmpegKit.cancel(ffmpegSession.sessionId)
            }

            val completed = finished.await(
                24,
                TimeUnit.HOURS
            )

            if (isJobCancelled(job.id)) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    duration
                )
                return
            }

            if (!completed) {
                throw Exception("Conversion timed out.")
            }

            if (
                !conversionSucceeded ||
                !outputFile.exists() ||
                outputFile.length() == 0L
            ) {
                throw Exception(
                    conversionError
                        ?: "The AMV output file is empty."
                )
            }

            if (isJobCancelled(job.id)) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    duration
                )
                return
            }

            store.updateJob(
                job.id,
                ConversionStore.SAVING,
                99,
                duration
            )
            updateOngoingNotification()

            saveOutput(job, outputFile)


            val outputName = saveOutput(job, outputFile)

            store.updateJob(
                job.id,
                ConversionStore.SAVED,
                100,
                duration
            )

            store.addHistory(
                jobId = job.id,
                inputName = job.name,
                convertedAt = System.currentTimeMillis(),
                sizingMode = job.sizingMode,
                resultStatus = "SUCCESS",
                outputName = outputName,
                durationMs = duration,
                errorMessage = null,
                outputDetails = "300 x 240, 15 FPS, AMV video, yuvj420p, ADPCM IMA AMV audio, 22050 Hz mono"
            )

            showResultNotification(job, succeeded = true)
            

        } catch (e: Exception) {
            if (isJobCancelled(job.id)) {
                store.updateJob(
                    job.id,
                    ConversionStore.CANCELLED,
                    0,
                    0L
                )
                return
            }

            val message =
                e.message ?: "Unknown conversion error."

            val current = store.getAllJobs()
                .firstOrNull {
                    it.id == job.id
                }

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


            store.addHistory(
                jobId = job.id,
                inputName = job.name,
                convertedAt = System.currentTimeMillis(),
                sizingMode = job.sizingMode,
                resultStatus = failedStatus,
                outputName = null,
                durationMs = current?.durationMs ?: 0L,
                errorMessage = message.take(500),
                outputDetails = "300 x 240, 15 FPS, AMV video, yuvj420p, ADPCM IMA AMV audio, 22050 Hz mono"
            )
            
            showResultNotification(
                job,
                succeeded = false,
                message = message
            )

        } finally {
            inputFile?.delete()
            outputFile?.delete()

            activeSessions.remove(job.id)
            cancellationFlags.remove(job.id)
        }
    }

    private fun saveOutput(
        job: ConversionJob,
        outputFile: File
    ):String {
        val folderString = job.outputTreeUri
            ?: throw Exception("No save folder selected.")

        val folderUri = Uri.parse(folderString)

        val treeId =
            DocumentsContract.getTreeDocumentId(folderUri)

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

        val sizingSuffix = when (job.sizingMode) {
    "fill" -> "Fill_Screen"
    "stretch" -> "Stretch_To_Screen"
    else -> "Fit_Entire_Video"
}

val outputName = "${baseName}_${sizingSuffix}_${job.id}.amv"

        val destinationUri =
            DocumentsContract.createDocument(
                contentResolver,
                parentDocumentUri,
                "application/octet-stream",
                outputName
            ) ?: throw Exception(
                "Could not create the AMV file in the selected folder."
            )

        try {
            val outputStream = contentResolver.openOutputStream(
                destinationUri,
                "w"
            ) ?: throw Exception(
                "Could not write the AMV file."
            )

            outputStream.use { output ->
                outputFile.inputStream().use { input ->
                    val buffer = ByteArray(8192)

                    while (true) {
                        if (isJobCancelled(job.id)) {
                            throw Exception("Conversion cancelled.")
                        }

                        val bytesRead = input.read(buffer)

                        if (bytesRead < 0) {
                            break
                        }

                        output.write(buffer, 0, bytesRead)
                    }
                }
            }

            if (isJobCancelled(job.id)) {
                throw Exception("Conversion cancelled.")
            }

        } catch (e: Exception) {
            if (isJobCancelled(job.id)) {
                DocumentsContract.deleteDocument(
                    contentResolver,
                    destinationUri
                )
            }

            throw e
        }

        return outputName
    }

    override fun onDestroy() {
    releaseCpuWakeLock()
    super.onDestroy()
    store.close()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
