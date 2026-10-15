package com.ccs.localllm.ui.chat;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;

import com.ccs.localllm.R;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.databinding.SheetGenerationSettingsBinding;
import com.ccs.localllm.di.ServiceLocator;
import com.ccs.localllm.llm.ConversationService;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.slider.Slider;

import java.util.Locale;

/**
 * The two knobs that decide how a turn comes out: how long the answer may be and how freely
 * the model picks its words. Every control carries its own value and a line saying what it
 * does, because both cost something — tokens are minutes of waiting on a phone, and a high
 * temperature trades accuracy for variety.
 *
 * <p>The context size is shown next to them, read-only: it is sized from the device's memory
 * when the app starts and is the ceiling the response limit lives under.
 *
 * <p>Values are committed when the finger leaves the slider rather than on every step, so the
 * inference thread is not queued full of updates while a turn is running.
 */
public final class GenerationSettingsSheet extends BottomSheetDialogFragment {

    private static final String TAG = "generation-settings";

    private SheetGenerationSettingsBinding binding;
    private AppSettings settings;
    private ConversationService conversation;

    public static void show(FragmentManager fragmentManager) {
        new GenerationSettingsSheet().show(fragmentManager, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = SheetGenerationSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ServiceLocator services = ServiceLocator.get();
        settings = services.settings();
        conversation = services.conversationService();

        setUpTokens();
        setUpTemperature();
        showContext();
        binding.buttonResetDefaults.setOnClickListener(button -> resetDefaults());
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void setUpTokens() {
        // A limit stored for a roomier device would sit past the end of the slider.
        int cap = AppSettings.responseTokenCap(conversation.contextTokens());
        int current = Math.min(settings.maxResponseTokens(), cap);
        settings.setMaxResponseTokens(current);

        Slider slider = binding.sliderTokens;
        slider.setValueFrom(AppSettings.MIN_RESPONSE_TOKENS);
        slider.setValueTo(cap);
        slider.setStepSize(AppSettings.RESPONSE_TOKENS_STEP);
        slider.setValue(current);
        showTokens(current);

        slider.addOnChangeListener((source, value, fromUser) -> showTokens(Math.round(value)));
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider source) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider source) {
                settings.setMaxResponseTokens(Math.round(source.getValue()));
            }
        });
    }

    private void setUpTemperature() {
        Slider slider = binding.sliderTemperature;
        slider.setValueFrom(AppSettings.MIN_TEMPERATURE);
        slider.setValueTo(AppSettings.MAX_TEMPERATURE);
        slider.setStepSize(AppSettings.TEMPERATURE_STEP);
        slider.setValue(settings.temperature());
        showTemperature(settings.temperature());

        slider.addOnChangeListener((source, value, fromUser) -> showTemperature(value));
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider source) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider source) {
                conversation.setTemperature(source.getValue());
            }
        });
    }

    private void showTokens(int tokens) {
        binding.textTokensValue.setText(tokenCount(tokens));
    }

    private String tokenCount(int tokens) {
        return getResources().getQuantityString(R.plurals.tokens_count, tokens, tokens);
    }

    private void showTemperature(float temperature) {
        String value = String.format(Locale.getDefault(), "%.2f", temperature);
        binding.textTemperatureValue.setText(
                getString(R.string.settings_temperature_value, value, getString(describe(temperature))));
    }

    private void showContext() {
        binding.textContext.setText(getString(R.string.settings_context_title,
                tokenCount(conversation.contextTokens())));
    }

    /** Puts a word to the number, so the scale means something without experimenting. */
    @StringRes
    private static int describe(float temperature) {
        if (temperature <= 0.15f) {
            return R.string.settings_temperature_exact;
        }
        if (temperature <= 0.5f) {
            return R.string.settings_temperature_balanced;
        }
        if (temperature <= 1f) {
            return R.string.settings_temperature_creative;
        }
        return R.string.settings_temperature_wild;
    }

    private void resetDefaults() {
        // On a small device the default limit is above what the context allows.
        int tokens = Math.min(AppSettings.DEFAULT_RESPONSE_TOKENS,
                Math.round(binding.sliderTokens.getValueTo()));
        binding.sliderTokens.setValue(tokens);
        settings.setMaxResponseTokens(tokens);
        binding.sliderTemperature.setValue(AppSettings.DEFAULT_TEMPERATURE);
        conversation.setTemperature(AppSettings.DEFAULT_TEMPERATURE);
    }
}
