/*
 * T7 clean-room replacement for the proprietary AyuMessageUtils mapping contract.
 * Uses public Telegram TL objects and the Room entities already present in T7.
 */
package com.radolyn.ayugram.messages;

import android.text.TextUtils;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.AyuUtils;
import com.radolyn.ayugram.database.entities.AyuMessageBase;
import com.radolyn.ayugram.database.entities.DeletedMessage;
import com.radolyn.ayugram.database.entities.EditedMessage;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;

public final class AyuMessageUtils {
    private static final int VECTOR_MAGIC = 0x1cb5c415;

    private AyuMessageUtils() {
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.map(AyuSavePreferences, EditedMessage).
    public static void map(AyuSavePreferences prefs, EditedMessage target) {
        mapBase(prefs, target);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.map(AyuSavePreferences, DeletedMessage).
    public static void map(AyuSavePreferences prefs, DeletedMessage target) {
        mapBase(prefs, target);
    }

    private static void mapBase(AyuSavePreferences prefs, AyuMessageBase target) {
        TLRPC.Message message = prefs.getMessage();
        if (message == null) return;

        target.userId = prefs.getUserId();
        target.dialogId = prefs.getDialogId();
        target.groupedId = message.grouped_id;
        target.peerId = peerId(message.peer_id);
        target.fromId = peerId(message.from_id);
        target.topicId = prefs.getTopicId();
        target.messageId = prefs.getMessageId();
        target.date = message.date;
        target.flags = message.flags;
        target.editDate = message.edit_date;
        target.views = message.views;

        if (message.fwd_from != null) {
            target.fwdFlags = message.fwd_from.flags;
            target.fwdFromId = peerId(message.fwd_from.from_id);
            target.fwdName = message.fwd_from.from_name;
            target.fwdDate = message.fwd_from.date;
            target.fwdPostAuthor = message.fwd_from.post_author;
        }
        if (message.reply_to != null) {
            target.replyFlags = message.reply_to.flags;
            target.replyMessageId = message.reply_to.reply_to_msg_id;
            target.replyPeerId = peerId(message.reply_to.reply_to_peer_id);
            target.replyTopId = message.reply_to.reply_to_top_id;
            target.replyForumTopic = message.reply_to.forum_topic;
        }

        target.entityCreateDate = prefs.getRequestCatchTime();
        target.text = message.message;
        target.textEntities = serializeEntities(message.entities);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.map(EditedMessage, TLRPC.Message, int).
    public static void map(EditedMessage source, TLRPC.Message target, int accountId) {
        mapBase(source, target, accountId);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.map(DeletedMessage, TLRPC.Message, int).
    public static void map(DeletedMessage source, TLRPC.Message target, int accountId) {
        mapBase(source, target, accountId);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.map(AyuMessageBase, TLRPC.Message, int).
    public static void map(AyuMessageBase source, TLRPC.Message target, int accountId) {
        mapBase(source, target, accountId);
    }

    private static void mapBase(AyuMessageBase source, TLRPC.Message target, int accountId) {
        target.id = source.messageId;
        target.dialog_id = source.dialogId;
        target.grouped_id = source.groupedId;
        target.peer_id = peerFromId(accountId, source.peerId != 0 ? source.peerId : source.dialogId);
        target.from_id = peerFromId(accountId, source.fromId);
        target.date = source.date;
        target.flags = source.flags;
        target.edit_date = source.editDate;
        target.views = source.views;
        target.message = source.text == null ? "" : source.text;
        target.out = (source.flags & 2) != 0;
        target.unread = (source.flags & 1) != 0;
        target.entities = deserializeEntities(source.textEntities);

        if (source.fwdFlags != 0 || source.fwdFromId != 0 || !TextUtils.isEmpty(source.fwdName)) {
            TLRPC.TL_messageFwdHeader header = new TLRPC.TL_messageFwdHeader();
            // Only fields represented by AyuMessageBase are restored. Unsupported
            // forward-header flag bits are dropped rather than creating invalid TL.
            header.flags = source.fwdFlags & (1 | 8 | 32);
            header.from_id = peerFromId(accountId, source.fwdFromId);
            if (header.from_id == null) header.flags &= ~1;
            header.from_name = source.fwdName;
            if (TextUtils.isEmpty(header.from_name)) header.flags &= ~32;
            header.date = source.fwdDate;
            header.post_author = source.fwdPostAuthor;
            if (TextUtils.isEmpty(header.post_author)) header.flags &= ~8;
            target.fwd_from = header;
        }

        if (source.replyMessageId != 0 || source.replyPeerId != 0 || source.replyTopId != 0 || source.replyForumTopic) {
            TLRPC.TL_messageReplyHeader header = new TLRPC.TL_messageReplyHeader();
            // Quote text/entities, reply media and newer protocol fields are not
            // represented in AyuMessageBase, so they are not fabricated here.
            header.flags = source.replyFlags & (1 | 2 | 8 | 16);
            header.reply_to_msg_id = source.replyMessageId;
            header.reply_to_peer_id = peerFromId(accountId, source.replyPeerId);
            header.reply_to_top_id = source.replyTopId;
            header.forum_topic = source.replyForumTopic;
            if (header.reply_to_msg_id == 0) header.flags &= ~16;
            if (header.reply_to_peer_id == null) header.flags &= ~1;
            if (header.reply_to_top_id == 0) header.flags &= ~2;
            if (!header.forum_topic) header.flags &= ~8;
            target.reply_to = header;
        }
        target.attachPath = source.mediaPath;
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.mapMedia(AyuSavePreferences, AyuMessageBase, boolean).
    public static void mapMedia(AyuSavePreferences prefs, AyuMessageBase target, boolean preserveMedia) {
        TLRPC.Message message = prefs.getMessage();
        if (message == null || message.media == null) {
            target.documentType = AyuConstants.DOCUMENT_TYPE_NONE;
            return;
        }

        target.documentSerialized = serializeMedia(message.media);
        target.mimeType = message.media.document == null ? null : message.media.document.mime_type;
        if (message.media instanceof TLRPC.TL_messageMediaPhoto) {
            target.documentType = AyuConstants.DOCUMENT_TYPE_PHOTO;
        } else if (message.media instanceof TLRPC.TL_messageMediaDocument) {
            target.documentType = isSticker(message.media.document)
                    ? AyuConstants.DOCUMENT_TYPE_STICKER
                    : AyuConstants.DOCUMENT_TYPE_FILE;
        } else {
            target.documentType = AyuConstants.DOCUMENT_TYPE_NONE;
        }

        if (message.media.photo != null) {
            target.thumbsSerialized = serializePhotoSizes(message.media.photo.sizes);
        } else if (message.media.document != null) {
            target.thumbsSerialized = serializePhotoSizes(message.media.document.thumbs);
            target.documentAttributesSerialized = serializeDocumentAttributes(message.media.document.attributes);
        }

        target.mediaPath = resolveMediaPath(prefs.getAccountId(), message, preserveMedia);
        target.hqThumbPath = resolveThumbPath(prefs.getAccountId(), message, preserveMedia);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.mapMedia(EditedMessage, TLRPC.Message).
    public static void mapMedia(EditedMessage source, TLRPC.Message target) {
        mapMedia((AyuMessageBase) source, target);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.mapMedia(DeletedMessage, TLRPC.Message).
    public static void mapMedia(DeletedMessage source, TLRPC.Message target) {
        mapMedia((AyuMessageBase) source, target);
    }

    // T7 clean-room replacement for proprietary AyuMessageUtils.mapMedia(AyuMessageBase, TLRPC.Message).
    public static void mapMedia(AyuMessageBase source, TLRPC.Message target) {
        if (source.documentSerialized != null && source.documentSerialized.length > 0) {
            SerializedData data = null;
            try {
                data = new SerializedData(source.documentSerialized);
                target.media = TLRPC.MessageMedia.TLdeserialize(data, data.readInt32(false), false);
            } catch (Exception e) {
                FileLog.e("T7 clean-room media restore failed", e);
            } finally {
                if (data != null) data.cleanup();
            }
        }
        target.attachPath = source.mediaPath;
    }

    private static long peerId(TLRPC.Peer peer) {
        return peer == null ? 0 : DialogObject.getPeerDialogId(peer);
    }

    private static TLRPC.Peer peerFromId(int accountId, long peerId) {
        return peerId == 0 ? null : MessagesController.getInstance(accountId).getPeer(peerId);
    }

    private static boolean isSticker(TLRPC.Document document) {
        if (document == null || document.attributes == null) return false;
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeSticker) return true;
        }
        return false;
    }

    private static byte[] serializeMedia(TLRPC.MessageMedia media) {
        if (media == null) return null;
        SerializedData data = new SerializedData();
        try {
            media.serializeToStream(data);
            return data.toByteArray();
        } catch (Exception e) {
            FileLog.e("T7 clean-room media serialization failed", e);
            return null;
        } finally {
            data.cleanup();
        }
    }

    private static byte[] serializeEntities(ArrayList<TLRPC.MessageEntity> entities) {
        if (entities == null || entities.isEmpty()) return null;
        SerializedData data = new SerializedData();
        try {
            data.writeInt32(VECTOR_MAGIC);
            data.writeInt32(entities.size());
            for (TLRPC.MessageEntity entity : entities) entity.serializeToStream(data);
            return data.toByteArray();
        } catch (Exception e) {
            FileLog.e("T7 clean-room entity serialization failed", e);
            return null;
        } finally {
            data.cleanup();
        }
    }

    private static ArrayList<TLRPC.MessageEntity> deserializeEntities(byte[] bytes) {
        ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        if (bytes == null || bytes.length == 0) return result;
        SerializedData data = null;
        try {
            data = new SerializedData(bytes);
            if (data.readInt32(false) != VECTOR_MAGIC) return result;
            int count = data.readInt32(false);
            if (count < 0 || count > 10000) return result;
            for (int i = 0; i < count; i++) {
                TLRPC.MessageEntity entity = TLRPC.MessageEntity.TLdeserialize(data, data.readInt32(false), false);
                if (entity != null) result.add(entity);
            }
        } catch (Exception e) {
            FileLog.e("T7 clean-room entity restore failed", e);
        } finally {
            if (data != null) data.cleanup();
        }
        return result;
    }

    private static byte[] serializePhotoSizes(ArrayList<TLRPC.PhotoSize> sizes) {
        if (sizes == null || sizes.isEmpty()) return null;
        SerializedData data = new SerializedData();
        try {
            data.writeInt32(VECTOR_MAGIC);
            data.writeInt32(sizes.size());
            for (TLRPC.PhotoSize size : sizes) size.serializeToStream(data);
            return data.toByteArray();
        } catch (Exception e) {
            FileLog.e("T7 clean-room thumbnail serialization failed", e);
            return null;
        } finally {
            data.cleanup();
        }
    }

    private static byte[] serializeDocumentAttributes(ArrayList<TLRPC.DocumentAttribute> attributes) {
        if (attributes == null || attributes.isEmpty()) return null;
        SerializedData data = new SerializedData();
        try {
            data.writeInt32(VECTOR_MAGIC);
            data.writeInt32(attributes.size());
            for (TLRPC.DocumentAttribute attribute : attributes) attribute.serializeToStream(data);
            return data.toByteArray();
        } catch (Exception e) {
            FileLog.e("T7 clean-room attribute serialization failed", e);
            return null;
        } finally {
            data.cleanup();
        }
    }

    private static String resolveMediaPath(int accountId, TLRPC.Message message, boolean preserve) {
        File source = FileLoader.getInstance(accountId).getPathToMessage(message, false);
        if ((source == null || !source.exists()) && !TextUtils.isEmpty(message.attachPath)) {
            source = new File(message.attachPath);
        }
        if (source == null || !source.isFile()) return null;
        if (!preserve || (!AyuConfig.saveMedia && (message.media == null || message.media.ttl_seconds == 0)) || isInsideAttachments(source)) return source.getAbsolutePath();

        File directory = AyuMessagesController.attachmentsPath;
        if (!directory.exists() && !directory.mkdirs()) return null;
        String filename;
        try {
            filename = AyuUtils.getFilename(message, source);
        } catch (Exception e) {
            filename = "message_" + message.id + "_" + System.currentTimeMillis();
        }
        File destination = createUniqueAttachmentFile(directory, message.id, filename);
        return copyFile(source, destination) ? destination.getAbsolutePath() : null;
    }

    private static String resolveThumbPath(int accountId, TLRPC.Message message, boolean preserve) {
        ArrayList<TLRPC.PhotoSize> sizes = null;
        if (message.media != null && message.media.photo != null) {
            sizes = message.media.photo.sizes;
        } else if (message.media != null && message.media.document != null) {
            sizes = message.media.document.thumbs;
        }
        if (sizes == null || sizes.isEmpty()) return null;

        TLRPC.PhotoSize best = null;
        long bestArea = -1;
        for (TLRPC.PhotoSize size : sizes) {
            if (size == null) continue;
            long area = (long) size.w * (long) size.h;
            if (area > bestArea) {
                best = size;
                bestArea = area;
            }
        }
        if (best == null) return null;

        File source = FileLoader.getInstance(accountId).getPathToAttach(best, false);
        if (source == null || !source.isFile()) return null;
        if (!preserve || (!AyuConfig.saveMedia && (message.media == null || message.media.ttl_seconds == 0)) || isInsideAttachments(source)) return source.getAbsolutePath();

        File directory = AyuMessagesController.attachmentsPath;
        if (!directory.exists() && !directory.mkdirs()) return null;
        File destination = createUniqueAttachmentFile(directory, message.id, "thumb.jpg");
        return copyFile(source, destination) ? destination.getAbsolutePath() : null;
    }

    /**
     * Give every preserved history attachment its own immutable file. Telegram
     * documents often reuse the same original filename (for example photo.jpg),
     * so writing directly to that name can silently overwrite an older revision.
     */
    private static File createUniqueAttachmentFile(File directory, int messageId, String filename) {
        String safeName = new File(filename == null ? "attachment" : filename).getName();
        if (TextUtils.isEmpty(safeName) || ".".equals(safeName) || "..".equals(safeName)) {
            safeName = "attachment";
        }
        String prefix = messageId + "_" + System.currentTimeMillis() + "_"
                + java.util.UUID.randomUUID().toString().substring(0, 8) + "_";
        return new File(directory, prefix + safeName);
    }

    private static boolean isInsideAttachments(File file) {
        try {
            String root = AyuMessagesController.attachmentsPath.getCanonicalPath() + File.separator;
            return file.getCanonicalPath().startsWith(root);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean copyFile(File source, File destination) {
        if (source.equals(destination)) return true;
        FileInputStream input = null;
        FileOutputStream output = null;
        try {
            File parent = destination.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) return false;
            input = new FileInputStream(source);
            output = new FileOutputStream(destination, false);
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            output.flush();
            return true;
        } catch (Exception e) {
            FileLog.e("T7 clean-room attachment copy failed", e);
            if (destination.exists()) destination.delete();
            return false;
        } finally {
            try { if (input != null) input.close(); } catch (Exception ignored) { }
            try { if (output != null) output.close(); } catch (Exception ignored) { }
        }
    }
}
