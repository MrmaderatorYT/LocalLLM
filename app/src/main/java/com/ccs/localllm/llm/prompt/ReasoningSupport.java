package com.ccs.localllm.llm.prompt;

import com.ccs.localllm.core.Texts;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Which reasoning controls the loaded model's chat template honours.
 *
 * <p>There is no metadata field to ask, so the template itself is the source of truth: it is
 * rendered once to see whether an {@code enable_thinking} switch reaches the prompt, and its
 * source is searched for the {@code reasoning_effort} argument.
 *
 * <p>Templates that grade the effort almost never enumerate the values they accept — gpt-oss
 * simply prints whatever it is given — so the usual {@code low/medium/high} scale is offered
 * whenever the argument is read, and the two unusual steps only when the template names them.
 */
public final class ReasoningSupport {

    public static final ReasoningSupport NONE = new ReasoningSupport(false, Collections.emptyList());

    private static final String EFFORT_ARGUMENT = "reasoning_effort";
    private static final List<ReasoningEffort> COMMON_STEPS =
            Arrays.asList(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH);
    private static final List<ReasoningEffort> ALL_STEPS = Arrays.asList(ReasoningEffort.MINIMAL,
            ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.MAX);

    private final boolean canDisableThinking;
    private final List<ReasoningEffort> steps;

    private ReasoningSupport(boolean canDisableThinking, List<ReasoningEffort> steps) {
        this.canDisableThinking = canDisableThinking;
        this.steps = steps;
    }

    public static ReasoningSupport of(boolean canDisableThinking, String chatTemplate) {
        String template = Texts.orEmpty(chatTemplate);
        if (!template.contains(EFFORT_ARGUMENT)) {
            return new ReasoningSupport(canDisableThinking, Collections.emptyList());
        }
        List<ReasoningEffort> steps = new ArrayList<>();
        for (ReasoningEffort step : ALL_STEPS) {
            if (COMMON_STEPS.contains(step) || mentions(template, step)) {
                steps.add(step);
            }
        }
        return new ReasoningSupport(canDisableThinking, steps);
    }

    /** False when the model offers nothing to configure and the menu entry stays hidden. */
    public boolean isConfigurable() {
        return canDisableThinking || !steps.isEmpty();
    }

    /** The choices to show, in the order they should appear. */
    public List<ReasoningEffort> options() {
        List<ReasoningEffort> options = new ArrayList<>();
        if (canDisableThinking) {
            options.add(ReasoningEffort.OFF);
        }
        options.add(ReasoningEffort.DEFAULT);
        options.addAll(steps);
        return options;
    }

    /** Falls back to the closest supported choice, so a stored setting never gets stuck. */
    public ReasoningEffort resolve(ReasoningEffort requested) {
        return options().contains(requested) ? requested : ReasoningEffort.DEFAULT;
    }

    private static boolean mentions(String template, ReasoningEffort step) {
        String value = step.templateValue();
        return template.contains("'" + value + "'") || template.contains("\"" + value + "\"");
    }
}
