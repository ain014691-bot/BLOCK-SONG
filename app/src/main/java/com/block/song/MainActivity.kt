
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*
import rikka.shizuku.Shizuku
import com.indidevs.virtumic.core.VMicEngine
import com.indidevs.virtumic.core.VMicHandle
import com.indidevs.virtumic.core.AudioMission
import com.indidevs.virtumic.core.AudioPatch

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_SHIZUKU = 1001
        private const val PICK_SONG = 100
        private const val PICK_MEME = 200
        private const val BG = 0xFF09090D.toInt()
        private const val CARD = 0xFF15151C.toInt()
        private const val PURPLE = 0xFFAA42F5.toInt()
        private const val WHITE = 0xFFF5F2FA.toInt()
        private const val MUTED = 0xFFAAA6B5.toInt()
        private const val BUTTON = 0xFF292932.toInt()
    }

    private var player: MediaPlayer? = null
    private var memePlayer: MediaPlayer? = null

    private var vMicHandle: VMicHandle? = null
    private var audioPatch: AudioPatch? = null
    private var micEnabled = false

    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()
    private val memes = mutableListOf<Uri>()
    private val memeNames = mutableListOf<String>()

    private var currentIndex = 0
    private var musicVolume = 0.8f
    private var memeVolume = 1f

    private lateinit var content: LinearLayout
    private lateinit var shizukuStatus: TextView
    private lateinit var musicStatus: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var memeList: LinearLayout
    private lateinit var playPauseButton: Button
    private lateinit var gameButton: Button

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_SHIZUKU) runOnUiThread {
                updateShizukuStatus()
                Toast.makeText(
                    this,
                    if (grantResult == PackageManager.PERMISSION_GRANTED)
                        "Izin Shizuku diberikan"
                    else "Izin Shizuku ditolak",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    private fun dp(v: Int) =
        (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.decorView.systemUiVisibility = 0

        Shizuku.addRequestPermissionResultListener(permissionListener)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(30), dp(14), dp(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(10))
        }

        header.addView(
            makeText("BLOCK SONG", 27f, WHITE, true).apply {
                gravity = Gravity.CENTER
            }
        )

        header.addView(
            makeText("BY JULAK", 11f, PURPLE, true).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.18f
            }
        )

        header.addView(
            makeText("Music Player  •  Meme Soundboard", 12f, MUTED)
                .apply { gravity = Gravity.CENTER }
        )

        content.addView(header)

        content.addView(
            android.view.View(this).apply {
                setBackgroundColor(0xFF382448.toInt())
            },
            LinearLayout.LayoutParams(-1, dp(1)).apply {
                bottomMargin = dp(10)
            }
        )

        // SHIZUKU
        val shizukuCard = makeSection("SHIZUKU CONTROL")
        shizukuStatus = makeText("Memeriksa Shizuku...", 12f)
        shizukuCard.addView(shizukuStatus)

        val shizukuRow = horizontalRow()
        shizukuCard.addView(shizukuRow)

        addButton(shizukuRow, "Periksa", weight = 1f) {
            updateShizukuStatus()
        }

        addButton(shizukuRow, "Minta Izin", weight = 1f) {
            requestShizukuPermission()
        }

        // VIRTUAL MIC
        val gameCard = makeSection("KONEKSI GAME")

        gameCard.addView(
            makeText("VirtuMic Virtual Microphone", 12f, MUTED)
        )

        gameButton = makeButton("MIC OFF", true) {
            if (micEnabled) {
                stopVirtualMic()
            } else {
                startVirtualMic()
            }
        }

        gameCard.addView(gameButton, fullWidthParams(dp(40)))

        // MUSIC
        val musicCard = makeSection("MUSIC PLAYLIST")

        musicStatus = makeText("Pemutar musik siap", 12f, MUTED)
        musicCard.addView(musicStatus)

        val musicRow = horizontalRow()
        musicCard.addView(musicRow)

        addButton(musicRow, "+ Lagu", weight = 1.1f) {
            chooseAudio(PICK_SONG)
        }

        playPauseButton = addButton(
            musicRow,
            "▶ Putar",
            primary = true,
            weight = 1f
        ) {
            toggleMusic()
        }

        addButton(musicRow, "■ Stop", weight = 0.85f) {
            stopMusic()
        }

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        musicCard.addView(playlist)

        addVolume(musicCard, "Volume Musik", 80) {
            musicVolume = it / 100f
            player?.setVolume(musicVolume, musicVolume)
        }

        // MEME
        val memeCard = makeSection("MEME SOUNDBOARD")

        memeCard.addView(
            makeText("Pilih suara untuk memutarnya.", 12f, MUTED)
        )

        val memeRow = horizontalRow()
        memeCard.addView(memeRow)

        addButton(memeRow, "+ Tambah Meme / Sound", weight = 1.3f) {
            chooseAudio(PICK_MEME)
        }

        addButton(memeRow, "■ Stop Meme", weight = 0.9f) {
            stopMeme()
        }

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        memeCard.addView(memeList)

        addVolume(memeCard, "Volume Meme", 100) {
            memeVolume = it / 100f
            memePlayer?.setVolume(memeVolume, memeVolume)
        }

        content.addView(
            makeText("BLOCK SONG  •  BY JULAK", 10f, MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(7), 0, dp(5))
            }
        )

        scroll.addView(content)
        root.addView(scroll, fullWidthParams(-1))
        setContentView(root)

        updateShizukuStatus()
    }

    // VIRTUMIC
    private fun startVirtualMic() {
        try {
            if (vMicHandle != null) {
                Toast.makeText(
                    this,
                    "Virtual Mic sudah dibuat",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val engine = VMicEngine(this)

            val handle = engine.deployMic(
                AudioMission(
                    format = format,
                    presets = intArrayOf(
                        MediaRecorder.AudioSource.MIC,
                        MediaRecorder.AudioSource.DEFAULT
                    )
                )
            )

            vMicHandle = handle

            val patch = handle.sourceApp(
                uid = applicationInfo.uid,
                presets = intArrayOf(
                    MediaRecorder.AudioSource.MIC
                ),
                start = true
            )

            audioPatch = patch
            micEnabled = true
            gameButton.text = "MIC ON"

            Toast.makeText(
                this,
                "Permintaan Virtual Mic berhasil dijalankan",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            stopVirtualMic()

            Toast.makeText(
                this,
                "Virtual Mic gagal: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun stopVirtualMic() {
        try {
            audioPatch?.close()
            audioPatch = null

            vMicHandle?.close()
            vMicHandle = null
        } catch (_: Exception) {
        }

        micEnabled = false

        if (::gameButton.isInitialized) {
            gameButton.text = "MIC OFF"
        }
    }

    private fun makeText(
        value: String,
        size: Float = 13f,
        color: Int = WHITE,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun makeButton(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ) = Button(this).apply {
        text = value
        textSize = 12f
        isAllCaps = false
        minHeight = dp(38)
        minimumHeight = dp(38)
        setPadding(dp(4), 0, dp(4), 0)
        setTextColor(if (primary) Color.BLACK else WHITE)
        background = rounded(if (primary) PURPLE else BUTTON, 14)
        elevation = 0f
        setOnClickListener { action() }
    }

    private fun horizontalRow() =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun addButton(
        parent: LinearLayout,
        value: String,
        primary: Boolean = false,
        weight: Float = 1f,
        action: () -> Unit
    ): Button {
        val b = makeButton(value, primary, action)

        parent.addView(
            b,
            LinearLayout.LayoutParams(0, dp(40), weight).apply {
                marginEnd = dp(5)
                topMargin = dp(3)
                bottomMargin = dp(5)
            }
        )

        return b
    }

    private fun makeSection(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(10))
            background = rounded(CARD, 18)
        }

        card.addView(makeText(title, 14f, PURPLE, true))

        content.addView(
            card,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(9)
            }
        )

        return card
    }

    private fun fullWidthParams(height: Int) =
        LinearLayout.LayoutParams(-1, height)

    private fun addVolume(
        parent: LinearLayout,
        label: String,
        initial: Int,
        onChange: (Int) -> Unit
    ) {
        val row = horizontalRow()

        row.addView(
            makeText(label, 12f, MUTED),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val valueText = makeText("$initial%", 11f, WHITE)
        row.addView(valueText)
        parent.addView(row)

        val seek = SeekBar(this).apply {
            max = 100
            progress = initial

            progressTintList =
                android.content.res.ColorStateList.valueOf(PURPLE)

            thumbTintList =
                android.content.res.ColorStateList.valueOf(PURPLE)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        valueText.text = "$progress%"
                        onChange(progress)
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {}
                }
            )
        }

        parent.addView(seek, LinearLayout.LayoutParams(-1, dp(32)))
    }

    private fun updatePlayPauseButton(playing: Boolean) {
        if (::playPauseButton.isInitialized) {
            playPauseButton.text =
                if (playing) "Ⅱ Jeda" else "▶ Putar"
        }
    }

    private fun toggleMusic() {
        if (player?.isPlaying == true) {
            player?.pause()
            musicStatus.text = "Musik dijeda"
            updatePlayPauseButton(false)
            return
        }

        if (player == null) {
            if (songs.isNotEmpty()) {
                playSong(currentIndex)
            } else {
                musicStatus.text = "Tambahkan lagu terlebih dahulu"
                Toast.makeText(this, "Belum ada lagu", Toast.LENGTH_SHORT).show()
            }
            return
        }

        try {
            player?.start()
            musicStatus.text = "Musik diputar"
            updatePlayPauseButton(true)
        } catch (_: Exception) {
            musicStatus.text = "Gagal melanjutkan musik"
        }
    }

    private fun updateShizukuStatus() {
        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        if (!alive) {
            shizukuStatus.text = "● SHIZUKU TERPUTUS"
            shizukuStatus.setTextColor(0xFFFF7777.toInt())
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }

        if (granted) {
            shizukuStatus.text =
                "● SHIZUKU TERHUBUNG - IZIN DIBERIKAN"
            shizukuStatus.setTextColor(0xFF7DDB9A.toInt())
        } else {
            shizukuStatus.text =
                "● SHIZUKU AKTIF - IZIN BELUM DIBERIKAN"
            shizukuStatus.setTextColor(0xFFFFC66D.toInt())
        }
    }

    private fun requestShizukuPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                Toast.makeText(
                    this,
                    "Jalankan Shizuku terlebih dahulu",
                    Toast.LENGTH_LONG
                ).show()
                updateShizukuStatus()
                return
            }

            if (Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
            ) {
                Toast.makeText(
                    this,
                    "Izin Shizuku sudah aktif",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Shizuku.requestPermission(REQUEST_SHIZUKU)
            }

            updateShizukuStatus()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Shizuku belum siap: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun chooseAudio(requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }

        startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data == null) return

        val uris = mutableListOf<Uri>()

        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                uris.add(clip.getItemAt(i).uri)
            }
        } ?: data.data?.let {
            uris.add(it)
        }

        for (uri in uris) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }

            val name = getAudioName(uri)

            when (requestCode) {
                PICK_SONG -> {
                    songs.add(uri)
                    songNames.add(name)
                }

                PICK_MEME -> {
                    memes.add(uri)
                    memeNames.add(name)
                }
            }
        }

        refreshPlaylist()
        refreshMemes()
    }

    private fun getAudioName(uri: Uri): String {
        var name = "Audio"

        contentResolver.query(
            uri,
            null,
            null,
            null,
            null
        )?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(
                    android.provider.OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    name = it.getString(index) ?: "Audio"
                }
            }
        }

        return name
    }

    private fun refreshPlaylist() {
        playlist.removeAllViews()

        for (i in songNames.indices) {
            val row = makeButton("${i + 1}. ${songNames[i]}") {
                playSong(i)
            }

            playlist.addView(
                row,
                fullWidthParams(dp(34)).apply {
                    topMargin = dp(3)
                    bottomMargin = dp(3)
                }
            )
        }
    }

    private fun refreshMemes() {
        memeList.removeAllViews()

        for (i in memeNames.indices) {
            val row = makeButton("▶ ${memeNames[i]}") {
                playMeme(i)
            }

            memeList.addView(
                row,
                fullWidthParams(dp(34)).apply {
                    topMargin = dp(3)
                    bottomMargin = dp(3)
                }
            )
        }
    }

    private fun playSong(index: Int) {
        if (index !in songs.indices) return

        stopMusic()
        currentIndex = index

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_MUSIC
                        )
                        .build()
                )

                setDataSource(this@MainActivity, songs[index])
                setVolume(musicVolume, musicVolume)

                setOnPreparedListener {
                    it.start()
                    musicStatus.text = "Memutar: ${songNames[index]}"
                    updatePlayPauseButton(true)
                }

                setOnCompletionListener {
                    musicStatus.text = "Musik selesai"
                    updatePlayPauseButton(false)
                }

                setOnErrorListener { _, _, _ ->
                    musicStatus.text = "Gagal memutar lagu"
                    updatePlayPauseButton(false)
                    true
                }

                prepareAsync()
            }

        } catch (e: Exception) {
            musicStatus.text = "Error: ${e.message}"
            updatePlayPauseButton(false)
        }
    }

    private fun playMeme(index: Int) {
        if (index !in memes.indices) return

        stopMeme()

        try {
            memePlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(
                            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
                        )
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )

                setDataSource(this@MainActivity, memes[index])
                setVolume(memeVolume, memeVolume)

                setOnPreparedListener {
                    it.start()
                }

                prepareAsync()
            }

        } catch (_: Exception) {
            Toast.makeText(
                this,
                "Gagal memutar meme",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun stopMusic() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {
        }

        player = null
        updatePlayPauseButton(false)
        musicStatus.text = "Musik berhenti"
    }

    private fun stopMeme() {
        try {
            memePlayer?.stop()
            memePlayer?.release()
        } catch (_: Exception) {
        }

        memePlayer = null
    }

    override fun onDestroy() {
        stopVirtualMic()

        Shizuku.removeRequestPermissionResultListener(
            permissionListener
        )

        stopMusic()
        stopMeme()

        super.onDestroy()
    }
}
