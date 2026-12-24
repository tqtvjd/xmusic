package com.xmusic.core.source

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

internal actual fun inflateZlib(compressed: ByteArray, maxOutputBytes: Int): ByteArray? {
    if (compressed.isEmpty() || maxOutputBytes <= 0) return null
    val inflater = Inflater()
    return try {
        inflater.setInput(compressed)
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
            } else {
                total += count
                if (total > maxOutputBytes) return null
                output.write(buffer, 0, count)
            }
        }
        output.toByteArray()
    } catch (_: Exception) {
        null
    } finally {
        inflater.end()
    }
}
