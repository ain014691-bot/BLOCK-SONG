
package com.block.song

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.Log

class ShellService : Service() {

    companion object {
        const val SR = 48000

        const val TX_START = IBinder.FIRST_CALL_TRANSACTION
        const val TX_STOP = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TX_HAS = IBinder.FIRST_CALL_TRANSACTION + 2
        const val TX_UPLOAD = IBinder.FIRST_CALL_TRANSACTION + 3
        const val TX_PLAY = IBinder.FIRST_CALL_TRANSACTION + 4
        const val TX_STOP_SOUNDS = IBinder.FIRST_CALL_TRANSACTION + 5
        const val TX_GAINS = IBinder.FIRST_CALL_TRANSACTION + 6
        const val TX_STATUS = IBinder.FIRST_CALL_TRANSACTION + 7
        const val TX_STOP_ID = IBinder.FIRST_CALL_TRANSACTION + 8
    }

    private val sounds = HashMap<String, ByteArray>()

    private var running = false
    private var targetUid = -1
    private var micGain = 1f
    private var memeGain = 1f
    private var echoCancel = false

    private val lock = Any()

    private val serviceBinder = object : Binder() {

        override fun onTransact(
            code: Int,
            data: Parcel,
            reply: Parcel?,
            flags: Int
        ): Boolean {

            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString("com.block.song.ShellService")
                return true
            }

            try {
                when (code) {

                    TX_START -> {
                        targetUid = data.readInt()
                        micGain = data.readFloat().coerceIn(0f, 2f)
                        memeGain = data.readFloat().coerceIn(0f, 2f)
                        echoCancel = data.readInt() == 1

                        // Injection backend must be implemented separately.
                        running = false

                        reply?.writeNoException()
                        reply?.writeString(
                            "Audio injection backend belum tersedia"
                        )
                    }

                    TX_STOP -> {
                        running = false
                        synchronized(lock) {
                            sounds.clear()
                        }

                        reply?.writeNoException()
                        reply?.writeInt(1)
                    }

                    TX_HAS -> {
                        val id = data.readString().orEmpty()
                        val samples = data.readInt().coerceAtLeast(0)

                        val exists = synchronized(lock) {
                            val bytes = sounds[id]
                            bytes != null && bytes.size >= samples * 2L
                        }

                        reply?.writeNoException()
                        reply?.writeInt(if (exists) 1 else 0)
                    }

                    TX_UPLOAD -> {
                        val id = data.readString().orEmpty()
                        val offset = data.readInt()
                        val samples = data.readInt()
                        val bytes = data.createByteArray() ?: ByteArray(0)

                        require(id.isNotBlank())
                        require(offset >= 0)
                        require(samples in 1..10_000_000)

                        val totalBytes = samples * 2
                        val start = offset.toLong() * 2L

                        require(start + bytes.size <= totalBytes)

                        synchronized(lock) {
                            val buffer = sounds.getOrPut(id) {
                                ByteArray(totalBytes)
                            }

                            require(buffer.size == totalBytes)

                            System.arraycopy(
                                bytes,
                                0,
                                buffer,
                                start.toInt(),
                                bytes.size
                            )
                        }

                        reply?.writeNoException()
                        reply?.writeInt(1)
                    }

                    TX_PLAY -> {
                        val id = data.readString().orEmpty()

                        val available = synchronized(lock) {
                            sounds.containsKey(id)
                        }

                        // No playback/injection backend yet.
                        reply?.writeNoException()
                        reply?.writeInt(0)
                    }

                    TX_STOP_SOUNDS -> {
                        reply?.writeNoException()
                        reply?.writeInt(1)
                    }

                    TX_GAINS -> {
                        micGain = data.readFloat().coerceIn(0f, 2f)
                        memeGain = data.readFloat().coerceIn(0f, 2f)

                        reply?.writeNoException()
                        reply?.writeInt(1)
                    }

                    TX_STATUS -> {
                        val status = synchronized(lock) {
                            "Running=$running\n" +
                            "TargetUID=$targetUid\n" +
                            "MicGain=$micGain\n" +
                            "MemeGain=$memeGain\n" +
                            "EchoCancel=$echoCancel\n" +
                            "Sounds=${sounds.size}"
                        }

                        reply?.writeNoException()
                        reply?.writeString(status)
                    }

                    TX_STOP_ID -> {
                        val id = data.readString().orEmpty()

                        synchronized(lock) {
                            sounds.remove(id)
                        }

                        reply?.writeNoException()
                        reply?.writeInt(1)
                    }

                    else -> return super.onTransact(
                        code,
                        data,
                        reply,
                        flags
                    )
                }

                return true

            } catch (e: Exception) {
                Log.e("BLOCK_SONG", "Binder transaction failed", e)
                reply?.writeException(e)
                return true
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder {
        return serviceBinder
    }

    override fun onDestroy() {
        running = false

        synchronized(lock) {
            sounds.clear()
        }

        super.onDestroy()
    }
}
