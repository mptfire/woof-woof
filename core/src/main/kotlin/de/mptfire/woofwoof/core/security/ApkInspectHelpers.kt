package de.mptfire.woofwoof.core.security

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.os.storage.StorageManager
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ApkInspectHelpers {
    private const val APK_SIG_BLOCK_MAGIC_LO = 0x20676953204b5041L // "APK Sig "
    private const val APK_SIG_BLOCK_MAGIC_HI = 0x3234206b636f6c42L // "Block 42"
    private const val ID_V2 = 0x7109871a
    private const val ID_V3 = 0xf05368c0.toInt()
    private const val ID_V3_1 = 0x1b93ad61

    /**
     * Parses the APK Signing Block TLV entries to return the exact
     * highest signature scheme (1, 2, or 3). Never misclassifies
     * v2 as v3 (unlike signingCertificateHistory heuristics).
     */
    fun detectHighestSigScheme(apkFile: File): Int = runCatching {
        RandomAccessFile(apkFile, "r").use { raf ->
            val len = raf.length()
            if (len < 64) return@use 1
            val searchSize = minOf(len, 65557L).toInt()
            val tail = ByteArray(searchSize)
            raf.seek(len - searchSize)
            raf.readFully(tail)
            var eocdPos = -1
            for (i in searchSize - 22 downTo 0) {
                if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4b.toByte() &&
                    tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                ) {
                    eocdPos = i
                    break
                }
            }
            if (eocdPos < 0) return@use 1
            val cdOffset = ByteBuffer.wrap(tail, eocdPos + 16, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            if (cdOffset < 32 || cdOffset > len) return@use 1

            val footer = ByteArray(24)
            raf.seek(cdOffset - 24)
            raf.readFully(footer)
            val fb = ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN)
            val blockSize = fb.long
            val magicLo = fb.long
            val magicHi = fb.long
            if (magicLo != APK_SIG_BLOCK_MAGIC_LO || magicHi != APK_SIG_BLOCK_MAGIC_HI) return@use 1
            if (blockSize < 24 || blockSize > cdOffset) return@use 1

            val pairsStart = cdOffset - blockSize
            val pairsLen = (blockSize - 24).toInt()
            if (pairsLen <= 0 || pairsLen > 4 * 1024 * 1024) return@use 1
            val pairs = ByteArray(pairsLen)
            raf.seek(pairsStart)
            raf.readFully(pairs)

            val pb = ByteBuffer.wrap(pairs).order(ByteOrder.LITTLE_ENDIAN)
            var highest = 1
            while (pb.remaining() >= 12) {
                val entryLen = pb.long
                if (entryLen < 4 || entryLen > pb.remaining()) break
                val id = pb.int
                when (id) {
                    ID_V3, ID_V3_1 -> highest = maxOf(highest, 3)
                    ID_V2 -> highest = maxOf(highest, 2)
                }
                pb.position(pb.position() + (entryLen - 4).toInt())
            }
            highest
        }
    }.getOrDefault(1)

    /**
     * Usage Access check — checkOpNoThrow undeprecated on API 36;
     * MODE_DEFAULT falls back to permission check.
     */
    fun hasUsageStatsAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT ->
                context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            else -> false
        }
    }

    /** appBytes + dataBytes — requires Usage Access (special access). */
    fun queryTotalStorageBytes(context: Context, packageName: String): Long? {
        if (!hasUsageStatsAccess(context)) return null
        return runCatching {
            val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val stats = ssm.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle()
            )
            stats.appBytes + stats.dataBytes
        }.getOrNull()
    }
}
