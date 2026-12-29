package com.ccs.localllm.ui.chat;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.ccs.localllm.R;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.databinding.ActivityChatBinding;
import com.ccs.localllm.di.ServiceLocator;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.llm.TurnRejectedException;
import com.ccs.localllm.llm.prompt.ResponseStyle;
import com.ccs.localllm.model.AssistantAnswer;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.MediaFilter;
import com.ccs.localllm.model.UserTurn;
import com.ccs.localllm.ui.history.HistoryDrawerController;
import com.ccs.localllm.ui.history.SessionListPresenter;
import com.ccs.localllm.ui.models.InstalledModelsSheet;
import com.ccs.localllm.ui.models.ModelCatalogActivity;
import com.ccs.localllm.ui.models.ModelSelectionController;
import com.ccs.localllm.ui.voice.AnswerSpeaker;
import com.ccs.localllm.ui.voice.VoiceConversationController;
import com.ccs.localllm.ui.voice.VoiceInput;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Locale;

/**
 * The chat screen: transcript, composer and the active-model indicator.
 *
 * <p>Behaviour lives in the collaborators it hosts — {@link ChatPresenter} for the
 * conversation, {@link ComposerController} for the message box,
 * {@link VoiceConversationController} for the hands-free mode, {@link HistoryDrawerController}
 * for saved chats and {@link ModelSelectionController} for the runtime. This class only moves
 * data between them and the views.
 */
