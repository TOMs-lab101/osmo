package ai.osmo.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

/**
 * Local persistence. Secrets are NEVER stored here: API keys stay in the
 * Keystore-backed credential store. This database holds conversations,
 * messages, task history and non-secret preferences only.
 */

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["id"],
        childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey val id: Long,
    val conversationId: String,
    val role: String,
    val text: String,
    val at: Long,
)

@Entity(tableName = "task_runs", indices = [Index("startedAt")])
data class TaskRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val requestText: String,
    val providerId: String?,
    val modelId: String?,
    val status: String, // RUNNING, COMPLETED, FAILED, CANCELLED, AWAITING_APPROVAL
    val detail: String?,
    val startedAt: Long,
    val finishedAt: Long?,
)

@Entity(tableName = "preferences")
data class PreferenceEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    suspend fun allConversations(): List<ConversationEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE conversationId = :conversationId")
    suspend fun messageCount(conversationId: String): Int

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    // IGNORE, never REPLACE: REPLACE deletes the row first, and the
    // messages FK cascade would wipe the whole conversation history.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertConversationIfAbsent(conversation: ConversationEntity)

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :conversationId")
    suspend fun touchConversation(conversationId: String, updatedAt: Long)

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY at ASC, id ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY at ASC, id ASC")
    suspend fun messages(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)
}

@Dao
interface TaskRunDao {
    @Insert
    suspend fun insert(run: TaskRunEntity): Long

    @Query("UPDATE task_runs SET status = :status, detail = :detail, finishedAt = :finishedAt WHERE id = :id AND status = 'RUNNING'")
    suspend fun finish(id: Long, status: String, detail: String?, finishedAt: Long?)

    @Query("SELECT * FROM task_runs ORDER BY startedAt DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int = 50): List<TaskRunEntity>

    @Query("SELECT * FROM task_runs ORDER BY startedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<TaskRunEntity>>
}

@Dao
interface PreferenceDao {
    @Query("SELECT value FROM preferences WHERE key = :key")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(preference: PreferenceEntity)
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        TaskRunEntity::class,
        PreferenceEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OsmoDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun taskRuns(): TaskRunDao
    abstract fun preferences(): PreferenceDao

    companion object {
        @Volatile private var instance: OsmoDatabase? = null

        fun get(context: Context): OsmoDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                OsmoDatabase::class.java,
                "osmo.db",
            )
                // No destructive fallback: future schema changes ship real
                // migrations with tests, or the app fails loudly in dev.
                .build()
                .also { instance = it }
        }
    }
}

/** Repository boundary: UI/runtime never touch DAOs directly. */
class HistoryRepository(private val db: OsmoDatabase) {

    fun observeConversations(): Flow<List<ConversationEntity>> = db.conversations().observeConversations()

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.conversations().observeMessages(conversationId)

    fun observeTaskRuns(): Flow<List<TaskRunEntity>> = db.taskRuns().observeRecent()

    suspend fun recordMessage(conversationId: String, message: Message) =
        db.withTransaction { recordMessageInTransaction(conversationId, message) }

    private suspend fun recordMessageInTransaction(conversationId: String, message: Message) {
        val now = message.at
        db.conversations().insertConversationIfAbsent(
            ConversationEntity(conversationId, "Chat", now, now),
        )
        db.conversations().touchConversation(conversationId, now)
        db.conversations().upsertMessage(
            MessageEntity(message.id, conversationId, message.role.name, message.text, message.at),
        )
    }

    suspend fun conversations(): List<ConversationEntity> = db.conversations().allConversations()

    suspend fun messageCount(conversationId: String): Int =
        db.conversations().messageCount(conversationId)

    suspend fun deleteConversation(conversationId: String) =
        db.conversations().deleteConversation(conversationId)

    suspend fun loadMessages(conversationId: String): List<Message> =
        db.conversations().messages(conversationId).map { entity ->
            Message(
                id = entity.id,
                role = runCatching { MessageRole.valueOf(entity.role) }.getOrDefault(MessageRole.SYSTEM),
                text = entity.text,
                at = entity.at,
            )
        }

    suspend fun startTask(requestText: String, providerId: String?, modelId: String?): Long =
        db.taskRuns().insert(
            TaskRunEntity(
                requestText = requestText,
                providerId = providerId,
                modelId = modelId,
                status = "RUNNING",
                detail = null,
                startedAt = System.currentTimeMillis(),
                finishedAt = null,
            ),
        )

    suspend fun finishTask(id: Long, status: String, detail: String? = null) {
        db.taskRuns().finish(id, status, detail, System.currentTimeMillis())
    }
}
