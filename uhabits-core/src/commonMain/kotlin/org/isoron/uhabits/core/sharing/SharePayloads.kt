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
package org.isoron.uhabits.core.sharing

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.events.HabitEventFactory
import org.isoron.uhabits.core.events.HabitSnapshot
import org.isoron.uhabits.core.events.PausePeriod
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.Membership
import kotlin.math.roundToInt

/** A shared habit as friends see it. */
data class SharedHabitMetadata(
    val name: String,
    val description: String,
    val category: String,
    /** Index into the app's color palette. */
    val color: Int,
    val frequencyNumerator: Int,
    val frequencyDenominator: Int,
    val habitType: HabitEvent.Type,
    val unit: String,
    /** Target value (numerical habits only, null otherwise). */
    val target: Double?,
    /** Target type (numerical habits only, null otherwise). */
    val targetType: HabitEvent.TargetType?,
    /** Upper bound of a between target; [target] is the lower bound (see #224). */
    val targetUpper: Double? = null,
    /** First day that is shared; friends show the days before it as neutral. */
    val historyStart: LocalDate,
    /** First day an avoided ("negative") habit counts as done; null for normal habits. */
    val negativeSince: LocalDate? = null,
    /** Weekly goals count per calendar week instead of per rolling 7 days. */
    val calendarPeriod: Boolean = false,
    val countDays: Boolean = false,
    val recordOnly: Boolean = false,
    val frequencyUnit: Int? = null,
    val intervalMode: Int = 0,
    /** Paused periods (without their private titles). */
    val pauses: List<PausePeriod> = emptyList(),
    /** What can be recorded; tells a time of day from a duration. */
    val kind: HabitEvent.Kind = HabitEvent.Kind.of(habitType),
    /** Set for habits that are done together (see [JointSync]). */
    val joint: JointMetadata? = null
) {
    companion object {
        fun from(snapshot: HabitSnapshot, historyStart: LocalDate) = SharedHabitMetadata(
            name = snapshot.name,
            description = snapshot.description,
            category = snapshot.category,
            color = snapshot.color,
            frequencyNumerator = snapshot.frequencyNumerator,
            frequencyDenominator = snapshot.frequencyDenominator,
            frequencyUnit = snapshot.frequencyUnit,
            intervalMode = snapshot.intervalMode,
            habitType = snapshot.habitType,
            unit = snapshot.unit,
            target = snapshot.target,
            targetType = snapshot.targetType,
            targetUpper = snapshot.targetUpper,
            historyStart = historyStart,
            negativeSince = snapshot.negativeSince,
            calendarPeriod = snapshot.calendarPeriod,
            countDays = snapshot.countDays,
            recordOnly = snapshot.recordOnly,
            pauses = snapshot.pauses,
            kind = snapshot.kind
        )
    }
}

/** Builds the metadata to publish for a shared habit, see [JointSync]. */
fun interface ShareMetadataSource {
    fun metadataOf(habit: Habit, historyStart: LocalDate): SharedHabitMetadata

    /** Whether no more entries of [habit] are shared, e.g. because the user left its joint habit. */
    fun isFrozen(habit: Habit): Boolean = false

    companion object {
        /** The habit alone. */
        val PLAIN = ShareMetadataSource { habit, historyStart ->
            SharedHabitMetadata.from(HabitEventFactory.snapshot(habit), historyStart)
        }
    }
}

/**
 * One day of a shared habit, as entered by its owner. Only manual entries are
 * shared: friends compute automatic check marks, streaks and scores from these
 * and the frequency themselves. Notes are never shared.
 */
data class SharedEntry(val state: State, val value: Double? = null, val joint: JointDay? = null) {
    enum class State {
        YES,
        NO,
        SKIP,

        /** No entry (e.g. the owner removed it). */
        UNKNOWN,

        /** A numerical habit with a known [value]. */
        VALUE
    }

    init {
        require((state == State.VALUE) == (value != null)) { "value is set exactly for VALUE" }
    }

    /** The value as stored in [Entry.value]. */
    fun toEntryValue(): Int = when (state) {
        State.YES -> Entry.YES_MANUAL
        State.NO -> Entry.NO
        State.SKIP -> Entry.SKIP
        State.UNKNOWN -> Entry.UNKNOWN
        State.VALUE -> (value!! * 1000).roundToInt()
    }

