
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
    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()
    private var currentIndex = -1

    private lateinit var status: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var volume: SeekBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }

        val title = TextView(this).apply {
            text = "BLOCK SONG"
            textSize = 28f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 16)
        }

        status = TextView(this).apply {
            text = "Playlist kosong"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }

        val addButton = Button(this).apply {
            text = "+ TAMBAH LAGU"
            setOnClickListener { chooseSongs() }
        }

        val playlistTitle = TextView(this).apply {
            text = "PLAYLIST"
            textSize = 18f
            setPadding(4, 18, 4, 10)
        }

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(this).apply {
            addView(playlist)
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 4)
        }

        fun controlButton(label: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 13f
                minWidth = 48
                minHeight = 42
                setPadding(4, 0, 4, 0)
                setOnClickListener { action() }
            }
        }

        controls.addView(controlButton("▶") {
            if (currentIndex >= 0) playSong(currentIndex)
            else status.text = "Pilih lagu dahulu"
        })

        controls.addView(controlButton("Ⅱ") {
            if (player?.isPlaying == true) {
                player?.pause()
                status.text = "Musik dijeda"
            }
        })

        controls.addView(controlButton("■") {
            stopMusic()
        })

        val volumeLabel = TextView(this).apply {
            text = "VOLUME"
            textSize = 13f
            setPadding(4, 10, 4, 0)
        }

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

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )
        }

        root.addView(title)
        root.addView(status)
        root.addView(addButton)
        root.addView(playlistTitle)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(controls)
        root.addView(volumeLabel)
        root.addView(volume)

        setContentView(root)
    }

    private fun chooseSongs() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 100)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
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

                if (!songs.contains(uri)) {
                    songs.add(uri)
                    songNames.add(getSongName(uri))
                }
            }

            refreshPlaylist()
        }
    }

    private fun getSongName(uri: Uri): String {
        var name = "Lagu"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0) name = cursor.getString(column)
            }
        }
        return name
    }

    private fun refreshPlaylist() {
        playlist.removeAllViews()

        songNames.forEachIndexed { index, name ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(4, 5, 4, 5)
            }

            val number = TextView(this).apply {
                text = "${index + 1}."
                textSize = 13f
            }

            val songName = TextView(this).apply {
                text = name
                textSize = 14f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(8, 0, 4, 0)
            }

            val play = Button(this).apply {
                text = "▶"
                textSize = 11f
                minWidth = 42
                minHeight = 38
                setPadding(2, 0, 2, 0)
                setOnClickListener { playSong(index) }
            }

            row.addView(number)
            row.addView(songName, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ))
            row.addView(play)

            playlist.addView(row)
            playlist.addView(View(this).apply {
                setBackgroundColor(0xFFDDDDDD.toInt())
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1
            ))
        }

        status.text = "${songs.size} lagu di playlist"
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
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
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
                status.text = "Lagu selesai"
                it.release()
                player = null
            }

            mp.setOnErrorListener { _, _, _ ->
                status.text = "Gagal memutar lagu"
                player?.release()
                player = null
                true
            }

            status.text = "Memuat lagu..."
            mp.prepareAsync()

        } catch (_: Exception) {
            status.text = "Tidak bisa membuka lagu"
            player?.release()
            player = null
        }
    }

    private fun stopMusic() {
        player?.release()
        player = null
        status.text = "Musik berhenti"
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
