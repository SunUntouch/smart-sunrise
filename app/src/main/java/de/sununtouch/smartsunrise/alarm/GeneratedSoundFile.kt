package de.sununtouch.smartsunrise.alarm

import android.content.Context
import de.sununtouch.smartsunrise.domain.GeneratedVoice
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns a [GeneratedVoice] into a file that a player can open. Files stay in device-protected storage, so
 * that an alarm before the first unlock finds them, and a missing file is simply written again.
 */
internal object GeneratedSoundFile {
    private const val FOLDER = "generated"
    private const val KEPT_FILES = 6

    /** Raised when the same settings start to give another sound, so that no old file stays in use. */
    private const val RENDER_VERSION = 2
    private const val HEADER_BYTES = 44

    /** Takes about a second if the file does not exist yet, so this must not run on the main thread. */
    fun fileFor(context: Context, voice: GeneratedVoice): File {
        val folder = File(context.createDeviceProtectedStorageContext().filesDir, FOLDER).apply { mkdirs() }
        val file = File(folder, "${RENDER_VERSION}_${voice.toUri().hashCode().toUInt()}.wav")
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }

        // Written under another name first, so that a crash cannot leave a broken file behind.
        val temporary = File(folder, "${file.name}.tmp")
        temporary.writeBytes(wavBytes(voice.render()))
        temporary.renameTo(file)
        removeOldFiles(folder)
        return file
    }

    private fun removeOldFiles(folder: File) {
        folder.listFiles().orEmpty()
            .sortedByDescending(File::lastModified)
            .drop(KEPT_FILES)
            .forEach(File::delete)
    }

    private fun wavBytes(samples: ShortArray): ByteArray {
        val dataBytes = samples.size * Short.SIZE_BYTES
        val buffer = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(HEADER_BYTES - 8 + dataBytes).put("WAVEfmt ".toByteArray())
        buffer.putInt(16).putShort(1).putShort(1)
        buffer.putInt(GeneratedVoice.SAMPLE_RATE).putInt(GeneratedVoice.SAMPLE_RATE * Short.SIZE_BYTES)
        buffer.putShort(Short.SIZE_BYTES.toShort()).putShort(Short.SIZE_BITS.toShort())
        buffer.put("data".toByteArray()).putInt(dataBytes)
        samples.forEach(buffer::putShort)
        return buffer.array()
    }
}
