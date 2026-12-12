package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.query
import org.isoron.platform.io.queryLong
import org.isoron.platform.io.run
import org.isoron.uhabits.core.models.HabitCollection

class HabitCollectionRepository(private val db: Database) {
    private val findAllStmt by lazy {
        db.prepareStatement("SELECT id, name, position FROM habit_lists ORDER BY position, id")
    }

    private val insertStmt by lazy {
        db.prepareStatement("INSERT INTO habit_lists(name, position) VALUES (?, ?)")
    }

    private val updateStmt by lazy {
        db.prepareStatement("UPDATE habit_lists SET name=?, position=? WHERE id=?")
    }

    private val deleteStmt by lazy {
        db.prepareStatement("DELETE FROM habit_lists WHERE id = ?")
    }

    private val setListStmt by lazy {
        db.prepareStatement("UPDATE Habits SET list_id=? WHERE id=?")
    }

    fun findAll(): List<HabitCollection> {
        findAllStmt.reset()
        val results = mutableListOf<HabitCollection>()
        while (findAllStmt.step() == StepResult.ROW) {
            results.add(HabitCollection(findAllStmt.getLong(0), findAllStmt.getText(1), findAllStmt.getInt(2)))
        }
        return results
    }

    fun insert(collection: HabitCollection): Long {
        insertStmt.reset()
        insertStmt.bindText(1, collection.name)
        insertStmt.bindInt(2, collection.position)
        insertStmt.step()
        return db.queryLong("SELECT last_insert_rowid()")
    }

    fun update(collection: HabitCollection) {
        updateStmt.reset()
        updateStmt.bindText(1, collection.name)
        updateStmt.bindInt(2, collection.position)
        updateStmt.bindLong(3, collection.id!!)
        updateStmt.step()
    }

    fun delete(id: Long) {
        deleteStmt.reset()
        deleteStmt.bindLong(1, id)
        deleteStmt.step()
    }

    /** Returns the list id of every habit, by habit id. */
    fun findAssignments(): Map<Long, Long> {
        val result = HashMap<Long, Long>()
        db.query("SELECT id, list_id FROM Habits") { stmt -> result[stmt.getLong(0)] = stmt.getLong(1) }
        return result
    }

    fun setList(habitId: Long, listId: Long) {
        setListStmt.reset()
        setListStmt.bindLong(1, listId)
        setListStmt.bindLong(2, habitId)
        setListStmt.step()
    }

    fun execSQL(sql: String) = db.run(sql)
}
