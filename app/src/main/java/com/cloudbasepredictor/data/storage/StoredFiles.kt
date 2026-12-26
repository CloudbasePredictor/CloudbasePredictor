package com.cloudbasepredictor.data.storage

import timber.log.Timber
import java.io.File

/** The content of [file], or null when it is missing or cannot be read. */
internal fun readOrNull(file: File): ByteArray? =
    runCatching { file.takeIf(File::isFile)?.readBytes() }.rethrowError().getOrNull()

/** Only exceptions mean an unusable file; an [Error] such as [OutOfMemoryError] must not be hidden. */
internal fun <T> Result<T>.rethrowError(): Result<T> = onFailure { if (it is Error) throw it }

/** Replaces [file] with [bytes]; returns false, leaving no partial file, when that fails, as on a full device. */
internal fun writeAtomically(file: File, bytes: ByteArray): Boolean {
    val temporary = File(file.parentFile, "${file.name}.tmp")
    val stored = runCatching {
        file.parentFile?.mkdirs()
        temporary.writeBytes(bytes)
        temporary.renameTo(file)
    }.rethrowError().onFailure { error -> Timber.w(error, "Could not store %s", file.name) }.getOrDefault(false)
    if (!stored) temporary.delete()
    return stored
}
