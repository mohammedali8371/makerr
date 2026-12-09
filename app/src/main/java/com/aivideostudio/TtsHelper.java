package com.aivideostudio;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/** Local-only TextToSpeech helper. No network required. */
public final class TtsHelper implements TextToSpeech.OnInitListener {
    public interface Callback {
        void onReady(boolean ok);
        void onDone();
        void onError(String message);
    }

    private final Context appContext;
    private TextToSpeech tts;
    private boolean ready = false;
    private Callback callback;

    public TtsHelper(Context context, Callback callback) {
        this.appContext = context.getApplicationContext();
        this.callback = callback;
        this.tts = new TextToSpeech(appContext, this);
    }

    @Override
    public void onInit(int status) {
        ready = status == TextToSpeech.SUCCESS;
        if (ready) {
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }
                @Override public void onDone(String utteranceId) {
                    if (callback != null) callback.onDone();
                }
                @Override public void onError(String utteranceId) {
                    if (callback != null) callback.onError("TTS error");
                }
            });
        }
        if (callback != null) callback.onReady(ready);
    }

    public boolean isReady() { return ready; }

    public void setLanguage(String language) {
        if (!ready || tts == null) return;
        Locale locale = (language != null && (language.contains("English") || language.toLowerCase().contains("english")))
                ? Locale.US : new Locale("ar");
        int r = tts.setLanguage(locale);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            // fallback to default
            tts.setLanguage(Locale.getDefault());
        }
    }

    public void speak(String text, String language) {
        if (!ready || tts == null) {
            if (callback != null) callback.onError("محرك النطق غير جاهز");
            return;
        }
        setLanguage(language);
        tts.stop();
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "makerr_tts");
    }

    public void stop() {
        if (tts != null) try { tts.stop(); } catch (Exception ignored) { }
    }

    public void shutdown() {
        ready = false;
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
    }
}
