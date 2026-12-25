package de.sununtouch.smartsunrise.data

import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.SunriseEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * What a run finds when it looks up its alarm.
 *
 * @property alarm The stored alarm, or null if it was deleted or cannot be read.
 * @property isUnreadable Whether reading failed, so that nobody knows whether the alarm still exists, or whether
 * it went away with a damaged database. Its run has to ring.
 */
data class RingingAlarm(val alarm: Alarm?, val isUnreadable: Boolean)

/** @param isLossOpen Whether the alarms were lost and the user has not answered that yet, see [AlarmLoss]. */
class AlarmRepository(private val dao: AlarmDao, private val isLossOpen: () -> Boolean = { false }) {

    /** The alarms deleted on purpose, which must not count as lost when their run ends after that. */
    private val deletedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** All alarms, sorted by time of day. Emits again on every change. */
    val alarms: Flow<List<Alarm>> =
        dao.observeAll().map { entities -> entities.map(AlarmEntity::toDomain) }

    /** Null if the alarm was deleted, which a run that is already due has to reckon with. */
    suspend fun get(id: Long): Alarm? = dao.findById(id)?.toDomain()

    /**
     * Like [get], for a run that has to go on whatever happens to the storage. Any failure counts, as a broken value in the
     * row silences an alarm just like a broken storage does (smart-sunrise#147). While a loss of all alarms is open, a
     * missing alarm counts as well, as its run was planned before the loss (smart-sunrise#151).
     */
    suspend fun readForRinging(id: Long): RingingAlarm = try {
        val alarm = get(id)
        // Asked only after the read, which is what finds a damaged database.
        RingingAlarm(alarm, isUnreadable = alarm == null && id !in deletedIds && isLossOpen())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.e("AlarmRepository", "Alarm $id could not be read for its run", e)
        RingingAlarm(null, isUnreadable = true)
    }

    /** Stores a new alarm and returns its assigned ID. The ID of [alarm] is ignored. */
    suspend fun add(alarm: Alarm): Long = dao.insert(alarm.copy(id = 0).toEntity())

    /** Stores a deleted alarm again under its own ID, for undoing a remote deletion, and returns that ID. */
    suspend fun restore(alarm: Alarm): Long = dao.insert(alarm.toEntity())

    /** Replaces all settings of the alarm with the same ID. */
    suspend fun update(alarm: Alarm) = dao.update(alarm.toEntity())

    /** Remembers what a rotating alarm showed, so that the next run continues from there. */
    suspend fun saveRotation(id: Long, effect: SunriseEffect, day: LocalDate) =
        dao.updateRotation(id, effect.name, day.toEpochDay())

    /** Only the data. Taking back its planned run is up to `AlarmController`. */
    suspend fun delete(id: Long) {
        dao.deleteById(id)
        deletedIds += id
    }
}
