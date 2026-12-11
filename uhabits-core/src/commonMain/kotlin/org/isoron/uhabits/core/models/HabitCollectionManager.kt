package org.isoron.uhabits.core.models

/** Creates, renames and deletes the named lists of habits (see #290). */
class HabitCollectionManager(private val habitList: HabitList) {
    val lists: List<HabitCollection> get() = habitList.collections.getAll()

    /** Creates a list called [name], or returns the existing one with that name. Null for a blank name. */
    fun create(name: String): HabitCollection? = habitList.collections.getOrCreate(name)

    /** Renames [collection]. Blank names and names of other lists are rejected; returns whether it worked. */
    fun rename(collection: HabitCollection, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val other = habitList.collections.getByName(trimmed)
        if (other != null && other != collection) return false
        collection.name = trimmed
        habitList.collections.update(collection)
        return true
    }

    /**
     * Deletes [collection]. Its habits move to [moveTo], or are deleted when [moveTo] is null.
     * The last remaining list cannot be deleted; returns whether the list was deleted.
     */
    fun delete(collection: HabitCollection, moveTo: HabitCollection?): Boolean {
        if (lists.size <= 1 || moveTo == collection) return false
        val habits = habitList.filter { it.listId == collection.id }
        if (moveTo != null) {
            for (h in habits) h.listId = moveTo.id!!
            habitList.update(habits)
        } else {
            for (h in habits) habitList.remove(h)
        }
        habitList.collections.remove(collection)
        return true
    }
}
