
package com.ruizu.amvconverter

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

data class ConversionJob(
    val id: Long,
    val inputUri: String,
    val name: String,
    val outputTreeUri: String?,
    val sizingMode: String,
    val status: String,
    val progress: Int,
    val durationMs: Long,
    val errorMessage: String?
)

data class ConversionHistoryEntry(
    val id: Long,
    val jobId: Long,
    val inputName: String,
    val convertedAt: Long,
    val sizingMode: String,
    val resultStatus: String,
    val outputName: String?,
    val durationMs: Long,
    val errorMessage: String?,
    val outputDetails: String
)

data class NewConversionJob(
    val inputUri: Uri,
    val name: String,
    val outputTreeUri: Uri?,
    val sizingMode: String
)

class ConversionStore(context: Context) :
    SQLiteOpenHelper(context, "amv_conversion_queue.db", null, 4) {

    companion object {
        private const val TABLE = "conversion_jobs"
        private const val HISTORY_TABLE = "conversion_history"
        
        const val WAITING = "WAITING"
        const val PREPARING = "PREPARING"
        const val CONVERTING = "CONVERTING"
        const val SAVING = "SAVING"
        const val SAVED = "SAVED"
        const val FAILED = "FAILED"
        const val SAVE_FAILED = "SAVE FAILED"
        const val CANCELLED = "CANCELLED"
    }

    override fun onCreate(db: SQLiteDatabase) {
    createJobsTable(db)
    createHistoryTable(db)
    }

    private fun createJobsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                input_uri TEXT NOT NULL,
                name TEXT NOT NULL,
                output_tree_uri TEXT,
                sizing_mode TEXT NOT NULL,
                status TEXT NOT NULL,
                progress INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                error_message TEXT,
                queue_order INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    private fun createHistoryTable(db: SQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS $HISTORY_TABLE (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            job_id INTEGER NOT NULL,
            input_name TEXT NOT NULL,
            converted_at INTEGER NOT NULL,
            sizing_mode TEXT NOT NULL,
            result_status TEXT NOT NULL,
            output_name TEXT,
            duration_ms INTEGER NOT NULL DEFAULT 0,
            error_message TEXT,
            output_details TEXT NOT NULL
        )
        """.trimIndent()
    )
    }
    
    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int
    ) {
        if (oldVersion < 2) {
            db.beginTransaction()
            try {
                db.execSQL(
                    "ALTER TABLE $TABLE RENAME TO conversion_jobs_old"
                )

                createJobsTable(db)

                db.execSQL(
                    """
                    INSERT INTO $TABLE (
                        id,
                        input_uri,
                        name,
                        output_tree_uri,
                        sizing_mode,
                        status,
                        progress,
                        duration_ms,
                        error_message,
                        queue_order
                    )
                    SELECT
                        id,
                        input_uri,
                        name,
                        output_tree_uri,
                        sizing_mode,
                        status,
                        progress,
                        duration_ms,
                        error_message,
                        id
                    FROM conversion_jobs_old
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE conversion_jobs_old")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } else if (oldVersion < 3) {
            db.execSQL(
                "ALTER TABLE $TABLE ADD COLUMN queue_order INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "UPDATE $TABLE SET queue_order = id"
            )
        }
        if (oldVersion < 4) {
    createHistoryTable(db)
        }
    }

    @Synchronized
    fun addJobs(jobs: List<NewConversionJob>): List<Long> {
        val ids = mutableListOf<Long>()
        val db = writableDatabase

        db.beginTransaction()
        try {
            var nextOrder = db.rawQuery(
                "SELECT COALESCE(MAX(queue_order), 0) FROM $TABLE",
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) + 1L
                else 1L
            }

            for (job in jobs) {
                val values = ContentValues().apply {
                    put("input_uri", job.inputUri.toString())
                    put("name", job.name)

                    if (job.outputTreeUri == null) {
                        putNull("output_tree_uri")
                    } else {
                        put("output_tree_uri", job.outputTreeUri.toString())
                    }

                    put("sizing_mode", job.sizingMode)
                    put("status", WAITING)
                    put("progress", 0)
                    put("duration_ms", 0L)
                    putNull("error_message")
                    put("queue_order", nextOrder++)
                }

                val id = db.insertOrThrow(TABLE, null, values)
                ids.add(id)
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return ids
    }

    @Synchronized
    fun getAllJobs(): List<ConversionJob> {
        val jobs = mutableListOf<ConversionJob>()

        readableDatabase.query(
            TABLE,
            null,
            null,
            null,
            null,
            null,
            "queue_order ASC, id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                jobs.add(
                    ConversionJob(
                        id = cursor.getLong(
                            cursor.getColumnIndexOrThrow("id")
                        ),
                        inputUri = cursor.getString(
                            cursor.getColumnIndexOrThrow("input_uri")
                        ),
                        name = cursor.getString(
                            cursor.getColumnIndexOrThrow("name")
                        ),
                        outputTreeUri = cursor.getString(
                            cursor.getColumnIndexOrThrow("output_tree_uri")
                        ),
                        sizingMode = cursor.getString(
                            cursor.getColumnIndexOrThrow("sizing_mode")
                        ),
                        status = cursor.getString(
                            cursor.getColumnIndexOrThrow("status")
                        ),
                        progress = cursor.getInt(
                            cursor.getColumnIndexOrThrow("progress")
                        ),
                        durationMs = cursor.getLong(
                            cursor.getColumnIndexOrThrow("duration_ms")
                        ),
                        errorMessage = cursor.getString(
                            cursor.getColumnIndexOrThrow("error_message")
                        )
                    )
                )
            }
        }

        return jobs
    }

    @Synchronized
    fun updateJob(
        id: Long,
        status: String,
        progress: Int,
        durationMs: Long,
        errorMessage: String? = null
    ) {
        val values = ContentValues().apply {
            put("status", status)
            put("progress", progress.coerceIn(0, 100))
            put("duration_ms", durationMs)

            if (errorMessage == null) {
                putNull("error_message")
            } else {
                put("error_message", errorMessage)
            }
        }

        writableDatabase.update(
            TABLE,
            values,
            "id = ?",
            arrayOf(id.toString())
        )
    }

        @Synchronized
    fun updateWaitingJobSizingMode(id: Long, sizingMode: String): Boolean {
        if (sizingMode !in listOf("fit", "fill", "stretch")) return false

        val values = ContentValues().apply {
            put("sizing_mode", sizingMode)
        }

        return writableDatabase.update(
            TABLE,
            values,
            "id = ? AND status = ?",
            arrayOf(id.toString(), WAITING)
        ) > 0
    }

    @Synchronized
    fun updateAllWaitingJobsSizingMode(sizingMode: String): Int {
        if (sizingMode !in listOf("fit", "fill", "stretch")) return 0

        val values = ContentValues().apply {
            put("sizing_mode", sizingMode)
        }

        return writableDatabase.update(
            TABLE,
            values,
            "status = ?",
            arrayOf(WAITING)
        )
    } 
    @Synchronized
    fun deleteWaitingJob(id: Long): Boolean {
        val deleted = writableDatabase.delete(
            TABLE,
            "id = ? AND status = ?",
            arrayOf(id.toString(), WAITING)
        )
        return deleted > 0
    }

    @Synchronized
    fun moveWaitingJob(id: Long, direction: Int): Boolean {
        if (direction != -1 && direction != 1) return false

        val waitingJobs = mutableListOf<Pair<Long, Long>>()

        readableDatabase.rawQuery(
            """
            SELECT id, queue_order
            FROM $TABLE
            WHERE status = ?
            ORDER BY queue_order ASC, id ASC
            """.trimIndent(),
            arrayOf(WAITING)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                waitingJobs.add(
                    cursor.getLong(0) to cursor.getLong(1)
                )
            }
        }

        val currentIndex = waitingJobs.indexOfFirst {
            it.first == id
        }

        val targetIndex = currentIndex + direction

        if (
            currentIndex < 0 ||
            targetIndex !in waitingJobs.indices
        ) {
            return false
        }

        val current = waitingJobs[currentIndex]
        val target = waitingJobs[targetIndex]

        val db = writableDatabase
        db.beginTransaction()

        try {
            db.execSQL(
                "UPDATE $TABLE SET queue_order = -1 WHERE id = ?",
                arrayOf(current.first)
            )

            db.execSQL(
                "UPDATE $TABLE SET queue_order = ? WHERE id = ?",
                arrayOf(current.second, target.first)
            )

            db.execSQL(
                "UPDATE $TABLE SET queue_order = ? WHERE id = ?",
                arrayOf(target.second, current.first)
            )

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return true
    }

    @Synchronized
    fun setOutputFolderForWaitingJobs(folderUri: Uri) {
        val values = ContentValues().apply {
            put("output_tree_uri", folderUri.toString())
        }

        writableDatabase.update(
            TABLE,
            values,
            "status = ? AND output_tree_uri IS NULL",
            arrayOf(WAITING)
        )
    }

    @Synchronized
    fun resetInterruptedJobs() {
        val values = ContentValues().apply {
            put("status", WAITING)
            put("progress", 0)
            putNull("error_message")
        }

        writableDatabase.update(
            TABLE,
            values,
            "status IN (?, ?, ?)",
            arrayOf(PREPARING, CONVERTING, SAVING)
        )
    }

    @Synchronized
    fun deleteAllJobs() {
        writableDatabase.delete(TABLE, null, null)
    }

    @Synchronized
    fun deleteSavedJobs() {
        writableDatabase.delete(
            TABLE,
            "status = ?",
            arrayOf(SAVED)
        )
    }
    @Synchronized
