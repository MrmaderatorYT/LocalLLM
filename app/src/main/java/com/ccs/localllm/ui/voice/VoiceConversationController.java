package com.ccs.localllm.ui.voice;

import android.view.View;
import android.view.WindowManager;

import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;

import com.ccs.localllm.R;
import com.ccs.localllm.databinding.ViewVoicePanelBinding;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.model.AssistantAnswer;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.UserTurn;

import java.util.Locale;

/**
 * Hands-free conversation: listens until the user pauses, lets the model answer, reads the
 * answer aloud and listens again. The turns are ordinary messages of the open chat.
 *
 * <p>Reading starts with the first finished sentence. A phone may need a minute for a long
 * answer, and silence that long feels like a hang.
 */
public final class VoiceConversationController {

    /** The chat screen, which owns the transcript and the message box this panel replaces. */
    public interface Host {

        /** @return false when the turn was not accepted; the reason is already on the screen. */
        boolean sendTurn(UserTurn turn);

        void stopGeneration();

        void onVoiceConversationChanged(boolean active);

        void onSpeechUnavailable();

        void onVoiceUnavailable(Locale language);

        void showNotice(@StringRes int messageRes);
    }

    private enum State {
        OFF,
        LISTENING,
        THINKING,
        SPEAKING,
        /** Waiting for a tap: nobody spoke, or something went wrong. */
        PAUSED
    }

    private final AppCompatActivity activity;
    private final ViewVoicePanelBinding panel;
    private final VoiceInput input;
    private final AnswerSpeaker speaker;
    private final ConversationService conversation;
    private final Host host;

    private State state = State.OFF;
    /** Characters of the current answer already handed to the speaker. */
    private int spokenLength;

    public VoiceConversationController(AppCompatActivity activity, ViewVoicePanelBinding panel,
                                       VoiceInput input, AnswerSpeaker speaker,
                                       ConversationService conversation, Host host) {
        this.activity = activity;
        this.panel = panel;
        this.input = input;
        this.speaker = speaker;
        this.conversation = conversation;
        this.host = host;
        panel.buttonVoiceEnd.setOnClickListener(view -> stop());
        panel.voiceStatus.setOnClickListener(view -> onStatusTapped());
    }

    public boolean isActive() {
        return state != State.OFF;
    }

    public void start() {
        if (!conversation.specialty().isConversational()) {
            host.showNotice(R.string.voice_needs_chat_model);
            return;
        }
        host.onVoiceConversationChanged(true);
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        listen();
    }

    public void stop() {
        if (state == State.OFF) {
            return;
        }
        boolean thinking = state == State.THINKING;
        show(State.OFF);
        input.cancel();
        speaker.stop();
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        host.onVoiceConversationChanged(false);
        if (thinking) {
            host.stopGeneration();
        }
    }

    // region events of the turn

    public void onPartialAnswer(String content) {
        if (state != State.THINKING && state != State.SPEAKING) {
            return;
        }
        AssistantAnswer parsed = AssistantAnswer.of(content);
        if (parsed.isTruncated()) {
            // Still reasoning; that part is not read aloud.
            return;
        }
        speakNew(parsed.answer(), SpeechText.speakableLength(parsed.answer()));
    }

    public void onAnswer(String content) {
        if (state != State.THINKING && state != State.SPEAKING) {
            return;
        }
        String answer = AssistantAnswer.of(content).answer();
        speakNew(answer, answer.length());
        if (state == State.THINKING) {
            // Nothing worth reading, for example a reply that is only code.
            show(State.PAUSED);
            return;
        }
        speaker.end();
    }

    /** The turn ended without an answer. */
    public void onTurnFailed() {
        if (state == State.THINKING || state == State.SPEAKING) {
            speaker.stop();
            show(State.PAUSED);
        }
    }

    // endregion

    private void onStatusTapped() {
        switch (state) {
            case LISTENING:
                input.finish();
                break;
            case SPEAKING:
                // Interrupts a long answer the way one would interrupt a person.
                speaker.stop();
                host.stopGeneration();
                listen();
                break;
            case PAUSED:
                listen();
                break;
            default:
        }
    }

    private void listen() {
        show(State.LISTENING);
        input.start(true, new VoiceInput.Listener() {
            @Override
            public void onListening(boolean recorded) {
            }

            @Override
            public void onPartialText(String text) {
                panel.textVoiceHint.setText(text);
            }

            @Override
            public void onText(String text) {
                send(UserTurn.of(text, null));
            }

            @Override
            public void onRecording(Attachment recording) {
                send(UserTurn.spoken(recording));
            }

            @Override
            public void onNothingHeard() {
                show(State.PAUSED);
            }

            @Override
            public void onFailed(@StringRes int messageRes) {
                stop();
                if (messageRes != 0) {
                    host.showNotice(messageRes);
                }
            }

            @Override
            public void onUnavailable() {
                stop();
                host.onSpeechUnavailable();
            }
        });
    }

    private void send(UserTurn turn) {
        spokenLength = 0;
        speaker.begin(new AnswerSpeaker.Listener() {
            @Override
            public void onFinished() {
                if (state == State.SPEAKING) {
                    listen();
                }
            }

            @Override
            public void onUnavailable(Locale language) {
                stop();
                host.onVoiceUnavailable(language);
            }
        });
        show(State.THINKING);
        if (!host.sendTurn(turn)) {
            show(State.PAUSED);
        }
    }

    private void speakNew(String answer, int speakable) {
        if (speakable <= spokenLength || speakable > answer.length()) {
            return;
        }
        String piece = answer.substring(spokenLength, speakable);
        spokenLength = speakable;
        if (SpeechText.plain(piece).isEmpty()) {
            return;
        }
        if (state == State.THINKING) {
            show(State.SPEAKING);
        }
        speaker.append(piece);
    }

    private void show(State next) {
        state = next;
        panel.getRoot().setVisibility(next == State.OFF ? View.GONE : View.VISIBLE);
        panel.progressVoice.setVisibility(next == State.THINKING ? View.VISIBLE : View.GONE);
        panel.iconVoice.setVisibility(next == State.THINKING ? View.INVISIBLE : View.VISIBLE);
        switch (next) {
            case LISTENING:
                describe(R.drawable.ic_mic, R.string.voice_listening, R.string.voice_listening_hint);
                break;
            case THINKING:
                describe(R.drawable.ic_mic, R.string.voice_thinking, R.string.voice_thinking_hint);
                break;
            case SPEAKING:
                describe(R.drawable.ic_volume_up, R.string.voice_speaking, R.string.voice_speaking_hint);
                break;
            case PAUSED:
                describe(R.drawable.ic_mic, R.string.voice_paused, R.string.voice_paused_hint);
                break;
            default:
        }
    }

    private void describe(int icon, @StringRes int title, @StringRes int hint) {
        panel.iconVoice.setImageResource(icon);
        panel.textVoiceState.setText(title);
        panel.textVoiceHint.setText(hint);
    }
}
