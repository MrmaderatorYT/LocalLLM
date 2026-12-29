package com.ccs.localllm.ui.voice;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextLanguage;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Reads answers aloud with the phone's speech engine, in the language of the text.
 *
 * <p>Text can be handed over in one go or while it is still being generated: call
 * {@link #begin}, then {@link #append} as sentences are finished, then {@link #end}.
 */
public final class AnswerSpeaker {

    /** Called on the main thread. */
    public interface Listener {

        /** Everything was read, or {@link #stop()} was not needed because nothing was left. */
        void onFinished();

        /** @param language the language there is no voice for, or {@code null} without an engine. */
        void onUnavailable(Locale language);
    }

    private static final long INIT_TIMEOUT_SECONDS = 10;
    private static final float MIN_CONFIDENCE = 0.5f;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Serial, so pieces are spoken in the order they were appended. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    /** Touched by the worker only. */
    private TextToSpeech engine;
    private boolean engineReady;
    private boolean voiceChosen;

    private Listener listener;
    /** Tells the callbacks of the current reading from those of an abandoned one. */
    private volatile int reading;
    private int queued;
    private int spoken;
    private boolean complete;

    public AnswerSpeaker(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Stops whatever is being read and starts over. */
    public void begin(Listener listener) {
        stop();
        this.listener = listener;
        this.complete = false;
        worker.execute(() -> voiceChosen = false);
    }

    /** @param markdown a finished piece of the answer. */
    public void append(String markdown) {
        int current = reading;
        for (String chunk : SpeechText.chunks(SpeechText.plain(markdown),
                Math.min(TextToSpeech.getMaxSpeechInputLength(), 1000))) {
            queued++;
            worker.execute(() -> speak(chunk, current));
        }
    }

    /** No more text will follow. */
    public void end() {
        complete = true;
        finishIfDone();
    }

    /** Falls silent at once; the listener is not called. */
    public void stop() {
        reading++;
        listener = null;
        queued = 0;
        spoken = 0;
        worker.execute(() -> {
            if (engine != null) {
                engine.stop();
            }
        });
    }

    public void shutdown() {
        stop();
        worker.execute(() -> {
            if (engine != null) {
                engine.shutdown();
            }
        });
        worker.shutdown();
    }

    private void speak(String text, int current) {
        if (current != reading) {
            return;
        }
        if (!ensureEngine()) {
            reportUnavailable(null, current);
            return;
        }
        if (!voiceChosen) {
            Locale language = languageOf(text);
            if (engine.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) {
                reportUnavailable(language, current);
                return;
            }
            preferOfflineVoice();
            voiceChosen = true;
        }
        if (engine.speak(text, TextToSpeech.QUEUE_ADD, new Bundle(), String.valueOf(current))
                != TextToSpeech.SUCCESS) {
            onUtteranceOver(String.valueOf(current));
        }
    }

    private boolean ensureEngine() {
        if (engineReady) {
            return true;
        }
        CountDownLatch initialised = new CountDownLatch(1);
        int[] status = {TextToSpeech.ERROR};
        TextToSpeech candidate = new TextToSpeech(context, result -> {
            status[0] = result;
            initialised.countDown();
        });
        try {
            initialised.await(INIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (status[0] != TextToSpeech.SUCCESS) {
            candidate.shutdown();
            return false;
        }
        candidate.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                onUtteranceOver(id);
            }

            @Override
            public void onError(String id) {
                onUtteranceOver(id);
            }
        });
        engine = candidate;
        engineReady = true;
        return true;
    }

    /** Some engines default to a voice that sends the text to a server. */
    private void preferOfflineVoice() {
        Voice current = engine.getVoice();
        if (current == null || !current.isNetworkConnectionRequired()) {
            return;
        }
        Set<Voice> voices = engine.getVoices();
        if (voices == null) {
            return;
        }
        for (Voice voice : voices) {
            if (!voice.isNetworkConnectionRequired()
                    && !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                    && voice.getLocale().getLanguage().equals(current.getLocale().getLanguage())) {
                engine.setVoice(voice);
                return;
            }
        }
    }

    private Locale languageOf(String text) {
        String language = SpeechText.languageOfDistinctLetters(text);
        if (language.isEmpty()) {
            TextLanguage detected = context.getSystemService(TextClassificationManager.class)
                    .getTextClassifier()
                    .detectLanguage(new TextLanguage.Request.Builder(text).build());
            if (detected.getLocaleHypothesisCount() > 0
                    && detected.getConfidenceScore(detected.getLocale(0)) >= MIN_CONFIDENCE) {
                language = detected.getLocale(0).getLanguage();
            }
        }
        // The device locale also knows the region, which matters for the accent.
        Locale device = Locale.getDefault();
        return language.isEmpty() || language.equals(device.getLanguage())
                ? device : Locale.forLanguageTag(language);
    }

    private void onUtteranceOver(String id) {
        main.post(() -> {
            if (id.equals(String.valueOf(reading))) {
                spoken++;
                finishIfDone();
            }
        });
    }

    private void finishIfDone() {
        if (complete && spoken >= queued && listener != null) {
            Listener finished = listener;
            listener = null;
            finished.onFinished();
        }
    }

    private void reportUnavailable(Locale language, int current) {
        main.post(() -> {
            if (current == reading && listener != null) {
                Listener failed = listener;
                stop();
                failed.onUnavailable(language);
            }
        });
    }
}
