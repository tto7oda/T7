/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2023
 */

package com.radolyn.ayugram.utils;

import android.util.Pair;
import com.radolyn.ayugram.AyuConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.support.LongSparseIntArray;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

public class AyuGhostUtils {
    /**
     * Applies Ayu privacy policy to outgoing MTProto requests.
     * Returning null cancels the request in ConnectionsManager's existing pre-request path.
     */
    public static TLObject executePreRequestHook(int accountId, TLObject request) {
        if (request == null || org.telegram.messenger.ApplicationLoader.applicationContext == null) {
            return request;
        }

        if (isReadRequest(request) && !AyuState.getAllowReadPacket()) {
            Pair<Long, Integer> readTarget = getDialogIdAndMessageIdFromRequest(request);
            if (readTarget != null && AyuConfig.isChatExcludedFromRead(accountId, readTarget.first)) {
                return request;
            }
            return null;
        }

        // Typing indicators and upload progress are one user-facing privacy rule.
        if (request instanceof TLRPC.TL_messages_setTyping
                || request instanceof TLRPC.TL_messages_setEncryptedTyping) {
            if (request instanceof TLRPC.TL_messages_setTyping) {
                TLRPC.InputPeer peer = ((TLRPC.TL_messages_setTyping) request).peer;
                if (peer != null && AyuConfig.isChatExcludedFromTyping(getDialogId(peer))) {
                    return request;
                }
            }
            if (!AyuConfig.sendUploadProgress) {
                return null;
            }
        }

        // updateStatus(offline=false) announces online presence. offline=true is the
        // explicit offline signal and must remain allowed when online packets are hidden.
        if (request instanceof TL_account.updateStatus) {
            TL_account.updateStatus status = (TL_account.updateStatus) request;
            if (!AyuConfig.sendOnlinePackets && !status.offline) {
                return null;
            }
        }

        if (!AyuConfig.sendStoryReadPackets
                && (request instanceof TL_stories.TL_stories_readStories
                || request instanceof TL_stories.TL_stories_incrementStoryViews)) {
            return null;
        }

        return request;
    }

    private static boolean isReadRequest(TLObject request) {
        return request instanceof TLRPC.TL_messages_readHistory
                || request instanceof TLRPC.TL_messages_readMessageContents
                || request instanceof TLRPC.TL_messages_readDiscussion
                || request instanceof TLRPC.TL_channels_readHistory
                || request instanceof TLRPC.TL_channels_readMessageContents;
    }

    private static boolean isUploadAction(TLRPC.SendMessageAction action) {
        return action instanceof TLRPC.TL_sendMessageUploadPhotoAction
                || action instanceof TLRPC.TL_sendMessageUploadVideoAction
                || action instanceof TLRPC.TL_sendMessageUploadAudioAction
                || action instanceof TLRPC.TL_sendMessageUploadDocumentAction
                || action instanceof TLRPC.TL_sendMessageUploadRoundAction;
    }

    public static void markReadOnServer(int accountId, int messageId, TLRPC.InputPeer peer) {
        var connectionsManager = ConnectionsManager.getInstance(accountId);

        TLObject req;
        if (peer instanceof TLRPC.TL_inputPeerChannel) {
            TLRPC.TL_channels_readHistory request = new TLRPC.TL_channels_readHistory();
            request.channel = MessagesController.getInputChannel(peer);
            request.max_id = messageId;
            req = request;
        } else {
            TLRPC.TL_messages_readHistory request = new TLRPC.TL_messages_readHistory();
            request.peer = peer;
            request.max_id = messageId;
            req = request;
        }

        AyuState.setAllowReadPacket(true, 1);
        connectionsManager.sendRequest(req, (response, error) -> {
            if (error == null) {
                if (response instanceof TLRPC.TL_messages_affectedMessages) {
                    TLRPC.TL_messages_affectedMessages res = (TLRPC.TL_messages_affectedMessages) response;
                    MessagesController.getInstance(accountId).processNewDifferenceParams(-1, res.pts, -1, res.pts_count);
                }
            }
        });
    }

    public static void markReadLocally(Integer accountId, long dialogId, int untilId, int unread) {
        var controller = MessagesController.getInstance(accountId);
        var storage = MessagesStorage.getInstance(accountId);

        var markAsReadMessagesInbox = new LongSparseIntArray();
        var stillUnreadMessagesCount = new LongSparseIntArray();

        markAsReadMessagesInbox.put(dialogId, untilId);
        stillUnreadMessagesCount.put(dialogId, unread);

        controller.dialogs_read_inbox_max.put(dialogId, untilId);
        storage.updateDialogsWithReadMessages(markAsReadMessagesInbox, null, null, stillUnreadMessagesCount, true);
        storage.markMessagesAsRead(markAsReadMessagesInbox, null, null, true);
    }

    public static Long getDialogId(TLRPC.InputPeer peer) {
        long dialogId;
        if (peer.chat_id != 0) {
            dialogId = -peer.chat_id;
        } else if (peer.channel_id != 0) {
            dialogId = -peer.channel_id;
        } else {
            dialogId = peer.user_id;
        }

        return dialogId;
    }

    public static Long getDialogId(TLRPC.InputChannel peer) {
        return -peer.channel_id;
    }

    public static Pair<Long, Integer> getDialogIdAndMessageIdFromRequest(TLObject req) {
        if (req instanceof TLRPC.TL_messages_readHistory) {
            var readHistory = (TLRPC.TL_messages_readHistory) req;
            var peer = readHistory.peer;
            var maxId = readHistory.max_id;

            var dialogId = getDialogId(peer);

            return new Pair<>(dialogId, maxId);
        } else if (req instanceof TLRPC.TL_messages_readDiscussion) {
            var readDiscussion = (TLRPC.TL_messages_readDiscussion) req;
            var peer = readDiscussion.peer;
            var maxId = readDiscussion.read_max_id;

            var dialogId = getDialogId(peer);

            return new Pair<>(dialogId, maxId);
        } else if (req instanceof TLRPC.TL_channels_readHistory) {
            var readHistory = (TLRPC.TL_channels_readHistory) req;
            var peer = readHistory.channel;
            var maxId = readHistory.max_id;

            var dialogId = getDialogId(peer);

            return new Pair<>(dialogId, maxId);
        }

        // not implemented:
        // - TL_messages_readEncryptedHistory
        // - TL_messages_readMessageContents
        // - TL_channels_readMessageContents

        return null;
    }
}
