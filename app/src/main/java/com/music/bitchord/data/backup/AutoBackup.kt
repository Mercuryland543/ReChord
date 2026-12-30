package com.music.bitchord.data.backup

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.data.canvas.CanvasStore
import com.music.bitchord.data.stats.Backup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Settings → Backup: a [Backup] made every day without being asked for, in a
 * folder the listener chose, in a file of theirs in the cloud, or in both.
 *
 * The folder keeps the last [KEPT] copies this install made, and never touches
 * one it didn't make: on a new phone, the copies in the folder are the old
 * phone's, and all there is of it. The cloud gets a single file, written over
 * each time, because Drive and its like hand out a file but not a folder.
 *
 * Animated covers are gigabytes that hardly ever change, so they are not in
 * the copies. They go one by one into a folder beside them, each only once.
 *
 * Its own preference file, not AppSettings': a restore replaces that wholesale,
 * and leave to use a folder belongs to this phone.
 */
internal object AutoBackup {

    data class Settings(
        val folder: String? = null,
        val folderName: String = "",
        val cloud: String? = null,
        val cloudName: String = "",
        val withCovers: Boolean = false,
        val lastAt: Long = 0L,
        /** Why the last run failed, until one works. */
        val lastError: String? = null,
    ) {
        val on: Boolean get() = folder != null || cloud != null
    }

    sealed interface Progress {
        data object Idle : Progress
        data object Saving : Progress
        data class Covers(val done: Int, val total: Int) : Progress
    }

    /** A copy found in the folder. */
    data class Found(val uri: Uri, val at: Long)

    private const val TAG = "AutoBackup"
    private const val PREFS = "bitchord_auto_backup"
    private const val KEY_FOLDER = "folder"
    private const val KEY_FOLDER_NAME = "folder_name"
    private const val KEY_CLOUD = "cloud"
    private const val KEY_CLOUD_NAME = "cloud_name"
    private const val KEY_COVERS = "with_covers"
    private const val KEY_LAST_AT = "last_at"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_OWN = "own_copies"

    private const val DAILY_WORK = "auto-backup"
    private const val NOW_WORK = "auto-backup-now"
    private const val COVERS_WORK = "auto-backup-restore-covers"
    internal const val KEY_RESTORE = "restore_covers"

    /** Copies of this install's own to keep in the folder. */
    internal const val KEPT = 7
    private const val ZIP = "application/zip"
    private const val BINARY = "application/octet-stream"

