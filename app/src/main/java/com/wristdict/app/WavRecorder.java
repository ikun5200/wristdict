package com.wristdict.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;

/** 用 AudioRecord 录 16kHz 单声道 PCM，并封装成标准 WAV（兼容性比 MediaRecorder 好）。 */
public class WavRecorder {

    public static final int RATE = 16000;
    private AudioRecord rec;
    private Thread thread;
    private volatile boolean running;
    private File file;
    private int total;

    public void start(File f) throws Exception {
        file = f;
        total = 0;
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        rec = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(min, 4096));
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            rec = null;
            throw new Exception("麦克风初始化失败");
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(header(0));
        }
        rec.startRecording();
        running = true;
        thread = new Thread(() -> {
            byte[] buf = new byte[4096];
            int n;
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                while (running) {
                    n = rec.read(buf, 0, buf.length);
                    if (n > 0) {
                        out.write(buf, 0, n);
                        total += n;
                        if (total > RATE * 2 * 25) break; // 最长 25 秒
                    }
                }
            } catch (Exception ignored) {
            }
            fixHeader();
        });
        thread.start();
    }

    public File stop() {
        running = false;
        if (rec != null) {
            try {
                rec.stop();
            } catch (Exception ignored) {
            }
        }
        try {
            if (thread != null) thread.join(1500);
        } catch (Exception ignored) {
        }
        if (rec != null) {
            rec.release();
            rec = null;
        }
        return file;
    }

    private byte[] header(int dataLen) {
        byte[] h = new byte[44];
        int fileLen = dataLen + 36;
        putStr(h, 0, "RIFF");
        putInt(h, 4, fileLen);
        putStr(h, 8, "WAVE");
        putStr(h, 12, "fmt ");
        putInt(h, 16, 16);
        putShort(h, 20, 1);
        putShort(h, 22, 1);
        putInt(h, 24, RATE);
        putInt(h, 28, RATE * 2);
        putShort(h, 32, 2);
        putShort(h, 34, 16);
        putStr(h, 36, "data");
        putInt(h, 40, dataLen);
        return h;
    }

    private void fixHeader() {
        try (RandomAccessFile f = new RandomAccessFile(file, "rw")) {
            byte[] h = header(total);
            f.seek(0);
            f.write(h);
        } catch (Exception ignored) {
        }
    }

    private static void putStr(byte[] h, int o, String s) {
        for (int i = 0; i < s.length(); i++) h[o + i] = (byte) s.charAt(i);
    }

    private static void putInt(byte[] h, int o, int v) {
        h[o] = (byte) v; h[o + 1] = (byte) (v >> 8);
        h[o + 2] = (byte) (v >> 16); h[o + 3] = (byte) (v >> 24);
    }

    private static void putShort(byte[] h, int o, int v) {
        h[o] = (byte) v; h[o + 1] = (byte) (v >> 8);
    }
}
