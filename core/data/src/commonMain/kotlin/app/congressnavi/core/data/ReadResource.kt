package app.congressnavi.core.data

/** Reads a text file of this module from the class path. */
internal expect fun readResource(path: String): String

/** Undoes zlib. */
internal expect fun inflate(compressed: ByteArray): ByteArray

internal const val RESOURCES = "app/congressnavi/core/data"
