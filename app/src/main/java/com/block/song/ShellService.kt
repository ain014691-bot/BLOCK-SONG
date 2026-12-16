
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
        const val TX_DESTROY = 16777115

        const val SR = 48000

        private const val TAG = "BLOCK_SONG_SERVICE"
        private const val MAX_AUDIO_SIZE = 50 * 1024 * 1024
        private const val MAX_CHUNK_SIZE = 256 * 1024
    }

    private val worker = Executors.newCachedThreadPool()

    private val sounds = ConcurrentHashMap<String, ByteArray>()
    private val tracks = ConcurrentHashMap<String, AudioTrack>()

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

    private fun cleanup() {
        running = false
        stopAllTracks()
        sounds.clear()

        runCatching { micHandle?.close() }

        micHandle = null
        engine = null
        targetUid = -1
    }

    private fun stopTrack(id: String) {
        val track = tracks.remove(id) ?: return

        runCatching {
            track.pause()
            track.flush()
            track.stop()
            track.release()
        }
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
        return try {
            cleanup()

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
            )

            engine = audioEngine
            micHandle = handle
            running = true

            Log.i(TAG, "Virtual microphone deployed")
            null

        } catch (e: Exception) {
            cleanup()
            Log.e(TAG, "START FAILED", e)
            "Virtual Mic gagal: ${e.message}"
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

        val data = sounds.computeIfAbsent(id) {
            ByteArray(totalBytes.toInt())
        }

        if (data.size.toLong() != totalBytes) return false

        System.arraycopy(
            chunk,
            0,
            data,
            start.toInt(),
            chunk.size
        )

        return true
    }

    private fun playPcm(id: String): Int {
        if (!running) {
            Log.e(TAG, "PLAY ERROR: Engine not running")
            return -1
        }

        val handle = micHandle ?: run {
            Log.e(TAG, "PLAY ERROR: Mic handle null")
            return -2
        }

        val bytes = sounds[id] ?: run {
            Log.e(TAG, "PLAY ERROR: PCM not found")
            return -3
        }

        if (bytes.isEmpty() || bytes.size % 2 != 0) {
            Log.e(TAG, "PLAY ERROR: Invalid PCM")
            return -4
        }

        stopTrack(id)

        val track = try {
            handle.createManualTrack()
        } catch (e: Exception) {
            Log.e(TAG, "CREATE MANUAL TRACK ERROR", e)
            return -6
        } ?: run {
            Log.e(TAG, "CREATE MANUAL TRACK RETURNED NULL")
            return -5
        }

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

                    Log.i(
                        TAG,
                        "PCM SENT: $id bytes=$offset"
                    )

                } catch (e: Exception) {
                    Log.e(TAG, "PCM WRITE ERROR", e)

                } finally {
                    if (tracks.remove(id, track)) {
                        runCatching {
                            track.stop()
                            track.release()
                        }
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

    private fun setGains(mic: Float, meme: Float) {
        micGain = mic.coerceIn(0f, 2f)
        memeGain = meme.coerceIn(0f, 2f)

        tracks.values.forEach { track ->
            runCatching {
                track.setVolume(memeGain.coerceIn(0f, 1f))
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

                    val error = startEngine(
                        uid,
                        mic,
                        meme,
                        echo
                    )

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

                    reply?.writeInt(1)
                    true
                }

                TX_STOP_SOUNDS -> {
                    stopAllTracks()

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

                else -> super.onTransact(
                    code,
                    data,
                    reply,
                    flags
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "TRANSACTION FAILED: $code", e)
            reply?.writeInt(-99)
            true
        }
    }
}
