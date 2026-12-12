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
package org.isoron.uhabits.core.commands

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.tasks.Task
import org.isoron.uhabits.core.tasks.TaskRunner

@AppScope
@Inject
open class CommandRunner(
    private val taskRunner: TaskRunner
) {
    private val listeners: MutableList<Listener> = mutableListOf()

    /**
     * Commands run one at a time, in the order they were started. They share prepared statements
     * and replace an entry by deleting and inserting it, so two of them at once (for example two
     * quick taps on the same check mark) could insert the same day twice and crash.
     */
    private val executionLock = Mutex()

    open fun run(command: Command) {
        taskRunner.execute(
            object : Task {
                override suspend fun doInBackground() {
                    executionLock.withLock { command.run() }
                }
                override fun onPostExecute() {
                    notifyListeners(command)
                }
            }
        )
    }

    /**
     * Runs [block] while no other command runs, for callers that must look at the data and change
     * it in one step. [block] runs its command itself and returns it, or null if it changed
     * nothing; listeners hear of it as after [run]. Returns once they did.
     */
    open suspend fun runExclusively(block: () -> Command?) {
        val done = CompletableDeferred<Unit>()
        taskRunner.execute(
            object : Task {
                private var outcome: Result<Command?> = Result.success(null)

                override suspend fun doInBackground() {
                    outcome = runCatching { executionLock.withLock { block() } }
                }

                override fun onPostExecute() {
                    outcome.onSuccess { command ->
                        command?.let { notifyListeners(it) }
                        done.complete(Unit)
                    }.onFailure { done.completeExceptionally(it) }
                }
            }
        )
        done.await()
    }

    open fun addListener(l: Listener) {
        listeners.add(l)
    }

    open fun notifyListeners(command: Command) {
        for (l in listeners) l.onCommandFinished(command)
    }

    open fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    interface Listener {
        fun onCommandFinished(command: Command)
    }
}
