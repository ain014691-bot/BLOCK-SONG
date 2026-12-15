
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_SHIZUKU = 1001
        private const val PICK_SONG = 100
        private const val PICK_MEME = 200

        private const val BG = 0xFF101014.toInt()
        private const val CARD = 0xFF1B1B22.toInt()
        private const val PURPLE = 0xFF9B7BEA.toInt()
        private const val WHITE = 0xFFF2F0F7.toInt()
        private const val MUTED = 0xFFAAA6B5.toInt()
    }

    private var player: MediaPlayer? = null
    private var memePlayer: MediaPlayer? = null

    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()
    private val memes = mutableListOf<Uri>()
    private val memeNames = mutableListOf<String>()

    private var currentIndex = 0
    private var musicVolume = 0.8f
    private var memeVolume = 1.0f

    private lateinit var shizukuStatus: TextView
    private lateinit var musicStatus: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var memeList: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var playPauseButton: Button

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_SHIZUKU) {
                runOnUiThread {
                    updateShizukuStatus()
                    Toast.makeText(
                        this,
                        if (grantResult == PackageManager.PERMISSION_GRANTED)
                            "Izin Shizuku diberikan"
                        else
                            "Izin Shizuku ditolak",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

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
            clipToPadding = false
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(42), dp(18), dp(30))
        }

        // HEADER
        content.addView(makeText("BLOCK SONG", 27f, WHITE, true))
        content.addView(
            makeText("Music Player  •  Meme Soundboard", 13f, MUTED)
        )

        content.addView(
            View(this).apply {
                setBackgroundColor(0xFF35313F.toInt())
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(20)
                bottomMargin = dp(22)
            }
        )

        // SHIZUKU
        val shizukuCard = makeSection("SHIZUKU CONTROL")

        shizukuStatus = makeText("Memeriksa Shizuku...", 13f)
        shizukuCard.addView(shizukuStatus)

        addButton(shizukuCard, "Periksa Shizuku") {
            updateShizukuStatus()
        }

        addButton(shizukuCard, "Minta Izin Shizuku") {
            requestShizukuPermission()
        }

        // KONEKSI GAME
        val gameCard = makeSection("KONEKSI GAME")

        gameCard.addView(
            makeText(
                "Mesin pengiriman audio ke mikrofon game belum terpasang. " +
                    "Izin Shizuku saja belum cukup untuk mengirim suara ke game.",
                13f,
                MUTED
            )
        )

        val gameButton = makeButton(
            "Masukkan Suara ke Game",
            true
        ) {
            Toast.makeText(
                this,
                "Fitur pengiriman audio belum tersedia",
                Toast.LENGTH_LONG
            ).show()
        }

        gameButton.isEnabled = false
        gameButton.alpha = 0.45f

        gameCard.addView(gameButton, fullWidthParams(dp(50)))

        // MUSIC
        val musicCard = makeSection("MUSIC PLAYLIST")

        musicStatus = makeText("Pemutar musik siap", 13f, MUTED)
        musicCard.addView(musicStatus)

        addButton(musicCard, "+ Tambah Lagu") {
            chooseAudio(PICK_SONG)
        }

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        musicCard.addView(playlist)

        playPauseButton = addButton(
            musicCard,
            "▶  Putar",
            true
        ) {
            toggleMusic()
        }

        addButton(musicCard, "■  Stop Musik") {
            stopMusic()
        }

        addVolume(musicCard, "Volume Musik", 80) {
            musicVolume = it / 100f
            player?.setVolume(musicVolume, musicVolume)
        }

        // MEME
        val memeCard = makeSection("MEME SOUNDBOARD")

        memeCard.addView(
            makeText("Pilih suara untuk memutarnya.", 13f, MUTED)
        )

        addButton(memeCard, "+ Tambah Meme / Sound") {
            chooseAudio(PICK_MEME)
        }

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        memeCard.addView(memeList)

        addButton(memeCard, "■  Stop Meme") {
            stopMeme()
        }

        addVolume(memeCard, "Volume Meme", 100) {
            memeVolume = it / 100f
            memePlayer?.setVolume(memeVolume, memeVolume)
        }

        content.addView(
            makeText(
                "BLOCK SONG  •  Versi Pengembangan",
                11f,
                MUTED
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
            }
        )

        scroll.addView(content)

        root.addView(
            scroll,
            fullWidthParams(
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
        updateShizukuStatus()
    }

    private fun makeText(
        value: String,
        size: Float = 14f,
        color: Int = WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(5), 0, dp(5))
        }
    }

    private fun rounded(
        color: Int,
        radius: Float
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius.toInt()).toFloat()
        }
    }

    private fun makeButton(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = value
            textSize = 13f
            isAllCaps = false
            setTextColor(if (primary) Color.BLACK else WHITE)
            background = rounded(
                if (primary) PURPLE else 0xFF30303A.toInt(),
                16f
            )
            elevation = 0f
            minHeight = dp(48)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { action() }
        }
    }

    private fun addButton(
        parent: LinearLayout,
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ): Button {
        val button = makeButton(value, primary, action)

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                bottomMargin = dp(10)
                topMargin = dp(3)
            }
        )

        return button
    }

    private fun makeSection(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(16))
            background = rounded(CARD, 20f)
        }

        card.addView(makeText(title, 15f, PURPLE, true))

        content.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        )

        return card
    }

    private fun fullWidthParams(height: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            height
        )
    }

    private fun addVolume(
        parent: LinearLayout,
        label: String,
        initial: Int,
        onChange: (Int) -> Unit
    ) {
        parent.addView(makeText(label, 13f, MUTED))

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
                        onChange(progress)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )
        }

        parent.addView(
            seek,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(45)
            )
        )
    }

    // PLAY PAUSE
    private fun updatePlayPauseButton(playing: Boolean) {
        if (!::playPauseButton.isInitialized) return
        playPauseButton.text = if (playing) "Ⅱ  Jeda" else "▶  Putar"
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
                Toast.makeText(
                    this,
                    "Belum ada lagu",
                    Toast.LENGTH_SHORT
                ).show()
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

    // SHIZUKU
    private fun updateShizukuStatus() {
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        if (!binderAlive) {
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

    // AUDIO PICKER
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

        contentResolver.query(uri, null, null, null, null)?.use {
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
            val row = makeButton("${i + 1}.  ${songNames[i]}") {
                playSong(i)
            }

            playlist.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply {
                    topMargin = dp(5)
                    bottomMargin = dp(5)
                }
            )
        }
    }

    private fun refreshMemes() {
        memeList.removeAllViews()

        for (i in memeNames.indices) {
            val row = makeButton("▶  ${memeNames[i]}") {
                playMeme(i)
            }

            memeList.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply {
                    topMargin = dp(5)
                    bottomMargin = dp(5)
                }
            )
        }
    }

    // PLAY SONG
    private fun playSong(index: Int) {
        if (index !in songs.indices) return

        stopMusic()
        currentIndex = index

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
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

    // PLAY MEME
    private fun playMeme(index: Int) {
        if (index !in memes.indices) return

        stopMeme()

        try {
            memePlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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

    // STOP MUSIC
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
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        stopMusic()
        stopMeme()
        super.onDestroy()
    }
}