    companion object {
        /** Converts an original (not computed) [Entry.value] of a habit of [type]. */
        fun fromEntryValue(entryValue: Int, type: HabitEvent.Type): SharedEntry = when {
            entryValue == Entry.UNKNOWN -> SharedEntry(State.UNKNOWN)
            entryValue == Entry.SKIP -> SharedEntry(State.SKIP)
            type == HabitEvent.Type.NUMERICAL -> SharedEntry(State.VALUE, entryValue / 1000.0)
            entryValue == Entry.YES_MANUAL -> SharedEntry(State.YES)
            entryValue == Entry.NO -> SharedEntry(State.NO)
            // Automatic check marks are recomputed by friends.
            else -> SharedEntry(State.UNKNOWN)
        }
    }
}

/**
 * What all members of a joint habit did in one unit, sent with an entry of the
 * publisher (see `docs/design/friends/JOINT_HABITS.md`). Members who are
 * excused from the unit are not counted.
 */
data class JointDay(
    val done: Boolean,
    val doneCount: Int,
    val memberCount: Int,
    /** First and last day of a week, month or year unit; both null for the unit of one day. */
    val from: LocalDate? = null,
    val to: LocalDate? = null
)

class SharePayloadException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The plaintext format of what is shared, before [ShareCipher] encrypts it:
 * compact JSON with a version field `v`. Unknown fields are ignored, so later
 * versions of the app can add fields without breaking older ones; a payload
 * with another `v` is rejected.
 *
 * Metadata, e.g.:
 * `{"v":1,"name":"Run","description":"","category":"",
 *   "color":3,"freqNum":3,"freqDen":7,"type":"YES_NO","kind":"YES_NO","unit":"","historyStart":"2026-11-24"}`
 *
 * `kind` is `YES_NO`, `MEASURABLE`, `DURATION`, `TIME_OF_DAY` or `RECORD_ONLY`.
 * It is optional: without it, or with a value this version does not know, it
 * follows from `type`.
 *
 * Optional: `"negativeSince":"2026-11-01"` for avoided habits and
 * `"calendarPeriod":true` for weekly goals per calendar week,
 * `"pauses":[{"start":"2026-12-20","end":"2027-01-02"}]` for paused periods
 * (their titles stay private). `joint` describes a habit that is done together,
 * see [JointMetadata].
 *
 * Entry, e.g. `{"v":1,"state":"YES"}` or `{"v":1,"state":"VALUE","value":2.5}`.
 * Entries of joint habits may carry the joint result, see [JointDay]:
 * `{"v":1,"state":"UNKNOWN","joint":{"done":false,"doneCount":1,"memberCount":2}}`.
 */
object SharePayloads {
    const val VERSION = 1
    private const val MAX_MEMBER_NAME = 40

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodeMetadata(metadata: SharedHabitMetadata): String = json.encodeToString(
        MetadataV1.serializer(),
        MetadataV1(
            name = metadata.name,
            description = metadata.description,
            category = metadata.category,
            color = metadata.color,
            freqNum = metadata.frequencyNumerator,
            freqDen = metadata.frequencyDenominator,
            freqUnit = metadata.frequencyUnit,
            intervalMode = metadata.intervalMode.takeIf { it != 0 },
            type = metadata.habitType.name,
            kind = metadata.kind.name,
            unit = metadata.unit,
            target = metadata.target,
            targetType = metadata.targetType?.name,
            targetUpper = metadata.targetUpper,
            historyStart = metadata.historyStart.toCSVString(),
            negativeSince = metadata.negativeSince?.toCSVString(),
            calendarPeriod = if (metadata.calendarPeriod) true else null,
            countDays = if (metadata.countDays) true else null,
            recordOnly = if (metadata.recordOnly) true else null,
            pauses = metadata.pauses.takeIf { it.isNotEmpty() }?.map {
                PauseV1(it.start.toCSVString(), it.end.toCSVString())
            },
            joint = metadata.joint?.let { encodeJoint(it) }
        )
    )

