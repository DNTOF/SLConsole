// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.microsoft.clarity.modifiers.clarityMask
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.data.model.MapSeedData
import com.dntof.slconsole.data.model.PlayerInfo
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.MonitorEngine
import com.dntof.slconsole.mapgen.MapGenData
import com.dntof.slconsole.mapgen.MapGenerator
import com.dntof.slconsole.mapgen.MapRoomUi
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.keepAboveIme
import com.dntof.slconsole.ui.scrollUnderChrome
import com.dntof.slconsole.ui.components.DropdownField
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.showOutcome
import com.dntof.slconsole.ui.components.teamColor
import com.dntof.slconsole.ui.rememberActiveServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.hypot
import androidx.compose.ui.res.stringResource
import com.dntof.slconsole.R
import com.dntof.slconsole.util.appString
import com.dntof.slconsole.ui.components.ButtonLabel

private val ZONE_FILTERS = listOf(
    "All" to R.string.map_all,
    "LightContainment" to R.string.map_light_containment,
    "HeavyContainment" to R.string.map_heavy_containment,
    "Entrance" to R.string.map_entrance_zone,
)

@Composable
private fun rememberZoneColors(): Map<String, Color> = mapOf(
    "LightContainment" to MaterialTheme.colorScheme.secondary,
    "HeavyContainment" to MaterialTheme.colorScheme.primary,
    "Entrance" to MaterialTheme.colorScheme.tertiary,
    "Surface" to MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun MapScreen() {
    val server = rememberActiveServer()
    val monitor by MonitorEngine.state.collectAsState()
    val readyData = (monitor as? MonitorEngine.MonitorState.Ready)?.data

    if (server == null) {
        EmptyState(Icons.Outlined.Map, stringResource(R.string.common_no_server_selected), stringResource(R.string.common_add_select_server_top_bar))
        return
    }

    var seed by remember { mutableStateOf<Int?>(null) }
    var seedReady by remember { mutableStateOf(false) }
    var seedError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(server.id) {
        while (true) {
            val outcome = ControlRepository.call(server, "/control/map/seed")
            when (outcome) {
                is ControlRepository.ControlOutcome.Success -> {
                    val data = outcome.data?.let {
                        runCatching { AppJson.json.decodeFromJsonElement(MapSeedData.serializer(), it) }.getOrNull()
                    }
                    seed = data?.seed
                    seedReady = data?.ready ?: false
                    seedError = null
                }
                is ControlRepository.ControlOutcome.Failure -> seedError = outcome.message
            }
            delay(30_000)
        }
    }

    if (!server.hasControl) {
        Column(Modifier.fillMaxSize().belowTopBar().padding(16.dp).bottomChromePadding()) {
            SectionCard(stringResource(R.string.map_map_view), subtitle = stringResource(R.string.common_requires_control_plane_api_key)) {
                Text(
                    stringResource(R.string.map_map_seeds_facility_controls_go),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .scrollUnderChrome(),
    ) {
        SectionCard(
            stringResource(R.string.map_map_view),
            subtitle = when {
                seedError != null -> seedError
                seed == null -> stringResource(R.string.map_fetching_round_seed)
                !seedReady -> stringResource(R.string.map_round_seed_ready_server_layout)
                else -> stringResource(R.string.map_round_seed_refreshes_every_30, seed.toString())
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            actions = {
                seed?.let { TextButton(onClick = { /* 种子随轮询刷新 */ }) { Text(stringResource(R.string.map_round_progress)) } }
            },
        ) {
            if (seed == null && seedError == null) {
                Text(stringResource(R.string.map_waiting_control_map_seed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        seed?.let { currentSeed ->
            MapCanvasPanel(currentSeed, readyData?.players ?: emptyList())
        }
    }
}

@Composable
private fun MapCanvasPanel(seed: Int, players: List<PlayerInfo>) {
    val layout = remember(seed) {
        runCatching { MapGenerator.layoutFromGen(MapGenerator.generateLayout(seed)) }.getOrNull()
    }
    var zoneFilter by rememberSaveable { mutableStateOf("All") }
    var selected by remember { mutableStateOf<MapRoomUi?>(null) }
    val density = LocalDensity.current
    // 地图配色跟随应用主题:三区域对应 secondary / primary / tertiary。回放地图用同一套。
    val palette = rememberFacilityZonePalette()
    val zoneColors = palette.styles

    if (layout == null) {
        Text(stringResource(R.string.map_layout_generation_failed), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        return
    }

    val filteredRooms = remember(layout, zoneFilter) {
        if (zoneFilter == "All") layout.rooms else layout.rooms.filter { it.zone == zoneFilter }
    }
    val bounds = remember(filteredRooms) { facilityContentBounds(filteredRooms) }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ZONE_FILTERS.forEach { (value, label) ->
                FilterChip(
                    selected = zoneFilter == value,
                    onClick = { zoneFilter = value; selected = null },
                    label = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }

        if (bounds == null) {
            EmptyState(Icons.Outlined.Map, stringResource(R.string.map_no_rooms_zone), stringResource(R.string.map_change_zone_filter_wait_new))
        } else {
            val (minX, maxX, minZ, maxZ) = bounds
            var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
            val projection = remember(canvasSize, minX, maxX, minZ, maxZ) {
                facilityProjection(canvasSize.width, canvasSize.height, minX, maxX, minZ, maxZ)
            }
            var userScale by remember { mutableFloatStateOf(1f) }
            var userPan by remember { mutableStateOf(Offset.Zero) }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.map_scroll_page_one_finger_drag),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    userScale = 1f
                    userPan = Offset.Zero
                }) { Text(stringResource(R.string.map_reset)) }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clipToBounds()
                    .clarityMask()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(filteredRooms, projection, canvasSize) {
                        val camera = projection ?: return@pointerInput
                        detectMapCamera(
                            onTap = { tap ->
                                val (baseScale, ox, oy) = camera
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val bx = (tap.x - cx - userPan.x) / userScale + cx
                                val by = (tap.y - cy - userPan.y) / userScale + cy
                                val wx = ((bx - ox) / baseScale).toDouble()
                                val wz = ((by - oy) / baseScale).toDouble()
                                val hit = filteredRooms.firstOrNull {
                                    abs(wx - it.rx) <= it.w / 2 && abs(wz - it.rz) <= it.d / 2
                                }
                                selected = if (hit != null && hit.rawName == selected?.rawName && hit.zone == selected?.zone) null else hit
                            },
                            onTransform = { panAdd, zoomAdd ->
                                val (baseScale, ox, oy) = camera
                                val next = clampMapCamera(
                                    scale = userScale * zoomAdd,
                                    pan = userPan + panAdd,
                                    minX = minX,
                                    maxX = maxX,
                                    minZ = minZ,
                                    maxZ = maxZ,
                                    baseScale = baseScale,
                                    ox = ox,
                                    oy = oy,
                                    viewW = size.width.toFloat(),
                                    viewH = size.height.toFloat(),
                                )
                                userScale = next.first
                                userPan = next.second
                            },
                        )
                    },
            ) {
                drawFacilityMap(
                    rooms = filteredRooms,
                    projection = projection,
                    userScale = userScale,
                    userPan = userPan,
                    zoneStyles = zoneColors,
                    fallbackZoneStyle = palette.fallback,
                    panelBg = palette.panelBg,
                    panelStroke = palette.panelStroke,
                    onPanel = palette.onPanel,
                    selected = selected,
                    density = density,
                    labelStyle = FacilityLabelStyle.SingleLineCull,
                ) { px, py, _ ->
                    // 玩家定位(与房间同镜像规则:LCZ 加平移,其余取负)
                    val zoneFiltered = zoneFilter != "All"
                    players.forEach { player ->
                        val px0 = player.x ?: return@forEach
                        val pz0 = player.z ?: return@forEach
                        val py0 = player.y ?: 0.0
                        if (py0 > 200) return@forEach
                        // 用完整布局归区,避免筛选后的邻居把玩家吸到错误楼层,从而用错轻收容区平移或镜像。
                        val room = closestRoomTo(px0, py0, pz0, layout.rooms, player.zone)
                        if (room == null) return@forEach
                        if (zoneFiltered && room.zone != zoneFilter) return@forEach
                        val (rx0, rz0) = if (room.zone == "LightContainment") {
                            (px0 + layout.lightShiftDx) to (pz0 + layout.lightShiftDz)
                        } else {
                            -px0 to -pz0
                        }
                        val sx = px(rx0)
                        val sy = py(rz0)
                        drawCircle(Color.Black, radius = 8f, center = Offset(sx, sy))
                        drawCircle(teamColor(player.team), radius = 6.5f, center = Offset(sx, sy))
                        val namePaint = Paint().apply {
                            isAntiAlias = true
                            textAlign = Paint.Align.LEFT
                            textSize = 12f
                            color = palette.onPanel.toArgb()
                        }
                        drawContext.canvas.nativeCanvas.drawText(player.nickname, sx + 9f, sy + 4f, namePaint)
                    }
                }
            }
        }

        // 图例
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                stringResource(R.string.map_light_containment) to "LightContainment",
                stringResource(R.string.map_heavy_containment) to "HeavyContainment",
                stringResource(R.string.map_entrance_zone) to "Entrance",
            ).forEach { (label, zone) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .width(14.dp)
                            .height(10.dp)
                            .background((zoneColors[zone] ?: palette.fallback).fill),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 玩家位置列表
        SectionCard(stringResource(R.string.map_player_locations), subtitle = stringResource(R.string.map_by_nearest_room_y_200)) {
            val withPos = players.filter { it.x != null && it.z != null }
            if (withPos.isEmpty()) {
                Text(
                    stringResource(R.string.map_no_players_coordinates_yet_waiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                withPos.forEach { player ->
                    val room = closestRoomTo(
                        player.x ?: 0.0,
                        player.y ?: 0.0,
                        player.z ?: 0.0,
                        layout.rooms,
                        player.zone,
                    )
                    val posText = "(${player.x?.toInt()}, ${player.y?.toInt()}, ${player.z?.toInt()})"
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            player.nickname,
                            Modifier.weight(1f).clarityMask(),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                        Text(
                            room?.label ?: stringResource(
                                if (rosterShowsSurface(player.y ?: 0.0, player.zone)) {
                                    R.string.map_surface
                                } else {
                                    R.string.map_pocket_dimension
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(posText, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        FacilityControls(selected) { selected = it }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * 玩家所在房间。
 * 服务器给了区域就先限定在该区域;否则用 15 米格子和 100 米楼层桶
 * (`round(x/15)`, `round(y/100)`, `round(z/15)`)对齐。
 * 没有格子能对上时,才退回最近的房间中心。
 * 地表(y > 200 或楼层桶 ≥ 3)和口袋(楼层桶 ≤ -3)不进设施平面。
 */
internal fun closestRoomTo(
    px: Double,
    py: Double,
    pz: Double,
    rooms: List<MapRoomUi>,
    zone: String? = null,
): MapRoomUi? {
    if (rooms.isEmpty()) return null
    if (zone != null && isOffFacilityZone(zone)) return null
    val provided = zone?.trim()?.takeIf { it.isNotEmpty() }?.let(ReplayMapLayout::canonicalZone)
    val yBucket = MapGenerator.worldYBucket(py)
    if (provided == null && (py > 200.0 || yBucket >= 3 || yBucket <= -3)) return null

    val pool = if (provided != null) rooms.filter { it.zone == provided } else rooms
    if (pool.isEmpty()) return null
    matchFacilityCell(px, py, pz, pool, requireYBucket = provided == null)?.let { return it }
    return pool.minByOrNull { hypot(it.worldX - px, it.worldZ - pz) + abs(it.worldY - py) }
}

/** 没有对上设施房间时,名单上显示地表还是口袋。服务器区域优先于高度。 */
private fun rosterShowsSurface(y: Double, zone: String?): Boolean {
    val key = zone?.trim()?.lowercase()?.replace("_", "")?.replace(" ", "").orEmpty()
    if (key == "pocket" || key == "pocketdimension") return false
    if (key == "surface" || key == "outside") return true
    return y > 200.0
}

/** 地表、室外、口袋维度不画在设施平面上。 */
private fun isOffFacilityZone(raw: String): Boolean {
    val key = raw.trim().lowercase().replace("_", "").replace(" ", "")
    return key == "surface" || key == "outside" || key == "pocket" || key == "pocketdimension"
}

/**
 * 与房间落在同一格的候选。未指定区域时还要楼层桶一致,避免轻收容区和重收容区在同一 XZ 上串层。
 */
private fun matchFacilityCell(
    px: Double,
    py: Double,
    pz: Double,
    rooms: List<MapRoomUi>,
    requireYBucket: Boolean,
): MapRoomUi? {
    val (cx, cz) = MapGenerator.worldGridSlot(px, pz)
    val bucket = MapGenerator.worldYBucket(py)
    val hits = rooms.filter { room ->
        val (rx, rz) = MapGenerator.worldGridSlot(room.worldX, room.worldZ)
        rx == cx && rz == cz && (!requireYBucket || MapGenerator.worldYBucket(room.worldY) == bucket)
    }
    return hits.minByOrNull { hypot(it.worldX - px, it.worldZ - pz) + abs(it.worldY - py) }
}

@Composable
private fun FacilityControls(
    selected: MapRoomUi?,
    onSelectedChange: (MapRoomUi?) -> Unit,
) {
    val server = rememberActiveServer()
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHost.current
    var lightsDuration by rememberSaveable { mutableStateOf("30") }
    var doorType by rememberSaveable { mutableStateOf("GateA") }
    var doorScope by rememberSaveable { mutableStateOf("type") }
    var elevatorType by rememberSaveable { mutableStateOf("GateA01") }
    var elevatorScope by rememberSaveable { mutableStateOf("type") }
    var sendLevel by rememberSaveable { mutableStateOf("0") }

    fun facility(body: kotlinx.serialization.json.JsonObject, okText: String) {
        val target = server ?: return
        scope.launch {
            snackbar.showOutcome(ControlRepository.call(target, "/control/map/facility", body), okText)
        }
    }

    SectionCard(stringResource(R.string.map_facility_control), subtitle = stringResource(R.string.map_lights_apply_selected_room_corridors)) {
        Text(
            if (selected == null) stringResource(R.string.map_no_room_selected_map_tap)
            else stringResource(R.string.map_selected, selected.label, selected.rawName),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (selected != null) {
                TextButton(onClick = { onSelectedChange(null) }) { Text(stringResource(R.string.map_deselect)) }
            }
        }
        OutlinedTextField(
            value = lightsDuration,
            onValueChange = { lightsDuration = it },
            label = { Text(stringResource(R.string.map_light_duration_seconds_1_300)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().keepAboveIme(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    facility(
                        buildJsonObject {
                            put("action", "lights")
                            put("room_type", selected!!.rawName)
                            put("lights_off", true)
                            put("duration", lightsDuration.toIntOrNull() ?: 30)
                        },
                        appString(R.string.map_turned_off_lights, selected?.label.orEmpty()),
                    )
                },
                enabled = selected != null && !selected.isCorridor,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.map_lights_off)) }
            OutlinedButton(
                onClick = {
                    facility(
                        buildJsonObject {
                            put("action", "lights")
                            put("room_type", selected!!.rawName)
                            put("lights_off", false)
                            put("duration", lightsDuration.toIntOrNull() ?: 30)
                        },
                        appString(R.string.map_turned_lights, selected?.label.orEmpty()),
                    )
                },
                enabled = selected != null && !selected.isCorridor,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.map_lights)) }
        }

        HorizontalDividerThin()

        DropdownField(stringResource(R.string.map_door_type), MapGenData.DOOR_TYPES, doorType) { doorType = it }
        DropdownField(stringResource(R.string.map_scope), listOf("type", "all", "all_not_list"), doorScope) { doorScope = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "doors"); put("scope", doorScope); put("door_type", doorType); put("lock_door", true)
                    }, appString(R.string.map_locked, doorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_lock)) }
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "doors"); put("scope", doorScope); put("door_type", doorType); put("lock_door", false)
                    }, appString(R.string.map_unlocked, doorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.common_unlock)) }
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "doors"); put("scope", doorScope); put("door_type", doorType); put("open_door", true)
                    }, appString(R.string.map_opened, doorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_open)) }
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "doors"); put("scope", doorScope); put("door_type", doorType); put("open_door", false)
                    }, appString(R.string.map_closed, doorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_close)) }
        }

        HorizontalDividerThin()

        DropdownField(stringResource(R.string.map_elevator_type), MapGenData.ELEVATOR_TYPES, elevatorType) { elevatorType = it }
        DropdownField(stringResource(R.string.map_scope), listOf("type", "all"), elevatorScope) { elevatorScope = it }
        OutlinedTextField(
            value = sendLevel,
            onValueChange = { sendLevel = it },
            label = { Text(stringResource(R.string.map_target_floor_0_20)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().keepAboveIme(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "elevators"); put("scope", elevatorScope); put("elevator_type", elevatorType); put("command", "up")
                    }, appString(R.string.map_up, elevatorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_up_2)) }
            OutlinedButton(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "elevators"); put("scope", elevatorScope); put("elevator_type", elevatorType); put("command", "down")
                    }, appString(R.string.map_down, elevatorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_down_2)) }
            Button(onClick = {
                facility(
                    buildJsonObject {
                        put("action", "elevators"); put("scope", elevatorScope); put("elevator_type", elevatorType)
                        put("command", "send"); put("level", sendLevel.toIntOrNull() ?: 0)
                    }, appString(R.string.map_sent_floor, elevatorType),
                )
            }, modifier = Modifier.weight(1f)) { ButtonLabel(stringResource(R.string.map_send)) }
        }
    }
}

@Composable
private fun HorizontalDividerThin() {
    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp))
}
