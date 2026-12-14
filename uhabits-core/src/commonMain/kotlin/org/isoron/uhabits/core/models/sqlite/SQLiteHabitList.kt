/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.models.sqlite

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.Synchronized
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.database.CategoryRepository
import org.isoron.uhabits.core.database.HabitCollectionRepository
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.core.database.HabitRepository
import org.isoron.uhabits.core.models.AutoPauseSettings
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitMatcher
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.IntervalMode
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.models.WeeklyPlan
import org.isoron.uhabits.core.models.memory.MemoryHabitList

/**
 * Implementation of a [HabitList] that is backed by SQLite.
 */
@Inject
class SQLiteHabitList(private val modelFactory: ModelFactory) : HabitList() {
    private val repository: HabitRepository = (modelFactory as SQLModelFactory).habitRepository
    private val categoryRepository: CategoryRepository = (modelFactory as SQLModelFactory).categoryRepository
    override val categories: SQLiteCategoryList = SQLiteCategoryList(categoryRepository)
    private val collectionRepository: HabitCollectionRepository = (modelFactory as SQLModelFactory).habitCollectionRepository
    override val collections: SQLiteHabitCollectionList = SQLiteHabitCollectionList(collectionRepository)
    private val list: MemoryHabitList = MemoryHabitList(categories)
    private var loaded = false

    private fun loadRecords() {
        if (loaded) return
        loaded = true
        list.removeAll()
        val records = repository.findAll()
        val links = categoryRepository.findLinks()
        val listIds = collectionRepository.findAssignments()
        var shouldRebuildOrder = false
        for ((expectedPosition, rec) in records.withIndex()) {
            if (rec.position != expectedPosition) shouldRebuildOrder = true
            val h = modelFactory.buildHabit()
            copyTo(rec, h)
            h.categories = (links[h.id] ?: emptyList()).mapNotNull { categories.getById(it) }
            h.listId = listIds[h.id] ?: HabitCollection.DEFAULT_ID
            (h.originalEntries as SQLiteEntryList).habitId = h.id
            (h.pauses as SQLitePauseList).habitId = h.id
            (h.autoPauseDays as SQLiteAutoPauseDays).habitId = h.id
            list.add(h)
        }
        if (shouldRebuildOrder) rebuildOrder()
    }

    @Synchronized
    override fun add(habit: Habit) {
        loadRecords()
        require(list.indexOf(habit) < 0) { "habit already added" }
        habit.position = size()
        val data = copyFrom(habit)
        val id = repository.insert(data)
        habit.id = id
        saveCategories(habit)
        collectionRepository.setList(id, habit.listId)
        (habit.originalEntries as SQLiteEntryList).habitId = id
        (habit.pauses as SQLitePauseList).habitId = id
        (habit.autoPauseDays as SQLiteAutoPauseDays).habitId = id
        list.add(habit)
        observable.notifyListeners()
    }

    @Synchronized
    override fun getById(id: Long): Habit? {
        loadRecords()
        return list.getById(id)
    }

    @Synchronized
    override fun getByUUID(uuid: String?): Habit? {
        loadRecords()
        return list.getByUUID(uuid)
    }

    @Synchronized
    override fun getByPosition(position: Int): Habit {
        loadRecords()
        return list.getByPosition(position)
    }

    @Synchronized
    override fun getFiltered(matcher: HabitMatcher?): HabitList {
        loadRecords()
        return list.getFiltered(matcher)
    }

    @set:Synchronized
    override var primaryOrder: Order
        get() = list.primaryOrder
        set(order) {
            list.primaryOrder = order
            observable.notifyListeners()
        }

    @set:Synchronized
    override var secondaryOrder: Order
        get() = list.secondaryOrder
        set(order) {
            list.secondaryOrder = order
            observable.notifyListeners()
        }

    @Synchronized
    override fun indexOf(h: Habit): Int {
        loadRecords()
        return list.indexOf(h)
    }

    @Synchronized
    override fun iterator(): Iterator<Habit> {
        loadRecords()
        return list.iterator()
    }