fun deleteFinishedJobs(): Int {
    return writableDatabase.delete(
        TABLE,
        "status IN (?, ?, ?, ?)",
        arrayOf(SAVED, FAILED, SAVE_FAILED, CANCELLED)
    )
}

    @Synchronized
    fun addHistory(
        jobId: Long,
        inputName: String,
        convertedAt: Long,
        sizingMode: String,
        resultStatus: String,
        outputName: String?,
        durationMs: Long,
        errorMessage: String?,
        outputDetails: String
    ): Long {
        val values = ContentValues().apply {
            put("job_id", jobId)
            put("input_name", inputName)
            put("converted_at", convertedAt)
            put("sizing_mode", sizingMode)
            put("result_status", resultStatus)

            if (outputName == null) {
                putNull("output_name")
            } else {
                put("output_name", outputName)
            }

            put("duration_ms", durationMs)

            if (errorMessage == null) {
                putNull("error_message")
            } else {
                put("error_message", errorMessage)
            }

            put("output_details", outputDetails)
        }

        return writableDatabase.insert(
            HISTORY_TABLE,
            null,
            values
        )
    }

    @Synchronized
    fun getHistory(): List<ConversionHistoryEntry> {
        val entries = mutableListOf<ConversionHistoryEntry>()

        readableDatabase.query(
            HISTORY_TABLE,
            null,
            null,
            null,
            null,
            null,
            "converted_at DESC, id DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                entries.add(
                    ConversionHistoryEntry(
                        id = cursor.getLong(
                            cursor.getColumnIndexOrThrow("id")
                        ),
                        jobId = cursor.getLong(
                            cursor.getColumnIndexOrThrow("job_id")
                        ),
                        inputName = cursor.getString(
                            cursor.getColumnIndexOrThrow("input_name")
                        ),
                        convertedAt = cursor.getLong(
                            cursor.getColumnIndexOrThrow("converted_at")
                        ),
                        sizingMode = cursor.getString(
                            cursor.getColumnIndexOrThrow("sizing_mode")
                        ),
                        resultStatus = cursor.getString(
                            cursor.getColumnIndexOrThrow("result_status")
                        ),
                        outputName = cursor.getString(
                            cursor.getColumnIndexOrThrow("output_name")
                        ),
                        durationMs = cursor.getLong(
                            cursor.getColumnIndexOrThrow("duration_ms")
                        ),
                        errorMessage = cursor.getString(
                            cursor.getColumnIndexOrThrow("error_message")
                        ),
                        outputDetails = cursor.getString(
                            cursor.getColumnIndexOrThrow("output_details")
                        )
                    )
                )
            }
        }

        return entries
    }

    @Synchronized
    fun deleteHistoryBefore(timestamp: Long): Int {
        return writableDatabase.delete(
            HISTORY_TABLE,
            "converted_at < ?",
            arrayOf(timestamp.toString())
        )
    }

    @Synchronized
    fun deleteAllHistory(): Int {
        return writableDatabase.delete(
            HISTORY_TABLE,
            null,
            null
        )
    }
    
    }
    
