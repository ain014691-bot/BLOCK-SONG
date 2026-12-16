
package com.block.song

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import java.io.File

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

        private const val TX_DESTROY = 16777115
    }

    @Volatile
    private var running = false

    @Volatile
    private var micEnabled = false

    @Volatile
    private var musicEnabled = false

    @Volatile
    private var micGain = 1.0f

    @Volatile
    private var musicGain = 1.0f

    @Volatile
    private var lastStatus = "BLOCK SONG READY"

    init {
        attachInterface(null, DESCRIPTOR)
    }

    private fun startEngine(): Boolean {
        running = true
        lastStatus = "ENGINE READY"
        return true
    }

    private fun stopEngine() {
        running = false
        micEnabled = false
        musicEnabled = false
        lastStatus = "ENGINE STOPPED"
    }

    private fun getStatus(): String {
        return buildString {
            appendLine("BLOCK SONG")
            appendLine("Running=$running")
            appendLine("Mic=$micEnabled")
            appendLine("Music=$musicEnabled")
            appendLine("MicGain=$micGain")
            appendLine("MusicGain=$musicGain")
            append("Status=$lastStatus")
        }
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

        if (code == TX_DESTROY) {
            stopEngine()
            reply?.writeNoException()
            return true
        }

        data.enforceInterface(DESCRIPTOR)

        when (code) {

            TX_START -> {
                val result = startEngine()
                reply?.writeNoException()
                reply?.writeInt(if (result) 1 else 0)
            }

            TX_STOP -> {
                stopEngine()
                reply?.writeNoException()
            }

            TX_HAS -> {
                reply?.writeNoException()
                reply?.writeInt(if (running) 1 else 0)
            }

            TX_UPLOAD -> {
                val path = data.readString().orEmpty()
                val valid = path.isNotBlank() && File(path).isFile

                reply?.writeNoException()
                reply?.writeInt(if (valid) 1 else 0)
            }

            TX_PLAY -> {
                val soundId = data.readString().orEmpty()

                val result = running && soundId.isNotBlank()

                reply?.writeNoException()
                reply?.writeInt(if (result) 1 else 0)
            }

            TX_STOP_SOUNDS -> {
                musicEnabled = false
                reply?.writeNoException()
            }

            TX_GAINS -> {
                micGain = data.readFloat().coerceIn(0f, 2f)
                musicGain = data.readFloat().coerceIn(0f, 2f)

                reply?.writeNoException()
            }

            TX_STATUS -> {
                reply?.writeNoException()
                reply?.writeString(getStatus())
            }

            TX_STOP_ID -> {
                val soundId = data.readString().orEmpty()

                reply?.writeNoException()
                reply?.writeInt(if (soundId.isNotBlank()) 1 else 0)
            }

            else -> return super.onTransact(
                code,
                data,
                reply,
                flags
            )
        }

        return true
    }

    fun setMicEnabled(enabled: Boolean) {
        micEnabled = enabled
    }

    fun setMusicEnabled(enabled: Boolean) {
        musicEnabled = enabled
    }

    fun setGains(mic: Float, music: Float) {
        micGain = mic.coerceIn(0f, 2f)
        musicGain = music.coerceIn(0f, 2f)
    }

    fun isRunning(): Boolean = running

    fun destroy() {
        stopEngine()
    }
}
