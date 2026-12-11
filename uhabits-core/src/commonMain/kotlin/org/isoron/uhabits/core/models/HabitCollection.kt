package org.isoron.uhabits.core.models

import org.isoron.platform.Synchronized

/**
 * A named list of habits ("Morning", "Work", ...). A habit belongs to exactly one collection
 * (see [Habit.listId]). Called collection in the code to keep it apart from [HabitList].
 */
class HabitCollection(
    var id: Long? = null,
    var name: String = "",
    var position: Int = 0
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HabitCollection) return false
        val id = this.id ?: return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "HabitCollection(id=$id, name=$name)"

    companion object {
        /** Id of the list that exists from the start and that holds all habits after the update. */
        const val DEFAULT_ID = 1L
    }
}

/** The collections of habits, in display order. */
open class HabitCollectionList {
    private val collections = mutableListOf<HabitCollection>()
    private var nextId = DEFAULT_NEXT_ID

    @Synchronized
    open fun getAll(): List<HabitCollection> = collections.sortedWith(compareBy({ it.position }, { it.id }))

    @Synchronized
    open fun getById(id: Long): HabitCollection? = collections.firstOrNull { it.id == id }

    /** Case-insensitive lookup, ignoring surrounding blanks. */
    @Synchronized
    open fun getByName(name: String): HabitCollection? {
        val wanted = name.trim()
        return collections.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
    }

    @Synchronized
    open fun add(collection: HabitCollection) {
        require(collection.id == null || collections.none { it.id == collection.id }) { "list already added" }
        collection.position = (collections.maxOfOrNull { it.position } ?: -1) + 1
        if (collection.id == null) collection.id = nextId
        nextId = maxOf(nextId, collection.id!!) + 1
        collections.add(collection)
    }

    /** Persists changes made to the name or position of [collection]. */
    @Synchronized
    open fun update(collection: HabitCollection) {
    }

    /** Removes [collection]. The caller decides beforehand what happens to its habits. */
    @Synchronized
    open fun remove(collection: HabitCollection) {
        require(collections.size > 1) { "the last list cannot be removed" }
        collections.remove(collection)
    }

    @Synchronized
    open fun removeAll() {
        collections.clear()
    }

    /** Returns the list called [name], creating it when it does not exist. Null for a blank name. */
    @Synchronized
    fun getOrCreate(name: String): HabitCollection? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        getByName(trimmed)?.let { return it }
        val created = HabitCollection(name = trimmed)
        add(created)
        return created
    }

    /** The list with [id], or the first list when it does not exist (any more). */
    @Synchronized
    fun getOrDefault(id: Long): HabitCollection? = getById(id) ?: getAll().firstOrNull()

    private companion object {
        const val DEFAULT_NEXT_ID = 1L
    }
}
