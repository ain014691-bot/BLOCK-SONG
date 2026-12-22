package com.block.song

import android.content.Context
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import androidx.annotation.Keep
import com.indidevs.virtumic.core.AudioMission
import com.indidevs.virtumic.core.VMicEngine
import com.indidevs.virtumic.core.VMicHandle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

@Keep
class ShellService @Keep constructor(
    private val context: Context
) : Binder() {

    companion object {
        const val DESCRIPTOR = "com.block.song.ShellService"

        const val TX_START = IBinder.FIRST_CALL_TRANSACTION
        const val TX_STOP = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TX_HAS = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TX_UPLOAD = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TX_PLAY = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TX_STOP_SOUNDS = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TX_GAINS = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TX_STATUS = IBinder.FIRST_CALL_TRANSACTION + 7
        const val TX_STOP_ID = IBinder.FIRST_CALL_TRANSACTION + 8

        const val TX_BEGIN = 11
        const val TX_CHUNK = 12
        const val TX_END = 13
        const val TX_SPACE = 14

        const val TX_DESTROY = 16777115
        const val SR = 48000

        private const val TAG = "BLOCK_SONG_SERVICE"
        private const val MAX_AUDIO_SIZE = 50 * 1024 * 1024
        private const val MAX_CHUNK_SIZE = 256 * 1024
        private const val DEFAULT_STREAM_BUFFER = 180000
        private const val MAX_STREAM_BUFFER = 480000
    }

    private class StreamState(
        val id: String,
        val track: AudioTrack,
        capacity: Int
    ) {
        val buffer = ShortArray(capacity)
        var readPos = 0
        var writePos = 0
        var size = 0
        var ended = false
        var cancelled = false

        val lock = Object()

        fun free(): Int = synchronized(lock) {
            buffer.size - size
        }

        fun offer(samples: ShortArray): Int = synchronized(lock) {
            if (ended || cancelled) return@synchronized 0

            val count = minOf(samples.size, buffer.size - size)

            for (i in 0 until count) {
                buffer[writePos] = samples[i]
                writePos = (writePos + 1) % buffer.size
            }

            size += count
            lock.notifyAll()
            count
        }

        fun take(maximum: Int): ShortArray? = synchronized(lock) {
            while (size == 0 && !ended && !cancelled) {
                lock.wait(100L)
            }

            if (cancelled) return@synchronized null
            if (size == 0 && ended) return@synchronized null

            val count = minOf(maximum, size)
            val result = ShortArray(count)

            for (i in 0 until count) {
                result[i] = buffer[readPos]
                readPos = (readPos + 1) % buffer.size
            }

            size -= count
            result
        }

        fun finish() {
            synchronized(lock) {
                ended = true
                lock.notifyAll()
            }
        }

        fun cancel() {
            synchronized(lock) {
                cancelled = true
                lock.notifyAll()
            }
        }
    }

    private val worker = Executors.newCachedThreadPool()
    private val sounds = ConcurrentHashMap<String, ByteArray>()
    private val tracks = ConcurrentHashMap<String, AudioTrack>()
    private val streams = ConcurrentHashMap<String, StreamState>()

    private var engine: VMicEngine? = null
    private var micHandle: VMicHandle? = null

    @Volatile private var running = false
    @Volatile private var targetUid = -1
    @Volatile private var micGain = 1f
    @Volatile private var memeGain = 1f
    @Volatile private var echoCancel = false

    init {
        attachInterface(null, DESCRIPTOR)
    }

    private fun releaseTrack(track: AudioTrack) {
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    private fun stopStream(id: String, cancel: Boolean) {
        val state = streams.remove(id) ?: return

        if (cancel) state.cancel() else state.finish()
        releaseTrack(state.track)
    }

    private fun stopAllStreams() {
        streams.keys.toList().forEach {
            stopStream(it, true)
        }
    }

    private fun cleanup() {
        running = false
        stopAllStreams()
        stopAllTracks()
        sounds.clear()

        runCatching { micHandle?.close() }

        micHandle = null
        engine = null
        targetUid = -1
    }

    private fun stopTrack(id: String) {
        val track = tracks.remove(id) ?: return
        releaseTrack(track)
    }

    private fun stopAllTracks() {
        tracks.keys.toList().forEach {
            stopTrack(it)
        }
    }

    private fun startEngine(
        uid: Int,
        mic: Float,
        meme: Float,
        echo: Boolean
    ): String? {
        cleanup()

        return try {
            targetUid = uid
            micGain = mic.coerceIn(0f, 2f)
            memeGain = meme.coerceIn(0f, 2f)
            echoCancel = echo

            val audioEngine = VMicEngine(context)

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SR)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val handle = audioEngine.deployMic(
                AudioMission(
                    format = format,
                    presets = intArrayOf(
                        MediaRecorder.AudioSource.MIC,
                        MediaRecorder.AudioSource.DEFAULT
                    )
                )
            ) ?: throw IllegalStateException(
                "deployMic mengembalikan null"
            )

            val testTrack = handle.createManualTrack()
                ?: throw IllegalStateException(
                    "createManualTrack mengembalikan null"
                )

            testTrack.release()

            engine = audioEngine
            micHandle = handle
            running = true

            Log.i(TAG, "ENGINE AND MANUAL TRACK READY")
            null
        } catch (e: Exception) {
            cleanup()
            Log.e(TAG, "START FAILED", e)
            "START FAILED: ${e.message}"
        }
    }

    private fun upload(
        id: String,
        offset: Int,
        totalSamples: Int,
        chunk: ByteArray
    ): Boolean {
        if (!running || id.isBlank()) return false
        if (totalSamples <= 0) return false
        if (totalSamples > MAX_AUDIO_SIZE / 2) return false
        if (chunk.isEmpty() || chunk.size % 2 != 0) return false
        if (chunk.size > MAX_CHUNK_SIZE) return false
        if (offset < 0) return false

        val totalBytes = totalSamples.toLong() * 2
        val start = offset.toLong() * 2
        val end = start + chunk.size

        if (end > totalBytes) return false

        val audio = sounds.computeIfAbsent(id) {
            ByteArray(totalBytes.toInt())
        }

        if (audio.size.toLong() != totalBytes) return false

        System.arraycopy(
            chunk,
            0,
            audio,
            start.toInt(),
            chunk.size
        )

        return true
    }

    private fun playPcm(id: String): Int {
        if (!running) return -1
        val handle = micHandle ?: return -2
        val bytes = sounds[id] ?: return -3

        if (bytes.isEmpty() || bytes.size % 2 != 0) return -4

        stopTrack(id)

        val track = try {
            handle.createManualTrack()
        } catch (e: Exception) {
            Log.e(TAG, "CREATE MANUAL TRACK ERROR", e)
            return -6
        } ?: return -5

        tracks[id] = track

        return try {
            track.setVolume(memeGain.coerceIn(0f, 1f))
            track.play()

            worker.execute {
                try {
                    var offset = 0

                    while (
                        offset < bytes.size &&
                        running &&
                        tracks[id] === track
                    ) {
                        val written = track.write(
                            bytes,
                            offset,
                            bytes.size - offset,
                            AudioTrack.WRITE_BLOCKING
                        )

                        if (written <= 0) {
                            throw IllegalStateException(
                                "AudioTrack write error: $written"
                            )
                        }

                        offset += written
                    }

                    Log.i(TAG, "PCM SENT: $id bytes=$offset")
                } catch (e: Exception) {
                    Log.e(TAG, "PCM WRITE ERROR", e)
                } finally {
                    if (tracks.remove(id, track)) {
                        releaseTrack(track)
                    }
                }
            }

            1
        } catch (e: Exception) {
            tracks.remove(id)
            runCatching { track.release() }
            Log.e(TAG, "PLAY ERROR", e)
            -6
        }
    }

    private fun beginStream(id: String, requestedCapacity: Int): Int {
        if (!running) return -1
        if (id.isBlank()) return -2

        stopStream(id, true)

        val capacity = requestedCapacity.coerceIn(
            4096,
            MAX_STREAM_BUFFER
        )

        val handle = micHandle ?: return -3

        val track = try {
            handle.createManualTrack()
        } catch (e: Exception) {
            Log.e(TAG, "STREAM TRACK ERROR", e)
            return -4
        } ?: return -5

        return try {
            track.setVolume(memeGain.coerceIn(0f, 1f))
            track.play()

            val state = StreamState(id, track, capacity)
            streams[id] = state

            worker.execute {
                try {
                    while (running && streams[id] === state) {
                        val chunk = state.take(4096) ?: break

                        var offset = 0

                        while (
                            offset < chunk.size &&
                            running &&
                            streams[id] === state
                        ) {
                            val written = track.write(
                                chunk,
                                offset,
                                chunk.size - offset,
                                AudioTrack.WRITE_BLOCKING
                            )

                            if (written <= 0) {
                                throw IllegalStateException(
                                    "Stream AudioTrack write error: $written"
                                )
                            }

                            offset += written
                        }
                    }

                    Log.i(TAG, "STREAM FINISHED: $id")
                } catch (e: Exception) {
                    Log.e(TAG, "STREAM WRITE ERROR: $id", e)
                } finally {
                    if (streams.remove(id, state)) {
                        state.cancel()
                        releaseTrack(track)
                    }
                }
            }

            1
        } catch (e: Exception) {
            streams.remove(id)
            runCatching { track.release() }
            Log.e(TAG, "BEGIN STREAM ERROR", e)
            -6
        }
    }

    private fun sendStreamChunk(
        id: String,
        samples: ShortArray
    ): Int {
        if (!running) return -1

        val state = streams[id] ?: return -2
        if (samples.isEmpty()) return 0

        return state.offer(samples)
    }

    private fun streamSpace(id: String): Int {
        if (!running) return 0
        return streams[id]?.free() ?: 0
    }

    private fun endStream(id: String): Int {
        val state = streams[id] ?: return 0
        state.finish()
        return 1
    }

    private fun setGains(mic: Float, meme: Float) {
        micGain = mic.coerceIn(0f, 2f)
        memeGain = meme.coerceIn(0f, 2f)

        tracks.values.forEach { track ->
            runCatching {
                track.setVolume(memeGain.coerceIn(0f, 1f))
            }
        }

        streams.values.forEach { state ->
            runCatching {
                state.track.setVolume(memeGain.coerceIn(0f, 1f))
            }
        }
    }

    private fun status(): String {
        return buildString {
            appendLine("running=$running")
            appendLine("targetUid=$targetUid")
            appendLine("micGain=$micGain")
            appendLine("memeGain=$memeGain")
            appendLine("echoCancel=$echoCancel")
            appendLine("micHandle=${micHandle != null}")
            appendLine("engine=${engine != null}")
            appendLine("sounds=${sounds.size}")
            appendLine("tracks=${tracks.size}")
            appendLine("streams=${streams.size}")
        }
    }

    override fun onTransact(
        code: Int,
        data: Parcel,
        reply: Parcel?,
        flags: Int
    ): Boolean {
        if (code == TX_DESTROY) {
            cleanup()
            worker.shutdownNow()
            return true
        }

        return try {
            when (code) {
                TX_START -> {
                    val uid = data.readInt()
                    val mic = data.readFloat()
                    val meme = data.readFloat()
                    val echo = data.readInt() != 0

                    val error = startEngine(uid, mic, meme, echo)
                    reply?.writeString(error ?: "")
                    true
                }

                TX_STOP -> {
                    cleanup()
                    reply?.writeInt(1)
                    true
                }

                TX_HAS -> {
                    val id = data.readString() ?: ""
                    val samples = data.readInt()
                    val existing = sounds[id]

                    val result = if (
                        existing != null &&
                        samples >= 0 &&
                        existing.size.toLong() == samples.toLong() * 2
                    ) 1 else 0

                    reply?.writeInt(result)
                    true
                }

                TX_UPLOAD -> {
                    val id = data.readString() ?: ""
                    val offset = data.readInt()
                    val totalSamples = data.readInt()
                    val chunk = data.createByteArray() ?: ByteArray(0)

                    val result = upload(
                        id,
                        offset,
                        totalSamples,
                        chunk
                    )

                    reply?.writeInt(if (result) 1 else 0)
                    true
                }

                TX_PLAY -> {
                    val id = data.readString() ?: ""
                    reply?.writeInt(playPcm(id))
                    true
                }

                TX_STOP_ID -> {
                    val id = data.readString() ?: ""
                    stopTrack(id)
                    stopStream(id, true)
                    reply?.writeInt(1)
                    true
                }

                TX_STOP_SOUNDS -> {
                    stopAllTracks()
                    stopAllStreams()
                    reply?.writeInt(1)
                    true
                }

                TX_GAINS -> {
                    val mic = data.readFloat()
                    val meme = data.readFloat()
                    setGains(mic, meme)
                    reply?.writeInt(1)
                    true
                }

                TX_STATUS -> {
                    reply?.writeString(status())
                    true
                }

                TX_BEGIN -> {
                    val id = data.readString() ?: ""
                    val capacity = data.readInt()
                    reply?.writeInt(beginStream(id, capacity))
                    true
                }

                TX_CHUNK -> {
                    val id = data.readString() ?: ""
                    val sampleCount = data.readInt()
                    val samples = if (sampleCount in 0..4096) {
                        ShortArray(sampleCount) {
                            data.readInt().toShort()
                        }
                    } else {
                        ShortArray(0)
                    }
                    reply?.writeInt(sendStreamChunk(id, samples))
                    true
                }

                TX_END -> {
                    val id = data.readString() ?: ""
                    reply?.writeInt(endStream(id))
                    true
                }

                TX_SPACE -> {
                    val id = data.readString() ?: ""
                    reply?.writeInt(streamSpace(id))
                    true
                }

                else -> super.onTransact(code, data, reply, flags)
            }
        } catch (e: Exception) {
            Log.e(TAG, "TRANSACTION FAILED: $code", e)
            reply?.writeInt(-99)
            true
        }
    }
}