    @Synchronized
    private fun rebuildOrder() {
        val records = repository.findAll()
        val links = categoryRepository.findLinks()
        for ((pos, r) in records.withIndex()) {
            if (r.position != pos) {
                r.position = pos
                repository.update(r)
            }
        }
    }

    @Synchronized
    override fun remove(h: Habit) {
        loadRecords()
        list.remove(h)
        h.originalEntries.clear()
        h.pauses.clear()
        h.autoPauseDays.clear()
        categoryRepository.deleteLinksByHabit(h.id!!)
        repository.delete(h.id!!)
        rebuildOrder()
        observable.notifyListeners()
    }

    @Synchronized
    override fun removeAll() {
        list.removeAll()
        repository.execSQL("delete from habits")
        repository.execSQL("delete from repetitions")
        repository.execSQL("delete from HabitPauses")
        repository.execSQL("delete from HabitAutoPauseDays")
        categories.removeAll()
        observable.notifyListeners()
    }

    @Synchronized
    override fun reorder(from: Habit, to: Habit) {
        loadRecords()
        val fromPos = from.position
        val toPos = to.position
        list.reorder(from, to)
        if (toPos < fromPos) {
            repository.execSQL(
                "update habits set position = position + 1 " +
                    "where position >= $toPos and position < $fromPos"
            )
        } else {
            repository.execSQL(
                "update habits set position = position - 1 " +
                    "where position > $fromPos and position <= $toPos"
            )
        }
        val data = copyFrom(from)
        data.position = toPos
        repository.update(data)
        observable.notifyListeners()
    }

    @Synchronized
    override fun moveBefore(habit: Habit, ref: Habit) {
        move(habit, ref, before = true)
    }

    @Synchronized
    override fun moveAfter(habit: Habit, ref: Habit) {
        move(habit, ref, before = false)
    }

    private fun move(habit: Habit, ref: Habit, before: Boolean) {
        loadRecords()
        check(primaryOrder == Order.BY_POSITION) { "cannot move habit in a list that is not in BY_POSITION order" }
        require(list.indexOf(habit) >= 0) { "list does not contain habit" }
        require(list.indexOf(ref) >= 0) { "list does not contain reference habit" }
        require(habit != ref) { "habit and reference habit must differ" }
        val fromPos = habit.position
        if (before) list.moveBefore(habit, ref) else list.moveAfter(habit, ref)
        val toPos = habit.position
        if (toPos < fromPos) {
            repository.execSQL(
                "update habits set position = position + 1 " +
                    "where position >= $toPos and position < $fromPos"
            )
        } else if (toPos > fromPos) {
            repository.execSQL(
                "update habits set position = position - 1 " +
                    "where position > $fromPos and position <= $toPos"
            )
        }
        val data = copyFrom(habit)
        data.position = toPos
        repository.update(data)
        observable.notifyListeners()
    }

    @Synchronized
    override fun repair() {
        loadRecords()
        rebuildOrder()
        observable.notifyListeners()
    }

    @Synchronized
    override fun size(): Int {
        loadRecords()
        return list.size()
    }

    @Synchronized
    override fun update(habits: List<Habit>) {
        loadRecords()
        list.update(habits)
        for (h in habits) {
            val data = copyFrom(h)
            repository.update(data)
            saveCategories(h)
            collectionRepository.setList(h.id!!, h.listId)
        }
        observable.notifyListeners()
    }

    override fun resort() {
        list.resort()
        observable.notifyListeners()
    }

    /** Stores the category links of [habit]; categories that were not saved yet are added first. */
    private fun saveCategories(habit: Habit) {
        habit.categories = habit.categories.map { c ->
            if (c.id != null) c else categories.getByName(c.name) ?: c.also { categories.add(it) }
        }.distinct()
        categoryRepository.setLinks(habit.id!!, habit.categories.map { it.id!! })
    }

    @Synchronized
    fun reload() {
        categories.reload()
        collections.reload()
        loaded = false
    }

