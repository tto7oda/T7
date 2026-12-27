/*
 * T7 clean-room filename helper for locally preserved message attachments.
 * This intentionally contains only the public Telegram file-name mapping needed by Spy.
 */
package com.radolyn.ayugram;

import android.text.TextUtils;
import org.telegram.messenger.FileLoader;
import org.telegram.tgnet.TLRPC;
import java.io.File;

public final class AyuUtils {
    private AyuUtils() { }

    public static String getFilename(TLRPC.Message message, File source) {
        String original = null;
        if (message != null && message.media != null && message.media.document != null) {
            original = FileLoader.getDocumentFileName(message.media.document);
        }
        if (TextUtils.isEmpty(original) && message != null) {
            original = FileLoader.getMessageFileName(message);
        }
        if (TextUtils.isEmpty(original) && source != null) {
            original = source.getName();
        }
        if (TextUtils.isEmpty(original)) original = "attachment";
        String safe = original.replace('/', '_').replace('\\', '_');
        return "dialog_" + (message == null ? 0 : message.dialog_id)
                + "_message_" + (message == null ? 0 : message.id)
                + "_" + safe;
    }
}
