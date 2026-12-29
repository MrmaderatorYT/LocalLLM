package com.ccs.localllm.ui.chat;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.util.LruCache;
import android.widget.ImageView;

import com.ccs.localllm.R;
import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.model.Attachment;

import java.io.File;
import java.io.IOException;

/** Decodes photos off the main thread, small enough for a chat bubble. */
final class ThumbnailLoader {

    private static final int MAX_SIDE = 720;
    private static final int CACHE_BYTES = 16 * 1024 * 1024;

    private final AppExecutors executors;
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(CACHE_BYTES) {
        @Override
        protected int sizeOf(String name, Bitmap bitmap) {
            return bitmap.getByteCount();
        }
    };

    ThumbnailLoader(AppExecutors executors) {
        this.executors = executors;
    }

    void load(ImageView target, Attachment photo) {
        String name = photo.file().getName();
        // The view may be reused for another message before decoding ends.
        target.setTag(R.id.imagePhoto, name);
        Bitmap cached = cache.get(name);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        target.setImageDrawable(null);
        executors.io().execute(() -> {
            Bitmap bitmap = decode(photo.file());
            executors.postToMain(() -> {
                if (bitmap != null) {
                    cache.put(name, bitmap);
                }
                if (name.equals(target.getTag(R.id.imagePhoto))) {
                    if (bitmap != null) {
                        target.setImageBitmap(bitmap);
                    } else {
                        target.setImageResource(R.drawable.ic_photo);
                    }
                }
            });
        });
    }

    void clear(ImageView target) {
        target.setTag(R.id.imagePhoto, null);
    }

    /** {@code null} when the file is gone, for example after a backup was restored. */
    private static Bitmap decode(File file) {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file),
                    (decoder, info, source) -> {
                        int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        decoder.setTargetSampleSize(Math.max(1, longest / MAX_SIDE));
                    });
        } catch (IOException missing) {
            return null;
        }
    }
}
