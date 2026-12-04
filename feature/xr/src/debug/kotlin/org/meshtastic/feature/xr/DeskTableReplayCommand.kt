/*
 * Copyright (c) 2026 Meshtastic LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.meshtastic.feature.xr

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/** Recording controls exist only in the debug variant. All actions call the table's gesture handlers. */
sealed interface DeskTableReplayCommand {
    data class Place(val x: Float = DEFAULT_PLACE_X, val y: Float = DEFAULT_PLACE_Y) : DeskTableReplayCommand

    data class Link(val from: Long = 1, val to: Long = DEFAULT_LINK_TO) : DeskTableReplayCommand

    data object Relay : DeskTableReplayCommand
}

@Suppress("CompositionLocalAllowlist") // Debug-only injection of recording commands.
val LocalDeskTableReplayCommands = staticCompositionLocalOf<Flow<DeskTableReplayCommand>?> { null }

fun deskTableReplayNodes() = PEAKS

internal fun deskTableLog(message: String) {
    Log.i("DeskTable", message)
}

@Composable
internal fun DeskTableAutomation(callbacks: DeskTableCallbacks) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val commands = LocalDeskTableReplayCommands.current
    val current by rememberUpdatedState(callbacks)
    LaunchedEffect(commands, lifecycle) {
        commands?.collectLatest { command ->
            val receivedAt = current.frame()
            // Launch intents may arrive before the first tracking frame or while the terrain is being built.
            repeat(COMMAND_ATTEMPTS) {
                val ready = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current.frame() > receivedAt
                val completed =
                    ready &&
                        when (command) {
                            is DeskTableReplayCommand.Place -> current.place(command.x, command.y)
                            is DeskTableReplayCommand.Link -> current.link(command.from, command.to)
                            DeskTableReplayCommand.Relay -> current.relay()
                        }
                if (completed) return@collectLatest
                delay(COMMAND_RETRY_MS)
            }
            Log.w("DeskTable", "Command timed out waiting for tracking, placement or a visible terrain surface")
        }
    }
}

private const val COMMAND_ATTEMPTS = 300
private const val COMMAND_RETRY_MS = 100L

private const val DEFAULT_PLACE_X = 0.5f
private const val DEFAULT_PLACE_Y = 0.6f
private const val DEFAULT_LINK_TO = 3L