public final class ChatActivity extends AppCompatActivity implements
        ChatPresenter.View,
        HistoryDrawerController.Host,
        ModelSelectionController.View,
        MessageAdapter.ActionListener,
        InstalledModelsSheet.Host,
        ComposerController.Host,
        VoiceConversationController.Host {

    /** Some messages say what to do next, which a tablet would cut off after one line. */
    private static final int MESSAGE_MAX_LINES = 4;

    private ActivityChatBinding binding;
    private MessageAdapter messageAdapter;

    private ChatPresenter chatPresenter;
    private HistoryDrawerController historyDrawer;
    private ModelSelectionController modelSelection;
    private ComposerController composer;
    private VoiceConversationController voiceConversation;
    private ConversationService conversation;
    private AppSettings settings;
    private AnswerSpeaker speaker;
    private final RecordingPlayer player = new RecordingPlayer();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ServiceLocator services = ServiceLocator.get();
        settings = services.settings();
        conversation = services.conversationService();
        chatPresenter = new ChatPresenter(services.chatRepository(), conversation, services.async());
        modelSelection = new ModelSelectionController(conversation, services.modelStore(),
                settings, services.async());
        historyDrawer = new HistoryDrawerController(binding.drawerLayout, binding.historyDrawer,
                new SessionListPresenter(services.chatRepository(), services.async()), this);

        ThumbnailLoader thumbnails = new ThumbnailLoader(services.executors());
        setUpTranscript(services, thumbnails);
        setUpComposer(services, thumbnails);
        setUpToolbar();
        historyDrawer.handleBackWith(getOnBackPressedDispatcher(), this);

        chatPresenter.attach(this);
        modelSelection.attach(this);
        historyDrawer.bootstrap();
    }

    @Override
    protected void onResume() {
        super.onResume();
        modelSelection.restoreSelection();
    }

    /** The microphone and the voice must not go on behind another app. */
    @Override
    protected void onStop() {
        composer.cancelSpeech();
        voiceConversation.stop();
        stopReading();
        player.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        composer.detach();
        speaker.shutdown();
        chatPresenter.detach();
        historyDrawer.detach();
        modelSelection.detach();
        if (isFinishing()) {
            // Weights occupy gigabytes of RAM; give them back when the user leaves for good.
            conversation.shutdown();
        }
        binding = null;
        super.onDestroy();
    }

    // region setup

    private void setUpTranscript(ServiceLocator services, ThumbnailLoader thumbnails) {
        messageAdapter = new MessageAdapter(services.newRichTextRenderer(this), thumbnails, this);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.recyclerMessages.setLayoutManager(layoutManager);
        binding.recyclerMessages.setAdapter(messageAdapter);
    }

    private void setUpComposer(ServiceLocator services, ThumbnailLoader thumbnails) {
        speaker = new AnswerSpeaker(this);
        VoiceInput voice = new VoiceInput(this, services.voiceRecorder(), conversation, settings);
        composer = new ComposerController(this, binding, services.attachmentStore(), thumbnails,
                voice, this);
        composer.attachPicker(new AttachmentPicker(this, services.attachmentStore(),
                services.imageImporter(), services.audioImporter(), services.async(), composer));
        voiceConversation = new VoiceConversationController(this, binding.voicePanel, voice,
                speaker, conversation, this);
        binding.buttonSend.setOnClickListener(view -> onSendClicked());
        binding.buttonEmptyAction.setOnClickListener(view -> openCatalog());
    }

    private void setUpToolbar() {
        binding.toolbar.setNavigationOnClickListener(view -> historyDrawer.open());
        binding.toolbar.setOnMenuItemClickListener(this::onMenuItemSelected);
        binding.toolbar.getMenu().findItem(R.id.actionRichFormat)
                .setChecked(settings.responseStyle().isRich());
        updateReasoningMenu();
    }

    /** Only models whose chat template can be steered get the entry. */
    private void updateReasoningMenu() {
        binding.toolbar.getMenu().findItem(R.id.actionReasoning)
                .setVisible(conversation.reasoningSupport().isConfigurable());
    }

    // endregion

    // region user actions

    private boolean onMenuItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.actionInstalledModels) {
            InstalledModelsSheet.show(getSupportFragmentManager());
            return true;
        }
        if (itemId == R.id.actionCatalog) {
            openCatalog();
            return true;
        }
        if (itemId == R.id.actionVoiceConversation) {
            toggleVoiceConversation();
            return true;
        }
        if (itemId == R.id.actionNewChat) {
            historyDrawer.startNewChat();
            return true;
        }
        if (itemId == R.id.actionRichFormat) {
            toggleResponseStyle(item);
            return true;
        }
        if (itemId == R.id.actionReasoning) {
            chooseReasoningEffort();
            return true;
        }
        if (itemId == R.id.actionGenerationSettings) {
            GenerationSettingsSheet.show(getSupportFragmentManager());
            return true;
        }
        return false;
    }

    private void chooseReasoningEffort() {
        ReasoningEffortDialog.show(this, conversation.reasoningSupport(),
                settings.reasoningEffort(), effort -> {
                    conversation.setReasoningEffort(effort);
                    showMessage(getString(R.string.reasoning_applied,
                            getString(ReasoningEffortDialog.labelOf(effort))));
                });
    }

    private void toggleResponseStyle(MenuItem item) {
        ResponseStyle style = settings.responseStyle().toggled();
        settings.setResponseStyle(style);
        // The style lives in the system prompt, so the native context has to be rebuilt.
        conversation.invalidateConversation();
        item.setChecked(style.isRich());
        showNotice(style.isRich() ? R.string.format_rich_enabled : R.string.format_rich_disabled);
    }

    private void onSendClicked() {
        if (chatPresenter.isGenerating()) {
            chatPresenter.stopGeneration();
            return;
        }
        composer.send();
    }

    private void toggleVoiceConversation() {
        if (voiceConversation.isActive()) {
            voiceConversation.stop();
            return;
        }
        if (!modelSelection.isReady()) {
            showNotice(R.string.chat_no_model_selected);
            return;
        }
        if (chatPresenter.isGenerating()) {
            showBusy();
            return;
        }
        composer.cancelSpeech();
        stopReading();
        voiceConversation.start();
    }

    private void openCatalog() {
        startActivity(new Intent(this, ModelCatalogActivity.class));
    }

    // endregion

    // region ComposerController.Host, VoiceConversationController.Host

    @Override
    public boolean sendTurn(UserTurn turn) {
        if (!modelSelection.isReady()) {
            showNotice(R.string.chat_no_model_selected);
            return false;
        }
        return chatPresenter.send(turn);
    }

    @Override
    public void stopGeneration() {
        chatPresenter.stopGeneration();
    }

    @Override
    public void onVoiceConversationChanged(boolean active) {
        binding.inputRow.setVisibility(active ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onSpeechUnavailable() {
        suggestModels(R.string.voice_unavailable_title, R.string.voice_unavailable_message,
                MediaFilter.SPEECH);
    }

    @Override
    public void onVoiceUnavailable(Locale language) {
        showMessage(language == null ? getString(R.string.voice_no_engine)
                : getString(R.string.voice_no_language, language.getDisplayLanguage()));
    }

    private void suggestModels(@StringRes int title, @StringRes int message, MediaFilter media) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(R.string.chat_open_catalog, (dialog, which) ->
                        startActivity(ModelCatalogActivity.intent(this, media)))
                .setNegativeButton(R.string.common_close, null)
                .show();
    }

    // endregion

    // region ChatPresenter.View

    @Override
    public void showMessages(List<ChatMessage> messages) {
        messageAdapter.submit(messages);
        updateEmptyState();
        scrollToLatest();
    }

    @Override
    public void showUserMessage(ChatMessage message) {
        messageAdapter.append(message);
        updateEmptyState();
        scrollToLatest();
    }

    @Override
    public void showWorkAccepted() {
        setGenerating(true);
        binding.toolbar.setSubtitle(R.string.chat_stage_queued);
    }

    @Override
    public void showBusy() {
        showNotice(R.string.chat_busy);
    }

    @Override
    public void showPreparingContext() {
        setGenerating(true);
        binding.toolbar.setSubtitle(R.string.chat_stage_preparing);
    }

    @Override
    public void showGenerationStarted() {
        setGenerating(true);
        binding.toolbar.setSubtitle(R.string.chat_stage_generating);
        messageAdapter.startStreaming(chatPresenter.sessionId());
        scrollToLatest();
    }

    @Override
    public void showReadingAttachment(Attachment attachment) {
        binding.toolbar.setSubtitle(attachment.isImage()
                ? R.string.chat_stage_looking : R.string.chat_stage_listening);
    }

    @Override
    public void showPartialAnswer(String text) {
        binding.toolbar.setSubtitle(R.string.chat_stage_generating);
        voiceConversation.onPartialAnswer(text);
        messageAdapter.updateStreamingText(text);
        scrollToLatest();
    }

    @Override
    public void showAnswer(ChatMessage message) {
        setGenerating(false);
        restoreModelSubtitle();
        messageAdapter.finishStreaming(message);
        voiceConversation.onAnswer(message.content());
        scrollToLatest();
        historyDrawer.refresh();
    }

    @Override
    public void showGenerationStopped() {
        endWithoutAnswer(R.string.chat_generation_stopped);
    }

    @Override
    public void showNoAnswer(boolean spoken) {
        endWithoutAnswer(spoken ? R.string.voice_nothing_heard : R.string.chat_empty_answer);
    }

    private void endWithoutAnswer(@StringRes int notice) {
        setGenerating(false);
        restoreModelSubtitle();
        messageAdapter.discardStreaming();
        updateEmptyState();
        voiceConversation.onTurnFailed();
        showNotice(notice);
    }

    @Override
    public void showError(Throwable error) {
        setGenerating(false);
        restoreModelSubtitle();
        messageAdapter.discardStreaming();
        updateEmptyState();
        voiceConversation.onTurnFailed();
        showMessage(getString(R.string.chat_generation_failed, describe(error)));
    }

    @Override
    public void showRejection(TurnRejectedException reason) {
        if (reason.rejection() == TurnRejectedException.Reason.MEDIA_UNSUPPORTED) {
            suggestModels(R.string.media_unsupported_title, R.string.turn_error_media_unsupported,
                    conversation.mediaSupport().vision() ? MediaFilter.SPEECH : MediaFilter.PHOTOS);
        } else {
            showMessage(describe(reason));
        }
    }

    /** Puts the active model back in the subtitle after it showed a generation stage. */
    private void restoreModelSubtitle() {
        InstalledModel model = modelSelection.activeModel();
        binding.toolbar.setSubtitle(
                model == null ? null : getString(R.string.chat_model_ready, model.displayName()));
    }

    // endregion

    // region HistoryDrawerController.Host

    @Override
    public void onSessionOpened(long sessionId) {
        chatPresenter.openSession(sessionId);
    }

    @Override
    public String newChatTitle() {
        return getString(R.string.action_new_chat);
    }

    @Override
    public String activeModelName() {
        InstalledModel model = modelSelection.activeModel();
        return model == null ? "" : model.displayName();
    }

    @Override
    public void showNotice(@StringRes int messageRes) {
        showMessage(getString(messageRes));
    }

    @Override
    public void showFailure(Throwable error) {
        showMessage(describe(error));
    }

    // endregion

    // region ModelSelectionController.View

    @Override
    public void showModelLoading() {
        binding.toolbar.setSubtitle(R.string.chat_model_loading);
    }

    @Override
    public void showModelReady(InstalledModel model) {
        binding.toolbar.setSubtitle(getString(R.string.chat_model_ready, model.displayName()));
        updateEmptyState();
        updateReasoningMenu();
    }

    @Override
    public void showNoModelInstalled() {
        binding.toolbar.setSubtitle(null);
        updateEmptyState();
        updateReasoningMenu();
    }

    /** Load failures carry instructions, so they get a dialog rather than a passing snackbar. */
    @Override
    public void showModelFailure(Throwable error) {
        binding.toolbar.setSubtitle(null);
        updateReasoningMenu();
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chat_model_failed_title)
                .setMessage(describe(error))
                .setPositiveButton(R.string.action_installed_models,
                        (dialog, which) -> InstalledModelsSheet.show(getSupportFragmentManager()))
                .setNegativeButton(R.string.common_close, null)
                .show();
    }

    // endregion

    // region InstalledModelsSheet.Host

    @Override
    public void onModelChosen(InstalledModel model) {
        modelSelection.select(model);
        showMessage(getString(R.string.models_switched, model.displayName()));
    }

    @Override
    public void onModelRemoved(String fileName) {
        modelSelection.forgetIfSelected(fileName);
    }

    @Override
    public void onCatalogRequested() {
        openCatalog();
    }

    // endregion

    /** Tapping the button of the answer being read stops the reading. */
    @Override
    public void onSpeakRequested(ChatMessage message) {
        boolean stopping = messageAdapter.speakingId() == message.id();
        voiceConversation.stop();
        stopReading();
        if (stopping) {
            return;
        }
        player.stop();
        messageAdapter.setSpeaking(message.id());
        speaker.begin(new AnswerSpeaker.Listener() {
            @Override
            public void onFinished() {
                messageAdapter.setSpeaking(ChatMessage.NO_ID);
            }

            @Override
            public void onUnavailable(Locale language) {
                messageAdapter.setSpeaking(ChatMessage.NO_ID);
                onVoiceUnavailable(language);
            }
        });
        speaker.append(AssistantAnswer.of(message.content()).answer());
        speaker.end();
    }

    private void stopReading() {
        speaker.stop();
        messageAdapter.setSpeaking(ChatMessage.NO_ID);
    }

    @Override
    public void onPlayRequested(Attachment recording) {
        stopReading();
        if (!player.toggle(recording)) {
            showNotice(R.string.media_unreadable);
        }
    }

    /** Copies the answer only: the reasoning trace is a scratchpad, not part of the reply. */
    @Override
    public void onCopyRequested(ChatMessage message) {
        AssistantAnswer parsed = AssistantAnswer.of(message.content());
        String text = parsed.hasAnswer() ? parsed.answer() : parsed.reasoning();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text));
        showNotice(R.string.chat_copied);
    }

    private void setGenerating(boolean generating) {
        binding.progressGenerating.setVisibility(generating ? View.VISIBLE : View.GONE);
        binding.buttonSend.setImageResource(generating ? R.drawable.ic_stop : R.drawable.ic_send);
        binding.buttonSend.setContentDescription(
                getString(generating ? R.string.cd_stop : R.string.cd_send));
    }

    private void updateEmptyState() {
        boolean hasMessages = !messageAdapter.isEmpty();
        binding.emptyState.setVisibility(hasMessages ? View.GONE : View.VISIBLE);
        if (hasMessages) {
            return;
        }
        boolean hasModel = modelSelection.activeModel() != null;
        binding.textEmptyTitle.setText(
                hasModel ? R.string.chat_empty_title : R.string.chat_no_model_title);
        binding.textEmptySubtitle.setText(
                hasModel ? R.string.chat_empty_subtitle : R.string.chat_no_model_subtitle);
        binding.buttonEmptyAction.setVisibility(hasModel ? View.GONE : View.VISIBLE);
    }

    private void scrollToLatest() {
        binding.recyclerMessages.post(() -> {
            int last = messageAdapter.getItemCount() - 1;
            // The post can outlive the activity; the binding is cleared in onDestroy.
            if (binding != null && last >= 0) {
                binding.recyclerMessages.scrollToPosition(last);
            }
        });
    }

    private String describe(Throwable error) {
        return EngineErrors.describe(this, error);
    }

    private void showMessage(@NonNull String message) {
        Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG)
                .setAnchorView(binding.inputContainer)
                .setTextMaxLines(MESSAGE_MAX_LINES)
                .show();
    }
}
