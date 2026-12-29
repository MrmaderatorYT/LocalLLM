package com.ccs.localllm.llm.prompt;

import static org.junit.Assert.assertEquals;

import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.UserTurn;

import org.junit.Test;

import java.io.File;

public class ModelSpecialtyTest {

    private static final String ASR = "ggml-org-Qwen3-ASR-0.6B-GGUF__Qwen3-ASR-0.6B-Q8_0.gguf";
    private static final String OCR = "ggml-org-GLM-OCR-GGUF__GLM-OCR-Q8_0.gguf";
    private static final Attachment PHOTO = new Attachment(Attachment.Type.IMAGE, new File("a.jpg"));

    @Test
    public void modelNameDecidesNotTheRepository() {
        assertEquals(ModelSpecialty.TRANSCRIPTION, ModelSpecialty.of(ASR));
        assertEquals(ModelSpecialty.TEXT_RECOGNITION, ModelSpecialty.of(OCR));
        assertEquals(ModelSpecialty.CONVERSATION,
                ModelSpecialty.of("ocr-lab-Models-GGUF__gemma-4-E2B-it-Q4_0.gguf"));
    }

    @Test
    public void specialistsGetTheirOwnPrompt() {
        assertEquals("Text Recognition:",
                ModelSpecialty.of(OCR).promptFor(UserTurn.of("", PHOTO), OCR));
        assertEquals("What is it?",
                ModelSpecialty.CONVERSATION.promptFor(UserTurn.of("What is it?", PHOTO), "x.gguf"));
    }

    @Test
    public void languageHeaderIsRemovedAndNeverFlashes() {
        ModelSpecialty asr = ModelSpecialty.TRANSCRIPTION;
        assertEquals("Hello.", asr.clean("language English<asr_text>Hello.", true));
        for (String partial : new String[]{"language", "language Eng", "language English<asr_"}) {
            assertEquals("", asr.clean(partial, false));
        }
    }

    @Test
    public void speechAboutLanguageIsKept() {
        assertEquals("language lessons", ModelSpecialty.TRANSCRIPTION.clean("language lessons", true));
    }
}
