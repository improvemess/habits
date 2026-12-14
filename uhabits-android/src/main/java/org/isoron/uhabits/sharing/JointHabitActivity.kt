/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.JointMember
import org.isoron.uhabits.core.sharing.JointPerson
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone

/** The name of a member as the user knows them. */
fun Context.memberName(person: JointPerson): String = when {
    person.isMe -> getString(R.string.joint_you)
    person.friend != null -> friendName(person.friend!!)
    else -> person.name ?: getString(R.string.joint_unknown_person)
}

/**
 * Connects the members of the joint habits, see [JointGroups.connect], and
 * shows what arrived, see [JointUpdates]; false if it should be tried again
 * later. Keeps looking while a membership has not started.
 */
suspend fun HabitsApplicationComponent.connectJointHabits(context: Context): Boolean {
    val complete = try {
        val complete = jointGroups.connect()
        if (jointGroups.isJoining()) ShareSyncWork.scheduleFriendsWaiting(context)
        complete
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("JointHabits", "Connecting the members failed", e)
        false
    }
    // Also after a failure: what was fetched is shown and told
    return try {
        jointUpdates.onFetched()
        complete
    } catch (e: Exception) {
        Log.w("JointHabits", "Showing what the members did failed", e)
        false
    }
}

/**
 * The members of one joint habit: who counts, what is missing until the own
 * membership starts, and inviting further friends.
 *
 * Opened with the habit's URI as data.
 */
class JointHabitActivity : FriendsScreenActivity() {

