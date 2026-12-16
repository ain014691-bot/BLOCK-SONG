
package com.block.song

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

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

    fun all(ctx: Context): List<Sound> {
        return soundDirectory(ctx).listFiles()
            ?.filter { it.isFile && it.extension == "pcm" }
            ?.map {
                Sound(it.nameWithoutExtension, it.nameWithoutExtension, it)
            } ?: emptyList()
    }

    fun pcmFile(ctx: Context, sound: Sound): File {
        require(sound.file.exists()) { "File audio tidak ditemukan" }
        return sound.file
    }

    fun import(ctx: Context, source: File, name: String): Sound {
        require(source.exists()) { "File sumber tidak ditemukan" }

        val safeName = name
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "sound" }

        val output = File(soundDirectory(ctx), "$safeName.pcm")
        decodeToPcm(source, output)

        return Sound(safeName, safeName, output)
    }

    private fun decodeToPcm(source: File, output: File) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null

        try {
            extractor.setDataSource(source.absolutePath)

            var trackIndex = -1
            var inputFormat: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue

                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    inputFormat = format
                    break
                }
            }

            require(trackIndex >= 0 && inputFormat != null) {
                "Format audio tidak ditemukan"
            }

            extractor.selectTrack(trackIndex)

            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            FileOutputStream(output).use { stream ->
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                while (!outputDone) {
                    if (!inputDone) {
                        val index = decoder.dequeueInputBuffer(10000)

                        if (index >= 0) {
                            val buffer = decoder.getInputBuffer(index)!!
                            val size = extractor.readSampleData(buffer, 0)

                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    index, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(
                                    index, 0, size,
                                    extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }

                    val outIndex = decoder.dequeueOutputBuffer(info, 10000)

                    if (outIndex >= 0) {
                        val buffer = decoder.getOutputBuffer(outIndex)!!

                        if (info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)

                            val pcm = ByteArray(info.size)
                            buffer.get(pcm)

                            val format = decoder.outputFormat
                            val channels = format.getInteger(
                                MediaFormat.KEY_CHANNEL_COUNT
                            )
                            val rate = format.getInteger(
                                MediaFormat.KEY_SAMPLE_RATE
                            )

                            val converted = convertPcm(
                                pcm, channels, rate
                            )
                            stream.write(converted)
                        }

                        if (info.flags and
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        ) {
                            outputDone = true
                        }

                        decoder.releaseOutputBuffer(outIndex, false)
                    }
                }
            }
        } catch (e: Exception) {
            output.delete()
            throw IllegalStateException(
                "Gagal decode audio: ${e.message}", e
            )
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            extractor.release()
        }
    }

    private fun convertPcm(
        bytes: ByteArray,
        channels: Int,
        sampleRate: Int
    ): ByteArray {
        val input = ByteBuffer.wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val samples = ShortArray(input.remaining())
        input.get(samples)

        val mono = if (channels == 1) samples else {
            ShortArray(samples.size / channels) { i ->
                var total = 0
                for (c in 0 until channels) {
                    total += samples[i * channels + c].toInt()
                }
                (total / channels).toShort()
            }
        }

        if (sampleRate == 48000) {
            return ByteBuffer.allocate(mono.size * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .put(mono)
                .let { buffer ->
                    ByteArray(mono.size * 2).also {
                        ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN)
                            .asShortBuffer().put(mono)
                    }
                }
        }

        val outputCount = (mono.size.toLong() * 48000 / sampleRate).toInt()
        val resampled = ShortArray(outputCount)

        for (i in resampled.indices) {
            val position = i.toDouble() * sampleRate / 48000
            val left = position.toInt().coerceIn(0, mono.lastIndex)
            val right = (left + 1).coerceAtMost(mono.lastIndex)
            val fraction = position - left

            resampled[i] = (
                mono[left] * (1.0 - fraction) +
                mono[right] * fraction
            ).toInt().coerceIn(-32768, 32767).toShort()
        }

        val result = ByteBuffer.allocate(resampled.size * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
        resampled.forEach { result.putShort(it) }
        return result.array()
    }

    fun delete(ctx: Context, sound: Sound): Boolean {
        return sound.file.delete()
    }
}
