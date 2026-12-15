package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.PreparedStatement
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.queryLong
import org.isoron.platform.io.run
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.StreakUnit

data class HabitData(
    var id: Long? = null,
    var name: String = "",
    var description: String = "",
    var freqNum: Int = 1,
    var freqDen: Int = 1,
    var color: Int = 0,
    var position: Int = 0,
    var reminderHour: Int? = null,
    var reminderMin: Int? = null,
    var reminderDays: Int = 0,
    var highlight: Int = 0,
    var archived: Int = 0,
    var type: Int = 0,
    var targetValue: Double = 0.0,
    var targetType: Int = 0,
    var unit: String = "",
    var uuid: String? = null,
    var stepSize: Double = 1.0,
    var negativeSince: Long? = null,
    var calendarPeriod: Int = 0,
    var streakUnit: Int = StreakUnit.AUTO_ID,
    var dueDays: String = "",
    var createdOn: Long? = null,
    var countDays: Int = 0,
    var recordOnly: Int = 0,
    var unitKind: Int = 0,
    /** [PeriodUnit] id of the frequency, null when derived from the denominator (see #163). */
    var freqUnit: Int? = null,
    /** [IntervalMode] id: 0 for the plain frequency (see #164). */
    var intervalMode: Int = 0,
    /** [HealthConnectDataType] id, null when the habit is filled in manually (see #234). */
    var healthConnectDataType: String? = null,
    /** 1 if a measurable habit proposes the last value and shows missed days as "zz" (see #220). */
    var trackProgression: Int = 0,
    /** 0 hides the streak of this habit (see #227). */
    var showStreak: Int = 1,
    /** Upper bound of a "between" target (see #224); [targetValue] is the lower bound. */
    var targetValueUpper: Double = 0.0,
    /** [WeeklyPlan] history as text, empty for habits without a plan (see #157). */
    var weeklyPlan: String = "",
    /** [org.isoron.uhabits.core.models.CheatDayOverrides] as text, empty for habits that follow the global level (see #228). */
    var cheatDayLevels: String = "",
    /** 1 if the name and description are blurred while the private mode is on (see #241). */
    var privateBlur: Int = 0,
    /** [org.isoron.uhabits.core.models.AutoPauseSettings] as text, empty when the automatic pause is off (see #230). */
    var autoPause: String = ""
)

class HabitRepository(private val db: Database) {
    private val findAllStmt by lazy {
        db.prepareStatement(
            """SELECT id, name, description, freq_num, freq_den, color,
               position, reminder_hour, reminder_min, reminder_days, highlight,
               archived, type, target_value, target_type, unit, uuid, step_size, negative_since, calendar_period, streak_unit, due_days, created_on, count_days, record_only, unit_kind, freq_unit, interval_mode, health_connect_data_type, track_progression, show_streak, target_value_upper, weekly_plan, cheat_day_levels, private_blur, auto_pause
               FROM Habits ORDER BY position"""
        )
    }

    private val insertStmt by lazy {
        db.prepareStatement(
            """INSERT INTO Habits(name, description, freq_num, freq_den,
               color, position, reminder_hour, reminder_min, reminder_days,
               highlight, archived, type, target_value, target_type, unit, uuid, step_size, negative_since, calendar_period, streak_unit, due_days, created_on, count_days, record_only, unit_kind, freq_unit, interval_mode, health_connect_data_type, track_progression, show_streak, target_value_upper, weekly_plan, cheat_day_levels, private_blur, auto_pause)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
        )
    }

    private val insertWithIdStmt by lazy {
        db.prepareStatement(
            """INSERT INTO Habits(id, name, description, freq_num, freq_den,
               color, position, reminder_hour, reminder_min, reminder_days,
               highlight, archived, type, target_value, target_type, unit, uuid, step_size, negative_since, calendar_period, streak_unit, due_days, created_on, count_days, record_only, unit_kind, freq_unit, interval_mode, health_connect_data_type, track_progression, show_streak, target_value_upper, weekly_plan, cheat_day_levels, private_blur, auto_pause)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""
        )
    }

    private val updateStmt by lazy {
        db.prepareStatement(
            """UPDATE Habits SET name=?, description=?, freq_num=?,
               freq_den=?, color=?, position=?, reminder_hour=?, reminder_min=?,
               reminder_days=?, highlight=?, archived=?, type=?, target_value=?,
               target_type=?, unit=?, uuid=?, step_size=?, negative_since=?, calendar_period=?, streak_unit=?, due_days=?, created_on=?, count_days=?, record_only=?, unit_kind=?, freq_unit=?, interval_mode=?, health_connect_data_type=?, track_progression=?, show_streak=?, target_value_upper=?, weekly_plan=?, cheat_day_levels=?, private_blur=?, auto_pause=? WHERE id=?"""
        )
    }

    private val deleteStmt by lazy {
        db.prepareStatement("DELETE FROM Habits WHERE id = ?")
    }

    fun findAll(): List<HabitData> {
        findAllStmt.reset()
        val results = mutableListOf<HabitData>()
        while (findAllStmt.step() == StepResult.ROW) {
            results.add(readRow(findAllStmt))
        }
        return results
    }

