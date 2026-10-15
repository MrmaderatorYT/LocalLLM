package com.ccs.localllm.llm.prompt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The model's chat template is the only place that says which reasoning controls exist. */
public class ReasoningSupportTest {

    private static final String QWEN3_LIKE = "{%- if enable_thinking is defined %}<think>{%- endif %}";
    private static final String GPT_OSS_LIKE = "Reasoning: {{ reasoning_effort }}";
    private static final String NEMOTRON_LIKE =
            "{%- if reasoning_effort == 'minimal' %}...{%- elif reasoning_effort == 'max' %}...";

    @Test
    public void offersOnlyTheThinkingSwitchWhenEffortIsNotRead() {
        ReasoningSupport support = ReasoningSupport.of(true, QWEN3_LIKE);

        assertTrue(support.isConfigurable());
        assertEquals(Arrays.asList(ReasoningEffort.OFF, ReasoningEffort.DEFAULT), support.options());
    }

    @Test
    public void offersTheUsualScaleWhenEffortIsRead() {
        ReasoningSupport support = ReasoningSupport.of(false, GPT_OSS_LIKE);

        assertEquals(Arrays.asList(ReasoningEffort.DEFAULT, ReasoningEffort.LOW,
                ReasoningEffort.MEDIUM, ReasoningEffort.HIGH), support.options());
    }

    @Test
    public void addsTheUnusualStepsOnlyWhenTheTemplateNamesThem() {
        ReasoningSupport support = ReasoningSupport.of(false, NEMOTRON_LIKE);

        assertTrue(support.options().contains(ReasoningEffort.MINIMAL));
        assertTrue(support.options().contains(ReasoningEffort.MAX));
    }

    @Test
    public void hidesItselfWhenTheTemplateSteersNothing() {
        ReasoningSupport support = ReasoningSupport.of(false, "{{ messages }}");

        assertFalse(support.isConfigurable());
        assertEquals(ReasoningEffort.DEFAULT, support.resolve(ReasoningEffort.HIGH));
    }

    @Test
    public void fallsBackWhenAStoredChoiceIsNotSupported() {
        ReasoningSupport support = ReasoningSupport.of(true, QWEN3_LIKE);

        assertEquals(ReasoningEffort.OFF, support.resolve(ReasoningEffort.OFF));
        assertEquals(ReasoningEffort.DEFAULT, support.resolve(ReasoningEffort.MAX));
    }
}
