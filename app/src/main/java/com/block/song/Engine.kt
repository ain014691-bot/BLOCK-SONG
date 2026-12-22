
package com.block.song

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.Log
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

object Engine {

    private const val TAG = "BLOCK_SONG_ENGINE"
    private const val PERM_REQ = 4242
    private const val CHUNK_SIZE = 256 * 1024

    enum class ShizukuState {
        NOT_RUNNING,
        NO_PERMISSION,
        READY
    }

    val io = Executors.newSingleThreadExecutor {
        Thread(it, "block-song-engine")
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var binder: IBinder? = null

    @Volatile
    var live = false
        private set

    fun binderForOnline(): IBinder? = binder

    private val waiting = ArrayList<(String?) -> Unit>()

    val listeners = ArrayList<() -> Unit>()

    fun shizukuState(): ShizukuState = when {
        !Shizuku.pingBinder() -> ShizukuState.NOT_RUNNING
        Shizuku.isPreV11() -> ShizukuState.NOT_RUNNING
        Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
            ShizukuState.NO_PERMISSION
        else -> ShizukuState.READY
    }

    fun requestPermission() {
        runCatching {
            Shizuku.requestPermission(PERM_REQ)
        }
    }

    private fun args(ctx: Context) =
        Shizuku.UserServiceArgs(
            ComponentName(
                ctx.packageName,
                ShellService::class.java.name
            )
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

    private val conn = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?,
            service: IBinder?
        ) {
            binder = service

            flush(
                if (service?.pingBinder() == true) null
                else "Shell service tidak merespons"
            )
        }

        override fun onServiceDisconnected(
            name: ComponentName?
        ) {
            binder = null
            setLive(false)
        }
    }

    private fun flush(error: String?) {
        val callbacks = synchronized(waiting) {
            ArrayList(waiting).also {
                waiting.clear()
            }
        }

        callbacks.forEach { callback ->
            io.execute {
                callback(error)
            }
        }
    }

    private fun ensureBound(
        ctx: Context,
        callback: (String?) -> Unit
    ) {
        if (binder?.pingBinder() == true) {
            io.execute {
                callback(null)
            }
            return
        }

        when (shizukuState()) {
            ShizukuState.NOT_RUNNING -> {
                io.execute {
                    callback("Shizuku belum berjalan")
                }
                return
            }

            ShizukuState.NO_PERMISSION -> {
                io.execute {
                    callback("Izin Shizuku belum diberikan")
                }
                return
            }

            else -> Unit
        }

        val first = synchronized(waiting) {
            waiting.add(callback)
            waiting.size == 1
        }

        if (!first) return

        main.post {
            runCatching {
                Shizuku.bindUserService(
                    args(ctx.applicationContext),
                    conn
                )
            }.onFailure {
                flush(
                    "Gagal menjalankan ShellService: ${it.message}"
                )
            }
        }

        main.postDelayed({
            if (binder == null) {
                flush("Timeout menghubungkan ShellService")
            }
        }, 15000)
    }

