
package com.block.song

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

object SoundStore {

    data class Sound(
        val id: String,
        val name: String,
        val file: File
    )

    private const val TARGET_RATE = 48000

    private fun soundDirectory(ctx: Context) =
        File(ctx.filesDir, "sounds").apply { mkdirs() }

    fun all(ctx: Context): List<Sound> =
        soundDirectory(ctx).listFiles()
            ?.filter { it.isFile && it.extension == "pcm" }
            ?.map { Sound(it.nameWithoutExtension, it.nameWithoutExtension, it) }
            ?: emptyList()

    fun pcmFile(ctx: Context, sound: Sound): File {
        require(sound.file.exists() && sound.file.length() > 0) {
            "File PCM tidak ditemukan atau kosong"
        }
        return sound.file
    }

    fun import(ctx: Context, source: File, name: String): Sound {
        require(source.exists() && source.length() > 0) {
            "File sumber tidak ditemukan atau kosong"
        }

        val safeName = name.replace(
            Regex("[^a-zA-Z0-9_-]"), "_"
        ).ifBlank { "sound" }

        val output = File(soundDirectory(ctx), "$safeName.pcm")
        decodeToPcm(source, output)

        require(output.exists() && output.length() >= 2) {
            "Hasil konversi PCM kosong"
        }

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

            decoder = MediaCodec.createDecoderByType(
                inputFormat.getString(MediaFormat.KEY_MIME)!!
            )

            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            var outputRate = TARGET_RATE
            var outputChannels = 1
            var encoding = MediaCodecInfoFallback.PCM_16

            FileOutputStream(output).use { stream ->
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = decoder.dequeueInputBuffer(10000)

                        if (inputIndex >= 0) {
                            val buffer = decoder.getInputBuffer(inputIndex)!!
                            buffer.clear()

                            val size = extractor.readSampleData(buffer, 0)

                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inputIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(
                                    inputIndex, 0, size,
                                    extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }

                    val outputIndex = decoder.dequeueOutputBuffer(info, 10000)

                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val format = decoder.outputFormat

                            outputRate = format.getInteger(
                                MediaFormat.KEY_SAMPLE_RATE
                            )

                            outputChannels = format.getInteger(
                                MediaFormat.KEY_CHANNEL_COUNT
                            )

                            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                encoding = format.getInteger(
                                    MediaFormat.KEY_PCM_ENCODING
                                )
                            }

                            require(
                                encoding == MediaCodecInfoFallback.PCM_16
                            ) {
                                "Decoder menghasilkan PCM bukan 16-bit"
                            }
                        }

                        outputIndex >= 0 -> {
                            try {
                                if (info.size > 0) {
                                    val buffer = decoder.getOutputBuffer(outputIndex)!!
                                    buffer.position(info.offset)
                                    buffer.limit(info.offset + info.size)

                                    val bytes = ByteArray(info.size)
                                    buffer.get(bytes)

                                    val pcm = convertPcm(
                                        bytes,
                                        outputChannels,
                                        outputRate
                                    )

                                    stream.write(pcm)
                                }

                                if (
                                    info.flags and
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                ) {
                                    outputDone = true
                                }
                            } finally {
                                decoder.releaseOutputBuffer(outputIndex, false)
                            }
                        }
                    }
                }
            }

            require(output.length() >= 2) {
                "Decoder tidak menghasilkan audio"
            }

        } catch (e: Exception) {
            output.delete()
            throw IllegalStateException(
                "Gagal decode audio: ${e.message}", e
            )
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertPcm(
        bytes: ByteArray,
        channels: Int,
        sampleRate: Int
    ): ByteArray {
        require(channels > 0 && sampleRate > 0) {
            "Format PCM tidak valid"
        }

        val input = ByteBuffer.wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()

        val samples = ShortArray(input.remaining())
        input.get(samples)

        val usable = samples.size - samples.size % channels
        require(usable > 0) { "Data PCM kosong" }

        val mono = ShortArray(usable / channels) { i ->
            var total = 0L

            for (c in 0 until channels) {
                total += samples[i * channels + c].toLong()
            }

            (total / channels).toInt()
                .coerceIn(-32768, 32767).toShort()
        }

        val resampled = if (sampleRate == TARGET_RATE) {
            mono
        } else {
            val count = (
                mono.size.toLong() * TARGET_RATE / sampleRate
            ).toInt().coerceAtLeast(1)

            ShortArray(count) { i ->
                val position = i.toDouble() * sampleRate / TARGET_RATE
                val left = position.toInt().coerceIn(0, mono.lastIndex)
                val right = (left + 1).coerceAtMost(mono.lastIndex)
                val fraction = position - left

                (
                    mono[left] * (1.0 - fraction) +
                    mono[right] * fraction
                ).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }

        val result = ByteBuffer.allocate(resampled.size * 2)
            .order(ByteOrder.LITTLE_ENDIAN)

        resampled.forEach { result.putShort(it) }

        return result.array()
    }

    fun delete(ctx: Context, sound: Sound): Boolean =
        sound.file.delete()

    private object MediaCodecInfoFallback {
        const val PCM_16 = 2
    }
}
