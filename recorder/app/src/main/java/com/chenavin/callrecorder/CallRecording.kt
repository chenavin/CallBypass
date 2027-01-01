package com.chenavin.callrecorder

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.max

/**
 * One recording: microphone to an .m4a file in Recordings/Call Recordings.
 *
 * VOICE_RECOGNITION is required: it is the one source Android leaves unmuted for an
 * accessibility service during a call. Any other source records silence.
 */
class CallRecording(private val context: Context, private val onDone: (Result) -> Unit) {

    /** [uri] is null if nothing was saved. [mutedPercent]: how much of it Android muted. */
    class Result(val name: String, val uri: Uri?, val seconds: Int, val mutedPercent: Int, val error: String?)

    @Volatile
    private var running = false

    /** Opens the microphone. Throws if it can't. [onDone] is called later, on the recording thread. */
    @SuppressLint("MissingPermission") // the screen asks for it before Record is enabled
    fun start() {
        val minBytes = AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val mic = AudioRecord.Builder()
            .setContext(context)
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
            )
            .setBufferSizeInBytes(max(minBytes * 4, RATE)) // at least half a second
            .build()
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone is busy" }
        } catch (e: Exception) {
            mic.release()
            throw e
        }
        running = true
        Thread({ onDone(record(mic)) }, "CallRecording").start()
    }

    fun stop() {
        running = false
    }

    private fun record(mic: AudioRecord): Result {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val name = "Call " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss")) + ".m4a"
        val resolver = context.contentResolver
        var uri: Uri? = null
        var frames = 0L
        var mutedFrames = 0L
        var heardSound = false
        var error: String? = null
        try {
            uri = resolver.insert(
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_RECORDINGS}/$FOLDER")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                },
            ) ?: error("could not create the file")
            resolver.openFileDescriptor(uri, "rw")!!.use { file ->
                val writer = M4aWriter(file.fileDescriptor, RATE, BITRATE)
                try {
                    val gain = GainProcessor(RATE, MAX_GAIN_DB)
                    val buffer = ShortArray(RATE / 50) // 20 ms
                    var muted = false
                    var untilCheck = 0
                    while (running) {
                        val n = mic.read(buffer, 0, buffer.size)
                        if (n < 0) error("the microphone stopped (code $n)")
                        if (untilCheck <= 0) {
                            muted = mic.activeRecordingConfiguration?.isClientSilenced == true
                            untilCheck = RATE
                        }
                        untilCheck -= n
                        frames += n
                        if (muted) mutedFrames += n
                        if (!heardSound) heardSound = (0 until n).any { buffer[it].toInt() != 0 }
                        gain.process(buffer, n)
                        writer.write(buffer, n)
                    }
                } finally {
                    writer.finish()
                }
            }
        } catch (e: Exception) {
            error = e.message ?: e.toString()
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }

        // Keep whatever was captured, even if the recording was cut short by an error.
        if (uri != null) {
            try {
                if (frames > 0) {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                } else {
                    resolver.delete(uri, null, null)
                    uri = null
                }
            } catch (e: Exception) {
                error = error ?: "could not save the file: ${e.message}"
                uri = null
            }
        }
        val mutedPercent = when {
            frames == 0L -> 0
            !heardSound -> 100
            else -> (mutedFrames * 100 / frames).toInt()
        }
        return Result(name, uri, (frames / RATE).toInt(), mutedPercent, error)
    }

    companion object {
        const val FOLDER = "Call Recordings"
        private const val RATE = 48_000
        private const val BITRATE = 96_000
        private const val MAX_GAIN_DB = 30f // the other side can be about 30 dB quieter than you
    }
}
