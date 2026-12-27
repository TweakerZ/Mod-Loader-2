package com.modloader.xtools.core

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.winlator.XServerDisplayActivity
import com.winlator.container.Container
import com.winlator.container.ContainerManager
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import com.winlator.xenvironment.RootFSInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * First-run setup for the Winlator engine, and the launch of a tool inside it.
 *
 * Winlator normally runs these three steps from its own launcher: unpack the
 * root filesystem, create a container, start the X server. This app has its
 * own screen, so the steps live here instead.
 */
object EngineInstaller {

    private const val CONTAINER_NAME = "Alliance"
    private const val CLEAR_PENDING = "clear-engine-pending"

    /** Serializes the two ways the engine is deleted, so they cannot overlap. */
    private val clearLock = Any()

    /** Winlator screen option. Portrait, 720 wide. */
    const val SCREEN_SIZE = "720x1280"

    /**
     * The engine is fixed to one configuration: Vortek and Gladio, the pair it
     * ships with and the one tested with the tool, and the Box64 stability
     * preset, which is what a translation layer for old Windows tools wants.
     */
    const val GRAPHICS_DRIVER = "vortek,gladio"
    const val BOX64_PRESET = "STABILITY"

    const val WINE_DEBUG = "err+all,fixme-all"

    fun isRootfsReady(context: Context): Boolean {
        val rootFS = RootFS.find(context)
        return rootFS.isValid && rootFS.version >= RootFSInstaller.LATEST_VERSION.toInt()
    }

    fun rootfsDir(context: Context): File = RootFS.find(context).rootDir

    fun winePrefixDir(context: Context): File = File(rootfsDir(context), RootFS.WINEPREFIX)

    /**
     * Marks the engine for removal after the current run.
     *
     * The delete cannot happen here: the exit path calls
     * [com.winlator.core.AppUtils.restartApplication], which kills the process
     * immediately. The next start reads the marker and deletes what it names.
     */
    @JvmStatic
    fun requestClear(context: Context) {
        runCatching { File(context.filesDir, CLEAR_PENDING).writeText("1") }
    }

    /** Applies a clear requested by the previous run, if there is one. */
    @JvmStatic
    fun applyPendingClear(context: Context): Boolean = synchronized(clearLock) {
        val pending = File(context.filesDir, CLEAR_PENDING)
        if (pending.isFile) {
            pending.delete()
            removeRootfsLocked(context)
            true
        }
        else false
    }

    /**
     * Removes the unpacked rootfs. The Wine prefix and the container live inside
     * it, so they go with it; the game folder and Nemesis output do not.
     */
    @JvmStatic
    fun removeRootfs(context: Context): Boolean = synchronized(clearLock) {
        removeRootfsLocked(context)
    }

    private fun removeRootfsLocked(context: Context): Boolean {
        // The marker first, so an interrupted delete still forces a fresh unpack.
        File(context.filesDir, "rootfs-unpacked-" + RootFSInstaller.LATEST_VERSION).delete()
        val root = RootFS.find(context).rootDir
        FileUtils.delete(root)
        return !root.exists()
    }

