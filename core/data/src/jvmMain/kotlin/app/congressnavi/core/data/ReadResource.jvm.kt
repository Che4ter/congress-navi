package app.congressnavi.core.data

import java.util.zip.InflaterInputStream

internal actual fun readResource(path: String): String =
    checkNotNull(MapPackLoader::class.java.classLoader?.getResource(path)) { "$path is missing" }.readText()

internal actual fun inflate(compressed: ByteArray): ByteArray = InflaterInputStream(compressed.inputStream()).use { it.readBytes() }
