package com.ccs.localllm.ui.chat;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;

import com.ccs.localllm.R;
import com.ccs.localllm.data.media.AttachmentStore;
import com.ccs.localllm.data.media.WavFile;
import com.ccs.localllm.databinding.ActivityChatBinding;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.UserTurn;
import com.ccs.localllm.ui.voice.VoiceInput;

/**
 * The message box: text, one attachment, and the microphone.
 *
 * <p>Speech ends up differently depending on the model. One that hears gets the recording as a
 * message of its own; otherwise the recognised words land in the text field, where they can be
 * corrected before sending.
 */
final class ComposerController implements AttachmentPicker.Listener {

    interface Host {

        /** @return false when the turn was not accepted; the reason is already on the screen. */
        boolean sendTurn(UserTurn turn);

        void showNotice(@StringRes int messageRes);

        void showFailure(Throwable error);

        /** Neither the model nor the phone understands speech. */
        void onSpeechUnavailable();
    }

    private final AppCompatActivity activity;
    private final ActivityChatBinding binding;
    private final AttachmentStore store;
    private final ThumbnailLoader thumbnails;
    private final VoiceInput voice;
    private final Host host;

    private AttachmentPicker picker;
    private Attachment attachment;
    private boolean detached;

    ComposerController(AppCompatActivity activity, ActivityChatBinding binding,
                       AttachmentStore store, ThumbnailLoader thumbnails, VoiceInput voice,
                       Host host) {
        this.activity = activity;
        this.binding = binding;
        this.store = store;
        this.thumbnails = thumbnails;
        this.voice = voice;
        this.host = host;
        binding.buttonAttach.setOnClickListener(view -> showAttachMenu());
        binding.buttonRemoveAttachment.setOnClickListener(view -> discardAttachment());
        binding.buttonMic.setOnClickListener(view -> speak());
        binding.buttonCancelRecording.setOnClickListener(view -> cancelSpeech());
        binding.buttonFinishRecording.setOnClickListener(view -> finishSpeech());
        binding.editPrompt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                updateMicrophone();
            }
        });
    }

    void attachPicker(AttachmentPicker picker) {
        this.picker = picker;
    }

    /** Conversions may still finish after the screen is gone. */
    void detach() {
        detached = true;
        voice.cancel();
    }

    /** Clears the message box only once the turn is accepted, so a rejected one is not lost. */
    void send() {
        UserTurn turn = UserTurn.of(String.valueOf(binding.editPrompt.getText()), attachment);
        if (!turn.isEmpty() && host.sendTurn(turn)) {
            binding.editPrompt.setText("");
            showAttachment(null);
        }
    }

    void cancelSpeech() {
        voice.cancel();
        showRecording(false);
    }

    // region attachment

    private void showAttachMenu() {
        PopupMenu menu = new PopupMenu(activity, binding.buttonAttach);
        menu.inflate(R.menu.menu_attach);
        menu.setForceShowIcon(true);
        menu.setOnMenuItemClickListener(this::onAttachMenuItem);
        menu.show();
    }

    private boolean onAttachMenuItem(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.attachPhoto) {
            picker.choosePhoto();
        } else if (itemId == R.id.attachCamera) {
            picker.takePhoto();
        } else if (itemId == R.id.attachAudio) {
            picker.chooseRecording();
        }
        return true;
    }

    @Override
    public void onImportStarted() {
        discardAttachment();
        binding.attachmentPreview.setVisibility(View.VISIBLE);
        binding.imageAttachment.setImageDrawable(null);
        binding.textAttachment.setText(R.string.attachment_importing);
        binding.buttonAttach.setEnabled(false);
        binding.buttonRemoveAttachment.setVisibility(View.GONE);
    }

    @Override
    public void onImported(Attachment imported) {
        if (detached) {
            store.delete(imported);
            return;
        }
        binding.buttonAttach.setEnabled(true);
        showAttachment(imported);
    }

    @Override
    public void onImportFailed(Throwable error) {
        if (detached) {
            return;
        }
        binding.buttonAttach.setEnabled(true);
        showAttachment(null);
        host.showFailure(error);
    }

    private void discardAttachment() {
        if (attachment != null) {
            store.delete(attachment);
        }
        showAttachment(null);
    }

    private void showAttachment(Attachment next) {
        attachment = next;
        updateMicrophone();
        binding.attachmentPreview.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (next == null) {
            return;
        }
        binding.buttonRemoveAttachment.setVisibility(View.VISIBLE);
        if (next.isImage()) {
            thumbnails.load(binding.imageAttachment, next);
            binding.textAttachment.setText(R.string.attachment_photo_hint);
        } else {
            thumbnails.clear(binding.imageAttachment);
            binding.imageAttachment.setImageResource(R.drawable.ic_audio);
            binding.textAttachment.setText(activity.getString(R.string.attachment_audio_hint,
                    Durations.format(WavFile.durationMillis(next.file()))));
        }
    }

    // endregion

    // region speech

    private void speak() {
        voice.start(false, new VoiceInput.Listener() {
            @Override
            public void onListening(boolean recorded) {
                binding.textRecording.setText(recorded
                        ? Durations.format(0) : activity.getString(R.string.voice_listening));
                showRecording(true);
            }

            @Override
            public void onElapsed(long millis) {
                binding.textRecording.setText(Durations.format(millis));
            }

            @Override
            public void onPartialText(String text) {
                binding.textRecording.setText(text);
            }

            @Override
            public void onText(String text) {
                showRecording(false);
                binding.editPrompt.append(text);
            }

            @Override
            public void onRecording(Attachment recording) {
                showRecording(false);
                if (!host.sendTurn(UserTurn.spoken(recording))) {
                    showAttachment(recording);
                }
            }

            @Override
            public void onNothingHeard() {
                showRecording(false);
                host.showNotice(R.string.voice_nothing_heard);
            }

            @Override
            public void onFailed(@StringRes int messageRes) {
                showRecording(false);
                if (messageRes != 0) {
                    host.showNotice(messageRes);
                }
            }

            @Override
            public void onUnavailable() {
                showRecording(false);
                host.onSpeechUnavailable();
            }
        });
    }

    private void finishSpeech() {
        voice.finish();
    }

    private void showRecording(boolean recording) {
        binding.recordingRow.setVisibility(recording ? View.VISIBLE : View.GONE);
        binding.inputRow.setVisibility(recording ? View.GONE : View.VISIBLE);
    }

    /** On a narrow phone the text needs the room, and a message is either typed or spoken. */
    private void updateMicrophone() {
        boolean empty = attachment == null && binding.editPrompt.length() == 0;
        binding.buttonMic.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    // endregion
}