    /** @throws SharePayloadException if [encoded] is not valid metadata of [VERSION]. */
    fun decodeMetadata(encoded: String): SharedHabitMetadata = decoding {
        val m = json.decodeFromString(MetadataV1.serializer(), encoded)
        checkVersion(m.v)
        require(m.freqNum > 0 && m.freqDen > 0) { "invalid frequency" }
        val type = HabitEvent.Type.valueOf(m.type)
        SharedHabitMetadata(
            name = m.name,
            description = m.description,
            category = m.category,
            color = m.color,
            frequencyNumerator = m.freqNum,
            frequencyDenominator = m.freqDen,
            frequencyUnit = m.freqUnit,
            intervalMode = m.intervalMode ?: 0,
            habitType = type,
            kind = HabitEvent.Kind.values().firstOrNull { it.name == m.kind } ?: HabitEvent.Kind.of(type),
            unit = m.unit,
            target = m.target,
            targetType = m.targetType?.let { HabitEvent.TargetType.valueOf(it) },
            targetUpper = m.targetUpper,
            historyStart = parseDate(m.historyStart),
            negativeSince = m.negativeSince?.let { parseDate(it) },
            calendarPeriod = m.calendarPeriod == true,
            countDays = m.countDays == true,
            recordOnly = m.recordOnly == true,
            pauses = m.pauses.orEmpty().map { pause ->
                val start = parseDate(pause.start)
                val end = parseDate(pause.end)
                require(!end.isOlderThan(start)) { "pause ends before it starts" }
                PausePeriod(start, end)
            },
            joint = m.joint?.let { decodeJoint(it) }
        )
    }

    private fun encodeJoint(joint: JointMetadata) = JointV1(
        id = joint.id,
        since = joint.since.toCSVString(),
        createdBy = joint.createdBy,
        rev = joint.rev,
        updatedAt = joint.updatedAt,
        by = joint.by,
        cheatDays = joint.cheatDays,
        dueDays = joint.dueDays,
        weeklyPlan = joint.weeklyPlan,
        streakUnit = joint.streakUnit,
        firstWeekday = joint.firstWeekday,
        members = joint.members.map {
            MemberV1(
                it.fp,
                it.server,
                it.since?.toCSVString(),
                it.left?.toCSVString(),
                it.dormant.takeIf { spans -> spans.isNotEmpty() }?.map { span ->
                    DormancyV1(span.since.toCSVString(), span.until?.toCSVString(), span.changedAt, span.changedBy)
                },
                it.name,
                it.earlier.takeIf { periods -> periods.isNotEmpty() }?.map { period ->
                    PeriodV1(period.since.toCSVString(), period.left?.toCSVString())
                }
            )
        },
        apart = joint.apart.takeIf { it.isNotEmpty() }
    )

    private fun decodeJoint(j: JointV1): JointMetadata {
        require(j.firstWeekday in 1..7) { "invalid first weekday" }
        return JointMetadata(
            id = j.id,
            since = parseDate(j.since),
            createdBy = j.createdBy,
            rev = j.rev,
            updatedAt = j.updatedAt,
            by = j.by,
            cheatDays = j.cheatDays,
            dueDays = j.dueDays,
            weeklyPlan = j.weeklyPlan,
            streakUnit = j.streakUnit,
            firstWeekday = j.firstWeekday,
            members = j.members.map { m ->
                JointMetadataMember(
                    fp = m.fp,
                    server = m.server,
                    since = m.since?.let { parseDate(it) },
                    left = m.left?.let { parseDate(it) },
                    dormant = m.dormant.orEmpty().map { span ->
                        Dormancy(parseDate(span.since), span.until?.let { parseDate(it) }, span.at, span.by)
                    },
                    name = m.name?.take(MAX_MEMBER_NAME),
                    earlier = m.earlier.orEmpty().map { period ->
                        Membership(parseDate(period.since), period.left?.let { parseDate(it) })
                    }
                )
            },
            apart = j.apart.orEmpty()
        )
    }

    fun encodeEntry(entry: SharedEntry): String = json.encodeToString(
        EntryV1.serializer(),
        EntryV1(state = entry.state.name, value = entry.value, joint = entry.joint?.let { jointDayV1(it) })
    )

    /** @throws SharePayloadException if [encoded] is not a valid entry of [VERSION]. */
    fun decodeEntry(encoded: String): SharedEntry = decoding {
        val e = json.decodeFromString(EntryV1.serializer(), encoded)
        checkVersion(e.v)
        SharedEntry(SharedEntry.State.valueOf(e.state), e.value, e.joint?.let { jointDay(it) })
    }

    /** The `joint` object of an entry on its own, as [ShareStore] keeps it. */
    fun encodeJointDay(day: JointDay): String = json.encodeToString(JointDayV1.serializer(), jointDayV1(day))

    /** @throws SharePayloadException */
    fun decodeJointDay(encoded: String): JointDay = decoding {
        jointDay(json.decodeFromString(JointDayV1.serializer(), encoded))
    }

