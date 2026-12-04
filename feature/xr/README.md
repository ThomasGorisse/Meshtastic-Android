# `:feature:xr`

## Overview

The `:feature:xr` module holds the Android XR support on Jetpack XR (`androidx.xr.compose`, `scenecore`, `runtime`).

- `SpatialShell` wraps `MainScreen`. In Home Space it draws the app as is, plus a button at the bottom start of the window that enters Full Space. In Full Space it keeps the app as the main panel at its Home Space size and adds an orbiter below it with a button to go back and one for the terrain map.
- Phones, tablets and desktop see no change: everything is gated on `LocalSpatialCapabilities` and `LocalSession`.

**Target: Android only, google flavor only** (not KMP — uses the `meshtastic.android.library` + `meshtastic.android.library.compose` convention plugins). Jetpack XR depends on ARCore (`com.google.ar:core`) and a prebuilt native renderer (`com.google.ar:impress`), so `androidApp` takes this module with `googleImplementation` and the fdroid flavor's `AppSpatialShell` is a pass-through.

## Device model in your space

`spatialDeviceModelViewer` is the headset's `DeviceModelArViewer`: "View in your space" asks for Full Space and stands the model in the main panel's plane past its right edge, at real size. The flasher's models are in meters, so the only scaling is undoing the main panel's own scale. Off XR it delegates to the phone's ARCore viewer.

- The banana is a separate entity under the device, on its left, so it moves with the device and toggling it does not reload the device.
- The device's live screen is a panel on its display glass, fed by the mirror frames the phone views use. It is made at 512 px and scaled to the glass, and draws without bitmap smoothing.
- Entities are disposed before the models they borrow: the native side aborts if a model is released while an entity holds it.

## Terrain map

