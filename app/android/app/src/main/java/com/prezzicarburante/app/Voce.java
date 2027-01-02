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
    private boolean pronta, rotta;
    private int aperte;
    private final List<Runnable> codaDopo = new ArrayList<>();
    private final java.util.Map<String, Runnable> finali = new java.util.HashMap<>();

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
            for (Runnable d : codaDopo) if (d != null) d.run();
            coda.clear();
            codaDopo.clear();
            rotta = true;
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
                if (id != null) finita(id);
            }

            @Override
            public void onError(String id) {
                if (id != null) finita(id);
            }
        });
        pronta = true;
        for (int i = 0; i < coda.size(); i++) parla(coda.get(i), codaDopo.get(i));
        coda.clear();
        codaDopo.clear();
    }

    void parla(String s) {
        parla(s, null);
    }

    /** dopo: cosa fare quando questa frase è finita (o se la voce non può parlare). */
    synchronized void parla(String s, Runnable dopo) {
        if (tts == null) return;
        if (rotta) { // telefono senza sintesi vocale: restano scritte e pulsanti
            if (dopo != null) dopo.run();
            return;
        }
        if (!pronta) {
            coda.add(s);
            codaDopo.add(dopo);
            return;
        }
        String id = "v" + System.nanoTime();
        audio.requestAudioFocus(focus);
        aperte++;
        if (dopo != null) finali.put(id, dopo);
        tts.playSilentUtterance(500, TextToSpeech.QUEUE_ADD, null);
        if (tts.speak(s, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) finita(id);
    }

    private void finita(String id) {
        Runnable r;
        synchronized (this) {
            if (aperte > 0) aperte--;
            if (aperte == 0) audio.abandonAudioFocusRequest(focus);
            r = finali.remove(id);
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
