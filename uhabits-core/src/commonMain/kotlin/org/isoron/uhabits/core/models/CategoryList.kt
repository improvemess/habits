package org.isoron.uhabits.core.models

import org.isoron.platform.Synchronized

/**
 * The list of all categories, ordered by position. This base implementation keeps everything in
 * memory; subclasses may persist the categories.
 */
open class CategoryList {
    private var other = OtherCategory()

    /** The built-in "Other" category (see #547). */
    @Synchronized
    open fun getOther(): OtherCategory = other.copy()

    /** Persists a new name or position of the "Other" category. */
    @Synchronized
    open fun updateOther(value: OtherCategory) {
        other = value.copy()
    }

    private val categories = ArrayList<Category>()
    private var nextId = 1L

    @Synchronized
    open fun getAll(): List<Category> = categories.sortedBy { it.position }

    @Synchronized
    open fun getById(id: Long): Category? = categories.firstOrNull { it.id == id }

    /** Case-insensitive lookup, ignoring surrounding blanks. */
    @Synchronized
    open fun getByName(name: String): Category? {
        val wanted = name.trim()
        return categories.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
    }

    /** Adds [category] at the end of the list and assigns its position (and its id, if it has none). */
    @Synchronized
    open fun add(category: Category) {
        require(category.id == null || categories.none { it.id == category.id }) { "category already added" }
        category.position = (categories.maxOfOrNull { it.position } ?: -1) + 1
        if (category.id == null) category.id = nextId
        nextId = maxOf(nextId, category.id!!) + 1
        categories.add(category)
    }

    /** Persists changes made to the name, position or collapsed state of [category]. */
    @Synchronized
    open fun update(category: Category) {
    }

    /** Removes [category]. The habits stay; they just lose this category. */
    @Synchronized
    open fun remove(category: Category) {
        categories.remove(category)
    }

    @Synchronized
    open fun removeAll() {
        categories.clear()
        other = OtherCategory()
    }

    /** Returns the category called [name], creating it when it does not exist. Null for a blank name. */
    @Synchronized
    fun getOrCreate(name: String): Category? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        getByName(trimmed)?.let { return it }
        val created = Category(name = trimmed)
        add(created)
        return created
    }
}