The orbiter's map button shows the mesh's ground as a turning table beside the app: a `CustomMesh` heightfield built from Mapterhorn tiles, with a compass bezel and a zoom slider. Its control panel picks a raster basemap from `MapTileCatalogue` to drape (`TerrainTexture`) or the elevation colors, toggles contours (`TerrainContours`, in the app's units) and buildings (`TerrainBuildings`, from a downloaded offline region at zoom 13 or deeper, offered only when one has them), and credits the sources. Nodes are pins, or towers for infrastructure roles (`TerrainMarkers`), and comets (`TerrainComets`) fly along each link the connected node hears and each way of the last traceroute that had a route. With no connected node the table anchors on the node nearest the median position. The model (frame, height grid, disk mesh, wheel, zoom, volume fit) is in `:feature:map-terrain` under `terrain/spatial`, ported from the Apple client.

- Vertex color is `UBYTE4_NORM`, and the unlit material's base color is white; SceneCore rejects float colors, and without the white factor every mesh draws black.
- Entities are disposed before the meshes and material they borrow, as with the device model.

## Key Rules

- Never size the main panel. `SpatialMainPanel` with an explicit size resizes the window, which recreates `MainActivity` and leaks the old one through the platform's XR panel listener.
- Spatial UI and 3D content show only in Full Space; gate on `LocalSpatialCapabilities`, never on device.
- Buttons are `XrTargetSize` (56 dp) and text is 14 sp or larger, per the Android XR [visual design guide](https://developer.android.com/design/ui/xr/guides/visual-design).
- Create a material or model before the entities that use it, so a cancel while it loads leaves nothing in the scene.
- Entities a user can point at carry a `contentDescription`.

## View on your desk (Google flavor)

The map's **View on your desk** button opens the terrain table over the camera on an ARCore-capable phone. Grant camera access, scan a textured horizontal surface, then tap it to place the table. Pinch to resize, drag one finger to rotate, or tap another surface to move it. Close returns to the map; denying camera access also returns to the map. If ARCore cannot start, the screen explains that AR is unavailable and remains closable.

Tap two node labels to show a terrain profile, line of sight and first Fresnel zone. Long-press the rendered terrain to consider a 10 m relay and check visibility to the displayed nodes. The cards use the app's Units setting. Calculations assume 915 MHz, estimated antenna heights (2 m for clients, 10 m for infrastructure), and a 4/3 effective Earth radius. They exclude buildings, vegetation and RF interference; a clear terrain path does not guarantee radio reception. Missing elevation is shown as a flat-terrain warning.

`TerrainLineOfSightTest` checks the physical profile, Fresnel radius, Earth curvature, verdict boundaries, ridge obstruction, relay visibility and terrain surface hit testing without Android or AR hardware. Surface tracking, placement, gestures and Filament lifecycle still need device validation.

Modified by Thomas Gorisse, December 4, 2026: phone AR terrain table and link/relay planning prototype.

## Private replay branch (Google debug only)

`codex/desk-table-replay` is a recording harness on top of the PR, not part of it. Its Google debug package is `com.geeksville.mesh.google.debug.deskreplay`, so it installs independently of the ordinary debug app and Play builds. `DeskTableReplayActivity` opens the made-up Rainier/`MeshXrPeaks` scene directly, with no onboarding or radio dependency. The terrain uses elevation colors and metric cards.

The `ar_playback_file` launch extra accepts a readable absolute path inside this package's external files directory. Canonical-path validation rejects traversal and paths outside that directory. The resolved SceneView 4.79.0 AAR supplies `ARReplayProbe` and `LocalARSessionProbe`; the provider selects ARCore playback before the session resumes. Without the extra the harness uses the live camera.

Use a portrait ARCore dataset with a scanned, textured horizontal desk and at least 30 seconds of usable footage. Commands wait up to 30 seconds for a fresh tracking frame, and call the same placement, node-selection and terrain-hit handlers as gestures. No plane or terrain hit is fabricated. `ar_x`/`ar_y` optionally change the placement point as viewport fractions. The relay command projects the table center and invokes the real long-press path there. Release builds have no entry activity, intent parser, replay controller, or `DeskTable` logger.

Run these manually on the bench; they were not executed during implementation:

```sh
SERIAL=09291JEC223501
PKG=com.geeksville.mesh.google.debug.deskreplay
COMPONENT=$PKG/org.meshtastic.app.xr.DeskTableReplayActivity
DATASET=/sdcard/Android/data/$PKG/files/desk-session.mp4
APK=/private/tmp/mesh-desk-build/desk-table-replay-arm64.apk

adb -s "$SERIAL" install -r "$APK"
adb -s "$SERIAL" shell mkdir -p "/sdcard/Android/data/$PKG/files"
adb -s "$SERIAL" push desk-session.mp4 "$DATASET"
adb -s "$SERIAL" shell pm grant "$PKG" android.permission.CAMERA
adb -s "$SERIAL" shell am start -W -n "$COMPONENT" --es ar_playback_file "$DATASET" --es ar_action place
# Wait for DeskTable: "ARCore plane found" and "table placed".
adb -s "$SERIAL" shell am start -W --activity-single-top -n "$COMPONENT" --es ar_action link --el ar_from 1 --el ar_to 3
# Wait for "link shown verdict=...", then:
adb -s "$SERIAL" shell am start -W --activity-single-top -n "$COMPONENT" --es ar_action relay
# Expect "relay placed sees N of M".
```

In another terminal, inspect `adb -s "$SERIAL" logcat -s DeskTable:I '*:S'`. To film a take, run `adb -s "$SERIAL" shell screenrecord --time-limit 30 /sdcard/desk-table.mp4` before driving the actions in the first terminal, then `adb -s "$SERIAL" pull /sdcard/desk-table.mp4`. Restart the activity with `am start -S` and the playback-file extra for another take; the three action intents alone keep the current session. Remove only this harness when done: `adb -s "$SERIAL" uninstall "$PKG"`.

Actual dataset playback, visual placement, gesture interactions, permission denial, unavailable ARCore and native resource behavior still require device verification. Local compilation/tests are not evidence that a recorded session plays successfully on the bench.
