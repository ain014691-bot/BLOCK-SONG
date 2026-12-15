
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.media.MediaPlayer
import android.media.AudioAttributes
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private var player: MediaPlayer? = null
    private var selectedMusic: Uri? = null

    private lateinit var status: TextView
    private lateinit var volume: SeekBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 32)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val title = TextView(this).apply {
            text = "BLOCK SONG"
            textSize = 30f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 30)
        }

        status = TextView(this).apply {
            text = "Belum ada musik"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
        }

        fun makeButton(label: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = label
                setOnClickListener { action() }
            }
        }

        val importButton = makeButton("IMPORT MUSIK") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "audio/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(intent, 100)
        }

        val playButton = makeButton("PLAY") {
            playMusic()
        }

        val pauseButton = makeButton("PAUSE") {
            player?.takeIf { it.isPlaying }?.pause()
            status.text = "Musik dijeda"
        }

        val stopButton = makeButton("STOP") {
            player?.release()
            player = null
            status.text = "Musik berhenti"
        }

        val volumeLabel = TextView(this).apply {
            text = "VOLUME"
            textSize = 16f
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

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {}
                }
            )
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(importButton)
        layout.addView(playButton)
        layout.addView(pauseButton)
        layout.addView(stopButton)
        layout.addView(volumeLabel)
        layout.addView(volume)

        layout.addView(
            TextView(this).apply {
                text = "MICROPHONE: tahap integrasi berikutnya"
                textSize = 13f
                setPadding(0, 30, 0, 0)
            }
        )

        setContentView(layout)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 100 &&
            resultCode == RESULT_OK &&
            data?.data != null
        ) {
            selectedMusic = data.data

            try {
                contentResolver.takePersistableUriPermission(
                    selectedMusic!!,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}

            status.text = "Musik berhasil dipilih"
        }
    }

    private fun playMusic() {
        val uri = selectedMusic

        if (uri == null) {
            status.text = "Pilih musik terlebih dahulu"
            return
        }

        if (player != null) {
            if (player!!.isPlaying) {
                return
            }
            try {
                player!!.start()
                status.text = "Musik diputar"
                return
            } catch (_: Exception) {
                player?.release()
                player = null
            }
        }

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

            mp.setDataSource(this, uri)

            mp.setOnPreparedListener {
                it.setVolume(
                    volume.progress / 100f,
                    volume.progress / 100f
                )
                it.start()
                status.text = "Musik sedang diputar"
            }

            mp.setOnCompletionListener {
                status.text = "Musik selesai"
                it.release()
                player = null
            }

            mp.setOnErrorListener { _, _, _ ->
                status.text = "Gagal memutar musik"
                player?.release()
                player = null
                true
            }

            status.text = "Memuat musik..."
            mp.prepareAsync()

        } catch (_: Exception) {
            status.text = "Gagal membuka file musik"
            player?.release()
            player = null
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }
}
