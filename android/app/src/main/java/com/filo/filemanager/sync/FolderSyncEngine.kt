package com.filo.filemanager.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class SyncMode(val label: String) {
    ONE_WAY("One-way backup"),
    MIRROR("Mirror (remove extras)")
}

enum class ConflictPolicy(val label: String) {
    KEEP_NEWER("Keep newer"),
    OVERWRITE("Always overwrite"),
    SKIP_EXISTING("Skip existing")
}

enum class SyncSchedule(val label: String, val hours: Long) {
    OFF("Manual only", 0L),
    DAILY("Daily", 24L),
    WEEKLY("Weekly", 168L)
}

data class FolderSyncRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourcePath: String,
    val destPath: String,
    val mode: SyncMode = SyncMode.ONE_WAY,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.KEEP_NEWER,
    val schedule: SyncSchedule = SyncSchedule.OFF,
    val lastSyncMs: Long = 0L,
    val lastSummary: String = ""
)

data class SyncReport(
    val toCopy: Int,
    val toUpdate: Int,
    val toSkip: Int,
    val toDelete: Int,
    val bytesTransferred: Long,
    val errors: Int = 0
) {
    fun summary(): String = buildString {
        append("$toCopy copied, $toUpdate updated, $toSkip skipped")
        if (toDelete > 0) append(", $toDelete removed")
        if (errors > 0) append(", $errors errors")
    }
}

object FolderSyncEngine {
    private const val PREFS_NAME = "filo_folder_sync"
    private const val KEY_RULES = "sync_rules_json"
    private const val UNIQUE_WORK_NAME = "filo_periodic_folder_sync"

    fun loadRules(context: Context): List<FolderSyncRule> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RULES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        FolderSyncRule(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", "Backup"),
                            sourcePath = o.optString("src"),
                            destPath = o.optString("dst"),
                            mode = runCatching { SyncMode.valueOf(o.optString("mode")) }.getOrDefault(SyncMode.ONE_WAY),
                            conflictPolicy = runCatching { ConflictPolicy.valueOf(o.optString("conflict")) }.getOrDefault(ConflictPolicy.KEEP_NEWER),
                            schedule = runCatching { SyncSchedule.valueOf(o.optString("schedule")) }.getOrDefault(SyncSchedule.OFF),
                            lastSyncMs = o.optLong("lastSyncMs", 0L),
                            lastSummary = o.optString("lastSummary", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveRules(context: Context, rules: List<FolderSyncRule>) {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("src", r.sourcePath)
                    put("dst", r.destPath)
                    put("mode", r.mode.name)
                    put("conflict", r.conflictPolicy.name)
                    put("schedule", r.schedule.name)
                    put("lastSyncMs", r.lastSyncMs)
                    put("lastSummary", r.lastSummary)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RULES, arr.toString())
            .apply()
        rescheduleWorker(context, rules)
    }

    fun rescheduleWorker(context: Context, rules: List<FolderSyncRule>) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val minHours = rules.map { it.schedule.hours }.filter { it > 0L }.minOrNull()
        if (minHours == null) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
        } else {
            val req = PeriodicWorkRequestBuilder<FolderSyncWorker>(minHours, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }

    suspend fun runSync(rule: FolderSyncRule, dryRun: Boolean = false): SyncReport = withContext(Dispatchers.IO) {
        val srcRoot = File(rule.sourcePath)
        val dstRoot = File(rule.destPath)
        if (!srcRoot.exists() || !srcRoot.isDirectory) {
            return@withContext SyncReport(0, 0, 0, 0, 0L, errors = 1)
        }
        if (!dryRun && !dstRoot.exists()) dstRoot.mkdirs()

        var toCopy = 0
        var toUpdate = 0
        var toSkip = 0
        var toDelete = 0
        var bytes = 0L
        var errors = 0
        val seenRelative = HashSet<String>()

        srcRoot.walkTopDown().forEach { src ->
            if (src == srcRoot) return@forEach
            val rel = src.relativeTo(srcRoot).path
            seenRelative.add(rel)
            val dst = File(dstRoot, rel)
            if (src.isDirectory) {
                if (!dryRun && !dst.exists()) dst.mkdirs()
                return@forEach
            }
            if (!dst.exists()) {
                toCopy++
                bytes += src.length()
                if (!dryRun) {
                    runCatching {
                        dst.parentFile?.mkdirs()
                        src.copyTo(dst, overwrite = true)
                        dst.setLastModified(src.lastModified())
                    }.onFailure { errors++ }
                }
            } else {
                val shouldUpdate = when (rule.conflictPolicy) {
                    ConflictPolicy.KEEP_NEWER -> src.lastModified() > dst.lastModified() + 1000L || src.length() != dst.length()
                    ConflictPolicy.OVERWRITE -> true
                    ConflictPolicy.SKIP_EXISTING -> false
                }
                if (shouldUpdate) {
                    toUpdate++
                    bytes += src.length()
                    if (!dryRun) {
                        runCatching {
                            src.copyTo(dst, overwrite = true)
                            dst.setLastModified(src.lastModified())
                        }.onFailure { errors++ }
                    }
                } else {
                    toSkip++
                }
            }
        }

        if (rule.mode == SyncMode.MIRROR && dstRoot.exists()) {
            dstRoot.walkBottomUp().forEach { dst ->
                if (dst == dstRoot) return@forEach
                val rel = dst.relativeTo(dstRoot).path
                if (rel !in seenRelative) {
                    toDelete++
                    if (!dryRun) {
                        runCatching { dst.deleteRecursively() }.onFailure { errors++ }
                    }
                }
            }
        }

        SyncReport(toCopy, toUpdate, toSkip, toDelete, bytes, errors)
    }
}

class FolderSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val rules = FolderSyncEngine.loadRules(applicationContext)
        val updated = rules.map { rule ->
            if (rule.schedule == SyncSchedule.OFF) rule
            else {
                val report = FolderSyncEngine.runSync(rule, dryRun = false)
                rule.copy(lastSyncMs = System.currentTimeMillis(), lastSummary = report.summary())
            }
        }
        FolderSyncEngine.saveRules(applicationContext, updated)
        return Result.success()
    }
}
