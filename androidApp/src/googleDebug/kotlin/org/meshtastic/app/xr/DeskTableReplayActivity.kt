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
package org.meshtastic.app.xr

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.view.WindowCompat
import io.github.sceneview.ar.replay.ARReplayProbe
import io.github.sceneview.ar.replay.LocalARSessionProbe
import kotlinx.coroutines.flow.MutableSharedFlow
import org.meshtastic.app.di.AndroidAppMainAccessors
import org.meshtastic.core.common.di.graphAccessor
import org.meshtastic.core.ui.theme.AppTheme
import org.meshtastic.feature.xr.ArTerrainTable
import org.meshtastic.feature.xr.ContourUnits
import org.meshtastic.feature.xr.DeskTableReplayCommand
import org.meshtastic.feature.xr.LocalDeskTableReplayCommands
import org.meshtastic.feature.xr.deskTableReplayNodes
import java.io.File
import java.io.IOException

/** Google debug only: a standalone table, without onboarding, a radio, or changes to the main activity. */
class DeskTableReplayActivity : ComponentActivity() {
    private val commands = MutableSharedFlow<DeskTableReplayCommand>(replay = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dataset =
            try {
                playbackFile(intent.getStringExtra("ar_playback_file"))
            } catch (_: IllegalArgumentException) {
                Log.e(
                    "DeskTable",
                    "Playback file must be a readable absolute path inside this app's external files directory",
                )
                finish()
                return
            } catch (_: IOException) {
                Log.e("DeskTable", "Playback file could not be opened")
                finish()
                return
            }
        val probe = ARReplayProbe(playbackDataset = dataset)
        val dispatcher = graphAccessor<AndroidAppMainAccessors>().coroutineDispatchers.default
        WindowCompat.enableEdgeToEdge(window)
        addOnNewIntentListener(::dispatchCommand)
        dispatchCommand(intent)
        setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalARSessionProbe provides probe,
                    LocalDeskTableReplayCommands provides commands,
                ) {
                    ArTerrainTable(
                        nodes = deskTableReplayNodes(),
                        imagery = emptyList(),
                        buildings = null,
                        route = null,
                        contourUnits = ContourUnits.Metric,
                        buildDispatcher = dispatcher,
                        demo = true,
                        onDismiss = ::finish,
                    )
                }
            }
        }
    }

    private fun playbackFile(path: String?): File? {
        if (path == null) return null // Also useful for recording a live placement check.
        val file = File(path)
        val directory = requireNotNull(getExternalFilesDir(null)).canonicalFile
        require(file.isAbsolute)
        val canonical = file.canonicalFile
        require(canonical.toPath().startsWith(directory.toPath()) && canonical.isFile && canonical.canRead())
        return canonical
    }

    private fun dispatchCommand(intent: Intent) {
        val command =
            when (intent.getStringExtra("ar_action")) {
                "place" ->
                    DeskTableReplayCommand.Place(
                        intent.getFloatExtra("ar_x", DEFAULT_PLACE_X).coerceIn(0f, 1f),
                        intent.getFloatExtra("ar_y", DEFAULT_PLACE_Y).coerceIn(0f, 1f),
                    )

                "link" ->
                    DeskTableReplayCommand.Link(
                        intent.getLongExtra("ar_from", 1),
                        intent.getLongExtra("ar_to", DEFAULT_LINK_TO),
                    )

                "relay" -> DeskTableReplayCommand.Relay

                else -> return
            }
        commands.tryEmit(command)
    }

    private companion object {
        const val DEFAULT_LINK_TO = 3L
        const val DEFAULT_PLACE_X = 0.5f
        const val DEFAULT_PLACE_Y = 0.6f
    }
}
