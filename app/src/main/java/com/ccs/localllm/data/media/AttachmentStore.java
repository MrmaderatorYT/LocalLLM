package com.ccs.localllm.data.media;

import android.content.Context;

import com.ccs.localllm.model.Attachment;

import java.io.File;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Owns the photos and recordings of the chats. They live in the app's private storage, and the
 * backup rules leave them out, so nothing here ever leaves the device.
 */
public final class AttachmentStore {

    private static final String DIRECTORY = "attachments";
    private static final String CAMERA_DIRECTORY = "camera";
    private static final String IMAGE_SUFFIX = ".jpg";
    private static final String AUDIO_SUFFIX = ".wav";

    /** An unsent draft is not referenced by any message yet, so young files are left alone. */
    private static final long DRAFT_LIFETIME_MS = 24L * 60 * 60 * 1000;

    private final File root;
    private final File cache;

    public AttachmentStore(Context context) {
        this.root = new File(context.getFilesDir(), DIRECTORY);
        this.cache = context.getCacheDir();
    }

    /** An empty attachment to be filled in by an importer or the recorder. */
    public Attachment create(Attachment.Type type) {
        root.mkdirs();
        String suffix = type == Attachment.Type.IMAGE ? IMAGE_SUFFIX : AUDIO_SUFFIX;
        return new Attachment(type, new File(root, UUID.randomUUID() + suffix));
    }

    /** The attachment stored under a file name; the file itself may be gone. */
    public Attachment resolve(String fileName) {
        Attachment.Type type = fileName.toLowerCase(Locale.ROOT).endsWith(AUDIO_SUFFIX)
                ? Attachment.Type.AUDIO : Attachment.Type.IMAGE;
        return new Attachment(type, new File(root, fileName));
    }

    /** Where the camera app puts a shot before it is imported; reused, so it never piles up. */
    public File cameraFile() {
        File directory = new File(cache, CAMERA_DIRECTORY);
        directory.mkdirs();
        return new File(directory, "capture" + IMAGE_SUFFIX);
    }

    /** Scratch space for pieces of a long recording. */
    public File workDirectory() {
        return cache;
    }

    public void delete(Attachment attachment) {
        attachment.file().delete();
    }

    /** Removes files of drafts that were never sent. */
    public void deleteUnreferenced(Set<String> referencedNames) {
        File[] files = root.listFiles();
        if (files == null) {
            return;
        }
        long expiry = System.currentTimeMillis() - DRAFT_LIFETIME_MS;
        for (File file : files) {
            if (!referencedNames.contains(file.getName()) && file.lastModified() < expiry) {
                file.delete();
            }
        }
    }
}
