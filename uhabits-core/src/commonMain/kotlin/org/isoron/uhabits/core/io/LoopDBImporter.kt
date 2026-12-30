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
package org.isoron.uhabits.core.io

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.io.Database
import org.isoron.platform.io.DatabaseOpener
import org.isoron.platform.io.FileOpener
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.query
import org.isoron.platform.io.querySingle
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.OtherCategory
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.sqlite.SQLiteHabitList
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OutboxItem
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareKey
import org.isoron.uhabits.core.sharing.ShareStore
import org.isoron.uhabits.core.utils.isSQLite3File

/**
 * Class that imports data from database files exported by Loop Habit Tracker.
 */
@Inject
class LoopDBImporter(
    @AppScope val habitList: HabitList,
    @AppScope val modelFactory: ModelFactory,
    @AppScope val opener: DatabaseOpener,
    @AppScope val runner: CommandRunner,
    @AppScope logging: Logging,
    @AppScope val fileOpener: FileOpener,
    @AppScope val ownerIdentityStore: OwnerIdentityStore,
    @AppScope val shareStore: ShareStore,
    @AppScope val inboundWriteStore: InboundWriteStore,
    @AppScope val jointHabitStore: JointHabitStore
) : AbstractImporter() {

    private val logger = logging.getLogger("LoopDBImporter")

    override suspend fun canHandle(file: UserFile): Boolean {
        if (!isSQLite3File(file)) return false
        val db = opener.open(file.pathString)
        var canHandle = true
        val count = db.querySingle(
            "select count(*) from SQLITE_MASTER where name='Habits' or name='Repetitions'"
        ) { it.getInt(0) }
        if (count == null || count != 2) {
            logger.error("Cannot handle file: tables not found")
            canHandle = false
        }
        if (db.getVersion() > DATABASE_VERSION) {
            logger.error("Cannot handle file: incompatible version: ${db.getVersion()} > $DATABASE_VERSION")
            canHandle = false
        }
        db.close()
        return canHandle
    }

    override suspend fun importHabitsFromFile(file: UserFile) {
        val db = opener.open(file.pathString)
        db.migrateTo(DATABASE_VERSION) { version ->
            val filename = org.isoron.platform.io.format("%02d.sql", version)
            fileOpener.openResourceFile("migrations/$filename").lines().joinToString("\n")
        }

        importCategoryList(db)
        importOtherCategory(db)
        importCollectionList(db)
        val habitDataList = loadHabits(db)
        for (habitData in habitDataList) {
            var habit = habitList.getByUUID(habitData.uuid)

            if (habit == null) {
                habit = modelFactory.buildHabit()
                val imported = habitData.copy(id = null)
                SQLiteHabitList.copyTo(imported, habit)
                CreateHabitCommand(modelFactory, habitList, habit).run()
            } else {
                val modified = modelFactory.buildHabit()
                SQLiteHabitList.copyTo(habitData.copy(id = habit.id), modified)
                EditHabitCommand(habitList, habit.id!!, modified).run()
            }

            habit = habitList.getByUUID(habitData.uuid)!!
            val entries = habit.originalEntries

            val amountsByDay = loadAmounts(db, habitData.id)
            db.query(
                "SELECT timestamp, value, notes, time_of_day FROM Repetitions WHERE habit = ? ORDER BY timestamp DESC",
                habitData.id.toString()
            ) { stmt ->
                val timestamp = stmt.getLongOrNull(0) ?: return@query
                val value = stmt.getIntOrNull(1) ?: return@query
                val notes = stmt.getTextOrNull(2) ?: ""
                val timeOfDay = stmt.getIntOrNull(3)
                val date = LocalDate.fromUnixTime(timestamp)
                val existing = entries.get(date)
                val amounts = amountsByDay[timestamp] ?: emptyList()
                if (existing.value != value || existing.notes != notes || existing.timeOfDay != timeOfDay || existing.amounts != amounts) {
                    entries.add(Entry(date, value, notes, timeOfDay = timeOfDay, amounts = amounts))
                }
            }
            importPauses(db, habitData.id, habit)
            importAutoPauseDays(db, habitData.id, habit)
            importCategories(db, habitData.id, habit)
            importCollection(db, habitData.id, habit)
            habit.recompute()
        }
        habitList.resort()
        if (importOwnerIdentity(db)) {
            importShares(db)
            importJointHabits(db)
        }
        importInboundWrites(db)
        db.close()
    }

    /** The single amounts of a habit by day; backups from before amounts have none (see #161). */
    private fun loadAmounts(db: Database, backupHabitId: Long?): Map<Long, List<Amount>> {
        val result = mutableMapOf<Long, MutableList<Amount>>()
        db.query(
            "SELECT timestamp, value, time_of_day FROM EntryAmounts WHERE habit = ? ORDER BY timestamp, id",
            backupHabitId.toString()
        ) { stmt ->
            val timestamp = stmt.getLongOrNull(0) ?: return@query
            val value = stmt.getIntOrNull(1) ?: return@query
            result.getOrPut(timestamp) { mutableListOf() }.add(Amount(value, stmt.getIntOrNull(2)))
        }
        return result
    }

    /**
     * Adds the pauses of the backup to [habit]. Pauses that overlap days already paused
     * are skipped, so importing the same backup twice does not duplicate anything. Backups
     * from versions without pauses simply have none.
     */
    private fun importPauses(db: Database, backupHabitId: Long?, habit: Habit) {
        if (backupHabitId == null) return
        db.query(
            "SELECT startTimestamp, endTimestamp, title FROM HabitPauses WHERE habit = ? " +
                "ORDER BY startTimestamp",
            backupHabitId.toString()
        ) { stmt ->
            val start = stmt.getLongOrNull(0) ?: return@query
            val end = stmt.getLongOrNull(1) ?: return@query
            val title = stmt.getTextOrNull(2) ?: ""
            if (end < start) return@query
            val pause = Pause(LocalDate.fromUnixTime(start), LocalDate.fromUnixTime(end), title)
            if (!habit.pauses.overlaps(pause.start, pause.end)) habit.pauses.add(pause)
        }
    }

    /**
     * Takes over the days on which the backup paused the habit automatically (see #230), as they
     * were: a changed area must not rewrite them. Days the user overrode stay overridden. Backups
     * from versions without the feature have none.
     */
    private fun importAutoPauseDays(db: Database, backupHabitId: Long?, habit: Habit) {
        if (backupHabitId == null) return
        db.query(
            "SELECT day, overridden FROM HabitAutoPauseDays WHERE habit = ? ORDER BY day",
            backupHabitId.toString()
        ) { stmt ->
            val day = stmt.getIntOrNull(0) ?: return@query
            val date = LocalDate(day)
            if (habit.autoPauseDays.isOverridden(date) || habit.autoPauseDays.isAutoPaused(date)) return@query
            habit.autoPauseDays.restore(date, (stmt.getIntOrNull(1) ?: 0) != 0)
        }
    }

    /**
     * Creates the categories of the backup that do not exist yet, in the order of the backup, with
     * their collapsed state and streak display (#414). Categories that exist already (matched by name) keep their position
     * and collapsed state, so importing into a used app never rearranges its list.
     */
    private fun importCategoryList(db: Database) {
        db.query("SELECT name, collapsed, show_streak FROM categories ORDER BY position, id") { stmt ->
            val name = stmt.getText(0)
            if (habitList.categories.getByName(name) != null) return@query
            val category = habitList.categories.getOrCreate(name) ?: return@query
            category.collapsed = stmt.getInt(1) != 0
            category.streakDisplay = StreakDisplay.fromId(stmt.getInt(2))
            habitList.categories.update(category)
        }
    }

    /**
     * The name and place of the built-in "Other" category (see #547). A used app keeps its own;
     * the backup only fills in what was never changed. Backups from before it have no such row.
     */
    private fun importOtherCategory(db: Database) {
        if (habitList.categories.getOther() != OtherCategory()) return
        db.query("SELECT name, position FROM uncategorized_category WHERE id = 1") { stmt ->
            habitList.categories.updateOther(OtherCategory(stmt.getText(0), stmt.getInt(1)))
        }
    }

    /**
     * Files [habit] under the categories of the backup, in the order of the backup. Categories
     * are matched by name and created when they do not exist yet. Backups from before categories
     * were entities carry their old single category as a link too, because the migration of the
     * backup file turns it into one.
     */
    private fun importCategories(db: Database, backupHabitId: Long?, habit: Habit) {
        if (backupHabitId == null) return
        val names = mutableListOf<String>()
        db.query(
            "SELECT c.name FROM habit_categories hc JOIN categories c ON c.id = hc.category " +
                "WHERE hc.habit = ? ORDER BY hc.position",
            backupHabitId.toString()
        ) { stmt -> names.add(stmt.getText(0)) }
        val imported = names.mapNotNull { habitList.categories.getOrCreate(it) }
        habit.categories = imported
        habitList.update(listOf(habit))
    }

    /** Creates the lists of the backup that do not exist yet, so that empty lists survive too. */
    private fun importCollectionList(db: Database) {
        db.query("SELECT name FROM habit_lists ORDER BY position, id") { stmt ->
            habitList.collections.getOrCreate(stmt.getText(0))
        }
    }

    /**
     * Puts [habit] in the list of the backup. Lists are matched by name and created when they
     * do not exist yet. Backups from before lists existed have none; their habits are filed in
     * the list the migration of the backup file puts them in, which is the default one.
     */
    private fun importCollection(db: Database, backupHabitId: Long?, habit: Habit) {
        if (backupHabitId == null) return
        val name = db.querySingle(
            "SELECT l.name FROM Habits h JOIN habit_lists l ON l.id = h.list_id WHERE h.id = ?",
            backupHabitId.toString()
        ) { it.getText(0) }
        val collection = name?.let { habitList.collections.getOrCreate(it) } ?: return
        habit.listId = collection.id!!
        habitList.update(listOf(habit))
    }

    /**
     * Takes over the owner identity of the backup, so that restoring a backup
     * on a new device keeps the same owner. Backups without an identity (older
     * versions) or with a malformed one leave the local identity unchanged.
     *
     * While this device has active shares under another identity, that
     * identity is kept: replacing it would orphan the shares on their servers.
     *
     * @return whether the backup's identity is now the local one, so [importShares]
     * only restores shares that this device can actually keep writing to.
     */
    private fun importOwnerIdentity(db: Database): Boolean {
        val imported = OwnerIdentityStore(db).load()
        if (imported == null) {
            logger.info("Backup has no valid owner identity, keeping the local one")
            return false
        }
        val local = ownerIdentityStore.load()
        if (local != null && local.ownerId != imported.ownerId && shareStore.activeServers().isNotEmpty()) {
            logger.info("Keeping the local owner identity: this device has active shares")
            return false
        }
        ownerIdentityStore.save(imported)
        logger.info("Imported owner identity ${imported.ownerId}")
        return true
    }

    /**
     * Restores the shares of the backup's `Shares` table, keyed on [Database]
     * so that a restored device can keep writing to them, same as the owner
     * identity they depend on. Shares that already exist locally (matched by
     * their server-assigned [share_id][org.isoron.uhabits.core.sharing.Share.shareId])
     * are left alone, so importing the same backup twice does not duplicate
     * anything. Only called once the backup's owner identity is the local one
     * (see [importOwnerIdentity]): a share authenticates to its server as that
     * owner, so importing it under a different local identity could never sync.
     * The metadata of each restored share that has not ended is queued, because
     * the server may still hold what an older version of the app sent.
     */
    private fun importShares(db: Database) {
        db.query(
            "SELECT share_id, habit_uuid, server_url, share_key, history_start, ended, created_at, key_revision FROM Shares"
        ) { stmt ->
            val shareId = stmt.getTextOrNull(0) ?: return@query
            val habitUuid = stmt.getTextOrNull(1) ?: return@query
            val serverUrl = stmt.getTextOrNull(2) ?: return@query
            val key = stmt.getTextOrNull(3)?.let { ShareKey.decodeOrNull(it) } ?: return@query
            val historyStart = stmt.getLongOrNull(4) ?: return@query
            val ended = stmt.getIntOrNull(5) ?: 0
            val createdAt = stmt.getLongOrNull(6) ?: return@query
            val keyRevision = stmt.getIntOrNull(7) ?: 1
            if (shareStore.findByShareId(shareId) != null) return@query
            val share = shareStore.insert(
                shareId,
                habitUuid,
                serverUrl,
                key,
                LocalDate.fromUnixTime(historyStart),
                createdAt,
                keyRevision
            )
            if (ended != 0) {
                shareStore.markEnded(share.id)
            } else {
                shareStore.enqueue(OutboxItem(share.id, OutboxItem.Kind.META, null, 0))
            }
        }
    }

    /**
     * Restores joint habits and their members, only together with the shares (see
     * [importShares]). A joint habit that exists locally, by habit or joint id, is left alone.
     */
    private fun importJointHabits(db: Database) {
        val imported = JointHabitStore(db)
        for (joint in imported.findAll()) {
            if (jointHabitStore.findByHabit(joint.habitUuid) != null) continue
            if (jointHabitStore.findByJointId(joint.jointId) != null) continue
            jointHabitStore.put(joint)
            imported.members(joint.jointId).forEach { jointHabitStore.putMember(it) }
        }
    }

    /**
     * Takes over the history of write requests of friends; known request ids are skipped. The
     * write permissions (`ShareWriters`) are deliberately not imported, see
     * [org.isoron.uhabits.core.sharing.ShareWriterStore]. Neither are the requests this device
     * sent itself (`OutboundWrites`): they belong to its identity.
     */
    private fun importInboundWrites(db: Database) {
        InboundWriteStore(db).findAll().forEach { inboundWriteStore.insert(it) }
    }

    private fun loadHabits(db: Database): List<HabitData> {
        val result = mutableListOf<HabitData>()
        db.query(
            "SELECT id, name, description, freq_num, freq_den, color, " +
                "position, reminder_hour, reminder_min, reminder_days, highlight, " +
                "archived, type, target_value, target_type, unit, uuid, step_size, negative_since, calendar_period, streak_unit, due_days, created_on, count_days, record_only, unit_kind, freq_unit, interval_mode, health_connect_data_type, track_progression, show_streak, target_value_upper, weekly_plan, cheat_day_levels, private_blur, auto_pause " +
                "FROM Habits ORDER BY position"
        ) { stmt ->
            result.add(
                HabitData(
                    id = stmt.getLongOrNull(0),
                    name = stmt.getTextOrNull(1) ?: "",
                    description = stmt.getTextOrNull(2) ?: "",
                    freqNum = stmt.getIntOrNull(3) ?: 1,
                    freqDen = stmt.getIntOrNull(4) ?: 1,
                    color = stmt.getIntOrNull(5) ?: 0,
                    position = stmt.getIntOrNull(6) ?: 0,
                    reminderHour = stmt.getIntOrNull(7),
                    reminderMin = stmt.getIntOrNull(8),
                    reminderDays = stmt.getIntOrNull(9) ?: 0,
                    highlight = stmt.getIntOrNull(10) ?: 0,
                    archived = stmt.getIntOrNull(11) ?: 0,
                    type = stmt.getIntOrNull(12) ?: 0,
                    targetValue = stmt.getRealOrNull(13) ?: 0.0,
                    targetType = stmt.getIntOrNull(14) ?: 0,
                    unit = stmt.getTextOrNull(15) ?: "",
                    uuid = stmt.getTextOrNull(16),
                    stepSize = stmt.getRealOrNull(17) ?: 1.0,
                    negativeSince = stmt.getLongOrNull(18),
                    calendarPeriod = stmt.getIntOrNull(19) ?: 0,
                    streakUnit = stmt.getIntOrNull(20) ?: StreakUnit.AUTO_ID,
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
            )
        }
        return result
    }
}