    private fun jointDayV1(day: JointDay) = JointDayV1(
        day.done,
        day.doneCount,
        day.memberCount,
        day.from?.toCSVString(),
        day.to?.toCSVString()
    )

    private fun jointDay(j: JointDayV1) = JointDay(
        j.done,
        j.doneCount,
        j.memberCount,
        j.from?.let { parseDate(it) },
        j.to?.let { parseDate(it) }
    )

    suspend fun sealMetadata(key: ShareKey, shareId: String, metadata: SharedHabitMetadata): String =
        ShareCipher.sealText(key, encodeMetadata(metadata), ShareContext.metadata(shareId))

    /** @throws ShareDecryptionException or [SharePayloadException]. */
    suspend fun openMetadata(key: ShareKey, shareId: String, sealed: String): SharedHabitMetadata =
        decodeMetadata(ShareCipher.openText(key, sealed, ShareContext.metadata(shareId)))

    suspend fun sealEntry(key: ShareKey, shareId: String, date: LocalDate, entry: SharedEntry): String =
        ShareCipher.sealText(key, encodeEntry(entry), ShareContext.entry(shareId, date))

    /** @throws ShareDecryptionException or [SharePayloadException]. */
    suspend fun openEntry(key: ShareKey, shareId: String, date: LocalDate, sealed: String): SharedEntry =
        decodeEntry(ShareCipher.openText(key, sealed, ShareContext.entry(shareId, date)))

    private fun checkVersion(v: Int) {
        if (v != VERSION) throw SharePayloadException("Unsupported payload version $v")
    }

    private val DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    internal fun parseDate(s: String): LocalDate {
        val (y, m, d) = DATE_REGEX.matchEntire(s)?.destructured
            ?: throw IllegalArgumentException("invalid date")
        val date = LocalDate(y.toInt(), m.toInt(), d.toInt())
        require(date.toCSVString() == s) { "invalid date" }
        return date
    }

    private inline fun <T> decoding(block: () -> T): T = try {
        block()
    } catch (e: SharePayloadException) {
        throw e
    } catch (e: SerializationException) {
        throw SharePayloadException("Malformed payload", e)
    } catch (e: IllegalArgumentException) {
        throw SharePayloadException("Invalid payload: ${e.message}", e)
    }

    @Serializable
    private data class MetadataV1(
        val v: Int = VERSION,
        val name: String,
        val description: String = "",
        val category: String = "",
        val color: Int,
        val freqNum: Int,
        val freqDen: Int,
        val type: String,
        val kind: String? = null,
        val unit: String = "",
        val target: Double? = null,
        val targetType: String? = null,
        val targetUpper: Double? = null,
        val historyStart: String,
        // Optional since the start of v1; omitted for normal habits.
        val negativeSince: String? = null,
        val calendarPeriod: Boolean? = null,
        val countDays: Boolean? = null,
        val recordOnly: Boolean? = null,
        val freqUnit: Int? = null,
        val intervalMode: Int? = null,
        val pauses: List<PauseV1>? = null,
        val joint: JointV1? = null
    )

    @Serializable
    private data class JointV1(
        val id: String,
        val since: String,
        val createdBy: String,
        val rev: Long,
        val updatedAt: Long,
        val by: String,
        val cheatDays: String,
        val dueDays: String = "",
        val weeklyPlan: String = "",
        val streakUnit: Int = -1,
        val firstWeekday: Int,
        val members: List<MemberV1> = emptyList(),
        val apart: List<String>? = null
    )

    @Serializable
    private data class MemberV1(
        val fp: String,
        val server: String,
        val since: String? = null,
        val left: String? = null,
        val dormant: List<DormancyV1>? = null,
        val name: String? = null,
        val earlier: List<PeriodV1>? = null
    )

    @Serializable
    private data class PeriodV1(val since: String, val left: String? = null)

    @Serializable
    private data class DormancyV1(val since: String, val until: String? = null, val at: Long = 0, val by: String = "")

    @Serializable
    private data class PauseV1(val start: String, val end: String)

    @Serializable
    private data class EntryV1(
        val v: Int = VERSION,
        val state: String,
        val value: Double? = null,
        val joint: JointDayV1? = null
    )

    @Serializable
    private data class JointDayV1(
        val done: Boolean,
        val doneCount: Int,
        val memberCount: Int,
        val from: String? = null,
        val to: String? = null
    )
}