    private lateinit var habit: Habit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = intent.data?.let { component.habitList.getById(ContentUris.parseId(it)) }
        if (found == null || !component.jointGroups.isJoint(found)) {
            finish()
            return
        }
        habit = found
        useColorsOf(habit)
    }

    override fun onResume() {
        super.onResume()
        if (!::habit.isInitialized) return
        render()
        refresh()
    }

    private fun refresh() {
        // Not the scope of the screen: leaving it must not stop half way.
        background.launch {
            try {
                component.friendsService.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("JointHabitActivity", "Refreshing failed", e)
            }
            component.connectJointHabits(applicationContext)
            ShareSyncWork.scheduleFriendsSync(applicationContext)
            if (!isDestroyed) render()
        }
    }

    private fun render() {
        val uuid = habit.uuid ?: return
        val people = component.jointGroups.people(uuid)
        val me = people.firstOrNull { it.isMe }
        val body = mutableListOf<View>()
        val pill = ui.pill(habit.name)
        body.add(pill)
        (pill.layoutParams as android.widget.LinearLayout.LayoutParams).bottomMargin = ui.dp(12)

        val missing = people.filter { it.missingFriendship && me?.member?.leftOn == null }
        if (missing.isNotEmpty()) {
            val names = joinNames(missing.map { memberName(it) })
            body.add(
                ui.banner(
                    Tone.WARN,
                    getString(R.string.joint_missing_title, names),
                    getString(R.string.joint_missing_text),
                    getString(R.string.fc_add_friend)
                ) { startActivity(Intent(this, FriendConnectionsActivity::class.java)) }
            )
        }
        if (me != null && me.member.countsSince == null && me.member.leftOn == null) {
            val waiting = people.filter {
                !it.isMe && it.member.leftOn == null &&
                    (it.friend == null || !it.member.granted || it.member.countsSince != null && !it.followed)
            }
            val text = if (waiting.isEmpty()) {
                getString(R.string.joint_waiting_text)
            } else {
                getString(R.string.joint_waiting_for, joinNames(waiting.map { memberName(it) }))
            }
            body.add(ui.banner(Tone.INFO, getString(R.string.joint_waiting_title), text))
        }

        body.add(ui.section(getString(R.string.joint_members)))
        body.add(ui.card(*people.map { row(it) }.toTypedArray()))
        body.add(ui.note(getString(R.string.joint_note)))
        // Nothing to show before the habit is shared.
        if (component.sharingService.sharesOf(habit).isNotEmpty()) {
            body.add(
                ui.card(
                    ui.row(getString(R.string.share_access_title), tail = ui.chevron()) {
                        startActivity(Intent(this, HabitAccessActivity::class.java).setData(intent.data))
                    }
                )
            )
        }

        val footer = mutableListOf<View>()
        val invitable = component.jointGroups.invitable(uuid)
        if (invitable.isNotEmpty()) {
            footer.add(ui.button(getString(R.string.joint_invite), ButtonKind.SECONDARY) { invite(invitable) })
        }
        show(body = body, footerViews = footer, title = getString(R.string.joint_title))
    }

    private fun row(person: JointPerson): View {
        val member = person.member
        val name = memberName(person)
        val since = member.countsSince
        val invited = !person.isMe && since == null && member.leftOn == null && person.friend != null
        val status = when {
            member.leftOn != null -> getString(R.string.joint_left)
            member.dormantSince != null -> getString(R.string.joint_dormant)
            since != null -> getString(R.string.joint_counts_since, friendDay(since))
            person.isMe -> getString(R.string.joint_not_counting)
            person.friend == null -> getString(R.string.joint_not_friends)
            !member.granted -> getString(R.string.joint_invitation_pending)
            person.followed -> getString(R.string.joint_not_counting)
            else -> getString(R.string.joint_invited)
        }
        val again = if (invited && member.granted && !person.followed && member.state == JointMember.State.INVITED) {
            ui.rowButton(getString(R.string.joint_send_again), ButtonKind.TEXT) { resend(member.fingerprint) }.apply {
                contentDescription = getString(R.string.joint_send_again_to, name)
            }
        } else {
            null
        }
        return ui.row(
            name,
            sublabel = status,
            lead = ui.avatar(name, member.fingerprint),
            tail = again
        )
    }

    private fun resend(fingerprint: String) {
        val uuid = habit.uuid ?: return
        scope.launch {
            component.jointGroups.resend(uuid, fingerprint)
            refresh()
        }
    }

    /** A switch per friend who can still be invited, and one button. */
    private fun invite(candidates: List<FriendPin>) {
        val uuid = habit.uuid ?: return
        val free = component.jointGroups.freeSlots(uuid)
        val chosen = mutableSetOf<FriendPin>()
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        val button = ui.button(getString(R.string.joint_invite_action)) {
            dialog.dismiss()
            confirmUnchecked(chosen.toList()) {
                component.jointGroups.invite(uuid, chosen.toList())
                render()
                refresh()
            }
        }
        button.isEnabled = false
        val rows = candidates.map { friend ->
            val name = friendName(friend)
            val toggle = ui.switch(false, getString(R.string.joint_invite_name, name)) { }
            toggle.setOnCheckedChangeListener { _, checked ->
                if (checked && chosen.size >= free) {
                    toggle.isChecked = false
                } else if (checked) {
                    chosen.add(friend)
                } else {
                    chosen.remove(friend)
                }
                button.isEnabled = chosen.isNotEmpty()
            }
            ui.row(name, lead = ui.avatar(name, friend.fingerprint), tail = toggle) { toggle.toggle() }
        }
        dialog = sheet(
            getString(R.string.joint_invite),
            ui.note(getString(R.string.joint_max_members, JointGroups.MAX_MEMBERS)),
            ui.column(*rows.toTypedArray()),
            button
        )
    }

    /** Sharing with a friend who was not checked needs an explicit yes first (section 3.8 of the spec). */
    private fun confirmUnchecked(friends: List<FriendPin>, onConfirm: () -> Unit) {
        val unchecked = friends.filter { !it.verified }.map { friendName(it) }
        if (unchecked.isEmpty()) {
            onConfirm()
            return
        }
        val names = joinNames(unchecked)
        confirmSheet(
            if (unchecked.size == 1) {
                getString(R.string.share_unchecked_title, names)
            } else {
                getString(R.string.share_unchecked_many_title)
            },
            getString(R.string.share_unchecked_message, names),
            null,
            getString(R.string.share_unchecked_confirm),
            onConfirm
        )
    }

    companion object {
        /** Lives as long as the process, so that a started connection is finished. */
        private val background = MainScope()

        fun intent(context: Context, habit: Habit): Intent =
            Intent(context, JointHabitActivity::class.java).setData(Uri.parse(habit.uriString))
    }
}
