package com.prezzicarburante.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Voce del telefono, trattata come quella di un navigatore: abbassa la musica un momento e poi la rialza. */
final class Voce {
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final List<String> coda = new ArrayList<>();
    private TextToSpeech tts;
    private boolean pronta;
    private int aperte;
    private Runnable allaFine;

    Voce(Context c) {
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(a).build();
        tts = new TextToSpeech(c.getApplicationContext(), esito -> pronta(esito, a));
    }

    private synchronized void pronta(int esito, AudioAttributes a) {
        if (tts == null) return;
        if (esito != TextToSpeech.SUCCESS) {
            coda.clear();
            return;
        }
        tts.setLanguage(Locale.ITALIAN);
        tts.setAudioAttributes(a);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                if (id != null) finita();
            }

            @Override
            public void onError(String id) {
                finita();
            }
        });
        pronta = true;
        for (String s : coda) parla(s);
        coda.clear();
    }

    synchronized void parla(String s) {
        if (tts == null) return;
        if (!pronta) {
            coda.add(s);
            return;
        }
        audio.requestAudioFocus(focus);
        aperte++;
        tts.playSilentUtterance(500, TextToSpeech.QUEUE_ADD, null);
        tts.speak(s, TextToSpeech.QUEUE_ADD, null, "v" + System.nanoTime());
    }

    synchronized void quandoFinisce(Runnable r) {
        allaFine = r;
    }

    private void finita() {
        Runnable r = null;
        synchronized (this) {
            if (aperte > 0) aperte--;
            if (aperte == 0) {
                audio.abandonAudioFocusRequest(focus);
                r = allaFine;
            }
        }
        if (r != null) r.run();
    }

    synchronized void chiudi() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        tts = null;
        audio.abandonAudioFocusRequest(focus);
    }
}
