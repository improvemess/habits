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
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.JointExit
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.JointMember
import org.isoron.uhabits.core.sharing.JointPerson
import org.isoron.uhabits.core.sharing.JointRift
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

    /** The choice was offered already; the banner offers it again. */
    private var asked = false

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
        askAboutExit()
    }

    private fun askAboutExit() {
        val uuid = habit.uuid ?: return
        if (asked || component.jointGroups.pendingExit(uuid) == null) return
        asked = true
        choose()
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
            if (!isDestroyed) {
                render()
                // Only now it may be known that the others are gone
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) askAboutExit()
            }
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

        val exit = component.jointGroups.pendingExit(uuid)
        val endedOn = me?.member?.leftOn
        val over = endedOn != null || exit != null
        if (exit != null) {
            val title = if (exit == JointExit.REMOVED) R.string.joint_removed_title else R.string.joint_alone_title
            body.add(
                ui.banner(
                    Tone.WARN,
                    getString(title, habit.shownName(component.preferences.isPrivateMode)),
                    getString(R.string.joint_exit_text),
                    getString(R.string.joint_exit_choose)
                ) { choose() }
            )
        } else if (endedOn != null) {
            body.add(
                ui.banner(
                    Tone.INFO,
                    getString(R.string.joint_ended_on, friendDay(endedOn)),
                    getString(R.string.joint_ended_note)
                )
            )
        }

        if (!over && me?.member?.dormantSince != null) {
            body.add(
                ui.banner(
                    Tone.WARN,
                    getString(R.string.joint_you_dormant_title),
                    getString(R.string.joint_you_dormant_text),
                    getString(R.string.joint_count_again)
                ) { setDormant(me.member.fingerprint, false) }
            )
        }

        val rifts = if (over) emptyList() else component.jointGroups.rifts(uuid)
        for (rift in rifts) body.add(riftBanner(rift, people))

        val mine = me?.member?.fingerprint
        val missing = people.filter { person ->
            val inRift = rifts.any { person.member.fingerprint in it && mine != null && mine in it }
            person.missingFriendship && !over && !inRift
        }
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
        if (me != null && me.member.countsSince == null && !over) {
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
        body.add(ui.card(*people.map { row(it, over) }.toTypedArray()))
        if (!over) body.add(ui.note(getString(R.string.joint_note)))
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
        // With a pending choice the banner offers it
        if (!over) footer.add(ui.button(getString(R.string.joint_leave), ButtonKind.TEXT) { choose() })
        show(body = body, footerViews = footer, title = getString(R.string.joint_title))
    }

    private fun row(person: JointPerson, over: Boolean): View {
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
        val again = if (!over && invited && member.granted && !person.followed && member.state == JointMember.State.INVITED) {
            ui.rowButton(getString(R.string.joint_send_again), ButtonKind.TEXT) { resend(member.fingerprint) }.apply {
                contentDescription = getString(R.string.joint_send_again_to, name)
            }
        } else {
            null
        }
        val uuid = habit.uuid.orEmpty()
        val changeable = component.jointGroups.canRemove(uuid, member.fingerprint) ||
            component.jointGroups.canSetDormant(uuid, member.fingerprint)
        return ui.row(
            name,
            sublabel = status,
            lead = ui.avatar(name, member.fingerprint),
            tail = again ?: if (changeable) ui.chevron() else null,
            onClick = if (changeable) {
                { memberActions(person) }
            } else {
                null
            }
        )
    }

    /** Set dormant or back, and remove: what the user may do about a member. */
    private fun memberActions(person: JointPerson) {
        val uuid = habit.uuid ?: return
        val member = person.member
        val name = memberName(person)
        val dormant = member.dormantSince != null
        val children = mutableListOf<View>()
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        if (component.jointGroups.canSetDormant(uuid, member.fingerprint)) {
            children.add(ui.note(getString(if (dormant) R.string.joint_back_note else R.string.joint_dormant_note)))
            val label = if (dormant) R.string.joint_count_again else R.string.joint_set_dormant
            children.add(
                ui.button(getString(label), ButtonKind.SECONDARY) {
                    dialog.dismiss()
                    setDormant(member.fingerprint, !dormant)
                }
            )
        }
        if (component.jointGroups.canRemove(uuid, member.fingerprint)) {
            children.add(
                ui.button(getString(R.string.joint_remove), ButtonKind.TEXT) {
                    dialog.dismiss()
                    confirmRemove(person)
                }
            )
        }
        dialog = sheet(name, *children.toTypedArray())
    }

    private fun confirmRemove(person: JointPerson) {
        val uuid = habit.uuid ?: return
        confirmSheet(
            getString(R.string.joint_remove_title, memberName(person)),
            getString(R.string.joint_remove_message),
            null,
            getString(R.string.joint_remove_confirm)
        ) {
            // Somebody else may have changed the group meanwhile
            if (component.jointGroups.canRemove(uuid, person.member.fingerprint)) {
                component.jointGroups.remove(uuid, person.member.fingerprint)
                changed()
            }
        }
    }

    private fun setDormant(fingerprint: String, dormant: Boolean) {
        val uuid = habit.uuid ?: return
        if (!component.jointGroups.canSetDormant(uuid, fingerprint)) return
        component.jointGroups.setDormant(uuid, fingerprint, dormant)
        changed()
    }

    /** Shows a change of the members at once and tells the others. */
    private fun changed() {
        component.jointUpdates.onFetched()
        render()
        refresh()
    }

    /** Two members are no friends any more: somebody has to leave. */
    private fun riftBanner(rift: JointRift, people: List<JointPerson>): View {
        val uuid = habit.uuid.orEmpty()
        val both = people.filter { it.member.fingerprint in rift }
        val options = both.filter { it.isMe || component.jointGroups.canRemove(uuid, it.member.fingerprint) }
        return ui.banner(
            Tone.WARN,
            riftTitle(rift, people),
            getString(R.string.joint_rift_text),
            if (options.isEmpty()) null else getString(R.string.joint_rift_action)
        ) { whoLeaves(options) }
    }

    private fun whoLeaves(options: List<JointPerson>) {
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        val buttons = options.map { person ->
            val label = if (person.isMe) {
                getString(R.string.joint_leave)
            } else {
                getString(R.string.joint_remove_name, memberName(person))
            }
            ui.button(label, ButtonKind.SECONDARY) {
                dialog.dismiss()
                if (person.isMe) choose() else confirmRemove(person)
            }
        }
        dialog = sheet(getString(R.string.joint_rift_action), *buttons.toTypedArray())
    }

    /** "Continue alone" (preselected) or "Just leave"; also when the user is out already. */
    private fun choose() {
        val uuid = habit.uuid ?: return
        val exit = component.jointGroups.pendingExit(uuid)
        val name = habit.shownName(component.preferences.isPrivateMode)
        var continueAlone = true
        val options = ui.column()
        fun showOptions() {
            options.removeAllViews()
            options.addView(
                ui.radioRow(
                    getString(R.string.joint_continue_alone),
                    getString(R.string.joint_continue_alone_note),
                    continueAlone
                ) {
                    continueAlone = true
                    showOptions()
                }
            )
            options.addView(
                ui.radioRow(
                    getString(R.string.joint_just_leave),
                    getString(R.string.joint_just_leave_note),
                    !continueAlone
                ) {
                    continueAlone = false
                    showOptions()
                }
            )
        }
        showOptions()
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        val button = ui.button(
            getString(if (exit == null) R.string.joint_leave_confirm else android.R.string.ok)
        ) {
            dialog.dismiss()
            leave(continueAlone)
        }
        val title = when (exit) {
            null -> getString(R.string.joint_leave_title, name)
            JointExit.REMOVED -> getString(R.string.joint_removed_title, name)
            JointExit.ALONE -> getString(R.string.joint_alone_title, name)
        }
        val message = if (exit == null) R.string.joint_leave_message else R.string.joint_exit_message
        dialog = sheet(title, ui.note(getString(message)), options, button)
    }

    private fun leave(continueAlone: Boolean) {
        // Not the scope of the screen: leaving it must not stop half way.
        background.launch {
            val copy = try {
                component.jointUpdates.leave(habit, continueAlone)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("JointHabitActivity", "Leaving failed", e)
                return@launch
            }
            if (!isDestroyed) {
                if (copy != null) {
                    startActivity(component.intentFactory.startShowHabitActivity(this@JointHabitActivity, copy.id!!))
                }
                finish()
            }
            // Tells the others
            ShareSyncWork.scheduleSync(applicationContext)
            ShareSyncWork.scheduleFriendsSync(applicationContext)
            component.connectJointHabits(applicationContext)
        }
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
