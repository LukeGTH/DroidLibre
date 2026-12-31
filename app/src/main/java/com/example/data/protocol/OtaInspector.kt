package com.example.data.protocol

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.InspectedPackageFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Inspects OTA .zip, .apk, and .img files picked via Android SAF (zero broad storage permissions).
 * Computes real SHA-256 digests and reads AOSP OTA metadata/payload_properties entries.
 */
class OtaInspector(private val context: Context) {

    suspend fun inspect(uri: Uri): Result<InspectedPackageFile> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = uri.lastPathSegment ?: "arquivo"
            var sizeBytes = 0L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }

            val lowerName = displayName.lowercase()
            val isZip = lowerName.endsWith(".zip")
            val isApk = lowerName.endsWith(".apk")
            val isImage = lowerName.endsWith(".img") || lowerName.endsWith(".bin")

            val sha256 = computeSha256(uri) { counted ->
                if (sizeBytes <= 0L) sizeBytes = counted
            }

            val metadata = mutableMapOf<String, String>()
            val payloadProps = mutableMapOf<String, String>()
            var hasUpdaterScript = false
            var entryCount = 0

            if (isZip || isApk) {
                runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        ZipInputStream(stream).use { zis ->
                            while (true) {
                                val entry = zis.nextEntry ?: break
                                entryCount++
                                when (entry.name) {
                                    "META-INF/com/android/metadata" -> {
                                        parseKeyValue(readLimited(zis), metadata)
                                    }
                                    "payload_properties.txt" -> {
                                        parseKeyValue(readLimited(zis), payloadProps)
                                    }
                                    "META-INF/com/google/android/updater-script" -> {
                                        hasUpdaterScript = true
                                    }
                                }
                                zis.closeEntry()
                                if (entryCount >= 5000) break
                            }
                        }
                    }
                }
            }

            InspectedPackageFile(
                uriString = uri.toString(),
                displayName = displayName,
                sizeBytes = sizeBytes,
                sha256 = sha256,
                isZip = isZip,
                isApk = isApk,
                isImage = isImage,
                otaMetadata = metadata,
                payloadProperties = payloadProps,
                hasUpdaterScript = hasUpdaterScript,
                zipEntryCount = entryCount,
            )
        }
    }

    private fun computeSha256(uri: Uri, onTotalCounted: (Long) -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                total += read
            }
        }
        onTotalCounted(total)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readLimited(zis: ZipInputStream, maxBytes: Int = 32 * 1024): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < maxBytes) {
            val read = zis.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toString("UTF-8")
    }

    companion object {
        fun parseKeyValue(raw: String, out: MutableMap<String, String>) {
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
                val idx = trimmed.indexOf('=')
                if (idx > 0) {
                    out[trimmed.substring(0, idx).trim()] = trimmed.substring(idx + 1).trim()
                }
            }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> "%.2f GB".format(gb)
                mb >= 1.0 -> "%.2f MB".format(mb)
                kb >= 1.0 -> "%.1f KB".format(kb)
                else -> "$bytes B"
            }
        }
    }
}
