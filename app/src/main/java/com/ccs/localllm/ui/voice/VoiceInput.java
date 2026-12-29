package com.ccs.localllm.ui.voice;

import android.Manifest;
import android.content.pm.PackageManager;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.ccs.localllm.R;
import com.ccs.localllm.data.media.VoiceRecorder;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.model.Attachment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Lets the user speak instead of typing, in the best way available: a model that hears gets the
 * recording itself, for any other model the phone's speech service turns it into text.
 *
 * <p>Also takes care of the microphone permission, and of asking before a speech service that
 * may send audio elsewhere is used for the first time — the app promises to work offline.
 *
 * <p>Must be created in {@code onCreate}, because it registers for an activity result.
 */
public final class VoiceInput {

    /** Called on the main thread. Exactly one of the final events follows a start. */
    public interface Listener {

        /** @param recorded true for a recording, false when text will arrive. */
        void onListening(boolean recorded);

        default void onElapsed(long millis) {
        }

        default void onPartialText(String text) {
        }

        /** Final: the words, recognised by the phone. */
        void onText(String text);

        /** Final: the recording, for the model to listen to. */
        void onRecording(Attachment recording);

        /** Final. */
        void onNothingHeard();

        /** Final. {@code messageRes} is 0 when the user changed their mind. */
        void onFailed(@StringRes int messageRes);

        /** Final: neither the model nor the phone understands speech. */
        void onUnavailable();
    }

    private final AppCompatActivity activity;
    private final VoiceRecorder recorder;
    private final ConversationService conversation;
    private final AppSettings settings;
    private final ActivityResultLauncher<String> permission;

    private Listener listener;
    private boolean handsFree;
    private VoiceRecorder.Session recording;
    private SpeechDictation dictation;
    /** The most private service that has not yet turned out not to know the user's language. */
    private SpeechDictation.Service service = SpeechDictation.Service.ON_DEVICE;

    public VoiceInput(AppCompatActivity activity, VoiceRecorder recorder,
                      ConversationService conversation, AppSettings settings) {
        this.activity = activity;
        this.recorder = recorder;
        this.conversation = conversation;
        this.settings = settings;
        this.permission = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) {
                        listen();
                    } else {
                        fail(R.string.voice_permission_denied);
                    }
                });
    }

    /** @param handsFree finish by itself when the speaker pauses. */
    public void start(boolean handsFree, Listener listener) {
        cancel();
        this.handsFree = handsFree;
        this.listener = listener;
        if (!isPossible()) {
            // Checked before asking for the microphone, which would be of no use.
            takeListener().onUnavailable();
        } else if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            listen();
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private boolean isPossible() {
        return conversation.mediaSupport().audio()
                || SpeechDictation.isOnDeviceAvailable(activity)
                || SpeechDictation.isAvailable(activity);
    }

    /** Uses what was said so far. */
    public void finish() {
        if (recording != null) {
            recording.finish();
        }
        if (dictation != null) {
            dictation.finish();
        }
    }

    /** Forgets what was said; the listener is not called any more. */
    public void cancel() {
        listener = null;
        release();
    }

    private void listen() {
        if (listener == null) {
            return;
        }
        if (conversation.mediaSupport().audio()) {
            record();
        } else if (service == SpeechDictation.Service.ON_DEVICE
                && SpeechDictation.isOnDeviceAvailable(activity)) {
            dictate();
        } else if (!SpeechDictation.isAvailable(activity)) {
            takeListener().onUnavailable();
        } else if (settings.isSystemSpeechAccepted()) {
            if (service == SpeechDictation.Service.ON_DEVICE) {
                service = SpeechDictation.Service.SYSTEM_OFFLINE;
            }
            dictate();
        } else {
            askForSystemSpeech();
        }
    }

    private void askForSystemSpeech() {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.voice_system_title)
                .setMessage(R.string.voice_system_message)
                .setPositiveButton(R.string.voice_system_accept, (dialog, which) -> {
                    settings.acceptSystemSpeech();
                    listen();
                })
                .setNegativeButton(R.string.common_cancel, (dialog, which) -> fail(0))
                .setOnCancelListener(dialog -> fail(0))
                .show();
    }

    private void record() {
        listener.onListening(true);
        recording = recorder.start(
                handsFree ? VoiceRecorder.Mode.ONE_PHRASE : VoiceRecorder.Mode.MANUAL,
                new VoiceRecorder.Listener() {
                    @Override
                    public void onElapsed(long millis) {
                        if (listener != null) {
                            listener.onElapsed(millis);
                        }
                    }

                    @Override
                    public void onRecorded(Attachment attachment) {
                        // Forgotten first, or releasing it would delete the file.
                        recording = null;
                        takeListener().onRecording(attachment);
                    }

                    @Override
                    public void onNothingRecorded() {
                        recording = null;
                        takeListener().onNothingHeard();
                    }

                    @Override
                    public void onFailed(Throwable error) {
                        recording = null;
                        fail(R.string.voice_failed);
                    }
                });
    }

    private void dictate() {
        listener.onListening(false);
        dictation = new SpeechDictation(activity, service);
        dictation.start(new SpeechDictation.Listener() {
            @Override
            public void onPartialText(String text) {
                if (listener != null) {
                    listener.onPartialText(text);
                }
            }

            @Override
            public void onText(String text) {
                if (listener != null) {
                    takeListener().onText(text);
                }
            }

            @Override
            public void onNothingHeard() {
                if (listener != null) {
                    takeListener().onNothingHeard();
                }
            }

            @Override
            public void onFailed(boolean language) {
                if (language && service != SpeechDictation.Service.SYSTEM) {
                    service = service == SpeechDictation.Service.ON_DEVICE
                            ? SpeechDictation.Service.SYSTEM_OFFLINE : SpeechDictation.Service.SYSTEM;
                    release();
                    listen();
                } else {
                    fail(language ? R.string.voice_language_unsupported : R.string.voice_failed);
                }
            }
        });
    }

    private void fail(@StringRes int messageRes) {
        if (listener != null) {
            takeListener().onFailed(messageRes);
        }
    }

    private Listener takeListener() {
        Listener current = listener;
        listener = null;
        release();
        return current;
    }

    private void release() {
        if (recording != null) {
            recording.cancel();
            recording = null;
        }
        if (dictation != null) {
            dictation.release();
            dictation = null;
        }
    }
}
