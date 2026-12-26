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
 * @property isReplaced Whether [alarm] is no longer stored, as a backup took its place while its run was on the way. The
 * run rings to its end, and nothing of it is planned after that.
 */
data class RingingAlarm(val alarm: Alarm?, val isUnreadable: Boolean, val isReplaced: Boolean = false)

/** @param isLossOpen Whether the alarms were lost and the user has not answered that yet, see [DatabaseLoss]. */
class AlarmRepository(private val dao: AlarmDao, private val isLossOpen: () -> Boolean = { false }) {

    /** The alarms deleted on purpose, which must not count as lost when their run ends after that. */
    private val deletedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /**
     * The alarms that [replace] took out, as they were. Their system alarms are taken back right after it, but one that went
     * off just before may still start its run, which then has to ring as if nothing had happened (smart-sunrise#174).
     */
    private val replacedAlarms = ConcurrentHashMap<Long, Alarm>()

    /** All alarms, sorted by time of day. Emits again on every change. */
    val alarms: Flow<List<Alarm>> =
        dao.observeAll().map { entities -> entities.map(AlarmEntity::toDomain) }

    /** Null if the alarm was deleted, which a run that is already due has to reckon with. */
    suspend fun get(id: Long): Alarm? = dao.findById(id)?.toDomain()

    /**
     * Like [get], for a run that has to go on whatever happens to the storage. Any failure counts, as a broken value in the
     * row silences an alarm just like a broken storage does (smart-sunrise#147). While a loss of all alarms is open, a
     * missing alarm counts as well, as its run was planned before the loss (smart-sunrise#151). An alarm that a backup has
     * just replaced is still found, see [RingingAlarm.isReplaced].
     */
    suspend fun readForRinging(id: Long): RingingAlarm = try {
        val stored = get(id)
        val replaced = if (stored == null) replacedAlarms[id] else null
        // Asked only after the read, which is what finds a damaged database.
        val isUnreadable = stored == null && replaced == null && id !in deletedIds && isLossOpen()
        RingingAlarm(stored ?: replaced, isUnreadable, isReplaced = replaced != null)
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

    /** Replaces all settings of the alarm with the same ID. A run of a replaced alarm finds its snooze again this way. */
    suspend fun update(alarm: Alarm) {
        dao.update(alarm.toEntity())
        replacedAlarms.computeIfPresent(alarm.id) { _, _ -> alarm }
    }

    /** Remembers what a rotating alarm showed, so that the next run continues from there. */
    suspend fun saveRotation(id: Long, effect: SunriseEffect, day: LocalDate) =
        dao.updateRotation(id, effect.name, day.toEpochDay())

    /** Only the data. Taking back its planned run is up to `AlarmController`. */
    suspend fun delete(id: Long) {
        dao.deleteById(id)
        deletedIds += id
    }

    /**
     * Deletes the alarms [old] and stores [added] as new ones, in one transaction: if anything fails, also in
     * [beforeCommit], all alarms stay as they were (smart-sunrise#173). Planning is up to `AlarmController`.
     *
     * @param beforeCommit Gets the IDs of [added] before anyone else can see the change. It must not take long, as writes
     * wait for it, and on some devices reads as well.
     */
    suspend fun replace(old: List<Alarm>, added: List<Alarm>, beforeCommit: suspend (ids: List<Long>) -> Unit) {
        // Before the commit, so that a run that looks right after it finds its alarm. Until then, the stored one counts.
        replacedAlarms += old.associateBy { it.id }
        var isStored = false
        try {
            dao.inTransaction {
                val ids = added.map { dao.insert(it.copy(id = 0).toEntity()) }
                old.forEach { dao.deleteById(it.id) }
                beforeCommit(ids)
            }
            isStored = true
        } finally {
            if (isStored) deletedIds += old.map { it.id } else forgetReplaced(old.map { it.id })
        }
    }

    /** The runs of the replaced alarms [ids] are over. */
    fun forgetReplaced(ids: Collection<Long>) {
        replacedAlarms.keys -= ids.toSet()
    }
}
