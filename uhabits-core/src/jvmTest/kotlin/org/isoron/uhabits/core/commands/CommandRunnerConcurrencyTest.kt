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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import org.isoron.uhabits.core.tasks.CoroutineTaskRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Commands write to the database through shared prepared statements and replace an entry by
 * deleting and inserting it. Two of them running at the same time (for example two quick taps on
 * the same check mark) can both insert the same day and violate the unique constraint of the
 * entries, which crashed the app.
 */
class CommandRunnerConcurrencyTest {
    @Test
    fun commandsRunOneAtATime() {
        // Like in the app: one thread starts the tasks, the work runs on a pool of threads
        val mainThread = Executors.newSingleThreadExecutor()
        try {
            val taskRunner = CoroutineTaskRunner(mainThread.asCoroutineDispatcher(), Dispatchers.Default)
            val runner = CommandRunner(taskRunner)
            val running = AtomicInteger(0)
            val most = AtomicInteger(0)
            val finished = CountDownLatch(10)

            repeat(10) {
                runner.run(
                    object : Command {
                        override fun run() {
                            most.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
                            Thread.sleep(20)
                            running.decrementAndGet()
                            finished.countDown()
                        }
                    }
                )
            }

            assertTrue(finished.await(30, TimeUnit.SECONDS), "all commands finish")
            assertEquals(1, most.get(), "commands never overlap")
        } finally {
            mainThread.shutdownNow()
        }
    }
}
