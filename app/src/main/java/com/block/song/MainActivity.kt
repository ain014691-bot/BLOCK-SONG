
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

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 22, 20, 28)
        }

        fun text(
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
                setPadding(0, 5, 0, 5)
            }
        }

        fun rounded(color: Int, radius: Float): GradientDrawable {
            return GradientDrawable().apply {
                setColor(color)
                cornerRadius = radius
            }
        }

        fun button(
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
                    18f
                )
                elevation = 0f
                minHeight = 48
                setPadding(12, 5, 12, 5)
                setOnClickListener { action() }
            }
        }

        fun addButton(
            parent: LinearLayout,
            value: String,
            action: () -> Unit,
            primary: Boolean = false
        ) {
            parent.addView(
                button(value, primary, action),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    50
                ).apply {
                    bottomMargin = 9
                }
            )
        }

        fun section(title: String): LinearLayout {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = rounded(CARD, 20f)
            }

            card.addView(text(title, 15f, PURPLE, true))

            content.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = 14
                }
            )

            return card
        }

        fun addVolume(
            parent: LinearLayout,
            label: String,
            initial: Int,
            onChange: (Int) -> Unit
        ) {
            parent.addView(text(label, 13f, MUTED))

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

            parent.addView(seek)
        }

        // HEADER
        content.addView(text("BLOCK SONG", 27f, WHITE, true))
        content.addView(
            text("Music Player  •  Meme Soundboard", 13f, MUTED)
        )

        content.addView(
            View(this).apply {
                setBackgroundColor(0xFF35313F.toInt())
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1
            ).apply {
                topMargin = 16
                bottomMargin = 18
            }
        )

        // SHIZUKU
        val shizukuCard = section("SHIZUKU CONTROL")

        shizukuStatus = text("Memeriksa Shizuku...", 13f)
        shizukuCard.addView(shizukuStatus)

        addButton(shizukuCard, "Periksa Shizuku") {
            updateShizukuStatus()
        }

        addButton(shizukuCard, "Minta Izin Shizuku") {
            requestShizukuPermission()
        }

        // ROBLOX
        val gameCard = section("KONEKSI ROBLOX")

        gameCard.addView(
            text(
                "Mesin pengiriman audio ke mikrofon game belum terpasang. " +
                "Izin Shizuku saja belum cukup untuk mengirim suara ke Roblox.",
                13f,
                MUTED
            )
        )

        val gameButton = button("Masukkan Suara ke Game", true) {
            Toast.makeText(
                this,
                "Fitur pengiriman audio belum tersedia",
                Toast.LENGTH_LONG
            ).show()
        }

        gameButton.isEnabled = false
        gameButton.alpha = 0.45f

        gameCard.addView(
            gameButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                50
            )
        )

        // MUSIC PLAYLIST
        val musicCard = section("MUSIC PLAYLIST")

        musicStatus = text("Pemutar musik siap", 13f, MUTED)
        musicCard.addView(musicStatus)

        addButton(musicCard, "+ Tambah Lagu") {
            chooseAudio(PICK_SONG)
        }

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        musicCard.addView(playlist)

        addButton(
            musicCard,
            "Play / Pause",
            {
                if (player?.isPlaying == true) {
                    player?.pause()
                    musicStatus.text = "Musik dijeda"
                } else {
                    if (player == null && songs.isNotEmpty()) {
                        playSong(currentIndex)
                    } else {
                        try {
                            player?.start()
                            musicStatus.text = "Musik diputar"
                        } catch (_: Exception) {
                            musicStatus.text = "Pilih lagu terlebih dahulu"
                        }
                    }
                }
            },
            true
        )

        addButton(musicCard, "Stop Musik") {
            stopMusic()
        }

        addVolume(musicCard, "Volume Musik", 80) {
            musicVolume = it / 100f
            player?.setVolume(musicVolume, musicVolume)
        }

        // MEME SOUNDBOARD
        val memeCard = section("MEME SOUNDBOARD")

        memeCard.addView(
            text("Pilih suara untuk memutarnya.", 13f, MUTED)
        )

        addButton(memeCard, "+ Tambah Meme / Sound") {
            chooseAudio(PICK_MEME)
        }

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        memeCard.addView(memeList)

        addButton(memeCard, "Stop Meme") {
            stopMeme()
        }

        addVolume(memeCard, "Volume Meme", 100) {
            memeVolume = it / 100f
            memePlayer?.setVolume(memeVolume, memeVolume)
        }

        content.addView(
            text(
                "BLOCK SONG  •  Versi Pengembangan",
                11f,
                MUTED
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, 8, 0, 8)
            }
        )

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)
        updateShizukuStatus()
    }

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
            shizukuStatus.text = "● SHIZUKU TERHUBUNG - IZIN DIBERIKAN"
            shizukuStatus.setTextColor(0xFF7DDB9A.toInt())
        } else {
            shizukuStatus.text = "● SHIZUKU AKTIF - IZIN BELUM DIBERIKAN"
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
            } catch (_: Exception) {}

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
            val row = Button(this).apply {
                text = "${i + 1}. ${songNames[i]}"
                textSize = 12f
                isAllCaps = false
                setTextColor(WHITE)
                background = GradientDrawable().apply {
                    setColor(0xFF292832.toInt())
                    cornerRadius = 14f
                }
                elevation = 0f
                setOnClickListener {
                    playSong(i)
                }
            }

            playlist.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    48
                ).apply {
                    topMargin = 4
                    bottomMargin = 4
                }
            )
        }
    }

    private fun refreshMemes() {
        memeList.removeAllViews()

        for (i in memeNames.indices) {
            val row = Button(this).apply {
                text = "▶  ${memeNames[i]}"
                textSize = 12f
                isAllCaps = false
                setTextColor(WHITE)
                background = GradientDrawable().apply {
                    setColor(0xFF292832.toInt())
                    cornerRadius = 14f
                }
                elevation = 0f
                setOnClickListener {
                    playMeme(i)
                }
            }

            memeList.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    48
                ).apply {
                    topMargin = 4
                    bottomMargin = 4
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
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )

                setDataSource(this@MainActivity, songs[index])
                setVolume(musicVolume, musicVolume)

                setOnPreparedListener {
                    it.start()
                    musicStatus.text = "Memutar: ${songNames[index]}"
                }

                setOnCompletionListener {
                    musicStatus.text = "Musik selesai"
                }

                setOnErrorListener { _, _, _ ->
                    musicStatus.text = "Gagal memutar lagu"
                    true
                }

                prepareAsync()
            }
        } catch (e: Exception) {
            musicStatus.text = "Error: ${e.message}"
        }
    }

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

    private fun stopMusic() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}

        player = null
        musicStatus.text = "Musik berhenti"
    }

    private fun stopMeme() {
        try {
            memePlayer?.stop()
            memePlayer?.release()
        } catch (_: Exception) {}

        memePlayer = null
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        stopMusic()
        stopMeme()
        super.onDestroy()
    }
}
