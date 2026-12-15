
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import android.media.AudioAttributes
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private var player: MediaPlayer? = null
    private var memePlayer: MediaPlayer? = null

    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()
    private val memes = mutableListOf<Uri>()
    private val memeNames = mutableListOf<String>()

    private var currentIndex = -1

    private lateinit var status: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var memeList: LinearLayout
    private lateinit var volume: SeekBar
    private lateinit var memeVolume: SeekBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 12)
        }

        val title = TextView(this).apply {
            text = "BLOCK SONG"
            textSize = 26f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }

        status = TextView(this).apply {
            text = "BLOCK SONG siap"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(4, 8, 4, 12)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun heading(textValue: String): TextView {
            return TextView(this).apply {
                text = textValue
                textSize = 17f
                setPadding(4, 14, 4, 8)
            }
        }

        fun button(textValue: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = textValue
                setOnClickListener { action() }
            }
        }

        content.addView(heading("MUSIC PLAYLIST"))
        content.addView(button("+ TAMBAH LAGU") {
            chooseAudio(100)
        })

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(playlist)

        val musicControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        musicControls.addView(button("▶") {
            if (currentIndex >= 0) playSong(currentIndex)
            else status.text = "Pilih lagu dahulu"
        })

        musicControls.addView(button("Ⅱ") {
            if (player?.isPlaying == true) {
                player?.pause()
                status.text = "Musik dijeda"
            }
        })

        musicControls.addView(button("■") {
            stopMusic()
        })

        content.addView(musicControls)

        content.addView(heading("VOLUME MUSIK"))

        volume = SeekBar(this).apply {
            max = 100
            progress = 80

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val level = progress / 100f
                        player?.setVolume(level, level)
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

        content.addView(volume)

        content.addView(heading("MEME SOUNDBOARD"))

        content.addView(button("+ TAMBAH SUARA MEME") {
            chooseAudio(200)
        })

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(memeList)

        content.addView(button("■ STOP MEME") {
            stopMeme()
        })

        content.addView(heading("VOLUME MEME"))

        memeVolume = SeekBar(this).apply {
            max = 100
            progress = 100

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val level = progress / 100f
                        memePlayer?.setVolume(level, level)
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

        content.addView(memeVolume)

        val scroll = ScrollView(this).apply {
            addView(content)
        }

        root.addView(title)
        root.addView(status)

        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        setContentView(root)
    }

    private fun chooseAudio(requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }

        startActivityForResult(intent, requestCode)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if ((requestCode == 100 || requestCode == 200) &&
            resultCode == RESULT_OK && data != null
        ) {
            val selected = mutableListOf<Uri>()

            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    selected.add(clip.getItemAt(i).uri)
                }
            }

            if (selected.isEmpty() && data.data != null) {
                selected.add(data.data!!)
            }

            selected.forEach { uri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}

                if (requestCode == 100) {
                    if (!songs.contains(uri)) {
                        songs.add(uri)
                        songNames.add(getAudioName(uri))
                    }
                } else {
                    if (!memes.contains(uri)) {
                        memes.add(uri)
                        memeNames.add(getAudioName(uri))
                    }
                }
            }

            if (requestCode == 100) {
                refreshPlaylist()
            } else {
                refreshMemes()
            }
        }
    }

    private fun getAudioName(uri: Uri): String {
        var name = "Audio"

        contentResolver.query(
            uri, null, null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val column = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (column >= 0) {
                    name = cursor.getString(column)
                }
            }
        }

        return name
    }

    private fun addRow(
        container: LinearLayout,
        index: Int,
        name: String,
        action: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 4)
        }

        val label = TextView(this).apply {
            text = "${index + 1}. $name"
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        val play = Button(this).apply {
            text = "▶"
            textSize = 12f
            minWidth = 48
            setOnClickListener { action() }
        }

        row.addView(label, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ))

        row.addView(play)
        container.addView(row)

        container.addView(View(this).apply {
            setBackgroundColor(0xFFCCCCCC.toInt())
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            1
        ))
    }

    private fun refreshPlaylist() {
        playlist.removeAllViews()

        songNames.forEachIndexed { index, name ->
            addRow(playlist, index, name) {
                playSong(index)
            }
        }

        status.text = "${songs.size} lagu di playlist"
    }

    private fun refreshMemes() {
        memeList.removeAllViews()

        memeNames.forEachIndexed { index, name ->
            addRow(memeList, index, name) {
                playMeme(index)
            }
        }

        status.text = "${memes.size} suara meme tersedia"
    }

    private fun playSong(index: Int) {
        if (index !in songs.indices) return

        player?.release()
        player = null
        currentIndex = index

        try {
            val mp = MediaPlayer()
            player = mp

            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(
                        AudioAttributes.CONTENT_TYPE_MUSIC
                    )
                    .build()
            )

            mp.setDataSource(this, songs[index])

            mp.setOnPreparedListener {
                val level = volume.progress / 100f
                it.setVolume(level, level)
                it.start()
                status.text = "Memutar: ${songNames[index]}"
            }

            mp.setOnCompletionListener {
                it.release()
                if (player === it) player = null
                status.text = "Lagu selesai"
            }

            mp.setOnErrorListener { _, _, _ ->
                stopMusic()
                status.text = "Gagal memutar lagu"
                true
            }

            status.text = "Memuat lagu..."
            mp.prepareAsync()

        } catch (_: Exception) {
            stopMusic()
            status.text = "Tidak bisa membuka lagu"
        }
    }

    private fun playMeme(index: Int) {
        if (index !in memes.indices) return

        stopMeme()

        try {
            val mp = MediaPlayer()
            memePlayer = mp

            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(
                        AudioAttributes.CONTENT_TYPE_SONIFICATION
                    )
                    .build()
            )

            mp.setDataSource(this, memes[index])

            mp.setOnPreparedListener {
                val level = memeVolume.progress / 100f
                it.setVolume(level, level)
                it.start()
                status.text = "Meme: ${memeNames[index]}"
            }

            mp.setOnCompletionListener {
                it.release()
                if (memePlayer === it) memePlayer = null
                status.text = "Suara meme selesai"
            }

            mp.setOnErrorListener { _, _, _ ->
                stopMeme()
                status.text = "Gagal memutar meme"
                true
            }

            status.text = "Memuat suara meme..."
            mp.prepareAsync()

        } catch (_: Exception) {
            stopMeme()
            status.text = "Tidak bisa membuka suara meme"
        }
    }

    private fun stopMusic() {
        player?.release()
        player = null
        status.text = "Musik berhenti"
    }

    private fun stopMeme() {
        memePlayer?.release()
        memePlayer = null
        status.text = "Suara meme berhenti"
    }

    override fun onDestroy() {
        player?.release()
        player = null

        memePlayer?.release()
        memePlayer = null

        super.onDestroy()
    }
}
