package com.wristdict.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

public class Tts {

    private static TextToSpeech sys;
    private static MediaPlayer mp;
    private static boolean ready;

    public static void speak(Context c, String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!App.get(c).token().isEmpty()) {
            try {
                if (mp != null) {
                    mp.release();
                    mp = null;
                }
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(Api.ttsUrl(c, text));
                mp.setOnPreparedListener(MediaPlayer::start);
                mp.setOnErrorListener((m, what, extra) -> {
                    m.release();
                    return true;
                });
                mp.prepareAsync();
                return;
            } catch (Exception ignored) {
            }
        }
        speakSystem(c, text);
    }

    private static void speakSystem(Context c, String text) {
        if (sys == null) {
            sys = new TextToSpeech(c.getApplicationContext(), status -> {
                ready = status == TextToSpeech.SUCCESS;
                if (ready) {
                    sys.setLanguage(Locale.US);
                    sys.speak(text, TextToSpeech.QUEUE_FLUSH, null, "zd");
                }
            });
            return;
        }
        if (ready) {
            sys.setLanguage(Locale.US);
            sys.speak(text, TextToSpeech.QUEUE_FLUSH, null, "zd");
        }
    }

    public static void release() {
        if (mp != null) {
            mp.release();
            mp = null;
        }
        if (sys != null) {
            sys.shutdown();
            sys = null;
            ready = false;
        }
    }
}
