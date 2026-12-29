package com.ccs.localllm.llm.prompt;

import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.UserTurn;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Whether a model holds conversations or was trained for a single job.
 *
 * <p>Text recognition and transcription models expect their own short instruction, no system
 * prompt and no history; given a chat prompt they answer with noise. GGUF metadata does not say
 * which kind a model is, so its name decides.
 */
public enum ModelSpecialty {

    /** An assistant. It may still see or hear, depending on its projector. */
    CONVERSATION,

    /** Reads text from images: GLM-OCR, PaddleOCR-VL, LightOnOCR and the like. */
    TEXT_RECOGNITION,

    /** Writes down speech: Qwen3-ASR, Granite Speech. */
    TRANSCRIPTION;

    /** Kept to one plain instruction: small models mix up two, and translate instead of copying. */
    private static final String READ_IMAGE =
            "Write out all the text in this image exactly as it appears.";
    private static final String TRANSCRIBE = "Transcribe this recording word for word in the "
            + "language it is spoken in. Reply with the transcription only.";

    /** Qwen3-ASR announces the language before the text: {@code language English<asr_text>…}. */
    private static final Pattern LANGUAGE_HEADER =
            Pattern.compile("^\\s*language\\s+[^<\\n]*<asr_text>", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARTIAL_HEADER =
            Pattern.compile("^\\s*language\\b[^<\\n]*(<[a-z_]*)?$", Pattern.CASE_INSENSITIVE);

    public static ModelSpecialty of(String modelFileName) {
        String name = modelName(modelFileName);
        if (name.contains("ocr")) {
            return TEXT_RECOGNITION;
        }
        if (name.contains("-asr") || name.contains("_asr") || name.contains("granite-speech")
                || name.contains("granite-4.0-1b-speech")) {
            return TRANSCRIPTION;
        }
        return CONVERSATION;
    }

    public boolean isConversational() {
        return this == CONVERSATION;
    }

    /**
     * The instruction to send with an attachment. Specialised models get the exact words they
     * were trained on, whatever the user typed; others get a default only when nothing was typed.
     */
    public String promptFor(UserTurn turn, String modelFileName) {
        switch (this) {
            case TEXT_RECOGNITION:
                return turn.text().isEmpty() ? recognitionPrompt(modelName(modelFileName)) : turn.text();
            case TRANSCRIPTION:
                return modelName(modelFileName).contains("granite")
                        ? "can you transcribe the speech into a written format?" : "";
            default:
                break;
        }
        if (!turn.text().isEmpty() || turn.isSpoken()) {
            // A spoken message is the question itself, it needs no instruction.
            return turn.text();
        }
        return turn.attachment().isImage() ? READ_IMAGE : TRANSCRIBE;
    }

    /**
     * Removes the service markup a specialised model puts around its result.
     *
     * @param complete false while the output is still growing: what may turn out to be the start
     *                 of the markup is then held back instead of flashing on the screen.
     */
    public String clean(String output, boolean complete) {
        if (this != TRANSCRIPTION) {
            return output;
        }
        if (!complete && PARTIAL_HEADER.matcher(output).find()) {
            return "";
        }
        return LANGUAGE_HEADER.matcher(output).replaceFirst("");
    }

    private static String recognitionPrompt(String name) {
        if (name.contains("glm")) {
            return "Text Recognition:";
        }
        if (name.contains("paddle")) {
            return "OCR:";
        }
        if (name.contains("deepseek")) {
            return "Free OCR.";
        }
        if (name.contains("lighton")) {
            return "";
        }
        return "Extract the text content from this image.";
    }

    /** Without the repository, whose owner may be called anything. */
    private static String modelName(String modelFileName) {
        return LocalFileNames.modelTitle(modelFileName).toLowerCase(Locale.ROOT);
    }
}
