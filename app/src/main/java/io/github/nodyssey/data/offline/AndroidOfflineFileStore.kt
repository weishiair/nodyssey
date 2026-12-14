package io.github.nodyssey.data.offline

import android.os.StatFs
import okio.ByteString.Companion.encodeUtf8
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * [OfflineFileStore] on this device's filesystem.
 *
 * SHA-256 of the URL is the file name — see the interface for why the *URL* rather than the bytes.
 *
 * In `:app` rather than in `:shared/androidMain`, which is where the OkHttp half of this package
 * went: [fileOf] is the reason. `OfflineImageInterceptor` hands Coil a `File`, and a `File` is
 * exactly what the contract above cannot promise. That method is this class's own, not the
 * interface's, and its one caller is in this module.
 */
class AndroidOfflineFileStore(
    /** `filesDir/offline`, not `cacheDir` — the system may empty a cache directory at will. */
    private val root: File,
) : OfflineFileStore {
    private val images = File(root, "images")

    // The downloader and Coil share this store. A miss on an empty library costs no hash or stat.
    private val storedNames by lazy {
        ConcurrentHashMap.newKeySet<String>().apply { images.list()?.let { addAll(it) } }
    }

    override fun nameOf(url: String): String = url.encodeUtf8().sha256().hex()

    override fun hasStored(url: String): Boolean = fileOf(url) != null

    /** The stored file for this URL, or null when this device does not have it. */
    fun fileOf(url: String): File? {
        if (storedNames.isEmpty()) return null
        val name = nameOf(url)
        if (name !in storedNames) return null
        return File(images, name).takeIf { it.isFile }
    }

    override fun write(
        name: String,
        bytes: ByteArray,
    ): Long {
        val names = storedNames
        images.mkdirs()
        val file = File(images, name)
        file.writeBytes(bytes)
        names.add(name)
        return file.length()
    }

    override fun sweep(keep: Set<String>) {
        images.listFiles()?.forEach { file ->
            if (file.name !in keep && file.delete()) storedNames.remove(file.name)
        }
    }

    override fun clear() {
        if (images.deleteRecursively()) storedNames.clear()
    }

    /**
     * A reading of exactly zero is folded into "will not say" on purpose. It is what a `StatFs` that
     * cannot model this path answers, and it cannot be told apart from a volume that genuinely has
     * nothing left — so the app declines to guess and lets the write itself be the authority, which
     * it has to be anyway: this class cannot reserve the space between the check and the write.
     */
    override fun freeBytes(): Long? =
        runCatching {
            root.mkdirs()
            StatFs(root.path).availableBytes.takeIf { it > 0 }
        }.getOrNull()

    override fun hasRoomFor(bytes: Long): Boolean {
        val free = freeBytes() ?: return true
        return free - bytes > OfflineFileStore.SPACE_FLOOR_BYTES
    }

    companion object {
        fun of(filesDir: File) = AndroidOfflineFileStore(File(filesDir, "offline"))
    }
}
