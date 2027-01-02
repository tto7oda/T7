/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2023
 */

package com.radolyn.ayugram.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import com.radolyn.ayugram.database.entities.DeletedMessage;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.database.entities.DeletedMessageReaction;

import java.util.List;

@Dao
public interface DeletedMessageDao {
    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :messageId")
    DeletedMessageFull getMessage(long userId, long dialogId, int messageId);

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND topicId = :topicId AND :startId <= messageId AND messageId <= :endId ORDER BY messageId LIMIT :limit")
    List<DeletedMessageFull> getMessages(long userId, long dialogId, long topicId, int startId, int endId, int limit);

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND groupedId = :groupedId ORDER BY messageId")
    List<DeletedMessageFull> getMessagesGrouped(long userId, long dialogId, long groupedId);

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId ORDER BY entityCreateDate DESC LIMIT :limit")
    List<DeletedMessageFull> getRecentMessages(long userId, int limit);

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId ORDER BY entityCreateDate DESC, dialogId DESC, messageId DESC")
    List<DeletedMessageFull> getAllRecentMessages(long userId);

    @Transaction
    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId ORDER BY entityCreateDate DESC LIMIT :limit")
    List<DeletedMessageFull> getRecentMessagesForDialog(long userId, long dialogId, int limit);

    // Global deleted-message feed and sender filtering, ported from AyuGram 13.5.0.
    @Transaction
    @Query("""
            SELECT * FROM deletedmessage
            WHERE fakeId IN (
                SELECT fakeId FROM deletedmessage
                WHERE userId = :userId
                  AND (date < :beforeDate
                    OR (date = :beforeDate AND dialogId < :beforeDialogId)
                    OR (date = :beforeDate AND dialogId = :beforeDialogId AND abs(messageId) < abs(:beforeId)))
                  AND (:fromId = 0 OR fromId = :fromId)
                  AND (:query = '' OR text LIKE '%' || :query || '%' ESCAPE '\\\\')
                  AND ((text IS NOT NULL AND text != '')
                    OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0)
                    OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/'))
                ORDER BY date DESC, dialogId DESC, abs(messageId) DESC, fakeId DESC
                LIMIT :limit
            )
            ORDER BY date DESC, dialogId DESC, abs(messageId) DESC, fakeId DESC
            """)
    List<DeletedMessageFull> getMessagesForFeed(long userId, String query, long fromId, int beforeDate, long beforeDialogId, int beforeId, int limit);

    @Query("SELECT COUNT(*) FROM deletedmessage WHERE userId = :userId AND (:fromId = 0 OR fromId = :fromId) AND (:query = '' OR text LIKE '%' || :query || '%' ESCAPE '\\\\') AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/'))")
    int getDeletedCountForAllDialogs(long userId, String query, long fromId);

    // Most recently active senders first, with empty/attachment-less snapshots excluded.
    @Query("SELECT fromId FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND (:topicId = 0 OR topicId = :topicId) AND fromId != 0 AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/')) GROUP BY fromId ORDER BY MAX(date) DESC")
    List<Long> getSenders(long userId, long dialogId, long topicId);

    @Query("SELECT fromId FROM deletedmessage WHERE userId = :userId AND fromId != 0 AND ((text IS NOT NULL AND text != '') OR (documentSerialized IS NOT NULL AND length(documentSerialized) > 0) OR (mediaPath IS NOT NULL AND mediaPath != '' AND mediaPath != '/')) GROUP BY fromId ORDER BY MAX(date) DESC")
    List<Long> getSendersForAllDialogs(long userId);

    @Query("SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId")
    List<DeletedMessage> getAllForDialog(long userId, long dialogId);

    @Query("DELETE FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId")
    void deleteForDialog(long userId, long dialogId);

    @Query("SELECT * FROM deletedmessage WHERE userId = :userId")
    List<DeletedMessage> getAllForUser(long userId);

    @Query("DELETE FROM deletedmessage WHERE userId = :userId")
    void deleteAllForUser(long userId);

    @Insert
    long insert(DeletedMessage msg);

    @Insert
    void insertReaction(DeletedMessageReaction reaction);

    @Query("SELECT EXISTS(SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND topicId = :topicId AND messageId = :msgId)")
    boolean exists(long userId, long dialogId, long topicId, int msgId);

    @Query("SELECT EXISTS(SELECT * FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :msgId)")
    boolean existsForDialog(long userId, long dialogId, int msgId);

    @Query("DELETE FROM deletedmessage WHERE userId = :userId AND dialogId = :dialogId AND messageId = :msgId")
    void delete(long userId, long dialogId, int msgId);
}