    fun insert(data: HabitData): Long {
        if (data.id != null) {
            insertWithIdStmt.reset()
            insertWithIdStmt.bindLong(1, data.id!!)
            bindForInsert(insertWithIdStmt, data, offset = 1)
            insertWithIdStmt.step()
            return data.id!!
        }
        insertStmt.reset()
        bindForInsert(insertStmt, data)
        insertStmt.step()
        return db.queryLong("SELECT last_insert_rowid()")
    }

    fun update(data: HabitData) {
        updateStmt.reset()
        bindForInsert(updateStmt, data)
        updateStmt.bindLong(36, data.id!!)
        updateStmt.step()
    }

    fun delete(id: Long) {
        deleteStmt.reset()
        deleteStmt.bindLong(1, id)
        deleteStmt.step()
    }

    fun execSQL(sql: String) = db.run(sql)

    fun execSQL(sql: String, bind: PreparedStatement.() -> Unit) = db.run(sql, bind)

    private fun bindForInsert(stmt: PreparedStatement, data: HabitData, offset: Int = 0) {
        val o = offset
        stmt.bindText(1 + o, data.name)
        stmt.bindText(2 + o, data.description)
        stmt.bindInt(3 + o, data.freqNum)
        stmt.bindInt(4 + o, data.freqDen)
        stmt.bindInt(5 + o, data.color)
        stmt.bindInt(6 + o, data.position)
        if (data.reminderHour != null) stmt.bindInt(7 + o, data.reminderHour!!) else stmt.bindNull(7 + o)
        if (data.reminderMin != null) stmt.bindInt(8 + o, data.reminderMin!!) else stmt.bindNull(8 + o)
        stmt.bindInt(9 + o, data.reminderDays)
        stmt.bindInt(10 + o, data.highlight)
        stmt.bindInt(11 + o, data.archived)
        stmt.bindInt(12 + o, data.type)
        stmt.bindReal(13 + o, data.targetValue)
        stmt.bindInt(14 + o, data.targetType)
        stmt.bindText(15 + o, data.unit)
        if (data.uuid != null) stmt.bindText(16 + o, data.uuid!!) else stmt.bindNull(16 + o)
        stmt.bindReal(17 + o, data.stepSize)
        if (data.negativeSince != null) stmt.bindLong(18 + o, data.negativeSince!!) else stmt.bindNull(18 + o)
        stmt.bindInt(19 + o, data.calendarPeriod)
        stmt.bindInt(20 + o, data.streakUnit)
        stmt.bindText(21 + o, data.dueDays)
        if (data.createdOn != null) stmt.bindLong(22 + o, data.createdOn!!) else stmt.bindNull(22 + o)
        stmt.bindInt(23 + o, data.countDays)
        stmt.bindInt(24 + o, data.recordOnly)
        stmt.bindInt(25 + o, data.unitKind)
        if (data.freqUnit != null) stmt.bindInt(26 + o, data.freqUnit!!) else stmt.bindNull(26 + o)
        stmt.bindInt(27 + o, data.intervalMode)
        if (data.healthConnectDataType != null) stmt.bindText(28 + o, data.healthConnectDataType!!) else stmt.bindNull(28 + o)
        stmt.bindInt(29 + o, data.trackProgression)
        stmt.bindInt(30 + o, data.showStreak)
        stmt.bindReal(31 + o, data.targetValueUpper)
        stmt.bindText(32 + o, data.weeklyPlan)
        stmt.bindText(33 + o, data.cheatDayLevels)
        stmt.bindInt(34 + o, data.privateBlur)
        stmt.bindText(35 + o, data.autoPause)
    }

    private fun readRow(stmt: PreparedStatement): HabitData {
        return HabitData(
            id = stmt.getLong(0),
            name = stmt.getText(1),
            description = stmt.getText(2),
            freqNum = stmt.getInt(3),
            freqDen = stmt.getInt(4),
            color = stmt.getInt(5),
            position = stmt.getInt(6),
            reminderHour = stmt.getIntOrNull(7),
            reminderMin = stmt.getIntOrNull(8),
            reminderDays = stmt.getInt(9),
            highlight = stmt.getInt(10),
            archived = stmt.getInt(11),
            type = stmt.getInt(12),
            targetValue = stmt.getReal(13),
            targetType = stmt.getInt(14),
            unit = stmt.getText(15),
            uuid = stmt.getTextOrNull(16),
            stepSize = stmt.getReal(17),
            negativeSince = stmt.getLongOrNull(18),
            calendarPeriod = stmt.getInt(19),
            streakUnit = stmt.getInt(20),
            dueDays = stmt.getTextOrNull(21) ?: "",
            createdOn = stmt.getLongOrNull(22),
            countDays = stmt.getIntOrNull(23) ?: 0,
            recordOnly = stmt.getIntOrNull(24) ?: 0,
            unitKind = stmt.getIntOrNull(25) ?: 0,
            freqUnit = stmt.getIntOrNull(26),
            intervalMode = stmt.getIntOrNull(27) ?: 0,
            healthConnectDataType = stmt.getTextOrNull(28),
            trackProgression = stmt.getIntOrNull(29) ?: 0,
            showStreak = stmt.getIntOrNull(30) ?: 1,
            targetValueUpper = stmt.getRealOrNull(31) ?: 0.0,
            weeklyPlan = stmt.getTextOrNull(32) ?: "",
            cheatDayLevels = stmt.getTextOrNull(33) ?: "",
            privateBlur = stmt.getIntOrNull(34) ?: 0,
            autoPause = stmt.getTextOrNull(35) ?: ""
        )
    }
}
