package com.ccs.localllm.ui.voice;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.List;
import java.util.Locale;

/** One phrase recognised by the phone's own speech service. Main thread only. */
final class SpeechDictation {

    interface Listener {

        void onPartialText(String text);

        void onText(String text);

        void onNothingHeard();

        /** @param language true when the service works but does not know the user's language. */
        void onFailed(boolean language);
    }

    /** Who listens, the most private first. */
    enum Service {

        /** Guaranteed to work without a network, on phones that have it. */
        ON_DEVICE,

        /** The phone's usual service with a language pack downloaded earlier. */
        SYSTEM_OFFLINE,

        /** The usual service, which may send the audio to a server. */
        SYSTEM
    }

    private final Service service;
    private final SpeechRecognizer recognizer;

    SpeechDictation(Context context, Service service) {
        this.service = service;
        this.recognizer = service == Service.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                : SpeechRecognizer.createSpeechRecognizer(context);
    }

    static boolean isOnDeviceAvailable(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
    }

    static boolean isAvailable(Context context) {
        return SpeechRecognizer.isRecognitionAvailable(context);
    }

    void start(Listener listener) {
        recognizer.setRecognitionListener(new Relay(listener));
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, service != Service.SYSTEM));
    }

    /** Stops listening and recognises what was said so far. */
    void finish() {
        recognizer.stopListening();
    }

    void release() {
        recognizer.setRecognitionListener(null);
        recognizer.destroy();
    }

    private static final class Relay implements RecognitionListener {

        private final Listener listener;

        Relay(Listener listener) {
            this.listener = listener;
        }

        @Override
        public void onPartialResults(Bundle results) {
            String text = textOf(results);
            if (!text.isEmpty()) {
                listener.onPartialText(text);
            }
        }

        @Override
        public void onResults(Bundle results) {
            String text = textOf(results);
            if (text.isEmpty()) {
                listener.onNothingHeard();
            } else {
                listener.onText(text);
            }
        }

        @Override
        public void onError(int error) {
            switch (error) {
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                    listener.onNothingHeard();
                    break;
                case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                    listener.onFailed(true);
                    break;
                default:
                    listener.onFailed(false);
            }
        }

        private static String textOf(Bundle results) {
            List<String> texts = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return texts == null || texts.isEmpty() || texts.get(0) == null
                    ? "" : texts.get(0).trim();
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
        }

        @Override
        public void onBeginningOfSpeech() {
        }

        @Override
        public void onRmsChanged(float level) {
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
        }

        @Override
        public void onEvent(int type, Bundle params) {
        }
    }
}
