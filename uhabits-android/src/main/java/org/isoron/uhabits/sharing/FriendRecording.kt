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
package org.isoron.uhabits.sharing

import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.View
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.DurationPickerDialog
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.OutboundWrite
import org.isoron.uhabits.core.sharing.SharedEntry
import org.isoron.uhabits.core.sharing.SharedHabitMetadata
import org.isoron.uhabits.core.sharing.WriteAck
import org.isoron.uhabits.core.sharing.WriteRequest
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.margins
import org.isoron.uhabits.utils.formatTimeOfDayText
import org.isoron.uhabits.utils.is24HourTimeFormat
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.TimeZone

/** A day of a friend's habit as text: "Today", "Yesterday" or the date. */
fun Context.friendDay(date: LocalDate): String = when (date) {
    getToday() -> getString(R.string.today)
    getToday().minus(1) -> getString(R.string.yesterday)
    else -> shortDate(date)
}

private fun shortDate(date: LocalDate): String {
    val format = DateFormat.getDateInstance(DateFormat.MEDIUM)
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date(date.unixTime))
}

/**
 * Recording entries in a friend's habit (#375): what became of the own entries,
 * the day, and one control by kind of habit. Keeps what was chosen or typed
 * while the screen is rebuilt.
 */
class FriendRecording(
    private val activity: FriendsScreenActivity,
    private val component: HabitsApplicationComponent,
    private val shareId: Long,
    state: Bundle?,
    private val onChoice: () -> Unit,
    private val onRecorded: () -> Unit
) {
    private val ui get() = activity.ui

    /** The chosen day, counted back from today. */
    private var daysBack = state?.getInt(STATE_DAY) ?: 0
    private var earlier = state?.getBoolean(STATE_EARLIER) ?: false
    private var number = state?.getString(STATE_NUMBER).orEmpty()

    /** The picked duration or time of day in minutes. */
    private var minutes = state?.getInt(STATE_MINUTES, NONE) ?: NONE

    fun save(state: Bundle) {
        state.putInt(STATE_DAY, daysBack)
        state.putBoolean(STATE_EARLIER, earlier)
        state.putString(STATE_NUMBER, number)
        state.putInt(STATE_MINUTES, minutes)
    }

    fun writes(share: FriendShare): List<OutboundWrite> =
        component.outboundWriteStore.findByShare(share.serverUrl, share.shareId)

    /** The entries of the last days and those still waiting, newest first; empty if there are none. */
    fun history(share: FriendShare, meta: SharedHabitMetadata, friend: String): List<View> {
        val first = getToday().minus(MAX_DAYS_BACK)
        val rows = writes(share)
            .filter { it.isPending || !it.date.isOlderThan(first) }
            .asReversed()
            .map { write ->
                ui.row(
                    status(write, friend),
                    label = "${activity.friendDay(write.date)} · ${describe(write, meta)}",
                    sublabel = explanation(write, friend)
                )
            }
        if (rows.isEmpty()) return emptyList()
        return listOf(ui.section(activity.getString(R.string.write_your_entries)), ui.card(*rows.toTypedArray()))
    }

    private fun status(write: OutboundWrite, friend: String): String = when (write.status) {
        null -> if (write.submittedAt == null) {
            activity.getString(R.string.write_sent_later)
        } else {
            activity.getString(R.string.write_waiting, friend)
        }
        WriteAck.Status.APPLIED -> activity.getString(R.string.write_saved)
        WriteAck.Status.UNDONE -> activity.getString(R.string.write_undone)
        WriteAck.Status.REJECTED,
        WriteAck.Status.CONFLICT,
        WriteAck.Status.SUPERSEDED,
        WriteAck.Status.EXPIRED -> activity.getString(R.string.write_not_saved)
    }

    /** Why an entry is not saved or undone; null otherwise. */
    private fun explanation(write: OutboundWrite, friend: String): String? = when (write.status) {
        null, WriteAck.Status.APPLIED -> null
        WriteAck.Status.UNDONE -> activity.getString(R.string.write_reason_undone, friend)
        WriteAck.Status.CONFLICT -> activity.getString(R.string.write_reason_conflict, friend)
        WriteAck.Status.SUPERSEDED -> activity.getString(R.string.write_reason_superseded)
        WriteAck.Status.EXPIRED -> activity.getString(R.string.write_reason_expired, friend)
        WriteAck.Status.REJECTED -> when (write.reason) {
            WriteAck.Reason.NOT_ALLOWED -> activity.getString(R.string.write_reason_not_allowed, friend)
            WriteAck.Reason.DATE -> activity.getString(R.string.write_reason_date)
            else -> activity.getString(R.string.write_reason_other, friend)
        }
    }

    private fun describe(write: OutboundWrite, meta: SharedHabitMetadata): String {
        val value = write.entry.value
        return when (write.entry.state) {
            SharedEntry.State.YES -> activity.getString(R.string.write_done)
            SharedEntry.State.NO -> activity.getString(R.string.write_not_done)
            SharedEntry.State.VALUE -> {
                val text = when (meta.kind) {
                    HabitEvent.Kind.DURATION -> DurationFormat.format(value!!)
                    HabitEvent.Kind.TIME_OF_DAY -> formatTimeOfDayText(activity, value!!.toInt())
                    else -> "${DecimalFormat("#.###").format(value!!)} ${meta.unit}".trim()
                }
                if (write.op == WriteRequest.Op.ADD) "+$text" else text
            }
            SharedEntry.State.UNKNOWN, SharedEntry.State.SKIP -> activity.getString(R.string.write_removed)
        }
    }

    /** The choice of the day and the control for the kind of the habit. */
    fun controls(share: FriendShare, meta: SharedHabitMetadata, friend: String): List<View> {
        val views = mutableListOf<View>(ui.section(activity.getString(R.string.write_day)), days(friend))
        when (meta.kind) {
            HabitEvent.Kind.YES_NO -> yesNo(views, share)
            HabitEvent.Kind.MEASURABLE, HabitEvent.Kind.RECORD_ONLY -> amount(views, meta)
            HabitEvent.Kind.DURATION -> picked(
                views,
                label = activity.getString(R.string.duration_pick),
                value = DurationFormat.format(maxOf(minutes, 0).toDouble())
            ) { DurationPickerDialog.show(activity, maxOf(minutes, 0)) { choose(it) } }
            HabitEvent.Kind.TIME_OF_DAY -> picked(
                views,
                label = activity.getString(R.string.write_time),
                value = if (minutes == NONE) {
                    activity.getString(R.string.time_of_day_pick)
                } else {
                    formatTimeOfDayText(activity, minutes % MINUTES_PER_DAY)
                }
            ) { pickTime() }
        }
        return views
    }

    private fun days(friend: String): View {
        val today = getToday()
        val mayNot = activity.getString(R.string.write_may_not_allow, friend)
        val offsets = 0..(if (earlier) MAX_DAYS_BACK else 1)
        val rows = offsets.map { offset ->
            val date = today.minus(offset)
            ui.radioRow(
                activity.friendDay(date),
                if (offset > 1) mayNot else shortDate(date),
                offset == daysBack
            ) {
                daysBack = offset
                onChoice()
            }
        }.toMutableList()
        if (!earlier) {
            rows.add(
                ui.row(activity.getString(R.string.write_earlier_day), sublabel = mayNot, tail = ui.chevron()) {
                    earlier = true
                    onChoice()
                }
            )
        }
        return ui.card(*rows.toTypedArray())
    }

    private fun yesNo(views: MutableList<View>, share: FriendShare) {
        views.add(ui.button(activity.getString(R.string.write_done)) { record(SharedEntry(SharedEntry.State.YES)) })
        views.add(
            ui.button(activity.getString(R.string.write_not_done), ButtonKind.SECONDARY) {
                record(SharedEntry(SharedEntry.State.NO))
            }.apply { margins(top = 8) }
        )
        val date = getToday().minus(daysBack)
        val own = writes(share).lastOrNull {
            it.date == date && (it.isPending || it.status == WriteAck.Status.APPLIED)
        }
        if (own != null && own.entry.state != SharedEntry.State.UNKNOWN) {
            views.add(
                ui.button(activity.getString(R.string.write_remove), ButtonKind.TEXT) {
                    record(SharedEntry(SharedEntry.State.UNKNOWN))
                }.apply { margins(top = 8) }
            )
        }
    }

    private fun amount(views: MutableList<View>, meta: SharedHabitMetadata) {
        val label = meta.unit.ifBlank { activity.getString(R.string.write_value) }
        val (row, input) = ui.inputRow(label, number, "")
        val separator = DecimalFormatSymbols.getInstance().decimalSeparator
        input.keyListener = DigitsKeyListener.getInstance("0123456789$separator")
        input.setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                number = s?.toString().orEmpty()
            }
        })

        fun send(op: WriteRequest.Op) {
            val value = number.replace(separator, '.').toDoubleOrNull()
            val tooSmall = op == WriteRequest.Op.ADD && value == 0.0
            if (value == null || value !in 0.0..WriteRequest.MAX_VALUE || tooSmall) {
                input.error = activity.getString(R.string.write_invalid_value)
                return
            }
            number = ""
            record(SharedEntry(SharedEntry.State.VALUE, value), op)
        }

        views.add(ui.card(row))
        views.add(ui.button(activity.getString(R.string.write_add)) { send(WriteRequest.Op.ADD) })
        views.add(
            ui.button(activity.getString(R.string.write_set_total), ButtonKind.SECONDARY) { send(WriteRequest.Op.SET) }
                .apply { margins(top = 8, bottom = 12) }
        )
    }

    /** A value that is chosen in a picker, then saved. */
    private fun picked(views: MutableList<View>, label: String, value: String, pick: () -> Unit) {
        views.add(ui.card(ui.row(value, label = label, tail = ui.chevron(), onClick = pick)))
        val save = ui.button(activity.getString(R.string.save)) {
            val chosen = minutes
            minutes = NONE
            record(SharedEntry(SharedEntry.State.VALUE, chosen.toDouble()))
        }
        save.isEnabled = minutes != NONE
        views.add(save)
    }

    private fun pickTime() {
        val start = if (minutes == NONE) DEFAULT_TIME else minutes % MINUTES_PER_DAY
        TimePickerDialog(
            activity,
            { _, hour, minute -> choose(hour * 60 + minute) },
            start / 60,
            start % 60,
            is24HourTimeFormat(activity)
        ).show()
    }

    private fun choose(value: Int) {
        minutes = value
        onChoice()
    }

    /** Queues the entry; the share is read again, as the permission may be gone by now. */
    private fun record(entry: SharedEntry, op: WriteRequest.Op = WriteRequest.Op.SET) {
        val share = component.friendsService.friendShares().firstOrNull { it.id == shareId }
        if (share != null && share.canWrite && share.status == FriendShare.Status.ACTIVE) {
            component.writeSender.submit(share, getToday().minus(daysBack), op, entry)
        }
        onRecorded()
    }

    private companion object {
        /** Up to 7 days including today. */
        const val MAX_DAYS_BACK = 6
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_TIME = 12 * 60
        const val NONE = -1
        const val STATE_DAY = "recordDay"
        const val STATE_EARLIER = "recordEarlier"
        const val STATE_NUMBER = "recordNumber"
        const val STATE_MINUTES = "recordMinutes"
    }
}
