package de.sununtouch.smartsunrise.data

import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The templates of alarms, in the order they were saved. A template keeps everything of an alarm apart from its runs. */
class TemplateRepository(private val dao: AlarmDao) {
    val templates: Flow<List<Alarm>> = dao.observeAll().map { entities -> entities.map { it.toDomain() }.sortedBy { it.id } }

    suspend fun get(id: Long): Alarm? = dao.findById(id)?.toDomain()

    /** Stores [alarm] as a template, leaving behind what belongs to its runs, see [Alarm.duplicate]. */
    suspend fun add(alarm: Alarm): Long = dao.insert(alarm.duplicate(alarm.name).toEntity())

    /** Brings back a deleted template with its old ID, so that nothing else changes. */
    suspend fun restore(template: Alarm) {
        dao.insert(template.toEntity())
    }

    suspend fun delete(id: Long) = dao.deleteById(id)

    /** Deletes [old] and stores [added] as [add] does, all of it or nothing. Returns the IDs of [added]. */
    suspend fun replace(old: List<Alarm>, added: List<Alarm>): List<Long> {
        var ids = emptyList<Long>()
        dao.inTransaction {
            ids = added.map { add(it) }
            old.forEach { delete(it.id) }
        }
        return ids
    }

    /**
     * Stores those of [added] that are not here yet with the very same settings and name, all of them or none, so that
     * doing it twice leaves no copies. Returns how many these were.
     */
    suspend fun addMissing(added: List<Alarm>): Int {
        val known = templates.first().map { it.asStored() }.toSet()
        val missing = added.filter { it.asStored() !in known }
        replace(old = emptyList(), missing)
        return missing.size
    }

    /** What [add] would make of this alarm, without an ID. */
    private fun Alarm.asStored(): Alarm = duplicate(name).toEntity().toDomain()

    /** Takes a [replace] back: deletes [addedIds] and brings back [old] with their IDs. */
    suspend fun takeBack(old: List<Alarm>, addedIds: List<Long>) = dao.inTransaction {
        addedIds.forEach { delete(it) }
        old.forEach { restore(it) }
    }
}
