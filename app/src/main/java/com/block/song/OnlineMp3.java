package com.block.song;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Direct HTTP(S) MP3/AAC audio streamer.
 * Keeps the existing ShellService Binder protocol:
 * TX 11 begin(String id, int capacity)
 * TX 12 PCM(String id, short[] samples)
 * TX 13 end(String id)
 * TX 14 free space(String id)
 *
 * Output is PCM16 mono at 48 kHz. This class does not modify the local
 * Engine.smali playback path.
 */
public final class OnlineMp3 {
    private static final String TAG = "BLOCK_SONG_ONLINE";
    private static final int TX_BEGIN = 11;
    private static final int TX_CHUNK = 12;
    private static final int TX_END = 13;
    private static final int TX_SPACE = 14;

    private static final int TARGET_RATE = 48000;
    private static final int BUFFER_SAMPLES = 180000;
    private static final int MAX_CHUNK_SAMPLES = 4096;
    private static final long CODEC_TIMEOUT_US = 10000L;

    private static volatile Thread worker;
    private static volatile AtomicBoolean stopFlag;
    private static volatile StatusListener statusListener;
    private static volatile boolean paused;
    private static final Object pauseLock = new Object();
    private static volatile LocalAudioOutput activeLocalOutput;

    public interface StatusListener {
        void onStatus(String message);
    }

    public static void setStatusListener(StatusListener listener) {
        statusListener = listener;
    }

    private static void reportStatus(String message) {
        StatusListener listener = statusListener;
        if (listener != null) {
            try {
                listener.onStatus(message);
            } catch (Exception ignored) {
            }
        }
        Log.i(TAG, message);
    }

    private OnlineMp3() {
    }

