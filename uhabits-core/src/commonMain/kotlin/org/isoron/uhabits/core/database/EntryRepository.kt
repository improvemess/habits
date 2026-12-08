package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.queryLong
import org.isoron.platform.io.run
import org.isoron.uhabits.core.models.Amount

data class EntryData(
    var id: Long? = null,
    var habitId: Long? = null,
    var timestamp: Long = 0,
    var value: Int = 0,
    var notes: String = "",
    var timeOfDay: Int? = null,
    var amounts: List<Amount> = emptyList()
)

class EntryRepository(private val db: Database) {
    private val findAllByHabitStmt by lazy {
        db.prepareStatement(
            "SELECT id, habit, timestamp, value, notes, time_of_day FROM Repetitions WHERE habit = ? ORDER BY timestamp DESC"
        )
    }

    private val insertStmt by lazy {
        db.prepareStatement(
            "INSERT INTO Repetitions(habit, timestamp, value, notes, time_of_day) VALUES (?, ?, ?, ?, ?)"
        )
    }

    private val findAmountsStmt by lazy {
        db.prepareStatement(
            "SELECT timestamp, value, time_of_day FROM EntryAmounts WHERE habit = ? ORDER BY timestamp, id"
        )
    }

    private val insertAmountStmt by lazy {
        db.prepareStatement(
            "INSERT INTO EntryAmounts(habit, timestamp, value, time_of_day) VALUES (?, ?, ?, ?)"
        )
    }

    private val deleteAmountsByHabitAndTimestampStmt by lazy {
        db.prepareStatement("DELETE FROM EntryAmounts WHERE habit = ? AND timestamp = ?")
    }

    private val deleteAmountsByHabitStmt by lazy {
        db.prepareStatement("DELETE FROM EntryAmounts WHERE habit = ?")
    }

    private val deleteByHabitAndTimestampStmt by lazy {
        db.prepareStatement("DELETE FROM Repetitions WHERE habit = ? AND timestamp = ?")
    }

    private val deleteByHabitStmt by lazy {
        db.prepareStatement("DELETE FROM Repetitions WHERE habit = ?")
    }

    fun findAllByHabitId(habitId: Long): List<EntryData> {
        findAllByHabitStmt.reset()
        findAllByHabitStmt.bindLong(1, habitId)
        val results = mutableListOf<EntryData>()
        while (findAllByHabitStmt.step() == StepResult.ROW) {
            results.add(
                EntryData(
                    id = findAllByHabitStmt.getLong(0),
                    habitId = findAllByHabitStmt.getLong(1),
                    timestamp = findAllByHabitStmt.getLong(2),
                    value = findAllByHabitStmt.getInt(3),
                    notes = findAllByHabitStmt.getTextOrNull(4) ?: "",
                    timeOfDay = findAllByHabitStmt.getIntOrNull(5)
                )
            )
        }
        val amounts = findAmountsByHabitId(habitId)
        if (amounts.isEmpty()) return results
        return results.map { it.copy(amounts = amounts[it.timestamp] ?: emptyList()) }
    }

    /** The amounts of a habit by day (unix timestamp), oldest first. */
    private fun findAmountsByHabitId(habitId: Long): Map<Long, List<Amount>> {
        findAmountsStmt.reset()
        findAmountsStmt.bindLong(1, habitId)
        val result = mutableMapOf<Long, MutableList<Amount>>()
        while (findAmountsStmt.step() == StepResult.ROW) {
            val day = findAmountsStmt.getLong(0)
            result.getOrPut(day) { mutableListOf() }.add(Amount(findAmountsStmt.getInt(1), findAmountsStmt.getIntOrNull(2)))
        }
        return result
    }

    fun insert(data: EntryData): Long {
        insertStmt.reset()
        insertStmt.bindLong(1, data.habitId!!)
        insertStmt.bindLong(2, data.timestamp)
        insertStmt.bindInt(3, data.value)
        insertStmt.bindText(4, data.notes)
        val time = data.timeOfDay
        if (time == null) insertStmt.bindNull(5) else insertStmt.bindInt(5, time)
        insertStmt.step()
        val id = db.queryLong("SELECT last_insert_rowid()")
        for (amount in data.amounts) {
            insertAmountStmt.reset()
            insertAmountStmt.bindLong(1, data.habitId!!)
            insertAmountStmt.bindLong(2, data.timestamp)
            insertAmountStmt.bindInt(3, amount.value)
            val amountTime = amount.timeOfDay
            if (amountTime == null) insertAmountStmt.bindNull(4) else insertAmountStmt.bindInt(4, amountTime)
            insertAmountStmt.step()
        }
        return id
    }

    fun deleteByHabitIdAndTimestamp(habitId: Long, timestamp: Long) {
        deleteByHabitAndTimestampStmt.reset()
        deleteByHabitAndTimestampStmt.bindLong(1, habitId)
        deleteByHabitAndTimestampStmt.bindLong(2, timestamp)
        deleteByHabitAndTimestampStmt.step()
        deleteAmountsByHabitAndTimestampStmt.reset()
        deleteAmountsByHabitAndTimestampStmt.bindLong(1, habitId)
        deleteAmountsByHabitAndTimestampStmt.bindLong(2, timestamp)
        deleteAmountsByHabitAndTimestampStmt.step()
    }

    fun deleteByHabitId(habitId: Long) {
        deleteByHabitStmt.reset()
        deleteByHabitStmt.bindLong(1, habitId)
        deleteByHabitStmt.step()
        deleteAmountsByHabitStmt.reset()
        deleteAmountsByHabitStmt.bindLong(1, habitId)
        deleteAmountsByHabitStmt.step()
    }

    fun execSQL(sql: String) = db.run(sql)
}
