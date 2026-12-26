package de.sununtouch.smartsunrise.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
/** The database access. Everything outside of [AlarmRepository] works with the domain model instead of this. */
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY minuteOfDay, id")
    /** Emits the alarms again after every change, sorted by the time of day. */
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun findById(id: Long): AlarmEntity?

    @Insert
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    /** Touches only these columns, as the service must not overwrite a change made in the meantime. */
    @Query("UPDATE alarms SET lastRotationEffect = :effect, lastRotationEpochDay = :epochDay WHERE id = :id")
    suspend fun updateRotation(id: Long, effect: String, epochDay: Long)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Runs [block], whose writes with this access are stored all together, or not at all if it throws. */
    @Transaction
    suspend fun inTransaction(block: suspend () -> Unit) = block()
}