    /** Bytes the unpacked engine occupies, counting a linked file only once. */
    @JvmStatic
    fun rootfsSize(context: Context): Long {
        val root = RootFS.find(context).rootDir
        if (!root.isDirectory) return 0L

        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(root)

        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            dir.listFiles()?.forEach { file ->
                if (Files.isSymbolicLink(file.toPath())) return@forEach
                if (file.isDirectory) stack.addLast(file) else if (file.isFile) total += file.length()
            }
        }
        return total
    }

    /** Unpacks the root filesystem asset, then rewrites the baked-in paths. */
    suspend fun installRootfs(context: Context, onProgress: (Int) -> Unit = {}) {
        withContext(Dispatchers.IO) {
            val rootFS = RootFS.find(context)
            val rootDir = rootFS.rootDir
            val main = Handler(Looper.getMainLooper())

            // Recorded outside the rootfs, so a rewrite that is interrupted
            // does not cost the unpack again.
            val unpacked = File(context.filesDir, "rootfs-unpacked-" + RootFSInstaller.LATEST_VERSION)

            if (!unpacked.isFile) {
                clearRootDir(rootDir)

                val total = TarCompressorUtils.getContentLength(
                    TarCompressorUtils.Type.ZSTD, context, RootFSInstaller.FILENAME, rootDir
                )
                val done = AtomicLong()
                var lastPercent = -1

                val ok = TarCompressorUtils.extract(
                    TarCompressorUtils.Type.ZSTD, context, RootFSInstaller.FILENAME, rootDir
                ) { file, size ->
                    if (size > 0 && total > 0) {
                        val percent = ((done.addAndGet(size) * 100L) / total).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            main.post { onProgress(percent) }
                        }
                    }
                    file
                }

                if (!ok) error("Could not unpack the engine files")
                unpacked.writeText("ok")
            }

            // Wine and box64 name the upstream data directory; rewrite it before
            // anything tries to exec box64 or start wineserver.
            main.post { onProgress(-1) }
            RootFSPaths.patchTree(context)

            rootFS.createRFSVersionFile(RootFSInstaller.LATEST_VERSION.toInt())
        }
    }

    /**
     * The single container this app uses, with Winlator's defaults.
     *
     * Must be called on the main thread: Winlator builds the result callback on
     * a Handler for the calling thread, so calling it from a worker throws
     * before any container exists.
     */
    suspend fun ensureContainer(context: Context): Container? {
        val manager = ContainerManager(context)
        manager.containers.firstOrNull()?.let { container ->
            var changed = false
            if (container.screenSize != SCREEN_SIZE) {
                container.screenSize = SCREEN_SIZE
                changed = true
            }

            // Wine runs with its errors silenced by the activity, which leaves a
            // failed launch with nothing to read. Keep the errors in the guest
            // log, which the screen and adb can both show.
            val envVars = com.winlator.core.EnvVars(container.envVars)
            if (envVars.get("WINEDEBUG") != WINE_DEBUG) {
                envVars.put("WINEDEBUG", WINE_DEBUG)
                container.envVars = envVars.toString()
                changed = true
            }

            if (container.graphicsDriver != GRAPHICS_DRIVER) {
                container.graphicsDriver = GRAPHICS_DRIVER
                changed = true
            }
            if (container.box64Preset != BOX64_PRESET) {
                container.box64Preset = BOX64_PRESET
                changed = true
            }

            if (changed) container.saveData()
            return container
        }

        val data = JSONObject().apply {
            put("name", CONTAINER_NAME)
            put("screenSize", SCREEN_SIZE)
            put("graphicsDriver", GRAPHICS_DRIVER)
            put("box64Preset", BOX64_PRESET)
        }

        return suspendCancellableCoroutine { continuation ->
            manager.createContainerAsync(data) { container ->
                continuation.resume(container)
            }
        }
    }

    /** Opens the X server with [exe] as the guest program, in portrait. */
    fun launchTool(context: Context, containerId: Int, exe: File, args: String = "") {
        context.startActivity(Intent(context, XServerDisplayActivity::class.java).apply {
            putExtra("container_id", containerId)
            putExtra("exec_path", exe.absolutePath)
            if (args.isNotBlank()) putExtra("exec_args", args.trim())
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        })
    }

    /** Opens the container's Windows desktop, with Winlator's default shell. */
    fun launchDesktop(context: Context, containerId: Int) {
        context.startActivity(Intent(context, XServerDisplayActivity::class.java).apply {
            putExtra("container_id", containerId)
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        })
    }

    /** Keeps home/ and the installed Wine, drops the rest, like Winlator's installer. */
    private fun clearRootDir(rootDir: File) {
        if (!rootDir.isDirectory) {
            rootDir.mkdirs()
            return
        }

        rootDir.listFiles()?.forEach { file ->
            if (file.isDirectory) {
                when (file.name) {
                    "home" -> return@forEach
                    "opt" -> {
                        file.listFiles()?.forEach { opt ->
                            if (opt.name != "installed-wine") FileUtils.delete(opt)
                        }
                        return@forEach
                    }
                }
            }
            FileUtils.delete(file)
        }
    }
}