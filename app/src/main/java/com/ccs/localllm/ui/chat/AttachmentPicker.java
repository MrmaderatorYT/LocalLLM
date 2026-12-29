package com.ccs.localllm.ui.chat;

import android.content.ActivityNotFoundException;
import android.net.Uri;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.data.media.AttachmentStore;
import com.ccs.localllm.data.media.AudioImporter;
import com.ccs.localllm.data.media.ImageImporter;
import com.ccs.localllm.model.Attachment;

import java.util.concurrent.Callable;

/**
 * Lets the user choose a photo, take one or choose a recording, and converts the result.
 *
 * <p>All three go through system screens, so the app needs no access to the camera or to the
 * user's files. Must be created in {@code onCreate}, because it registers for activity results.
 */
final class AttachmentPicker {

    interface Listener {

        void onImportStarted();

        void onImported(Attachment attachment);

        void onImportFailed(Throwable error);
    }

    private static final String AUDIO = "audio/*";
    private static final String AUTHORITY_SUFFIX = ".files";

    private final AppCompatActivity activity;
    private final AttachmentStore store;
    private final ImageImporter images;
    private final AudioImporter recordings;
    private final Async async;
    private final Listener listener;

    private final ActivityResultLauncher<PickVisualMediaRequest> gallery;
    private final ActivityResultLauncher<Uri> camera;
    private final ActivityResultLauncher<String> files;

    AttachmentPicker(AppCompatActivity activity, AttachmentStore store, ImageImporter images,
                     AudioImporter recordings, Async async, Listener listener) {
        this.activity = activity;
        this.store = store;
        this.images = images;
        this.recordings = recordings;
        this.async = async;
        this.listener = listener;
        this.gallery = activity.registerForActivityResult(
                new ActivityResultContracts.PickVisualMedia(), this::importPhoto);
        this.camera = activity.registerForActivityResult(
                new ActivityResultContracts.TakePicture(), taken -> {
                    if (taken) {
                        importPhoto(cameraUri());
                    }
                });
        this.files = activity.registerForActivityResult(
                new ActivityResultContracts.GetContent(), uri -> {
                    if (uri != null) {
                        convert(() -> recordings.importFrom(uri));
                    }
                });
    }

    void choosePhoto() {
        launch(() -> gallery.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
    }

    void takePhoto() {
        launch(() -> camera.launch(cameraUri()));
    }

    void chooseRecording() {
        launch(() -> files.launch(AUDIO));
    }

    /** A tablet may have no camera app, a stripped-down phone no file manager. */
    private void launch(Runnable screen) {
        try {
            screen.run();
        } catch (ActivityNotFoundException missing) {
            listener.onImportFailed(missing);
        }
    }

    private Uri cameraUri() {
        return FileProvider.getUriForFile(activity, activity.getPackageName() + AUTHORITY_SUFFIX,
                store.cameraFile());
    }

    private void importPhoto(Uri uri) {
        if (uri != null) {
            convert(() -> images.importFrom(uri));
        }
    }

    private void convert(Callable<Attachment> conversion) {
        listener.onImportStarted();
        async.load(conversion::call, new Callback<Attachment>() {
            @Override
            public void onSuccess(Attachment attachment) {
                listener.onImported(attachment);
            }

            @Override
            public void onError(Throwable error) {
                listener.onImportFailed(error);
            }
        });
    }
}