    private inline fun <T> call(
        code: Int,
        write: (Parcel) -> Unit,
        read: (Parcel) -> T
    ): T {
        val service = binder
            ?: throw IllegalStateException("Binder belum terhubung")

        val data = Parcel.obtain()
        val reply = Parcel.obtain()

        try {
            write(data)

            val handled = service.transact(
                code,
                data,
                reply,
                0
            )

            if (!handled) {
                throw IllegalStateException(
                    "Transaksi Binder ditolak: $code"
                )
            }

            reply.setDataPosition(0)
            return read(reply)

        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun setLive(value: Boolean) {
        if (live == value) return

        live = value

        main.post {
            listeners.toList().forEach {
                runCatching { it() }
            }
        }
    }

    fun start(
        ctx: Context,
        targetPkg: String,
        micGain: Float,
        memeGain: Float,
        echoCancel: Boolean,
        done: (String?) -> Unit
    ) {
        val uid = runCatching {
            ctx.packageManager.getApplicationInfo(
                targetPkg,
                0
            ).uid
        }.getOrNull()

        if (uid == null) {
            done("$targetPkg tidak ditemukan")
            return
        }

        ensureBound(ctx) { error ->

            val result = error ?: runCatching {
                call(
                    ShellService.TX_START,
                    {
                        it.writeInt(uid)
                        it.writeFloat(micGain)
                        it.writeFloat(memeGain)
                        it.writeInt(if (echoCancel) 1 else 0)
                    },
                    {
                        it.readString()?.takeIf { value ->
                            value.isNotEmpty()
                        }
                    }
                )
            }.getOrElse {
                "Gagal memulai Engine: ${it.message}"
            }

            setLive(result == null)

            main.post {
                done(result)
            }
        }
    }

    fun stop(ctx: Context) {
        io.execute {
            runCatching {
                if (binder != null) {
                    call(
                        ShellService.TX_STOP,
                        {},
                        { it.readInt() }
                    )
                }
            }

            setLive(false)

            main.post {
                runCatching {
                    Shizuku.unbindUserService(
                        args(ctx.applicationContext),
                        conn,
                        true
                    )
                }

                binder = null
            }
        }
    }

    fun setGains(
        mic: Float,
        meme: Float
    ) {
        io.execute {
            runCatching {
                if (binder != null) {
                    call(
                        ShellService.TX_GAINS,
                        {
                            it.writeFloat(mic)
                            it.writeFloat(meme)
                        },
                        { it.readInt() }
                    )
                }
            }
        }
    }

    fun play(
        ctx: Context,
        sound: SoundStore.Sound,
        done: ((String?) -> Unit)? = null
    ) {
        if (!live) {
            done?.invoke("Engine belum aktif")
            return
        }

        io.execute {

            val error = try {
                val pcm = SoundStore.pcmFile(ctx, sound)

                require(pcm.length() > 0) {
                    "File PCM kosong"
                }

                require(pcm.length() % 2L == 0L) {
                    "Ukuran PCM tidak valid"
                }

                val samplesLong = pcm.length() / 2L

                require(samplesLong <= Int.MAX_VALUE) {
                    "File audio terlalu besar"
                }

                val samples = samplesLong.toInt()

                val exists = call(
                    ShellService.TX_HAS,
                    {
                        it.writeString(sound.id)
                        it.writeInt(samples)
                    },
                    { it.readInt() }
                )

                if (exists != 1) {
                    val bytes = pcm.readBytes()

                    require(bytes.size.toLong() == pcm.length()) {
                        "Gagal membaca seluruh PCM"
                    }

                    var offset = 0

                    while (offset < bytes.size) {
                        val end = minOf(
                            bytes.size,
                            offset + CHUNK_SIZE
                        )

                        val chunk = bytes.copyOfRange(
                            offset,
                            end
                        )

                        val uploaded = call(
                            ShellService.TX_UPLOAD,
                            {
                                it.writeString(sound.id)
                                it.writeInt(offset / 2)
                                it.writeInt(samples)
                                it.writeByteArray(chunk)
                            },
                            { it.readInt() }
                        )

                        if (uploaded != 1) {
                            throw IllegalStateException(
                                "Upload gagal pada byte $offset"
                            )
                        }

                        offset = end
                    }
                }

                val played = call(
                    ShellService.TX_PLAY,
                    {
                        it.writeString(sound.id)
                    },
                    { it.readInt() }
                )

                when (played) {
                    1 -> {
                        monitor(ctx, sound)
                        null
                    }

                    -1 -> "Engine belum berjalan"
                    -2 -> "Virtual mic handle kosong"
                    -3 -> "PCM tidak ditemukan"
                    -4 -> "Format PCM tidak valid"
                    -5 -> "CREATE MANUAL TRACK gagal: hasil null"
                    -6 -> "Gagal membuat atau memutar AudioTrack"
                    -99 -> "ShellService mengalami exception"
                    else -> "TX_PLAY error: $played"
                }

            } catch (e: Exception) {
                Log.e(TAG, "PLAY ERROR", e)
                "Gagal: ${e.message}"
            }

            if (done != null) {
                main.post {
                    done(error)
                }
            }
        }
    }

    private val monitors =
        ArrayList<Pair<String, android.media.AudioTrack>>()

    private fun monitor(
        ctx: Context,
        sound: SoundStore.Sound
    ) {
        val volume = Prefs.monitorVol(ctx) / 100f

        if (volume <= 0f) return

        runCatching {
            val bytes = SoundStore.pcmFile(
                ctx,
                sound
            ).readBytes()

            val pcm = ShortArray(bytes.size / 2)

            java.nio.ByteBuffer.wrap(bytes)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(pcm)

            val track = android.media.AudioTrack.Builder()
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(
                            android.media.AudioAttributes.USAGE_GAME
                        )
                        .setContentType(
                            android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )
                .setAudioFormat(
                    android.media.AudioFormat.Builder()
                        .setSampleRate(ShellService.SR)
                        .setChannelMask(
                            android.media.AudioFormat.CHANNEL_OUT_MONO
                        )
                        .setEncoding(
                            android.media.AudioFormat.ENCODING_PCM_16BIT
                        )
                        .build()
                )
                .setTransferMode(
                    android.media.AudioTrack.MODE_STATIC
                )
                .setBufferSizeInBytes(
                    maxOf(pcm.size * 2, 4096)
                )
                .build()

            track.write(pcm, 0, pcm.size)
            track.setVolume(volume)
            track.play()

            val entry = sound.id to track

            synchronized(monitors) {
                monitors.add(entry)
            }

            val duration =
                pcm.size * 1000L / ShellService.SR

            main.postDelayed({
                if (
                    synchronized(monitors) {
                        monitors.remove(entry)
                    }
                ) {
                    runCatching {
                        track.release()
                    }
                }
            }, duration + 500)

        }.onFailure {
            Log.w(TAG, "Monitor playback failed", it)
        }
    }

    private fun stopMonitors(id: String? = null) {
        val selected = synchronized(monitors) {
            val picked = monitors.filter {
                id == null || it.first == id
            }

            monitors.removeAll(picked.toSet())
            picked
        }

        selected.forEach { (_, track) ->
            runCatching {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            }
        }
    }

    fun stopSound(id: String) {
        stopMonitors(id)

        io.execute {
            runCatching {
                if (binder != null) {
                    call(
                        ShellService.TX_STOP_ID,
                        { it.writeString(id) },
                        { it.readInt() }
                    )
                }
            }.onFailure {
                Log.w(TAG, "Stop sound failed", it)
            }
        }
    }

    fun stopSounds() {
        stopMonitors()

        io.execute {
            runCatching {
                if (binder != null) {
                    call(
                        ShellService.TX_STOP_SOUNDS,
                        {},
                        { it.readInt() }
                    )
                }
            }
        }
    }

    fun statusBlocking(): Map<String, String>? =
        runCatching {
            if (binder?.pingBinder() != true) {
                return null
            }

            val status = call(
                ShellService.TX_STATUS,
                {},
                { it.readString() }
            ) ?: return null

            status.lines().mapNotNull { line ->
                val index = line.indexOf('=')

                if (index <= 0) null
                else line.substring(0, index) to
                    line.substring(index + 1)
            }.toMap()

        }.getOrNull()
}
