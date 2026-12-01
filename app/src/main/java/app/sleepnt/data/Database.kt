package app.sleepnt.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hour: Int,
    val minute: Int,
    /** Bit n set = DayOfWeek with value n+1 (Mon=bit0 … Sun=bit6). */
    val daysMask: Int,
    val date: String?,
    val enabled: Boolean,
    val label: String,
    val skipDate: String?,
    /** [app.sleepnt.model.AlarmConfig] as JSON. */
    val configJson: String,
)

/** In-flight alarm firing; one row per alarm that is ringing / snoozed / waiting on a wake check. */
@Entity(tableName = "sessions")
data class SessionEntity(@PrimaryKey val alarmId: Long, val json: String)

@Entity(tableName = "wake_log")
data class WakeLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alarmId: Long,
    val label: String,
    val scheduledAt: Long,
    val firedAt: Long,
    val finishedAt: Long,
    val outcome: String,
    val snoozes: Int,
    val missedWakeChecks: Int,
)

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute, id")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms ORDER BY hour, minute, id")
    suspend fun getAll(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun get(id: Long): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(e: AlarmEntity): Long

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE alarms SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE alarms SET skipDate = :skipDate WHERE id = :id")
    suspend fun setSkipDate(id: Long, skipDate: String?)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions WHERE alarmId = :alarmId")
    suspend fun get(alarmId: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE alarmId = :alarmId")
    fun observe(alarmId: Long): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions")
    suspend fun getAll(): List<SessionEntity>

    @Query("SELECT * FROM sessions")
    fun observeAll(): Flow<List<SessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(e: SessionEntity)

    @Query("DELETE FROM sessions WHERE alarmId = :alarmId")
    suspend fun delete(alarmId: Long)
}

@Dao
interface WakeLogDao {
    @Insert
    suspend fun insert(e: WakeLogEntity)

    @Query("SELECT * FROM wake_log ORDER BY firedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<WakeLogEntity>>

    @Query("DELETE FROM wake_log")
    suspend fun clear()
}

@Database(entities = [AlarmEntity::class, SessionEntity::class, WakeLogEntity::class], version = 1, exportSchema = false)
abstract class SleepntDatabase : RoomDatabase() {
    abstract fun alarms(): AlarmDao
    abstract fun sessions(): SessionDao
    abstract fun wakeLog(): WakeLogDao

    companion object {
        fun create(context: Context): SleepntDatabase =
            Room.databaseBuilder(context.applicationContext, SleepntDatabase::class.java, "sleepnt.db").build()
    }
}
