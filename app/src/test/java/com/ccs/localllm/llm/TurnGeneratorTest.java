package com.ccs.localllm.llm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.ccs.localllm.core.CancellationSignal;
import com.ccs.localllm.data.media.WavFile;
import com.ccs.localllm.llm.prompt.ConversationRecap;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;
import com.ccs.localllm.llm.prompt.ResponseStyle;
import com.ccs.localllm.llm.prompt.SystemPromptFactory;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.MessageRole;
import com.ccs.localllm.model.UserTurn;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TurnGeneratorTest {

    private static final long SESSION = 7;
    private static final String CHAT = "gemma-4-E2B-it-Q4_0.gguf";
    private static final String OCR = "GLM-OCR-Q8_0.gguf";
    private static final String ASR = "Qwen3-ASR-0.6B-Q8_0.gguf";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FakeEngine engine = new FakeEngine();
    private final ModelRuntime runtime = new ModelRuntime(engine);
    private final List<String> partials = new ArrayList<>();

    @Test
    public void chatModelKeepsTheConversationAndSeesThePhoto() throws Exception {
        TurnGenerator generator = with(CHAT);
        assertEquals("answer 1", generate(generator, UserTurn.of("What is it?", photo())));
        assertEquals("answer 2", generate(generator, UserTurn.of("And the colour?", null)));
        assertEquals("primed once", 1, engine.systemPrompts.size());
        assertFalse(engine.systemPrompts.get(0).isEmpty());
        assertEquals(Arrays.asList("What is it? +photo.jpg", "And the colour?"), engine.prompts);
    }

    @Test
    public void textRecognitionStartsCleanEveryTime() throws Exception {
        TurnGenerator generator = with(OCR);
        generate(generator, UserTurn.of("", photo()));
        generate(generator, UserTurn.of("", photo()));
        assertEquals(Arrays.asList("", ""), engine.systemPrompts);
        assertEquals("Text Recognition: +photo.jpg", engine.prompts.get(0));
    }

    @Test
    public void fullContextIsReplacedByASummary() throws Exception {
        TurnGenerator generator = with(CHAT);
        generate(generator, UserTurn.of("first", null));
        engine.rejectNext = true;
        assertEquals("answer 3", generate(generator, UserTurn.of("second", null)));
        assertEquals(2, engine.systemPrompts.size());
        assertTrue(engine.systemPrompts.get(1).contains("earlier question"));
    }

    @Test
    public void tooLongForAnEmptyContextIsReportedNotRetried() throws Exception {
        TurnGenerator generator = with(CHAT);
        engine.rejectNext = true;
        TurnRejectedException rejected = assertThrows(TurnRejectedException.class,
                () -> generate(generator, UserTurn.of("very long", null)));
        assertEquals(TurnRejectedException.Reason.CONTEXT_FULL, rejected.rejection());
        assertEquals(1, engine.prompts.size());
    }

    @Test
    public void longRecordingIsTranscribedInPieces() throws Exception {
        TurnGenerator generator = with(ASR);
        assertEquals("answer 1 answer 2 answer 3",
                generate(generator, UserTurn.of("", recording(75))));
        assertEquals("every piece starts clean", Arrays.asList("", "", ""), engine.systemPrompts);
        assertEquals("the transcript grows on the screen", "answer 1 answer 2 answer 3",
                partials.get(partials.size() - 1));
        assertEquals("no pieces are left behind", 1, folder.getRoot().listFiles().length);
    }

    @Test
    public void questionAboutALongRecordingIsAnsweredFromItsTranscript() throws Exception {
        TurnGenerator generator = with(CHAT);
        assertEquals("answer 3", generate(generator, UserTurn.of("Sum it up", recording(40))));
        assertEquals("answer 1 answer 2\n\nSum it up", engine.prompts.get(2));
    }

    @Test
    public void unsupportedTurnsAreNamed() throws Exception {
        TurnGenerator ocr = with(OCR);
        engine.media = new MediaSupport(true, false);
        assertEquals(TurnRejectedException.Reason.PHOTO_REQUIRED,
                rejectionOf(ocr, UserTurn.of("hi", null)));
        assertEquals(TurnRejectedException.Reason.MEDIA_UNSUPPORTED,
                rejectionOf(ocr, UserTurn.of("", recording(1))));
        ocr.requireSupported(UserTurn.of("", photo()));
    }

    private static TurnRejectedException.Reason rejectionOf(TurnGenerator generator, UserTurn turn) {
        return assertThrows(TurnRejectedException.class,
                () -> generator.requireSupported(turn)).rejection();
    }

    private TurnGenerator with(String modelFile) throws EngineException {
        runtime.activate(new InstalledModel(new File("ggml-org-X__" + modelFile), null));
        return new TurnGenerator(runtime, new SystemPromptFactory(new ConversationRecap()),
                folder.getRoot());
    }

    private String generate(TurnGenerator generator, UserTurn turn) throws EngineException {
        List<ChatMessage> history = Collections.singletonList(new ChatMessage(
                1, SESSION, MessageRole.USER, "earlier question", null, 0));
        return generator.generate(SESSION, turn, history, ResponseStyle.values()[0], 100,
                new TurnGenerator.Listener() {
                    @Override
                    public void onPreparingContext() {
                    }

                    @Override
                    public void onGenerationStarted() {
                    }

                    @Override
                    public void onReadingAttachment(Attachment attachment) {
                    }

                    @Override
                    public void onPartialResponse(String text) {
                        partials.add(text);
                    }
                }, new CancellationSignal());
    }

    private static Attachment photo() {
        return new Attachment(Attachment.Type.IMAGE, new File("photo.jpg"));
    }

    private Attachment recording(int seconds) throws IOException {
        File file = folder.newFile("recording" + seconds + ".wav");
        try (WavFile.Writer writer = new WavFile.Writer(file)) {
            for (int i = 0; i < seconds; i++) {
                writer.write(new short[WavFile.SAMPLE_RATE], 0, WavFile.SAMPLE_RATE);
            }
        }
        return new Attachment(Attachment.Type.AUDIO, file);
    }

    private static final class FakeEngine implements LlmEngine {

        final List<String> systemPrompts = new ArrayList<>();
        final List<String> prompts = new ArrayList<>();
        MediaSupport media = new MediaSupport(true, true);
        boolean rejectNext;
        private boolean loaded;

        @Override
        public boolean isLoaded() {
            return loaded;
        }

        @Override
        public void load(File modelFile, File projector) {
            loaded = true;
        }

        @Override
        public MediaSupport mediaSupport() {
            return media;
        }

        @Override
        public int contextTokens() {
            return 2048;
        }

        @Override
        public ReasoningSupport reasoningSupport() {
            return ReasoningSupport.NONE;
        }

        @Override
        public void setTemperature(float temperature) {
        }

        @Override
        public void setReasoning(ReasoningEffort effort) {
        }

        @Override
        public void resetConversation(String systemPrompt) {
            systemPrompts.add(systemPrompt);
        }

        @Override
        public void generate(String prompt, File file, int maxTokens, TokenSink sink)
                throws EngineException {
            prompts.add(file == null ? prompt : prompt + " +" + file.getName());
            if (rejectNext) {
                rejectNext = false;
                throw new TurnRejectedException(TurnRejectedException.Reason.CONTEXT_FULL);
            }
            sink.onToken("answer " + prompts.size());
        }

        @Override
        public void setInterrupted(boolean interrupted) {
        }

        @Override
        public void release() {
        }
    }
}