    /** Its name in the folder, where the listener sees it. */
    private const val COVERS_FOLDER = "animated-covers"
    private const val EXPECTED_FILE = "restored-animated-covers.json"
    private val OVERDUE_MS = TimeUnit.HOURS.toMillis(26)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val recordsSerializer = ListSerializer(CanvasStore.Record.serializer())
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _progress = MutableStateFlow<Progress>(Progress.Idle)
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /**
     * Reads the settings. The daily work was scheduled when they were made, and
     * outlives the app; but some phones stop a closed app's work altogether, so
     * a copy more than a day late is made when the app is next opened.
     */
    fun init(context: Context) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = read()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val state = _settings.value
                if (!state.on || System.currentTimeMillis() - state.lastAt < OVERDUE_MS) return
                scope.launch { runCatching { enqueue(app, NOW_WORK, restore = false, ExistingWorkPolicy.KEEP) } }
            }
        })
    }

    // ---- Settings -----------------------------------------------------------

    /**
     * Saves to the folder [tree] from now on. Returns the newest copy already
     * in it that this install didn't make, for the listener to be asked about;
     * with none, the first copy is made straight away.
     */
    suspend fun useFolder(context: Context, tree: Uri): Found? = withContext(Dispatchers.IO) {
        context.contentResolver.takePersistableUriPermission(tree, READ_WRITE)
        val folder = BackupFolder(context, tree)
        val inside = folder.list()
        release(context, _settings.value.folder?.takeIf { it != tree.toString() })
        change {
            putString(KEY_FOLDER, tree.toString())
            putString(KEY_FOLDER_NAME, folder.name())
            if (COVERS_FOLDER in inside) putBoolean(KEY_COVERS, true)
        }
        schedule(context)
        // A backup brought in as a file listed these, and here is where they are.
        if (COVERS_FOLDER in inside && File(context.filesDir, EXPECTED_FILE).exists()) enqueue(context, COVERS_WORK, restore = true)
        newest(inside, except = own()).also { if (it == null) saveNow(context) }
    }

    suspend fun useCloudFile(context: Context, file: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.takePersistableUriPermission(file, READ_WRITE)
        release(context, _settings.value.cloud?.takeIf { it != file.toString() })
        change {
            putString(KEY_CLOUD, file.toString())
            putString(KEY_CLOUD_NAME, documentName(context, file).orEmpty())
        }
        schedule(context)
        saveNow(context)
    }

    /** Stops saving to the folder. The copies in it stay. */
    fun forgetFolder(context: Context) = forget(context, _settings.value.folder, KEY_FOLDER, KEY_FOLDER_NAME)

    fun forgetCloudFile(context: Context) = forget(context, _settings.value.cloud, KEY_CLOUD, KEY_CLOUD_NAME)

    fun setWithCovers(context: Context, on: Boolean) {
        change { putBoolean(KEY_COVERS, on) }
        if (on) saveNow(context)
    }

    private fun forget(context: Context, uri: String?, vararg keys: String) {
        change {
            keys.forEach(::remove)
            remove(KEY_LAST_ERROR)
        }
        release(context, uri)
        if (!_settings.value.on) WorkManager.getInstance(context).cancelUniqueWork(DAILY_WORK)
    }

    private fun release(context: Context, uri: String?) {
        if (uri == null) return
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), READ_WRITE) }
    }

    /** The newest copy in the folder, whoever made it. */
    suspend fun newestInFolder(context: Context): Found? = withContext(Dispatchers.IO) {
        val tree = _settings.value.folder ?: return@withContext null
        newest(BackupFolder(context, Uri.parse(tree)).list(), except = emptySet())
    }

    // ---- Saving -------------------------------------------------------------

    fun saveNow(context: Context) = enqueue(context, NOW_WORK, restore = false)

    /** Everything one run does, on [AutoBackupWorker]. Returns whether it all worked. */
    suspend fun run(context: Context): Boolean = running.withLock {
        val state = _settings.value
        if (!state.on) return true
        try {
            _progress.value = Progress.Saving
            val made = Backup.prepare(context)
            val errors = try {
                // Each on its own: a memory card that was taken out must not cost the copy in the cloud.
                listOfNotNull(
                    state.folder?.let { attempt { saveToFolder(context, Uri.parse(it), made.file) } },
                    state.cloud?.let { attempt { Backup.copyTo(context, made.file, Uri.parse(it)) } },
                )
            } finally {
                made.file.delete()
            }
            // Said now rather than after the covers, which can take a while and don't change it.
            if (errors.isEmpty()) change { putLong(KEY_LAST_AT, System.currentTimeMillis()) }
            val coversError = if (state.withCovers && state.folder != null && errors.isEmpty()) {
                attempt { saveCovers(context, Uri.parse(state.folder)) }
            } else {
                null
            }
            finish(errors.firstOrNull() ?: coversError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            finish(describe(e))
        } finally {
            _progress.value = Progress.Idle
        }
    }

    private fun finish(error: String?): Boolean {
        change { putString(KEY_LAST_ERROR, error) }
        return error == null
    }

    private inline fun attempt(block: () -> Unit): String? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "not saved: ${e.javaClass.simpleName}")
        describe(e)
    }

    private fun describe(e: Exception): String = e.message ?: e.javaClass.simpleName

    private fun saveToFolder(context: Context, tree: Uri, file: File) {
        val folder = BackupFolder(context, tree)
        val name = Backup.datedName()
        val target = folder.create(folder.root, name, ZIP)
        try {
            Backup.copyTo(context, file, target)
        } catch (e: Exception) {
            folder.delete(target)
            throw e
        }
        val inside = folder.list()
        val own = own() + (inside.entries.firstOrNull { it.value.uri == target }?.key ?: name)
        val old = outdated(own, inside.keys)
        old.forEach { stale -> inside[stale]?.let { folder.delete(it.uri) } }
        change { putStringSet(KEY_OWN, own.filterTo(HashSet()) { it in inside && it !in old }) }
    }

    private suspend fun saveCovers(context: Context, tree: Uri) {
        val folder = BackupFolder(context, tree)
        val dir = folder.list()[COVERS_FOLDER]?.id ?: folder.createFolder(COVERS_FOLDER)
        val there = folder.list(dir)
        // One of another size was cut short: written again, whole.
        val missing = CanvasLibrary.clipFiles().filter { there[it.name]?.size != it.length() }
        missing.forEachIndexed { index, clip ->
            currentCoroutineContext().ensureActive()
            _progress.value = Progress.Covers(index, missing.size)
            there[clip.name]?.let { folder.delete(it.uri) }
            val target = folder.create(dir, clip.name, BINARY)
            try {
                Backup.copyTo(context, clip, target)
            } catch (e: Exception) {
                folder.delete(target)
                // Replaced by a newer one while this ran.
                if (clip.exists()) throw e
            }
        }
    }

    // ---- Restoring ----------------------------------------------------------

    /** Notes which animated covers a restored backup listed, for [restoreCovers] to bring from a folder. */
    fun expectCovers(context: Context, records: List<CanvasStore.Record>) {
        val file = File(context.filesDir, EXPECTED_FILE)
        if (records.isEmpty()) file.delete() else file.writeText(json.encodeToString(recordsSerializer, records))
    }

    suspend fun restore(context: Context, found: Found): Result<Backup.Summary> = running.withLock {
        Backup.importFrom(context, found.uri).onSuccess { enqueue(context, COVERS_WORK, restore = true) }
    }

    /** Copies what [expectCovers] noted from the folder to the phone. Picks up where it was stopped. */
    suspend fun restoreCovers(context: Context): Boolean = running.withLock {
        val expected = File(context.filesDir, EXPECTED_FILE)
        val tree = _settings.value.folder
        if (tree == null || !expected.exists()) return true
        try {
            val records = json.decodeFromString(recordsSerializer, expected.readText())
            val folder = BackupFolder(context, Uri.parse(tree))
            val there = folder.list()[COVERS_FOLDER]?.let { folder.list(it.id) }.orEmpty()
            records.forEachIndexed { index, record ->
                currentCoroutineContext().ensureActive()
                _progress.value = Progress.Covers(index, records.size)
                check(CanvasLibrary.hasRoom()) { "Not enough free space for the animated covers" }
                CanvasLibrary.restore(record) { name, into ->
                    val clip = there[name] ?: return@restore false
                    context.contentResolver.openInputStream(clip.uri)
                        ?.use { input -> into.outputStream().use { input.copyTo(it) } }
                    into.length() == clip.size
                }
            }
            expected.delete()
            change { remove(KEY_LAST_ERROR) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            change { putString(KEY_LAST_ERROR, describe(e)) }
            false
        } finally {
            _progress.value = Progress.Idle
        }
    }

    // ---- Choosing -----------------------------------------------------------

    /** Of this install's [own] copies that are still [inside] the folder, all but the newest [KEPT]. */
    internal fun outdated(own: Set<String>, inside: Set<String>): Set<String> =
        own.filter { it in inside }.sortedDescending().drop(KEPT).toSet()

    internal fun newest(inside: Map<String, BackupFolder.Entry>, except: Set<String>): Found? = inside
        .filterKeys { it.startsWith(Backup.NAME_PREFIX) && it.endsWith(".zip") && it !in except }
        .filterValues { it.size > 0L }
        .maxByOrNull { it.key }
        ?.value?.let { Found(it.uri, it.modified) }

    // ---- Plumbing -----------------------------------------------------------

    private fun own(): Set<String> = prefs.getStringSet(KEY_OWN, null).orEmpty()

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun enqueue(
        context: Context,
        name: String,
        restore: Boolean,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE,
    ) {
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(workDataOf(KEY_RESTORE to restore))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
    }

    private fun change(edit: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = edit)
        _settings.value = read()
    }

    private fun read() = Settings(
        folder = prefs.getString(KEY_FOLDER, null),
        folderName = prefs.getString(KEY_FOLDER_NAME, null).orEmpty(),
        cloud = prefs.getString(KEY_CLOUD, null),
        cloudName = prefs.getString(KEY_CLOUD_NAME, null).orEmpty(),
        withCovers = prefs.getBoolean(KEY_COVERS, false),
        lastAt = prefs.getLong(KEY_LAST_AT, 0L),
        lastError = prefs.getString(KEY_LAST_ERROR, null),
    )

    private const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
}

/** One run of [AutoBackup]: a copy out, or a restored backup's animated covers in. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val worked = if (inputData.getBoolean(AutoBackup.KEY_RESTORE, false)) {
            AutoBackup.restoreCovers(applicationContext)
        } else {
            AutoBackup.run(applicationContext)
        }
        return when {
            worked -> Result.success()
            runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }
}
