package com.ccs.localllm.llm;

import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.data.media.AudioSegmenter;
import com.ccs.localllm.data.media.WavFile;
import com.ccs.localllm.llm.TurnRejectedException.Reason;
import com.ccs.localllm.llm.prompt.ModelSpecialty;
import com.ccs.localllm.llm.prompt.ResponseStyle;
import com.ccs.localllm.llm.prompt.SystemPromptFactory;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.ChatSession;
import com.ccs.localllm.model.UserTurn;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Turns one message of the user into the model's answer, whatever the message is made of.
 *
 * <p>An assistant gets the system prompt, the earlier turns and then the message. A model
 * trained only to read text or to transcribe gets its attachment and nothing else. A recording
 * longer than a speech encoder's window is transcribed piece by piece first.
 *
 * <p>Every method must run on the inference executor.
 */
final class TurnGenerator {

    /** Stages of a turn, called on the inference thread. */
    interface Listener {

        void onPreparingContext();

        void onGenerationStarted();

        /** A photo or recording is being encoded, which can take as long as the answer. */
        void onReadingAttachment(Attachment attachment);

        /** Full text produced so far. */
        void onPartialResponse(String text);
    }

    private final ModelRuntime runtime;
    private final SystemPromptFactory promptFactory;
    private final File workDirectory;

    TurnGenerator(ModelRuntime runtime, SystemPromptFactory promptFactory, File workDirectory) {
        this.runtime = runtime;
        this.promptFactory = promptFactory;
        this.workDirectory = workDirectory;
    }

    /** Fails before anything is stored, so the message can stay in the composer. */
    void requireSupported(UserTurn turn) throws TurnRejectedException {
        if (turn.hasAttachment()) {
            if (!runtime.mediaSupport().accepts(turn.attachment())) {
                throw new TurnRejectedException(Reason.MEDIA_UNSUPPORTED);
            }
            return;
        }
        switch (specialty()) {
            case TEXT_RECOGNITION:
                throw new TurnRejectedException(Reason.PHOTO_REQUIRED);
            case TRANSCRIPTION:
                throw new TurnRejectedException(Reason.RECORDING_REQUIRED);
            default:
        }
    }

    /**
     * @param history   the turns before this one.
     * @param maxTokens the user's limit on the length of an answer. It does not apply to
     *                  recognised text, which is as long as its source.
     */
    String generate(long sessionId, UserTurn turn, List<ChatMessage> history, ResponseStyle style,
                    int maxTokens, Listener listener, Cancellable signal) throws EngineException {
        if (!specialty().isConversational() || isLongRecording(turn)) {
            listener.onGenerationStarted();
            listener.onReadingAttachment(turn.attachment());
            String recognised = turn.attachment().isAudio()
                    ? transcribe(turn, listener, signal)
                    : recognise(turn, listener, signal);
            boolean isFinal = !specialty().isConversational()
                    || (turn.text().isEmpty() && !turn.isSpoken());
            if (isFinal || signal.isCancelled()) {
                return recognised;
            }
            turn = UserTurn.of(turn.isSpoken() ? recognised : recognised + "\n\n" + turn.text(), null);
        }
        String prompt = turn.hasAttachment()
                ? specialty().promptFor(turn, modelFileName()) : turn.text();
        return converse(sessionId, prompt, turn.attachment(), history, style, maxTokens, listener,
                signal);
    }

    private String converse(long sessionId, String prompt, Attachment attachment,
                            List<ChatMessage> history, ResponseStyle style, int maxTokens,
                            Listener listener, Cancellable signal) throws EngineException {
        boolean continuing = runtime.isPrimedFor(sessionId);
        if (!continuing) {
            listener.onPreparingContext();
            runtime.prime(sessionId, promptFactory.create(style, history));
        }
        try {
            return answer(prompt, attachment, maxTokens, listener, signal);
        } catch (TurnRejectedException rejected) {
            if (!continuing || rejected.rejection() != Reason.CONTEXT_FULL) {
                throw rejected;
            }
            // The conversation filled the context. Start over with a summary of it instead.
            listener.onPreparingContext();
            runtime.prime(sessionId, promptFactory.create(style, history));
            return answer(prompt, attachment, maxTokens, listener, signal);
        }
    }

    private String answer(String prompt, Attachment attachment, int maxTokens, Listener listener,
                          Cancellable signal) throws EngineException {
        listener.onGenerationStarted();
        if (attachment != null) {
            listener.onReadingAttachment(attachment);
        }
        return stream(prompt, attachment == null ? null : attachment.file(), maxTokens, "",
                listener, signal);
    }

    private String recognise(UserTurn turn, Listener listener, Cancellable signal)
            throws EngineException {
        runtime.prime(ChatSession.NO_ID, "");
        return stream(specialty().promptFor(turn, modelFileName()), turn.attachment().file(),
                runtime.contextTokens(), "", listener, signal);
    }

    /** Each piece starts from an empty context, so the length of a recording does not matter. */
    private String transcribe(UserTurn turn, Listener listener, Cancellable signal)
            throws EngineException {
        String prompt = specialty().promptFor(
                UserTurn.of("", turn.attachment()), modelFileName());
        StringBuilder transcript = new StringBuilder();
        try {
            AudioSegmenter.<EngineException>forEach(turn.attachment().file(), workDirectory,
                    (segment, index, count) -> {
                        runtime.prime(ChatSession.NO_ID, "");
                        String piece = stream(prompt, segment, runtime.contextTokens(),
                                transcript.toString(), listener, signal);
                        if (!piece.isEmpty()) {
                            transcript.append(piece).append(' ');
                        }
                        return !signal.isCancelled();
                    });
        } catch (IOException unreadable) {
            throw new TurnRejectedException(Reason.MEDIA_UNREADABLE);
        }
        return transcript.toString().trim();
    }

    /** @param before text already on the screen that this answer continues. */
    private String stream(String prompt, File media, int maxTokens, String before,
                          Listener listener, Cancellable signal) throws EngineException {
        ModelSpecialty specialty = specialty();
        StringBuilder output = new StringBuilder();
        runtime.generate(prompt, media, maxTokens, new TokenSink() {
            @Override
            public void onToken(String token) {
                output.append(token);
                listener.onPartialResponse(before + specialty.clean(output.toString(), false));
            }

            @Override
            public boolean isCancelled() {
                return signal.isCancelled();
            }
        });
        return specialty.clean(output.toString(), true).trim();
    }

    private static boolean isLongRecording(UserTurn turn) {
        return turn.hasAttachment() && turn.attachment().isAudio()
                && WavFile.durationMillis(turn.attachment().file()) > AudioSegmenter.MAX_SEGMENT_MILLIS;
    }

    private ModelSpecialty specialty() {
        return ModelSpecialty.of(modelFileName());
    }

    private String modelFileName() {
        return runtime.activeModel() == null ? "" : runtime.activeModel().fileName();
    }
}
