
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_SHIZUKU = 1001
        private const val PICK_SONG = 100
        private const val PICK_MEME = 200
    }

    private var player: MediaPlayer? = null
    private var memePlayer: MediaPlayer? = null

    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()
    private val memes = mutableListOf<Uri>()
    private val memeNames = mutableListOf<String>()

    private var currentIndex = 0

    private lateinit var shizukuStatus: TextView
    private lateinit var musicStatus: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var memeList: LinearLayout

    private var musicVolume = 0.8f
    private var memeVolume = 1.0f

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

        Shizuku.addRequestPermissionResultListener(permissionListener)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun text(value: String, size: Float = 16f): TextView {
            return TextView(this).apply {
                text = value
                textSize = size
                setPadding(0, 12, 0, 12)
            }
        }

        fun button(value: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = value
                setOnClickListener { action() }
            }
        }

        content.addView(text("BLOCK SONG", 28f))
        musicStatus = text("Pemutar musik siap")
        content.addView(musicStatus)

        content.addView(text("SHIZUKU CONTROL", 20f))
        shizukuStatus = text("Memeriksa Shizuku...")
        content.addView(shizukuStatus)

        content.addView(button("PERIKSA SHIZUKU") {
            updateShizukuStatus()
        })

        content.addView(button("MINTA IZIN SHIZUKU") {
            requestShizukuPermission()
        })

        content.addView(text("KONEKSI ROBLOX", 20f))
        content.addView(text(
            "Mesin pengiriman audio ke Roblox belum terpasang. " +
            "Izin Shizuku saja belum cukup untuk mengirim suara ke mikrofon game."
        ))

        val gameButton = button("MASUKKAN SUARA KE GAME") {
            Toast.makeText(
                this,
                "Fitur pengiriman audio belum tersedia",
                Toast.LENGTH_LONG
            ).show()
        }
        gameButton.isEnabled = false
        content.addView(gameButton)

        content.addView(text("MUSIC PLAYLIST", 20f))
        content.addView(button("TAMBAH LAGU") {
            chooseAudio(PICK_SONG)
        })

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(playlist)

        content.addView(button("PLAY / PAUSE") {
            if (player?.isPlaying == true) {
                player?.pause()
                musicStatus.text = "Musik dijeda"
            } else {
                if (player == null && songs.isNotEmpty()) {
                    playSong(currentIndex)
                } else {
                    player?.start()
                    musicStatus.text = "Musik diputar"
                }
            }
        })

        content.addView(button("STOP MUSIK") {
            stopMusic()
        })

        content.addView(text("Volume Musik"))
        val musicSeek = SeekBar(this).apply {
            max = 100
            progress = 80
            setOnSeekBarChangeListener(object :
                SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    musicVolume = progress / 100f
                    player?.setVolume(musicVolume, musicVolume)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        content.addView(musicSeek)

        content.addView(text("MEME SOUNDBOARD", 20f))
        content.addView(button("TAMBAH MEME / SOUND") {
            chooseAudio(PICK_MEME)
        })

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(memeList)

        content.addView(button("STOP MEME") {
            stopMeme()
        })

        content.addView(text("Volume Meme"))
        val memeSeek = SeekBar(this).apply {
            max = 100
            progress = 100
            setOnSeekBarChangeListener(object :
                SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    memeVolume = progress / 100f
                    memePlayer?.setVolume(memeVolume, memeVolume)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        content.addView(memeSeek)

        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)

        updateShizukuStatus()
    }

    private fun updateShizukuStatus() {
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }

        if (!binderAlive) {
            shizukuStatus.text = "🔴 SHIZUKU TERPUTUS"
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }

        shizukuStatus.text = if (granted) {
            "🟢 SHIZUKU TERHUBUNG - IZIN DIBERIKAN"
        } else {
            "🟡 SHIZUKU AKTIF - IZIN BELUM DIBERIKAN"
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
                PackageManager.PERMISSION_GRANTED) {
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
        val cursor = contentResolver.query(
            uri,
            null,
            null,
            null,
            null
        )

        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(
                    android.provider.OpenableColumns.DISPLAY_NAME
                )
                if (index >= 0) name = it.getString(index)
            }
        }
        return name
    }

    private fun refreshPlaylist() {
        playlist.removeAllViews()

        for (i in songNames.indices) {
            val row = Button(this).apply {
                text = "${i + 1}. ${songNames[i]}"
                setOnClickListener {
                    playSong(i)
                }
            }
            playlist.addView(row)
        }
    }

    private fun refreshMemes() {
        memeList.removeAllViews()

        for (i in memeNames.indices) {
            val row = Button(this).apply {
                text = "▶ ${memeNames[i]}"
                setOnClickListener {
                    playMeme(i)
                }
            }
            memeList.addView(row)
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
        } catch (e: Exception) {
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
