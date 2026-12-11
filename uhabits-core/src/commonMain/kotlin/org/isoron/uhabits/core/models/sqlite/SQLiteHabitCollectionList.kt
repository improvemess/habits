package org.isoron.uhabits.core.models.sqlite

import org.isoron.platform.Synchronized
import org.isoron.uhabits.core.database.HabitCollectionRepository
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitCollectionList

/** A [HabitCollectionList] that is backed by SQLite. */
class SQLiteHabitCollectionList(private val repository: HabitCollectionRepository) : HabitCollectionList() {
    private var loaded = false

    private fun load() {
        if (loaded) return
        loaded = true
        super.removeAll()
        for (c in repository.findAll()) super.add(c)
    }

    @Synchronized
    fun reload() {
        loaded = false
    }

    @Synchronized
    override fun getAll(): List<HabitCollection> {
        load()
        return super.getAll()
    }

    @Synchronized
    override fun getById(id: Long): HabitCollection? {
        load()
        return super.getById(id)
    }

    @Synchronized
    override fun getByName(name: String): HabitCollection? {
        load()
        return super.getByName(name)
    }

    @Synchronized
    override fun add(collection: HabitCollection) {
        load()
        collection.id = null
        super.add(collection)
        collection.id = repository.insert(collection)
    }

    @Synchronized
    override fun update(collection: HabitCollection) {
        load()
        repository.update(collection)
    }

    @Synchronized
    override fun remove(collection: HabitCollection) {
        load()
        super.remove(collection)
        repository.delete(collection.id!!)
    }

    @Synchronized
    override fun removeAll() {
        super.removeAll()
        repository.execSQL("delete from habit_lists")
    }
}
