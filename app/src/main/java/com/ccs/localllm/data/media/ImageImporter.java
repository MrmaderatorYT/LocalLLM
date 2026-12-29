package com.ccs.localllm.data.media;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;

import com.ccs.localllm.model.Attachment;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Copies a photo of any format Android can decode (HEIC, WebP…) into the JPEG the engine reads,
 * upright and no larger than a model can make use of.
 */
public final class ImageImporter {

    private static final int MAX_SIDE = 1600;
    private static final int JPEG_QUALITY = 92;

    private final ContentResolver resolver;
    private final AttachmentStore store;

    public ImageImporter(ContentResolver resolver, AttachmentStore store) {
        this.resolver = resolver;
        this.store = store;
    }

    public Attachment importFrom(Uri source) throws MediaImportException {
        Attachment attachment = store.create(Attachment.Type.IMAGE);
        try (OutputStream output = new FileOutputStream(attachment.file())) {
            Bitmap photo = decode(source);
            if (!onWhite(photo).compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                throw new IOException("Cannot encode the photo");
            }
            return attachment;
        } catch (IOException | RuntimeException unreadable) {
            store.delete(attachment);
            throw new MediaImportException(MediaImportException.Reason.UNREADABLE, unreadable);
        }
    }

    /** ImageDecoder applies the EXIF rotation by itself. */
    private Bitmap decode(Uri source) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, source),
                (decoder, info, unused) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    float scale = Math.min(1f, (float) MAX_SIDE / Math.max(width, height));
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                            Math.max(1, Math.round(height * scale)));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
    }

    /** JPEG has no transparency and would turn it black, hiding black text of a screenshot. */
    private static Bitmap onWhite(Bitmap photo) {
        if (!photo.hasAlpha()) {
            return photo;
        }
        Bitmap opaque = Bitmap.createBitmap(photo.getWidth(), photo.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(opaque);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(photo, 0, 0, null);
        return opaque;
    }
}