    companion object {
        fun copyFrom(habit: Habit): HabitData {
            val (numerator, denominator) = habit.frequency
            return HabitData(
                id = habit.id,
                name = habit.name,
                description = habit.description,
                freqNum = numerator,
                freqDen = denominator,
                color = habit.color.paletteIndex,
                position = habit.position,
                reminderHour = habit.reminder?.hour,
                reminderMin = habit.reminder?.minute,
                reminderDays = habit.reminder?.days?.toInteger() ?: 0,
                highlight = 0,
                archived = if (habit.isArchived) 1 else 0,
                type = habit.type.value,
                targetValue = habit.targetValue,
                targetType = habit.targetType.value,
                unit = habit.unit,
                unitKind = habit.unitKind.id,
                uuid = habit.uuid,
                stepSize = habit.stepSize,
                negativeSince = habit.negativeSince?.unixTime,
                calendarPeriod = if (habit.calendarPeriod) 1 else 0,
                streakUnit = habit.streakUnit?.id ?: StreakUnit.AUTO_ID,
                dueDays = habit.dueDays.encode(),
                createdOn = habit.createdOn?.unixTime,
                countDays = if (habit.countDays) 1 else 0,
                recordOnly = if (habit.recordOnly) 1 else 0,
                freqUnit = habit.frequency.unit?.id,
                intervalMode = habit.intervalMode.id,
                healthConnectDataType = habit.healthConnectDataType?.id,
                trackProgression = if (habit.trackProgression) 1 else 0,
                showStreak = habit.streakDisplay.id,
                weeklyPlan = habit.weeklyPlan.encode(),
                cheatDayLevels = habit.cheatDayOverrides.encode(),
                privateBlur = if (habit.privateBlur) 1 else 0,
                autoPause = habit.autoPause.encode(),
                targetValueUpper = habit.targetValueUpper
            )
        }

        fun copyTo(data: HabitData, habit: Habit) {
            habit.id = data.id
            habit.name = data.name
            habit.description = data.description
            habit.frequency = Frequency(data.freqNum, data.freqDen, data.freqUnit?.let { PeriodUnit.fromId(it) })
            habit.color = PaletteColor(data.color)
            habit.isArchived = data.archived != 0
            habit.type = HabitType.fromInt(data.type)
            habit.targetType = NumericalHabitType.fromInt(data.targetType)
            habit.targetValue = data.targetValue
            habit.unit = data.unit
            habit.unitKind = UnitKind.fromId(data.unitKind)
            habit.position = data.position
            habit.uuid = data.uuid
            habit.stepSize = data.stepSize
            habit.negativeSince = data.negativeSince?.let { LocalDate.fromUnixTime(it) }
            habit.calendarPeriod = data.calendarPeriod != 0
            habit.countDays = data.countDays != 0
            habit.recordOnly = data.recordOnly != 0
            habit.intervalMode = IntervalMode.fromId(data.intervalMode)
            habit.healthConnectDataType = HealthConnectDataType.fromId(data.healthConnectDataType)
            habit.trackProgression = data.trackProgression != 0
            habit.streakDisplay = StreakDisplay.fromId(data.showStreak)
            habit.targetValueUpper = data.targetValueUpper
            habit.streakUnit = StreakUnit.fromId(data.streakUnit)
            habit.streakDisplay = StreakDisplay.fromId(data.showStreak)
            habit.dueDays = DueDays.decode(data.dueDays)
            habit.weeklyPlan = WeeklyPlan.decode(data.weeklyPlan)
            habit.cheatDayOverrides = CheatDayOverrides.decode(data.cheatDayLevels)
            habit.privateBlur = data.privateBlur != 0
            habit.autoPause = AutoPauseSettings.decode(data.autoPause)
            habit.createdOn = data.createdOn?.let { LocalDate.fromUnixTime(it) }
            if (data.reminderHour != null && data.reminderMin != null) {
                habit.reminder = Reminder(
                    data.reminderHour!!,
                    data.reminderMin!!,
                    WeekdayList(data.reminderDays)
                )
            }
        }
    }
}
