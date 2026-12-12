package com.darkwisp.app.relay

import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException

internal fun ResponseBody.boundedMetadata(limit: Int = 256 * 1024): String {
    if (contentLength() > limit) throw IOException("Metadata size limit")
    val output = ByteArrayOutputStream()
    byteStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n > limit - output.size()) throw IOException("Metadata size limit")
            output.write(buffer, 0, n)
        }
    }
    return output.toString("UTF-8")
}
