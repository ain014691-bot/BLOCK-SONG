
package com.block.song

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.ConcurrentHashMap

class ShellService : Binder() {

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
    }

    private var running = false
    private var targetUid = -1
    private var micGain = 1f
    private var memeGain = 1f
    private var echoCancel = false

    private val sounds =
        ConcurrentHashMap<String, ByteArray>()

    init {
        attachInterface(null, DESCRIPTOR)
    }

    override fun onTransact(
        code: Int,
        data: Parcel,
        reply: Parcel?,
        flags: Int
    ): Boolean {

        if (code == INTERFACE_TRANSACTION) {
            reply?.writeString(DESCRIPTOR)
            return true
        }

        return when (code) {

            TX_START -> {
                data.enforceInterface(DESCRIPTOR)

                targetUid = data.readInt()
                micGain = data.readFloat().coerceIn(0f, 2f)
                memeGain = data.readFloat().coerceIn(0f, 2f)
                echoCancel = data.readInt() != 0

                running = false

                reply?.writeString(
                    "Audio injection backend belum tersedia"
                )
                true
            }

            TX_STOP -> {
                running = false
                sounds.clear()
                reply?.writeInt(1)
                true
            }

            TX_HAS -> {
                val id = data.readString() ?: ""
                val samples = data.readInt()

                val bytes = sounds[id]

                reply?.writeInt(
                    if (bytes != null && bytes.size == samples * 2) 1
                    else 0
                )
                true
            }

            TX_UPLOAD -> {
                val id = data.readString() ?: ""
                val offset = data.readInt()
                val samples = data.readInt()
                val chunk = data.createByteArray() ?: ByteArray(0)

                val totalBytes = samples * 2

                if (totalBytes <= 0 || totalBytes > 50 * 1024 * 1024 ||
                    offset < 0 || offset + chunk.size > totalBytes
                ) {
                    reply?.writeInt(0)
                    return true
                }

                val buffer = sounds.getOrPut(id) {
                    ByteArray(totalBytes)
                }

                if (buffer.size != totalBytes) {
                    sounds.remove(id)
                    reply?.writeInt(0)
                    return true
                }

                System.arraycopy(
                    chunk, 0, buffer, offset * 2, chunk.size
                )

                reply?.writeInt(1)
                true
            }

            TX_PLAY -> {
                val id = data.readString() ?: ""
                reply?.writeInt(
                    if (running && sounds.containsKey(id)) 1 else 0
                )
                true
            }

            TX_STOP_SOUNDS -> {
                sounds.clear()
                reply?.writeInt(1)
                true
            }

            TX_GAINS -> {
                micGain = data.readFloat().coerceIn(0f, 2f)
                memeGain = data.readFloat().coerceIn(0f, 2f)

                reply?.writeInt(1)
                true
            }

            TX_STATUS -> {
                val status = buildString {
                    appendLine("BLOCK SONG")
                    appendLine("Running=$running")
                    appendLine("TargetUID=$targetUid")
                    appendLine("MicGain=$micGain")
                    appendLine("MemeGain=$memeGain")
                    appendLine("EchoCancel=$echoCancel")
                    append("Sounds=${sounds.size}")
                }

                reply?.writeString(status)
                true
            }

            TX_STOP_ID -> {
                val id = data.readString() ?: ""
                sounds.remove(id)
                reply?.writeInt(1)
                true
            }

            TX_DESTROY -> {
                running = false
                sounds.clear()
                reply?.writeInt(1)
                true
            }

            else -> super.onTransact(code, data, reply, flags)
        }
    }
}
