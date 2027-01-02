/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2023
 */

package com.radolyn.ayugram.messages;

import android.os.Environment;
import android.text.TextUtils;
import android.util.Log;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.dao.DeletedMessageDao;
import com.radolyn.ayugram.database.dao.EditedMessageDao;
import com.radolyn.ayugram.database.entities.DeletedMessage;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.database.entities.DeletedMessageReaction;
import com.radolyn.ayugram.database.entities.EditedMessage;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;

public class AyuMessagesController {
    public static final String attachmentsSubfolder = "Saved Attachments";
    public static final File attachmentsPath = new File(
            new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), AyuConstants.APP_NAME),
            attachmentsSubfolder
    );
    private static AyuMessagesController instance;
    private final EditedMessageDao editedMessageDao;
    private final DeletedMessageDao deletedMessageDao;

    private AyuMessagesController() {
        initializeAttachmentsFolder();

        editedMessageDao = AyuData.getEditedMessageDao();
        deletedMessageDao = AyuData.getDeletedMessageDao();
    }

    private static void initializeAttachmentsFolder() {
        if (!attachmentsPath.exists()) {
            attachmentsPath.mkdirs();
            try {
                new File(attachmentsPath, ".nomedia").createNewFile();
            } catch (IOException e) {
                // ignored, I hate java
            }
        }
    }

    public static AyuMessagesController getInstance() {
        if (instance == null) {
            instance = new AyuMessagesController();
        }
        return instance;
    }

    public void onMessageEdited(AyuSavePreferences prefs, TLRPC.Message newMessage) {
        try {
            onMessageEditedInner(prefs, newMessage, false);
        } catch (Exception e) {
            Log.e("AyuGram", "error onMessageEdited", e);
            FileLog.e("onMessageEdited", e);
        }
    }

    public void onMessageEditedForce(AyuSavePreferences prefs) {
        try {
            onMessageEditedInner(prefs, prefs.getMessage(), true);
        } catch (Exception e) {
            Log.e("AyuGram", "error onMessageEditedForce", e);
            FileLog.e("onMessageEditedForce", e);
        }
    }

    private void onMessageEditedInner(AyuSavePreferences prefs, TLRPC.Message newMessage, boolean force) {
        if (!AyuConfig.saveEditedMessageFor(prefs.getAccountId(), prefs.getDialogId())) {
            return;
        }

        var oldMessage = prefs.getMessage();

        boolean sameMedia = oldMessage.media == newMessage.media ||
                (oldMessage.media != null && newMessage.media != null && oldMessage.media.getClass() == newMessage.media.getClass());
        if (oldMessage.media instanceof TLRPC.TL_messageMediaPhoto && newMessage.media instanceof TLRPC.TL_messageMediaPhoto && oldMessage.media.photo != null && newMessage.media.photo != null) {
            sameMedia = oldMessage.media.photo.id == newMessage.media.photo.id;
        } else if (oldMessage.media instanceof TLRPC.TL_messageMediaDocument && newMessage.media instanceof TLRPC.TL_messageMediaDocument && oldMessage.media.document != null && newMessage.media.document != null) {
            sameMedia = oldMessage.media.document.id == newMessage.media.document.id;
        }

        if (force) {
            sameMedia = false;
        }

        if (sameMedia && TextUtils.equals(oldMessage.message, newMessage.message)) {
            return;
        }

        var revision = new EditedMessage();
        AyuMessageUtils.map(prefs, revision);
        AyuMessageUtils.mapMedia(prefs, revision, !sameMedia);

        var lastRevision = editedMessageDao.getLastRevision(prefs.getUserId(), prefs.getDialogId(), prefs.getMessageId());
        // The edit hook may be reached twice for the same Telegram update. Do not
        // store an identical snapshot twice; a later real edit with different
        // content or media remains a separate revision.
        if (lastRevision != null &&
                TextUtils.equals(revision.text, lastRevision.text) &&
                TextUtils.equals(revision.mimeType, lastRevision.mimeType) &&
                java.util.Arrays.equals(revision.textEntities, lastRevision.textEntities) &&
                java.util.Arrays.equals(revision.documentSerialized, lastRevision.documentSerialized) &&
                java.util.Arrays.equals(revision.thumbsSerialized, lastRevision.thumbsSerialized) &&
                java.util.Arrays.equals(revision.documentAttributesSerialized, lastRevision.documentAttributesSerialized)) {
            return;
        }

        if (!sameMedia && !TextUtils.isEmpty(revision.mediaPath)) {
            if (lastRevision != null && !TextUtils.equals(revision.mediaPath, lastRevision.mediaPath) && lastRevision.mediaPath != null && !lastRevision.mediaPath.contains(attachmentsSubfolder)) {
                // update previous revisions to reflect media change
                // like, there is no previous file, so replace it with one we copied before...
                editedMessageDao.updateAttachmentForRevisionsBetweenDates(prefs.getUserId(), prefs.getDialogId(), prefs.getMessageId(), lastRevision.mediaPath, revision.mediaPath);
            }
        }

        editedMessageDao.insert(revision);

        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter.getInstance(prefs.getAccountId()).postNotificationName(AyuConstants.MESSAGE_EDITED_NOTIFICATION, prefs.getDialogId(), prefs.getMessageId());
        });
    }

    public void onMessageDeleted(AyuSavePreferences prefs) {
        saveDeletedSnapshot(prefs, false);
    }

    public void onOneTimeMediaCaptured(AyuSavePreferences prefs) {
        saveDeletedSnapshot(prefs, true);
    }

    private void saveDeletedSnapshot(AyuSavePreferences prefs, boolean forceForOneTimeMedia) {
        if (prefs == null || prefs.getMessage() == null) {
            Log.w("AyuGram", "null msg ?");
            return;
        }
        try {
            onMessageDeletedInner(prefs, forceForOneTimeMedia);
        } catch (Exception e) {
            Log.e("AyuGram", "error saving deleted message", e);
            FileLog.e("saveDeletedSnapshot", e);
        }
    }

    private void onMessageDeletedInner(AyuSavePreferences prefs, boolean forceForOneTimeMedia) {
        if (!forceForOneTimeMedia && !AyuConfig.saveDeletedMessageFor(prefs.getAccountId(), prefs.getDialogId())) {
            return;
        }

        if (deletedMessageDao.existsForDialog(prefs.getUserId(), prefs.getDialogId(), prefs.getMessageId())) {
            return;
        }

        var deletedMessage = new DeletedMessage();
        deletedMessage.userId = prefs.getUserId();
        deletedMessage.dialogId = prefs.getDialogId();
        deletedMessage.messageId = prefs.getMessageId();
        deletedMessage.entityCreateDate = prefs.getRequestCatchTime();

        var msg = prefs.getMessage();

        Log.d("AyuGram", "saving message " + prefs.getMessageId() + " for " + prefs.getDialogId() + " with topic " + prefs.getTopicId());

        AyuMessageUtils.map(prefs, deletedMessage);
        AyuMessageUtils.mapMedia(prefs, deletedMessage, true);

        var fakeMsgId = deletedMessageDao.insert(deletedMessage);

        if (msg != null && msg.reactions != null && AyuConfig.saveReactions) {
            processDeletedReactions(fakeMsgId, msg.reactions);
        }
    }

    private void processDeletedReactions(long fakeMessageId, TLRPC.TL_messageReactions reactions) {
        for (var reaction : reactions.results) {
            if (reaction.reaction instanceof TLRPC.TL_reactionEmpty) {
                continue;
            }

            var deletedReaction = new DeletedMessageReaction();
            deletedReaction.deletedMessageId = fakeMessageId;
            deletedReaction.count = reaction.count;
            deletedReaction.selfSelected = reaction.chosen;

            if (reaction.reaction instanceof TLRPC.TL_reactionEmoji) {
                deletedReaction.emoticon = ((TLRPC.TL_reactionEmoji) reaction.reaction).emoticon;
            } else if (reaction.reaction instanceof TLRPC.TL_reactionCustomEmoji) {
                deletedReaction.documentId = ((TLRPC.TL_reactionCustomEmoji) reaction.reaction).document_id;
                deletedReaction.isCustom = true;
            } else {
                Log.e("AyuGram", "fake news emoji");
                continue;
            }

            deletedMessageDao.insertReaction(deletedReaction);
        }
    }

    public boolean hasAnyRevisions(long userId, long dialogId, int messageId) {
        return editedMessageDao.hasAnyRevisions(userId, dialogId, messageId);
    }

    public List<EditedMessage> getRevisions(long userId, long dialogId, int messageId) {
        return editedMessageDao.getAllRevisions(userId, dialogId, messageId);
    }

    public DeletedMessageFull getMessage(long userId, long dialogId, int messageId) {
        return deletedMessageDao.getMessage(userId, dialogId, messageId);
    }

    public boolean hasSavedDeletedMessage(int accountId, long userId, long dialogId, int messageId) {
        if (!AyuConfig.saveDeletedMessageFor(accountId, dialogId)) {
            return false;
        }
        return deletedMessageDao.getMessage(userId, dialogId, messageId) != null;
    }

    public List<DeletedMessageFull> getMessages(long userId, long dialogId, long topicId, int startId, int endId, int limit) {
        return deletedMessageDao.getMessages(userId, dialogId, topicId, startId, endId, limit);
    }

    public List<DeletedMessageFull> getMessagesGrouped(long userId, long dialogId, long groupedId) {
        return deletedMessageDao.getMessagesGrouped(userId, dialogId, groupedId);
    }

    public List<DeletedMessage> getAllDeletedMessagesForDialog(int accountId, long userId, long dialogId) {
        if (!AyuConfig.saveDeletedMessageFor(accountId, dialogId)) {
            return new ArrayList<>();
        }
        return deletedMessageDao.getAllForDialog(userId, dialogId);
    }

    public void delete(long userId, long dialogId, int messageId) {
        var msg = getMessage(userId, dialogId, messageId);
        if (msg == null) {
            return;
        }

        deletedMessageDao.delete(userId, dialogId, messageId);

        if (!TextUtils.isEmpty(msg.message.mediaPath) && isManagedAttachment(msg.message.mediaPath)) {
            var p = new File(msg.message.mediaPath);
            if (p.exists()) {
                try {
                    p.delete();
                } catch (Exception e) {
                    Log.e("AyuGram", "failed to delete file " + msg.message.mediaPath, e);
                }
            }
        }
    }


    public static final class HistoryEntry {
        public final TLRPC.Message message;
        public final int eventType;
        public final int eventDate;

        public HistoryEntry(TLRPC.Message message, int eventType, int eventDate) {
            this.message = message;
            this.eventType = eventType;
            this.eventDate = eventDate;
        }
    }

    /** Returns every saved deleted message, without mixing edited-message revisions. */
    public List<HistoryEntry> getRecentDeletedHistory(long userId, int accountId) {
        ArrayList<HistoryEntry> result = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (DeletedMessageFull full : deletedMessageDao.getAllRecentMessages(userId)) {
            if (full == null || full.message == null) continue;
            String key = full.message.dialogId + ":" + full.message.messageId;
            if (!seen.add(key)) continue;
            TLRPC.Message message = new TLRPC.TL_message();
            AyuMessageUtils.map(full.message, message, accountId);
            AyuMessageUtils.mapMedia(full.message, message);
            message.date = full.message.entityCreateDate;
            message.edit_hide = true;
            result.add(new HistoryEntry(message, 0, full.message.entityCreateDate));
        }
        result.sort((a, b) -> Integer.compare(b.eventDate, a.eventDate));
        return result;
    }

    public List<HistoryEntry> getRecentHistory(long userId, int accountId, int limit) {
        ArrayList<HistoryEntry> result = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (DeletedMessageFull full : deletedMessageDao.getRecentMessages(userId, limit)) {
            if (full == null || full.message == null) continue;
            String key = "deleted:" + full.message.dialogId + ":" + full.message.messageId;
            if (!seen.add(key)) continue;
            TLRPC.Message message = new TLRPC.TL_message();
            AyuMessageUtils.map(full.message, message, accountId);
            AyuMessageUtils.mapMedia(full.message, message);
            message.date = full.message.entityCreateDate;
            message.edit_hide = true;
            result.add(new HistoryEntry(message, 0, full.message.entityCreateDate));
        }
        for (EditedMessage revision : editedMessageDao.getRecentRevisions(userId, limit)) {
            if (revision == null) continue;
            String key = "edited:" + revision.fakeId;
            if (!seen.add(key)) continue;
            TLRPC.Message message = new TLRPC.TL_message();
            AyuMessageUtils.map(revision, message, accountId);
            AyuMessageUtils.mapMedia(revision, message);
            message.date = revision.entityCreateDate;
            message.edit_hide = true;
            result.add(new HistoryEntry(message, 1, revision.entityCreateDate));
        }
        result.sort((a, b) -> Integer.compare(b.eventDate, a.eventDate));
        if (result.size() > limit) return new ArrayList<>(result.subList(0, limit));
        return result;
    }

    public List<HistoryEntry> getRecentHistoryForDialog(long userId, int accountId, long dialogId, int limit) {
        ArrayList<HistoryEntry> result = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (DeletedMessageFull full : deletedMessageDao.getRecentMessagesForDialog(userId, dialogId, limit)) {
            if (full == null || full.message == null) continue;
            String key = "deleted:" + full.message.messageId;
            if (!seen.add(key)) continue;
            TLRPC.Message message = new TLRPC.TL_message();
            AyuMessageUtils.map(full.message, message, accountId);
            AyuMessageUtils.mapMedia(full.message, message);
            message.date = full.message.entityCreateDate;
            message.edit_hide = true;
            result.add(new HistoryEntry(message, 0, full.message.entityCreateDate));
        }
        for (EditedMessage revision : editedMessageDao.getRecentRevisionsForDialog(userId, dialogId, limit)) {
            if (revision == null) continue;
            String key = "edited:" + revision.fakeId;
            if (!seen.add(key)) continue;
            TLRPC.Message message = new TLRPC.TL_message();
            AyuMessageUtils.map(revision, message, accountId);
            AyuMessageUtils.mapMedia(revision, message);
            message.date = revision.entityCreateDate;
            message.edit_hide = true;
            result.add(new HistoryEntry(message, 1, revision.entityCreateDate));
        }
        result.sort((a, b) -> Integer.compare(b.eventDate, a.eventDate));
        if (result.size() > limit) return new ArrayList<>(result.subList(0, limit));
        return result;
    }

    /** Paged global feed of deleted messages, with optional text and sender filters. */
    public List<DeletedMessageFull> getDeletedMessagesForFeed(long userId, String query, long fromId, int beforeDate, long beforeDialogId, int beforeId, int limit) {
        return deletedMessageDao.getMessagesForFeed(userId, query == null ? "" : query, fromId, beforeDate, beforeDialogId, beforeId, limit);
    }

    public int getDeletedCountForAllDialogs(long userId, String query, long fromId) {
        return deletedMessageDao.getDeletedCountForAllDialogs(userId, query == null ? "" : query, fromId);
    }

    public List<Long> getDeletedSenders(long userId, long dialogId, long topicId) {
        return deletedMessageDao.getSenders(userId, dialogId, topicId);
    }

    public List<Long> getDeletedSendersForAllDialogs(long userId) {
        return deletedMessageDao.getSendersForAllDialogs(userId);
    }

    public boolean importLegacyHistory(int accountId, long dialogId, TLRPC.Message message, int eventType, int eventDate) {
        if (message == null) return true;
        try {
            long topicId = org.telegram.messenger.MessageObject.getTopicId(accountId, message, false);
            AyuSavePreferences prefs = new AyuSavePreferences(message, accountId, dialogId, topicId, message.id, eventDate);
            if (eventType == 0) {
                if (deletedMessageDao.exists(prefs.getUserId(), dialogId, topicId, message.id)) return true;
                DeletedMessage deleted = new DeletedMessage();
                AyuMessageUtils.map(prefs, deleted);
                AyuMessageUtils.mapMedia(prefs, deleted, true);
                deletedMessageDao.insert(deleted);
            } else {
                if (editedMessageDao.exists(prefs.getUserId(), dialogId, message.id, eventDate)) return true;
                EditedMessage edited = new EditedMessage();
                AyuMessageUtils.map(prefs, edited);
                AyuMessageUtils.mapMedia(prefs, edited, true);
                editedMessageDao.insert(edited);
            }
            return true;
        } catch (Exception e) {
            FileLog.e("T7 legacy history import failed", e);
            return false;
        }
    }

    private static boolean isManagedAttachment(String path) {
        try {
            String root = attachmentsPath.getCanonicalPath() + File.separator;
            return new File(path).getCanonicalPath().startsWith(root);
        } catch (Exception e) {
            return false;
        }
    }

    public void clearHistory(long userId, long dialogId) {
        HashSet<String> paths = new HashSet<>();
        for (DeletedMessage message : deletedMessageDao.getAllForDialog(userId, dialogId)) {
            if (!TextUtils.isEmpty(message.mediaPath) && isManagedAttachment(message.mediaPath)) paths.add(message.mediaPath);
            if (!TextUtils.isEmpty(message.hqThumbPath) && isManagedAttachment(message.hqThumbPath)) paths.add(message.hqThumbPath);
        }
        for (EditedMessage message : editedMessageDao.getAllForDialog(userId, dialogId)) {
            if (!TextUtils.isEmpty(message.mediaPath) && isManagedAttachment(message.mediaPath)) paths.add(message.mediaPath);
            if (!TextUtils.isEmpty(message.hqThumbPath) && isManagedAttachment(message.hqThumbPath)) paths.add(message.hqThumbPath);
        }
        deletedMessageDao.deleteForDialog(userId, dialogId);
        editedMessageDao.deleteForDialog(userId, dialogId);
        for (String path : paths) {
            try {
                File file = new File(path);
                if (file.isFile()) file.delete();
            } catch (Exception e) {
                Log.e("AyuGram", "failed to remove history attachment " + path, e);
            }
        }
    }

    public void clearHistory(long userId) {
        HashSet<String> paths = new HashSet<>();
        for (DeletedMessage message : deletedMessageDao.getAllForUser(userId)) {
            if (!TextUtils.isEmpty(message.mediaPath) && isManagedAttachment(message.mediaPath)) paths.add(message.mediaPath);
            if (!TextUtils.isEmpty(message.hqThumbPath) && isManagedAttachment(message.hqThumbPath)) paths.add(message.hqThumbPath);
        }
        for (EditedMessage message : editedMessageDao.getAllForUser(userId)) {
            if (!TextUtils.isEmpty(message.mediaPath) && isManagedAttachment(message.mediaPath)) paths.add(message.mediaPath);
            if (!TextUtils.isEmpty(message.hqThumbPath) && isManagedAttachment(message.hqThumbPath)) paths.add(message.hqThumbPath);
        }
        deletedMessageDao.deleteAllForUser(userId);
        editedMessageDao.deleteAllForUser(userId);
        for (String path : paths) {
            try {
                File file = new File(path);
                if (file.isFile()) file.delete();
            } catch (Exception e) {
                Log.e("AyuGram", "failed to remove history attachment " + path, e);
            }
        }
    }

    public void clean() {
        AyuData.clean();
        AyuData.create();

        // force to recreate a database to avoid crash
        instance = null;
    }
}
