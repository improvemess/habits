package org.isoron.uhabits.core.models.sqlite

import org.isoron.platform.Synchronized
import org.isoron.uhabits.core.database.CategoryRepository
import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.CategoryList

/** A [CategoryList] that is backed by SQLite. */
class SQLiteCategoryList(private val repository: CategoryRepository) : CategoryList() {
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
    override fun getAll(): List<Category> {
        load()
        return super.getAll()
    }

    @Synchronized
    override fun getById(id: Long): Category? {
        load()
        return super.getById(id)
    }

    @Synchronized
    override fun getByName(name: String): Category? {
        load()
        return super.getByName(name)
    }

    @Synchronized
    override fun add(category: Category) {
        load()
        // The base class assigns the position; the id comes from the database.
        category.id = null
        super.add(category)
        category.id = repository.insert(category)
    }

    @Synchronized
    override fun update(category: Category) {
        load()
        repository.update(category)
    }

    @Synchronized
    override fun remove(category: Category) {
        load()
        super.remove(category)
        repository.delete(category.id!!)
    }

    @Synchronized
    override fun removeAll() {
        super.removeAll()
        repository.execSQL("delete from habit_categories")
        repository.execSQL("delete from categories")
    }
}
