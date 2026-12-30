/*
 * T7 clean-room implementation of the public Telegram message-history interception.
 * No proprietary AyuGram protocol or binary dependency is used.
 */
package com.radolyn.ayugram.messages;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;

public final class AyuHistoryHook {
    private AyuHistoryHook() {
    }

    public static void captureDeletedMessage(int accountId, long dialogId, TLRPC.Message message) {
        if (message == null) return;
        if (!com.radolyn.ayugram.AyuConfig.saveDeletedMessageFor(accountId, dialogId)) return;
        long topicId = MessageObject.getTopicId(accountId, message, false);
        int now = (int) (System.currentTimeMillis() / 1000L);
        AyuSavePreferences preferences = new AyuSavePreferences(message, accountId, dialogId, topicId, message.id, now);
        AyuMessagesController.getInstance().onMessageDeleted(preferences);
    }

    public static void captureOneTimeMedia(int accountId, long dialogId, TLRPC.Message message) {
        if (message == null || message.media == null || message.media.ttl_seconds == 0) return;
        if (!com.radolyn.ayugram.AyuConfig.saveOneTimeMedia) return;
        long topicId = MessageObject.getTopicId(accountId, message, false);
        int now = (int) (System.currentTimeMillis() / 1000L);
        AyuSavePreferences preferences = new AyuSavePreferences(message, accountId, dialogId, topicId, message.id, now);
        AyuMessagesController.getInstance().onOneTimeMediaCaptured(preferences);
    }

    public static void captureEditedMessage(int accountId, long dialogId, int messageId) {
        if (!com.radolyn.ayugram.AyuConfig.saveEditedMessageFor(accountId, dialogId)) return;
        MessagesStorage.getInstance(accountId).saveAyuEditedMessageHistory(dialogId, messageId);
    }

    public static void persistEditedSnapshot(int accountId, long dialogId, TLRPC.Message oldMessage) {
        if (oldMessage == null) return;
        long topicId = MessageObject.getTopicId(accountId, oldMessage, false);
        int now = (int) (System.currentTimeMillis() / 1000L);
        AyuSavePreferences preferences = new AyuSavePreferences(oldMessage, accountId, dialogId, topicId, oldMessage.id, now);
        AyuMessagesController.getInstance().onMessageEditedForce(preferences);
    }
}