    public static synchronized void play(
            final String url, final String sessionId, final IBinder binder) {
        stop();

        if (url == null ||
                !(url.startsWith("https://") || url.startsWith("http://"))) {
            throw new IllegalArgumentException(
                    "URL harus berupa link audio HTTP/HTTPS langsung");
        }
        if (sessionId == null || sessionId.length() == 0 || binder == null) {
            throw new IllegalArgumentException(
                    "Session ID atau Binder tidak tersedia");
        }

        final AtomicBoolean flag = new AtomicBoolean(false);
        stopFlag = flag;
        synchronized (pauseLock) {
            paused = false;
            pauseLock.notifyAll();
        }

        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                decodeAndStream(url, sessionId, binder, flag);
            }
        }, "BLOCK-SONG-ONLINE");

        thread.setPriority(Thread.NORM_PRIORITY);
        worker = thread;
        thread.start();
    }

    public static void pause() {
        synchronized (pauseLock) {
            if (worker == null) return;
            paused = true;
        }
        LocalAudioOutput output = activeLocalOutput;
        if (output != null) output.pause();
        reportStatus("Online Music dijeda.");
    }

    public static void resume() {
        synchronized (pauseLock) {
            if (worker == null) return;
            paused = false;
            pauseLock.notifyAll();
        }
        LocalAudioOutput output = activeLocalOutput;
        if (output != null) output.resume();
        reportStatus("Online Music dilanjutkan dari posisi terakhir.");
    }

    public static boolean isPaused() {
        return paused;
    }

    private static void waitWhilePaused(AtomicBoolean flag)
            throws InterruptedException {
        synchronized (pauseLock) {
            while (paused && !stopped(flag)) {
                pauseLock.wait(100L);
            }
        }
    }

    public static synchronized void stop() {
        synchronized (pauseLock) {
            paused = false;
            pauseLock.notifyAll();
        }
        AtomicBoolean flag = stopFlag;
        if (flag != null) {
            flag.set(true);
        }

        Thread thread = worker;
        if (thread != null) {
            thread.interrupt();
        }

        stopFlag = null;
        worker = null;
    }

    private static boolean stopped(AtomicBoolean flag) {
        return flag.get() || Thread.currentThread().isInterrupted();
    }

    private static void decodeAndStream(
            String url, String sessionId, IBinder binder, AtomicBoolean flag) {

        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        LocalAudioOutput localOutput = null;

        boolean begun = false;
        boolean inputDone = false;
        boolean outputEos = false;
        long inputSamples = 0L;
        long decodedFrames = 0L;
        long pcmSamplesSent = 0L;
        int inputBuffersQueued = 0;
        int outputBuffersReceived = 0;
        int sourceRate = TARGET_RATE;
        int sourceChannels = 2;
        int sourceEncoding = 2;
        String mime = "unknown";

        PcmResampler resampler = new PcmResampler();

        try {
            HashMap<String, String> headers = new HashMap<String, String>();
            headers.put("User-Agent", "BLOCK-SONG/1.0 Android");
            headers.put("Accept", "audio/mpeg,audio/*;q=0.9,*/*;q=0.8");
            headers.put("Icy-MetaData", "0");

            reportStatus("Menghubungkan audio...");
            extractor.setDataSource(url, headers);

            int audioTrack = -1;
            MediaFormat inputFormat = null;

            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String trackMime = format.getString(MediaFormat.KEY_MIME);

                if (trackMime != null && trackMime.startsWith("audio/")) {
                    audioTrack = i;
                    inputFormat = format;
                    mime = trackMime;
                    break;
                }
            }

            if (audioTrack < 0 || inputFormat == null) {
                throw new IOException(
                        "Server tidak menyediakan track audio yang didukung");
            }

            if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                sourceRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            }
            if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                sourceChannels =
                        inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            }

            reportStatus("Audio ditemukan: " + mime + ", " +
                    sourceRate + " Hz, " + sourceChannels + " kanal");

            extractor.selectTrack(audioTrack);

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(inputFormat, null, null, 0);
            codec.start();

            beginStream(binder, sessionId);
            begun = true;

            try {
                localOutput = new LocalAudioOutput();
                activeLocalOutput = localOutput;
                reportStatus("Audio online aktif: dikirim ke game dan diputar di HP");
            } catch (Exception localError) {
                reportStatus("Audio lokal tidak aktif: " +
                        safeMessage(localError) +
                        ". Stream game tetap berjalan.");
            }

            reportStatus("Decoder aktif; menunggu PCM...");

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            while (!stopped(flag) && !outputEos) {
                waitWhilePaused(flag);
                if (stopped(flag)) break;

                if (!inputDone) {
                    int inputIndex =
                            codec.dequeueInputBuffer(CODEC_TIMEOUT_US);

                    if (inputIndex >= 0) {
                        ByteBuffer input = codec.getInputBuffer(inputIndex);

                        if (input == null) {
                            codec.queueInputBuffer(
                                    inputIndex, 0, 0, 0, 0);
                        } else {
                            input.clear();
                            int size = extractor.readSampleData(input, 0);

                            if (size < 0) {
                                codec.queueInputBuffer(
                                        inputIndex,
                                        0,
                                        0,
                                        0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                                reportStatus("Data MP3 selesai dibaca; decoder mengeluarkan sisa audio...");
                            } else {
                                long pts = extractor.getSampleTime();
                                if (pts < 0) {
                                    pts = 0;
                                }

                                codec.queueInputBuffer(
                                        inputIndex, 0, size, pts, 0);
                                inputBuffersQueued++;
                                inputSamples += size;
                                extractor.advance();
                            }
                        }
                    }
                }

                int outputIndex =
                        codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US);

                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = codec.getOutputFormat();

                    if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sourceRate =
                                outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        sourceChannels =
                                outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        sourceEncoding =
                                outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }

                    resampler.configure(
                            sourceRate, sourceChannels, sourceEncoding);

                    reportStatus("Format PCM: " + sourceRate + " Hz, " +
                            sourceChannels + " kanal, encoding=" +
                            sourceEncoding);

                } else if (outputIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                    // getOutputBuffer() is used below; no buffer array required.

                } else if (outputIndex >= 0) {
                    outputBuffersReceived++;

                    try {
                        ByteBuffer output = codec.getOutputBuffer(outputIndex);

                        if (output != null && info.size > 0 &&
                                !stopped(flag)) {

                            output.position(info.offset);
                            output.limit(info.offset + info.size);

                            short[] pcm = resampler.convert(output.slice());

                            if (pcm.length > 0) {
                                if (localOutput != null) {
                                    if (!localOutput.write(pcm, flag)) {
                                        localOutput.close();
                                        localOutput = null;
                                        reportStatus("Pemutaran speaker berhenti; stream game tetap berjalan.");
                                    }
                                }

                                sendPcm(binder, sessionId, pcm, flag);
                                pcmSamplesSent += pcm.length;
                                decodedFrames += pcm.length;

                                if (pcmSamplesSent == pcm.length) {
                                    reportStatus("PCM berhasil didekode dan dikirim ke layanan game");
                                }
                            }
                        }
                    } finally {
                        codec.releaseOutputBuffer(outputIndex, false);
                    }

                    if ((info.flags &
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEos = true;
                    }
                }
            }

            if (stopped(flag)) {
                reportStatus("Streaming dihentikan");
            } else if (pcmSamplesSent == 0L) {
                throw new IOException(
                        "Decoder tidak mengeluarkan PCM. Input=" +
                        inputSamples + " byte, buffer masuk=" +
                        inputBuffersQueued + ", buffer keluar=" +
                        outputBuffersReceived + ", format=" + mime);
            } else {
                reportStatus("Streaming selesai. PCM terkirim: " +
                        pcmSamplesSent + " sampel");
            }

        } catch (Exception e) {
            if (!flag.get()) {
                String message = e.getMessage();
                if (message == null || message.length() == 0) {
                    message = e.getClass().getSimpleName();
                }
                reportStatus("Gagal: " + message);
                Log.e(TAG, "Online streaming failed", e);
            }
        } finally {
            if (localOutput != null) {
                localOutput.close();
            }
            if (activeLocalOutput == localOutput) {
                activeLocalOutput = null;
            }

            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }

            try {
                extractor.release();
            } catch (Exception ignored) {
            }

            if (begun) {
                try {
                    endStream(binder, sessionId);
                } catch (Exception e) {
                    Log.w(TAG, "Gagal mengakhiri stream", e);
                }
            }

            synchronized (OnlineMp3.class) {
                if (worker == Thread.currentThread()) {
                    worker = null;
                    stopFlag = null;
                    synchronized (pauseLock) {
                        paused = false;
                        pauseLock.notifyAll();
                    }
                }
            }
        }
    }

    private static void beginStream(IBinder binder, String id)
            throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();

        try {
            data.writeString(id);
            data.writeInt(BUFFER_SAMPLES);

            if (!binder.transact(TX_BEGIN, data, reply, 0)) {
                throw new IOException(
                        "Binder menolak permintaan mulai stream");
            }

            int status = reply.readInt();
            if (status != 1) {
                throw new IOException(
                        "Service gagal membuka stream (status=" + status + ")");
            }
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /*
     * Encode short[] in the same Parcel wire format consumed by
     * Parcel.createShortArray(): length followed by 32-bit integer values.
     * This avoids reflection against writeShortArray().
     */
    private static void writeShortArrayCompat(
            Parcel parcel, short[] values) {
        parcel.writeInt(values.length);
        for (int i = 0; i < values.length; i++) {
            parcel.writeInt((int) values[i]);
        }
    }

    private static void sendPcm(
            IBinder binder, String id, short[] pcm, AtomicBoolean flag)
            throws Exception {

        int offset = 0;

        while (offset < pcm.length && !stopped(flag)) {
            waitWhilePaused(flag);
            if (stopped(flag)) break;
            int free = queryFree(binder, id);

            if (free <= 0) {
                SystemClock.sleep(5);
                continue;
            }

            int count = Math.min(
                    MAX_CHUNK_SAMPLES,
                    Math.min(free, pcm.length - offset));

            if (count <= 0) {
                SystemClock.sleep(2);
                continue;
            }

            short[] part = new short[count];
            System.arraycopy(pcm, offset, part, 0, count);

            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            int accepted;

            try {
                data.writeString(id);
                writeShortArrayCompat(data, part);

                if (!binder.transact(TX_CHUNK, data, reply, 0)) {
                    throw new IOException("Binder gagal mengirim PCM");
                }

                accepted = reply.readInt();
            } finally {
                reply.recycle();
                data.recycle();
            }

            if (accepted < 0 || accepted > count) {
                throw new IOException(
                        "Balasan jumlah sampel Binder tidak valid");
            }

            if (accepted == 0) {
                SystemClock.sleep(5);
            } else {
                offset += accepted;
            }
        }
    }

    private static int queryFree(IBinder binder, String id)
            throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();

        try {
            data.writeString(id);

            if (!binder.transact(TX_SPACE, data, reply, 0)) {
                throw new IOException(
                        "Tidak dapat membaca kapasitas buffer");
            }

            return Math.max(0, reply.readInt());
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void endStream(IBinder binder, String id)
            throws Exception {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();

        try {
            data.writeString(id);
            if (binder.transact(TX_END, data, reply, 0)) {
                reply.readInt();
            }
        } finally {
            reply.recycle();
            data.recycle();
        }
    }


    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return (message == null || message.length() == 0)
                ? error.getClass().getSimpleName() : message;
    }

    /**
     * Local speaker/headset output for the same mono PCM16/48 kHz stream.
     * A local-output failure is isolated from the Binder game stream.
     */
    private static final class LocalAudioOutput {
        private AudioTrack track;
        private boolean active;

        LocalAudioOutput() throws Exception {
            int minBuffer = AudioTrack.getMinBufferSize(
                    TARGET_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);

            if (minBuffer <= 0) {
                throw new IOException(
                        "Ukuran buffer AudioTrack tidak valid: " + minBuffer);
            }

            int bufferSize = Math.max(minBuffer * 2, TARGET_RATE / 2);
            track = new AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    TARGET_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                    AudioTrack.MODE_STREAM);

            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                track.release();
                track = null;
                throw new IOException("AudioTrack gagal diinisialisasi");
            }

            track.play();
            active = true;
        }

        boolean write(short[] pcm, AtomicBoolean flag) {
            if (!active || track == null) {
                return false;
            }

            int offset = 0;
            try {
                while (offset < pcm.length && !stopped(flag)) {
                    int written = track.write(
                            pcm,
                            offset,
                            pcm.length - offset,
                            AudioTrack.WRITE_BLOCKING);

                    if (written < 0) {
                        throw new IOException(
                                "AudioTrack.write gagal: " + written);
                    }
                    if (written == 0) {
                        SystemClock.sleep(2);
                    } else {
                        offset += written;
                    }
                }
                return !stopped(flag);
            } catch (Exception error) {
                Log.e(TAG, "Local AudioTrack playback failed", error);
                return false;
            }
        }

        void pause() {
            if (active && track != null) {
                try { track.pause(); } catch (Exception ignored) {}
            }
        }

        void resume() {
            if (active && track != null) {
                try { track.play(); } catch (Exception ignored) {}
            }
        }

        void close() {
            active = false;
            AudioTrack current = track;
            track = null;

            if (current != null) {
                try {
                    current.pause();
                } catch (Exception ignored) {
                }
                try {
                    current.flush();
                } catch (Exception ignored) {
                }
                try {
                    current.stop();
                } catch (Exception ignored) {
                }
                try {
                    current.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * Converts decoder PCM to mono PCM16/48 kHz.
     * Supports PCM16 and PCM float output.
     */
    private static final class PcmResampler {
        private int rate = TARGET_RATE;
        private int channels = 2;
        private int encoding = 2;

        private double nextSourcePosition;
        private float previousSample;
        private boolean hasPrevious;

        void configure(int sampleRate, int channelCount, int pcmEncoding) {
            rate = Math.max(8000, sampleRate);
            channels = Math.max(1, channelCount);
            encoding = pcmEncoding;

            nextSourcePosition = 0.0;
            previousSample = 0.0f;
            hasPrevious = false;
        }

        short[] convert(ByteBuffer input) {
            input.order(ByteOrder.LITTLE_ENDIAN);

            int bytesPerSample = (encoding == 4) ? 4 : 2;
            int frameBytes = bytesPerSample * channels;
            int frames = input.remaining() / frameBytes;

            if (frames <= 0) {
                return new short[0];
            }

            float[] mono = new float[frames];

            for (int frame = 0; frame < frames; frame++) {
                float sum = 0.0f;

                for (int channel = 0; channel < channels; channel++) {
                    float sample;

                    if (encoding == 4) {
                        sample = input.getFloat();
                    } else {
                        sample = input.getShort() / 32768.0f;
                    }

                    sum += sample;
                }

                mono[frame] = clamp(sum / channels);
            }

            double step = (double) rate / (double) TARGET_RATE;

            float[] source =
                    new float[frames + (hasPrevious ? 1 : 0)];
            int base = 0;

            if (hasPrevious) {
                source[0] = previousSample;
                base = 1;
            }

            System.arraycopy(mono, 0, source, base, frames);

            int availableFrames = source.length;
            double position = hasPrevious
                    ? nextSourcePosition + 1.0
                    : nextSourcePosition;

            int capacity = (int) Math.ceil(
                    (availableFrames + 1.0) * TARGET_RATE / rate) + 2;

            short[] temp = new short[Math.max(1, capacity)];
            int out = 0;

            while (position < availableFrames - 1) {
                int a = (int) position;
                int b = a + 1;
                float fraction = (float) (position - a);

                float value = source[a] +
                        (source[b] - source[a]) * fraction;

                temp[out++] = toPcm16(value);
                position += step;
            }

            nextSourcePosition =
                    position - (availableFrames - 1);

            previousSample = source[availableFrames - 1];
            hasPrevious = true;

            short[] result = new short[out];
            System.arraycopy(temp, 0, result, 0, out);
            return result;
        }

        private static float clamp(float value) {
            return Math.max(-1.0f, Math.min(1.0f, value));
        }

        private static short toPcm16(float value) {
            int scaled = Math.round(clamp(value) * 32767.0f);

            if (scaled > Short.MAX_VALUE) {
                scaled = Short.MAX_VALUE;
            }
            if (scaled < Short.MIN_VALUE) {
                scaled = Short.MIN_VALUE;
            }

            return (short) scaled;
        }
    }
}
