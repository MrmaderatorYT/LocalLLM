package com.ccs.localllm.data.settings;

import android.content.Context;
import android.content.SharedPreferences;

import com.ccs.localllm.core.Texts;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ResponseStyle;

/** Persisted user choices: active model, answer formatting, thinking depth, generation length. */
public final class AppSettings {

    private static final String FILE = "local_llm_settings";
    private static final String KEY_ACTIVE_MODEL = "active_model_file";
    private static final String KEY_RESPONSE_STYLE = "response_style";
    private static final String KEY_MAX_TOKENS = "max_response_tokens";
    private static final String KEY_REASONING_EFFORT = "reasoning_effort";
    private static final String KEY_TEMPERATURE = "sampler_temperature";
    private static final String KEY_SYSTEM_SPEECH = "system_speech_accepted";

    /**
     * A thinking model spends this budget on its scratchpad before it answers, so the default
     * leaves room for both. The ceiling is what a phone can still finish in a sitting.
     */
    public static final int MIN_RESPONSE_TOKENS = 128;
    public static final int MAX_RESPONSE_TOKENS = 4096;
    public static final int RESPONSE_TOKENS_STEP = 128;
    public static final int DEFAULT_RESPONSE_TOKENS = 1536;

    /** Above ~1.5 local models of a phone's size mostly produce noise. */
    public static final float MIN_TEMPERATURE = 0f;
    public static final float MAX_TEMPERATURE = 1.5f;
    public static final float TEMPERATURE_STEP = 0.05f;
    public static final float DEFAULT_TEMPERATURE = 0.3f;

    private final SharedPreferences preferences;

    public AppSettings(Context context) {
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** File name of the model the user picked last, or an empty string. */
    public String activeModelFileName() {
        return Texts.orEmpty(preferences.getString(KEY_ACTIVE_MODEL, ""));
    }

    public void setActiveModelFileName(String fileName) {
        preferences.edit().putString(KEY_ACTIVE_MODEL, Texts.orEmpty(fileName)).apply();
    }

    public void clearActiveModel() {
        preferences.edit().remove(KEY_ACTIVE_MODEL).apply();
    }

    public ResponseStyle responseStyle() {
        return ResponseStyle.from(preferences.getString(KEY_RESPONSE_STYLE, null));
    }

    public void setResponseStyle(ResponseStyle style) {
        preferences.edit().putString(KEY_RESPONSE_STYLE, style.name()).apply();
    }

    public ReasoningEffort reasoningEffort() {
        return ReasoningEffort.from(preferences.getString(KEY_REASONING_EFFORT, null));
    }

    public void setReasoningEffort(ReasoningEffort effort) {
        preferences.edit().putString(KEY_REASONING_EFFORT, effort.name()).apply();
    }

    public int maxResponseTokens() {
        return clamp(preferences.getInt(KEY_MAX_TOKENS, DEFAULT_RESPONSE_TOKENS),
                MIN_RESPONSE_TOKENS, MAX_RESPONSE_TOKENS);
    }

    public void setMaxResponseTokens(int tokens) {
        preferences.edit()
                .putInt(KEY_MAX_TOKENS, clamp(tokens, MIN_RESPONSE_TOKENS, MAX_RESPONSE_TOKENS))
                .apply();
    }

    public float temperature() {
        return clamp(preferences.getFloat(KEY_TEMPERATURE, DEFAULT_TEMPERATURE),
                MIN_TEMPERATURE, MAX_TEMPERATURE);
    }

    public void setTemperature(float temperature) {
        preferences.edit()
                .putFloat(KEY_TEMPERATURE, clamp(temperature, MIN_TEMPERATURE, MAX_TEMPERATURE))
                .apply();
    }

    /** The user agreed to a speech service that may send audio to its maker. */
    public boolean isSystemSpeechAccepted() {
        return preferences.getBoolean(KEY_SYSTEM_SPEECH, false);
    }

    public void acceptSystemSpeech() {
        preferences.edit().putBoolean(KEY_SYSTEM_SPEECH, true).apply();
    }

    /**
     * Ceiling for the response limit on a given context: the system prompt, the recap and the
     * question have to fit next to the answer, otherwise the runtime starts discarding the
     * conversation mid-turn. A quarter of the context is kept for them.
     */
    public static int responseTokenCap(int contextTokens) {
        int reserve = Math.max(2 * MIN_RESPONSE_TOKENS, contextTokens / 4);
        int cap = (contextTokens - reserve) / RESPONSE_TOKENS_STEP * RESPONSE_TOKENS_STEP;
        return clamp(cap, MIN_RESPONSE_TOKENS, MAX_RESPONSE_TOKENS);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
