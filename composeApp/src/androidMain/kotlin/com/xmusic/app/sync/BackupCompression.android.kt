package com.xmusic.app.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal actual fun gzipCompress(data: ByteArray): ByteArray {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { gzip ->
        gzip.write(data)
    }
    return output.toByteArray()
}

internal actual fun gzipDecompress(data: ByteArray, maxBytes: Int): ByteArray? {
    return runCatching {
        GZIPInputStream(ByteArrayInputStream(data)).use { gzip ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = gzip.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }.getOrNull()
}
