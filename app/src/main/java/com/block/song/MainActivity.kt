
package com.block.song

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.OpenableColumns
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

        private const val BG = 0xFF050507.toInt()
        private const val CARD = 0xFF14121A.toInt()
        private const val PURPLE = 0xFFB52BFF.toInt()
        private const val WHITE = 0xFFF7F2FF.toInt()
        private const val MUTED = 0xFFAAA6B5.toInt()
        private const val GREEN = 0xFF39FF59.toInt()
        private const val RED = 0xFFFF5555.toInt()
    }

    private var player: MediaPlayer? = null
    private var memePlayer: MediaPlayer? = null

    private var vMicHandle: VMicHandle? = null
    private var audioPatch: AudioPatch? = null

    private var micEnabled = false
    private var gameEnabled = false
    private var musicEnabled = true

    private var repeatEnabled = false
    private var shuffleEnabled = false

    private val songs = mutableListOf<Uri>()
    private val songNames = mutableListOf<String>()

    private val memes = mutableListOf<Uri>()
    private val memeNames = mutableListOf<String>()

    private val favorites = mutableSetOf<Int>()

    private var currentIndex = 0
    private var currentTab = 0

    private var musicVolume = 0.8f
    private var memeVolume = 1f

    private lateinit var content: LinearLayout
    private lateinit var shizukuStatus: TextView
    private lateinit var musicStatus: TextView
    private lateinit var playlist: LinearLayout
    private lateinit var memeList: LinearLayout
    private lateinit var playPauseButton: Button

    private lateinit var gameSwitch: Switch
    private lateinit var micSwitch: Switch
    private lateinit var musicSwitch: Switch

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener {
                requestCode, grantResult ->

            if (requestCode == REQUEST_SHIZUKU) {
                runOnUiThread {
                    updateShizukuStatus()

                    Toast.makeText(
                        this,
                        if (grantResult ==
                            PackageManager.PERMISSION_GRANTED)
                            "Izin Shizuku diberikan"
                        else "Izin Shizuku ditolak",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = BG
        window.navigationBarColor = BG

        Shizuku.addRequestPermissionResultListener(
            permissionListener
        )

        buildInterface()
        updateShizukuStatus()
    }

    private fun buildInterface() {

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
            setPadding(dp(14), dp(18), dp(14), dp(18))
        }

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        buildHeader()
        buildModePanel()
        buildTabs()
        buildVolumePanel()
        buildPlaylist()
        buildSoundboard()
        buildPlayerControls()

        setContentView(root)
    }

    // HEADER

    private fun buildHeader() {

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(16))
        }

        header.addView(
            makeText(
                "♫  BLOCK SONG  ♫",
                25f,
                WHITE,
                true
            ).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.05f
            }
        )

        header.addView(
            makeText("BY JULAK", 14f, PURPLE, true).apply {
                gravity = Gravity.CENTER
            }
        )

        header.addView(
            makeText(
                "MUSIC PLAYER  •  MEME SOUNDBOARD",
                10f,
                MUTED
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        content.addView(header)
    }

    // THREE MODE PANEL

    private fun buildModePanel() {

        val card = makeGlowCard()

        card.addView(
            makeText(
                "SYSTEM CONTROL",
                12f,
                PURPLE,
                true
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        gameSwitch = createModeSwitch(
            row,
            "🎮",
            "GAME",
            "Koneksi Game",
            false
        ) { enabled ->
            gameEnabled = enabled

            if (enabled) {
                Toast.makeText(
                    this,
                    "GAME mode dipilih",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        addVerticalDivider(row)

        micSwitch = createModeSwitch(
            row,
            "🎙",
            "MIC",
            "Mikrofon",
            false
        ) { enabled ->
            if (enabled) {
                startVirtualMic()
            } else {
                stopVirtualMic()
            }
        }

        addVerticalDivider(row)

        musicSwitch = createModeSwitch(
            row,
            "♫",
            "MUSIK",
            "Musik & Soundboard",
            true
        ) { enabled ->
            musicEnabled = enabled

            if (!enabled) {
                stopMusic()
                stopMeme()
            }
        }

        card.addView(
            row,
            LinearLayout.LayoutParams(-1, -2)
        )

        content.addView(
            card,
            sectionParams()
        )

        shizukuStatus = makeText(
            "Memeriksa Shizuku...",
            11f,
            MUTED
        )

        content.addView(shizukuStatus)

        val permissionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addButton(
            permissionRow,
            "Periksa Shizuku",
            1f
        ) {
            updateShizukuStatus()
        }

        addButton(
            permissionRow,
            "Minta Izin",
            1f
        ) {
            requestShizukuPermission()
        }

        content.addView(permissionRow)
    }

    private fun createModeSwitch(
        parent: LinearLayout,
        icon: String,
        title: String,
        subtitle: String,
        initial: Boolean,
        action: (Boolean) -> Unit
    ): Switch {

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(7), dp(2), dp(7))
        }

        column.addView(
            makeText(
                "$icon $title",
                13f,
                WHITE,
                true
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        column.addView(
            makeText(
                subtitle,
                9f,
                MUTED
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        val status = makeText(
            if (initial) "ON" else "OFF",
            12f,
            if (initial) GREEN else MUTED,
            true
        ).apply {
            gravity = Gravity.CENTER
        }

        val toggle = Switch(this).apply {
            isChecked = initial

            thumbTintList = ColorStateList.valueOf(WHITE)

            trackTintList = ColorStateList.valueOf(
                if (initial) PURPLE else 0xFF55505D.toInt()
            )

            setOnCheckedChangeListener { _, checked ->

                status.text = if (checked) "ON" else "OFF"

                status.setTextColor(
                    if (checked) GREEN else MUTED
                )

                trackTintList = ColorStateList.valueOf(
                    if (checked) PURPLE
                    else 0xFF55505D.toInt()
                )

                action(checked)
            }
        }

        column.addView(toggle)
        column.addView(status)

        parent.addView(
            column,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        return toggle
    }

    private fun addVerticalDivider(parent: LinearLayout) {
        parent.addView(
            android.view.View(this).apply {
                setBackgroundColor(0xFF66516F.toInt())
            },
            LinearLayout.LayoutParams(dp(1), dp(65))
        )
    }

    // TABS

    private fun buildTabs() {

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addButton(row, "♫ Playlist Musik", 1f, true) {
            showTab(0)
        }

        addButton(row, "≋ Soundboard", 1f) {
            showTab(1)
        }

        content.addView(row)
        showTab(0)
    }

    private fun showTab(tab: Int) {
        currentTab = tab

        if (::playlist.isInitialized) {
            playlist.visibility =
                if (tab == 0) android.view.View.VISIBLE
                else android.view.View.GONE
        }

        if (::memeList.isInitialized) {
            memeList.visibility =
                if (tab == 1) android.view.View.VISIBLE
                else android.view.View.GONE
        }
    }

    // VOLUME

    private fun buildVolumePanel() {

        val card = makeCard()

        addVolume(
            card,
            "🔊 Volume Musik",
            80
        ) {
            musicVolume = it / 100f
            player?.setVolume(musicVolume, musicVolume)
        }

        addVolume(
            card,
            "Volume Meme",
            100
        ) {
            memeVolume = it / 100f
            memePlayer?.setVolume(memeVolume, memeVolume)
        }

        content.addView(card, sectionParams())
    }

    // PLAYLIST

    private fun buildPlaylist() {

        val card = makeCard()

        card.addView(
            makeText("MUSIC PLAYLIST", 14f, PURPLE, true)
        )

        musicStatus = makeText(
            "Pemutar musik siap",
            11f,
            MUTED
        )

        card.addView(musicStatus)

        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addButton(addRow, "+ Tambah Lagu", 1f) {
            chooseAudio(PICK_SONG)
        }

        addButton(addRow, "Hapus", 0.8f) {
            deleteCurrentSong()
        }

        card.addView(addRow)

        playlist = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        card.addView(playlist)

        content.addView(card, sectionParams())
    }

    // SOUNDBOARD

    private fun buildSoundboard() {

        val card = makeCard()

        card.addView(
            makeText("MEME SOUNDBOARD", 14f, PURPLE, true)
        )

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addButton(row, "+ Tambah Meme", 1f) {
            chooseAudio(PICK_MEME)
        }

        addButton(row, "Stop Meme", 1f) {
            stopMeme()
        }

        card.addView(row)

        memeList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }

        card.addView(memeList)

        content.addView(card, sectionParams())
    }

    // PLAYER CONTROLS

    private fun buildPlayerControls() {

        val card = makeGlowCard()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        addButton(row, "Tambah", 1f) {
            chooseAudio(PICK_SONG)
        }

        addButton(row, "Hapus", 0.8f) {
            deleteCurrentSong()
        }

        addButton(row, "◀", 0.8f) {
            previousSong()
        }

        playPauseButton = addButton(
            row,
            "▶",
            1f,
            true
        ) {
            toggleMusic()
        }

        addButton(row, "▶|", 0.8f) {
            nextSong()
        }

        addButton(row, "↻", 0.8f) {
            repeatEnabled = !repeatEnabled

            Toast.makeText(
                this,
                if (repeatEnabled) "Ulang aktif" else "Ulang mati",
                Toast.LENGTH_SHORT
            ).show()
        }

        addButton(row, "⤨", 0.8f) {
            shuffleEnabled = !shuffleEnabled

            Toast.makeText(
                this,
                if (shuffleEnabled) "Acak aktif" else "Acak mati",
                Toast.LENGTH_SHORT
            ).show()
        }

        card.addView(row)
        content.addView(card, sectionParams())
    }

    // VOLUME SLIDER

    private fun addVolume(
        parent: LinearLayout,
        label: String,
        initial: Int,
        onChange: (Int) -> Unit
    ) {

        parent.addView(makeText(label, 11f, MUTED))

        val seek = SeekBar(this).apply {
            max = 100
            progress = initial

            progressTintList = ColorStateList.valueOf(PURPLE)
            thumbTintList = ColorStateList.valueOf(WHITE)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {

                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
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

        parent.addView(
            seek,
            LinearLayout.LayoutParams(-1, dp(35))
        )
    }

    // VIRTUAL MIC

    private fun startVirtualMic() {

        try {

            if (vMicHandle != null) return

            val format = android.media.AudioFormat.Builder()
                .setEncoding(
                    android.media.AudioFormat.ENCODING_PCM_16BIT
                )
                .setSampleRate(48000)
                .setChannelMask(
                    android.media.AudioFormat.CHANNEL_OUT_MONO
                )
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

            audioPatch = handle.sourceApp(
                uid = applicationInfo.uid,
                presets = intArrayOf(
                    MediaRecorder.AudioSource.MIC
                ),
                start = true
            )

            micEnabled = true

            Toast.makeText(
                this,
                "Permintaan Virtual Mic dijalankan",
                Toast.LENGTH_SHORT
            ).show()

        } catch (e: Exception) {

            stopVirtualMic()

            if (::micSwitch.isInitialized) {
                micSwitch.isChecked = false
            }

            Toast.makeText(
                this,
                "MIC gagal: ${e.message}",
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
    }

    // SHIZUKU

    private fun updateShizukuStatus() {

        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }

        if (!alive) {
            shizukuStatus.text = "● SHIZUKU TERPUTUS"
            shizukuStatus.setTextColor(RED)
            return
        }

        val granted = try {
            Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }

        if (granted) {
            shizukuStatus.text = "● SHIZUKU AKTIF - IZIN DIBERIKAN"
            shizukuStatus.setTextColor(GREEN)
        } else {
            shizukuStatus.text = "● SHIZUKU AKTIF - IZIN DIPERLUKAN"
            shizukuStatus.setTextColor(0xFFFFC66D.toInt())
        }
    }

    private fun requestShizukuPermission() {

        try {

            if (!Shizuku.pingBinder()) {
                Toast.makeText(
                    this,
                    "Jalankan Shizuku terlebih dahulu",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            if (Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
            ) {
                updateShizukuStatus()
            } else {
                Shizuku.requestPermission(REQUEST_SHIZUKU)
            }

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Shizuku error: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // FILE PICKER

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
                    OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    name = it.getString(index) ?: "Audio"
                }
            }
        }

        return name
    }

    // PLAYLIST

    private fun refreshPlaylist() {

        playlist.removeAllViews()

        for (i in songNames.indices) {

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(CARD, 12)
                setPadding(dp(6), dp(3), dp(6), dp(3))
            }

            val play = makeButton("▶", true) {
                playSong(i)
            }

            row.addView(
                play,
                LinearLayout.LayoutParams(dp(42), dp(42))
            )

            val name = makeText(
                songNames[i],
                12f,
                WHITE,
                true
            )

            row.addView(
                name,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(8)
                }
            )

            addSmallButton(
                row,
                if (favorites.contains(i)) "♥" else "♡"
            ) {
                if (!favorites.add(i)) favorites.remove(i)
                refreshPlaylist()
            }

            addSmallButton(row, "⋮") {
                currentIndex = i
                showSongMenu(i)
            }

            playlist.addView(
                row,
                sectionParams()
            )
        }
    }

    private fun showSongMenu(index: Int) {

        val options = arrayOf(
            "Putar lagu",
            "Hapus lagu"
        )

        android.app.AlertDialog.Builder(this)
            .setTitle(songNames[index])
            .setItems(options) { _, which ->

                when (which) {
                    0 -> playSong(index)
                    1 -> {
                        songs.removeAt(index)
                        songNames.removeAt(index)
                        refreshPlaylist()
                    }
                }
            }
            .show()
    }

    private fun refreshMemes() {

        memeList.removeAllViews()

        for (i in memeNames.indices) {

            addButton(
                memeList,
                "▶  ${memeNames[i]}",
                1f
            ) {
                playMeme(i)
            }
        }
    }

    private fun deleteCurrentSong() {

        if (songs.isEmpty()) return

        val index = currentIndex.coerceIn(0, songs.lastIndex)

        stopMusic()

        songs.removeAt(index)
        songNames.removeAt(index)

        currentIndex = 0

        refreshPlaylist()
    }

    // MUSIC PLAYER

    private fun toggleMusic() {

        if (!musicEnabled) {
            Toast.makeText(
                this,
                "Aktifkan mode MUSIK terlebih dahulu",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (player?.isPlaying == true) {
            player?.pause()
            updatePlayButton(false)
            musicStatus.text = "Musik dijeda"
            return
        }

        if (player == null) {

            if (songs.isNotEmpty()) {
                playSong(currentIndex)
            } else {
                musicStatus.text = "Tambahkan lagu terlebih dahulu"
            }

            return
        }

        try {
            player?.start()
            updatePlayButton(true)
            musicStatus.text = "Musik diputar"
        } catch (_: Exception) {
        }
    }

    private fun playSong(index: Int) {

        if (!musicEnabled) return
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

                setDataSource(
                    this@MainActivity,
                    songs[index]
                )

                setVolume(musicVolume, musicVolume)

                setOnPreparedListener {
                    it.start()

                    musicStatus.text =
                        "Memutar: ${songNames[index]}"

                    updatePlayButton(true)
                }

                setOnCompletionListener {

                    updatePlayButton(false)

                    if (repeatEnabled) {
                        playSong(currentIndex)
                    } else if (songs.isNotEmpty()) {
                        nextSong()
                    }
                }

                setOnErrorListener { _, _, _ ->
                    musicStatus.text = "Gagal memutar lagu"
                    updatePlayButton(false)
                    true
                }

                prepareAsync()
            }

        } catch (e: Exception) {
            musicStatus.text = "Error: ${e.message}"
        }
    }

    private fun nextSong() {

        if (songs.isEmpty()) return

        currentIndex = if (shuffleEnabled) {
            songs.indices.random()
        } else {
            (currentIndex + 1) % songs.size
        }

        playSong(currentIndex)
    }

    private fun previousSong() {

        if (songs.isEmpty()) return

        currentIndex = if (currentIndex <= 0) {
            songs.lastIndex
        } else {
            currentIndex - 1
        }

        playSong(currentIndex)
    }

    private fun updatePlayButton(playing: Boolean) {
        if (::playPauseButton.isInitialized) {
            playPauseButton.text =
                if (playing) "Ⅱ" else "▶"
        }
    }

    private fun stopMusic() {

        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {
        }

        player = null

        if (::musicStatus.isInitialized) {
            musicStatus.text = "Musik berhenti"
        }

        updatePlayButton(false)
    }

    // MEME PLAYER

    private fun playMeme(index: Int) {

        if (!musicEnabled) return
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

                setDataSource(
                    this@MainActivity,
                    memes[index]
                )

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

    private fun stopMeme() {

        try {
            memePlayer?.stop()
            memePlayer?.release()
        } catch (_: Exception) {
        }

        memePlayer = null
    }

    // UI HELPERS

    private fun makeText(
        value: String,
        size: Float = 13f,
        color: Int = WHITE,
        bold: Boolean = false
    ) = TextView(this).apply {

        text = value
        textSize = size
        setTextColor(color)

        if (bold) {
            setTypeface(null, Typeface.BOLD)
        }

        setPadding(0, dp(3), 0, dp(3))
    }

    private fun rounded(
        color: Int,
        radius: Int
    ) = GradientDrawable().apply {

        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), 0xFF50305F.toInt())
    }

    private fun makeCard() =
        LinearLayout(this).apply {

            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), dp(9), dp(11), dp(10))
            background = rounded(CARD, 16)
        }

    private fun makeGlowCard() =
        LinearLayout(this).apply {

            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(8))

            background = GradientDrawable().apply {
                setColor(0xFF100B16.toInt())
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), PURPLE)
            }
        }

    private fun makeButton(
        value: String,
        primary: Boolean = false,
        action: () -> Unit
    ) = Button(this).apply {

        text = value
        textSize = 11f
        isAllCaps = false

        minHeight = dp(36)
        minimumHeight = dp(36)

        setPadding(dp(3), 0, dp(3), 0)

        setTextColor(
            if (primary) Color.BLACK else WHITE
        )

        background = rounded(
            if (primary) PURPLE else 0xFF28232E.toInt(),
            12
        )

        elevation = 0f

        setOnClickListener {
            action()
        }
    }

    private fun addButton(
        parent: LinearLayout,
        value: String,
        weight: Float = 1f,
        primary: Boolean = false,
        action: () -> Unit
    ): Button {

        val button = makeButton(
            value,
            primary,
            action
        )

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(40), weight).apply {
                marginStart = dp(3)
                marginEnd = dp(3)
                topMargin = dp(3)
                bottomMargin = dp(3)
            }
        )

        return button
    }

    private fun addSmallButton(
        parent: LinearLayout,
        value: String,
        action: () -> Unit
    ) {

        val button = makeButton(value, false, action)

        parent.addView(
            button,
            LinearLayout.LayoutParams(dp(39), dp(38))
        )
    }

    private fun sectionParams() =
        LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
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
