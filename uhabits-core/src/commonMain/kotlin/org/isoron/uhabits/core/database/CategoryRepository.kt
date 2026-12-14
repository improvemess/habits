package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.queryLong
import org.isoron.platform.io.run
import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.StreakDisplay

class CategoryRepository(private val db: Database) {
    private val findAllStmt by lazy {
        db.prepareStatement("SELECT id, name, position, collapsed, show_streak FROM categories ORDER BY position, id")
    }

    private val insertStmt by lazy {
        db.prepareStatement("INSERT INTO categories(name, position, collapsed, show_streak) VALUES (?, ?, ?, ?)")
    }

    private val updateStmt by lazy {
        db.prepareStatement("UPDATE categories SET name=?, position=?, collapsed=?, show_streak=? WHERE id=?")
    }

    private val deleteStmt by lazy {
        db.prepareStatement("DELETE FROM categories WHERE id = ?")
    }

    private val findLinksStmt by lazy {
        db.prepareStatement("SELECT habit, category FROM habit_categories ORDER BY habit, position")
    }

    private val insertLinkStmt by lazy {
        db.prepareStatement("INSERT OR IGNORE INTO habit_categories(habit, category, position) VALUES (?, ?, ?)")
    }

    private val deleteLinksByHabitStmt by lazy {
        db.prepareStatement("DELETE FROM habit_categories WHERE habit = ?")
    }

    private val deleteLinksByCategoryStmt by lazy {
        db.prepareStatement("DELETE FROM habit_categories WHERE category = ?")
    }

    fun findAll(): List<Category> {
        findAllStmt.reset()
        val results = mutableListOf<Category>()
        while (findAllStmt.step() == StepResult.ROW) {
            results.add(
                Category(
                    id = findAllStmt.getLong(0),
                    name = findAllStmt.getText(1),
                    position = findAllStmt.getInt(2),
                    collapsed = findAllStmt.getInt(3) != 0,
                    streakDisplay = StreakDisplay.fromId(findAllStmt.getInt(4))
                )
            )
        }
        return results
    }

    fun insert(category: Category): Long {
        insertStmt.reset()
        insertStmt.bindText(1, category.name)
        insertStmt.bindInt(2, category.position)
        insertStmt.bindInt(3, if (category.collapsed) 1 else 0)
        insertStmt.bindInt(4, category.streakDisplay.id)
        insertStmt.step()
        return db.queryLong("SELECT last_insert_rowid()")
    }

    fun update(category: Category) {
        updateStmt.reset()
        updateStmt.bindText(1, category.name)
        updateStmt.bindInt(2, category.position)
        updateStmt.bindInt(3, if (category.collapsed) 1 else 0)
        updateStmt.bindInt(4, category.streakDisplay.id)
        updateStmt.bindLong(5, category.id!!)
        updateStmt.step()
    }

    fun delete(id: Long) {
        deleteLinksByCategoryStmt.reset()
        deleteLinksByCategoryStmt.bindLong(1, id)
        deleteLinksByCategoryStmt.step()
        deleteStmt.reset()
        deleteStmt.bindLong(1, id)
        deleteStmt.step()
    }

    /** Returns, per habit id, the ids of its categories in the order the habit lists them. */
    fun findLinks(): Map<Long, List<Long>> {
        findLinksStmt.reset()
        val result = LinkedHashMap<Long, MutableList<Long>>()
        while (findLinksStmt.step() == StepResult.ROW) {
            result.getOrPut(findLinksStmt.getLong(0)) { mutableListOf() }.add(findLinksStmt.getLong(1))
        }
        return result
    }

    /** Replaces the categories of a habit by [categoryIds], keeping their order. */
    fun setLinks(habitId: Long, categoryIds: List<Long>) {
        deleteLinksByHabit(habitId)
        for ((position, categoryId) in categoryIds.withIndex()) {
            insertLinkStmt.reset()
            insertLinkStmt.bindLong(1, habitId)
            insertLinkStmt.bindLong(2, categoryId)
            insertLinkStmt.bindInt(3, position)
            insertLinkStmt.step()
        }
    }

    fun deleteLinksByHabit(habitId: Long) {
        deleteLinksByHabitStmt.reset()
        deleteLinksByHabitStmt.bindLong(1, habitId)
        deleteLinksByHabitStmt.step()
    }

    fun execSQL(sql: String) = db.run(sql)
}
