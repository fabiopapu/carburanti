package com.prezzicarburante.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * "Vuoi andarci?": un riquadro in basso, sopra il navigatore, con due pulsanti grandi.
 * Ascolta solo dopo la domanda e per pochi secondi. Senza risposta si chiude e non succede niente.
 */
public class Conferma extends Activity {
    private static Conferma aperta;
    private final Handler h = new Handler(Looper.getMainLooper());
    private double la, lo;
    private String nome;
    private boolean deciso, ascoltato;
    private int giri;
    private TextView titolo, nota;
    private LinearLayout tasti;
    private SpeechRecognizer orecchio;
    private AudioManager audio;
    private AudioFocusRequest silenzio;

    static Intent apri(Context c, String titolo, double la, double lo, String nome) {
        return new Intent(c, Conferma.class).putExtra("titolo", titolo).putExtra("la", la).putExtra("lo", lo).putExtra("nome", nome)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    /** La voce ha finito la domanda: adesso si può ascoltare. */
    static void domandaFinita() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (aperta != null) aperta.ascolta();
        });
    }

    /** La voce ha finito "ti porto al distributore": adesso si può aprire il navigatore. */
    static void salutoFinito() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (aperta != null && aperta.deciso) aperta.parti();
        });
    }

    static void chiudi() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (aperta != null && !aperta.deciso) aperta.finish();
        });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        disegna();
        arrivo(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        zitto();
        h.removeCallbacksAndMessages(null);
        deciso = ascoltato = false;
        giri = 0;
        arrivo(i);
    }

    private void arrivo(Intent i) {
        aperta = this;
        la = i.getDoubleExtra("la", 0);
        lo = i.getDoubleExtra("lo", 0);
        nome = String.valueOf(i.getStringExtra("nome"));
        titolo.setText(i.getStringExtra("titolo"));
        tasti.setVisibility(View.VISIBLE);
        nota.setText("Vuoi andarci?");
        if (i.getBooleanExtra("si", false)) rispondi(true);
        else h.postDelayed(this::finish, 40000); // qualunque cosa succeda, non resta davanti al navigatore
    }

    private void disegna() {
        float d = getResources().getDisplayMetrics().density;
        int p = (int) (18 * d);
        LinearLayout fuori = new LinearLayout(this);
        fuori.setGravity(Gravity.BOTTOM);
        fuori.setOnClickListener(v -> finish());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);
        box.setClickable(true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF1B2126);
        g.setCornerRadii(new float[]{18 * d, 18 * d, 18 * d, 18 * d, 0, 0, 0, 0});
        box.setBackground(g);
        titolo = testo(22, 0xFFFFD140, Typeface.BOLD);
        nota = testo(18, 0xFFFFFFFF, Typeface.NORMAL);
        nota.setPadding(0, (int) (6 * d), 0, (int) (14 * d));
        box.addView(titolo);
        box.addView(nota);
        tasti = new LinearLayout(this);
        tasti.addView(tasto("No", 0xFF3A454E, 0xFFFFFFFF, v -> rispondi(false)), new LinearLayout.LayoutParams(0, (int) (72 * d), 2));
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, (int) (72 * d), 3);
        q.leftMargin = (int) (12 * d);
        tasti.addView(tasto("Sì, portami", 0xFF1E7A3C, 0xFFFFFFFF, v -> rispondi(true)), q);
        box.addView(tasti);
        fuori.addView(box, new LinearLayout.LayoutParams(-1, -2));
        setContentView(fuori);
        fuori.setOnApplyWindowInsetsListener((v, w) -> {
            box.setPadding(p, p, p, p + (Build.VERSION.SDK_INT >= 30 ? w.getInsets(WindowInsets.Type.systemBars()).bottom : w.getSystemWindowInsetBottom()));
            return w;
        });
    }

    private TextView testo(int sp, int colore, int stile) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(colore);
        t.setTypeface(null, stile);
        return t;
    }

    private Button tasto(String t, int fondo, int colore, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(22);
        b.setTextColor(colore);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fondo);
        g.setCornerRadius(14 * getResources().getDisplayMetrics().density);
        b.setBackground(g);
        b.setOnClickListener(c);
        return b;
    }

    // ---- ascolto

    private void ascolta() {
        if (deciso || ascoltato || isFinishing()) return;
        ascoltato = true;
        h.removeCallbacksAndMessages(null);
        h.postDelayed(this::finish, 12000);
        if (!Dati.profilo(this).optBoolean("rispostaVoce", true) || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !SpeechRecognizer.isRecognitionAvailable(this)) return;
        silenzio = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
        audio.requestAudioFocus(silenzio); // la musica si ferma mentre rispondi
        senti();
    }

    private void senti() {
        if (deciso || isFinishing() || giri++ >= 3) return;
        if (orecchio != null) orecchio.destroy();
        orecchio = SpeechRecognizer.createSpeechRecognizer(this);
        orecchio.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle b) {
                if (!deciso) nota.setText("Vuoi andarci? Ti ascolto: di' sì o no.");
            }

            @Override
            public void onPartialResults(Bundle b) {
                // un "sì" a metà frase può diventare "sì però no": a metà si accetta solo il no
                if (Risposta.leggi(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)) < 0) rispondi(false);
            }

            @Override
            public void onResults(Bundle b) {
                int r = Risposta.leggi(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                if (r != 0) rispondi(r > 0);
                else h.postDelayed(Conferma.this::senti, 200);
            }

            @Override
            public void onError(int e) {
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) h.postDelayed(Conferma.this::senti, 300);
                else if (!deciso) nota.setText("Vuoi andarci? Tocca un pulsante.");
            }

            @Override
            public void onBeginningOfSpeech() {
            }

            @Override
            public void onRmsChanged(float v) {
            }

            @Override
            public void onBufferReceived(byte[] b) {
            }

            @Override
            public void onEndOfSpeech() {
            }

            @Override
            public void onEvent(int t, Bundle b) {
            }
        });
        orecchio.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3));
    }

    private void zitto() {
        if (orecchio != null) orecchio.destroy();
        orecchio = null;
        if (silenzio != null) audio.abandonAudioFocusRequest(silenzio);
        silenzio = null;
    }

    // ---- risposta

    private void rispondi(boolean si) {
        if (deciso) return;
        deciso = true;
        zitto();
        h.removeCallbacksAndMessages(null);
        if (!si) {
            GuidaService.risposta(this, false);
            finish();
            return;
        }
        tasti.setVisibility(View.GONE);
        nota.setText(GuidaService.SALUTO);
        boolean parla = GuidaService.risposta(this, true);
        h.postDelayed(this::parti, parla ? 9000 : 2500); // se la voce non avvisa che ha finito, si parte lo stesso
    }

    private void parti() {
        if (isFinishing()) return;
        h.removeCallbacksAndMessages(null);
        GuidaService.parti(this, la, lo, nome);
        finish();
    }

    @Override
    protected void onDestroy() {
        zitto();
        h.removeCallbacksAndMessages(null);
        if (aperta == this) aperta = null;
        super.onDestroy();
    }
}
