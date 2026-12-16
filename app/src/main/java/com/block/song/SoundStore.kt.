
package com.block.song

import android.content.Context
import java.io.File

object SoundStore {

    data class Sound(
        val id: String,
        val name: String,
        val file: File
    )

    private fun soundDirectory(ctx: Context): File {
        return File(ctx.filesDir, "sounds").apply {
            if (!exists()) mkdirs()
        }
    }

    fun pcmFile(ctx: Context, sound: Sound): File {
        require(sound.file.exists()) {
            "File audio tidak ditemukan"
        }
        return sound.file
    }

    fun all(ctx: Context): List<Sound> {
        return soundDirectory(ctx)
            .listFiles()
            ?.filter { it.isFile }
            ?.map {
                Sound(
                    id = it.nameWithoutExtension,
                    name = it.nameWithoutExtension,
                    file = it
                )
            }
            ?: emptyList()
    }

    fun import(
        ctx: Context,
        source: File,
        name: String
    ): Sound {
        require(source.exists()) {
            "File sumber tidak ditemukan"
        }

        val safeName = name
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "sound" }

        val destination = File(
            soundDirectory(ctx),
            "$safeName.pcm"
        )

        source.copyTo(destination, overwrite = true)

        return Sound(
            id = safeName,
            name = safeName,
            file = destination
        )
    }

    fun delete(ctx: Context, sound: Sound): Boolean {
        return sound.file.delete()
    }
}
