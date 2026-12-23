package page.nostos.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File

/** Reads the free byte count of the volume that holds a directory. */
interface DiskSpaceChecker {
    fun availableBytes(directory: File): Long
}

/**
 * Uses StatFs and StorageManager allocatable bytes, with a File fallback where
 * a platform shadow (Robolectric) reports no size.
 */
class AndroidDiskSpaceChecker(
    private val context: Context? = null,
) : DiskSpaceChecker {
    override fun availableBytes(directory: File): Long {
        val existing = if (directory.exists()) directory else directory.parentFile ?: directory
        val statBytes =
            runCatching {
                StatFs(existing.absolutePath).availableBytes
            }.getOrDefault(0L)
        if (statBytes > 0L) return statBytes
        val storageManager = context?.applicationContext?.getSystemService(StorageManager::class.java)
        if (storageManager != null) {
            val allocatable =
                runCatching {
                    storageManager.getAllocatableBytes(storageManager.getUuidForPath(existing))
                }.getOrDefault(0L)
            if (allocatable > 0L) return allocatable
        }
        return fallbackUsableSpace(existing)
    }

    @SuppressLint("UsableSpace")
    private fun fallbackUsableSpace(file: File): Long = runCatching { file.usableSpace }.getOrDefault(0L)
}

/** Tells whether the current default network is metered (cellular). */
interface DownloadNetworkChecker {
    fun isMetered(): Boolean
}

/**
 * Reports metered only for a live network that says it is metered. With no
 * network or an unknown network, downloads attempt normally and fail offline.
 */
class AndroidDownloadNetworkChecker(
    context: Context,
) : DownloadNetworkChecker {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override fun isMetered(): Boolean {
        val manager = connectivity ?: return false
        val network = runCatching { manager.activeNetwork }.getOrNull() ?: return false
        val capabilities = runCatching { manager.getNetworkCapabilities(network) }.getOrNull() ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
