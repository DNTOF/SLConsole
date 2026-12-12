// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import com.dntof.slconsole.data.model.ReplayRoomMeta
import com.dntof.slconsole.data.remote.ReplayEngine
import com.dntof.slconsole.mapgen.MapGenerator
import com.dntof.slconsole.mapgen.MapGenData
import com.dntof.slconsole.mapgen.MapLayoutUi
import com.dntof.slconsole.mapgen.MapRoomUi
import com.dntof.slconsole.mapgen.SpawnedRoom
import kotlin.math.max
import kotlin.math.min

/**
 * 把回放 `map` 里的房间(格子 gx/gz、rot_y、区域、房间名)转成主地图渲染器用的 [MapRoomUi]。
 *
 * 位置用 unity 世界米(x/z);整份列表的 x/z 都是 0 时改用 gx*15、gz*15。
 * 服务器若把每间房的 gx/gz 都写成 0,或同一区域里多间房挤在同一格却有不同的世界坐标,
 * 格子不可信,改用 `round(x / 15)`、`round(z / 15)`(Unity `RoomUtils.PositionToCoords`)。
 * 连接臂、镜像和轻收容区平移与 [MapGenerator.layoutFromGen] 相同,玩家坐标走同一套变换。
 * 地表或没有格子的玩家不进设施平面,由界面放到地图外的托盘上。
 */
internal object ReplayMapLayout {
    private val KNOWN_SHAPES = listOf("Endroom", "Straight", "Curve", "TShape", "XShape")

    private val canonicalNames: Set<String> = (
        MapGenData.ROOM_NAMES.keys +
            MapGenData.GLYPH_BY_NAME.keys +
            MapGenData.ROOM_CONN_PATTERN.keys +
            MapGenData.FIXED_CONN.keys +
            MapGenData.CHECKPOINT_NO_INTERSECT
        )

    data class Model(
        val layout: MapLayoutUi,
        /** 房间 x/z 全是 0,位置改由格子推出来。 */
        val usedGridFallback: Boolean,
        /** 服务器 gx/gz 不可信,格子改由世界坐标取整。 */
        val gridFromWorld: Boolean,
        /** 与 [MapLayoutUi.rooms] 对齐的格子坐标;没有格子时为 null。 */
        val cells: List<Pair<Int?, Int?>>,
    ) {
        val rooms: List<MapRoomUi> get() = layout.rooms
    }

    /** 画在设施平面上的玩家。yaw 是显示坐标里的朝向,0° 指向 +Z。 */
    data class PlayerMark(
        val x: Double,
        val z: Double,
        val yaw: Int,
    )

    fun toModel(rooms: List<ReplayRoomMeta>): Model {
        val useGrid = rooms.isNotEmpty() && rooms.all { it.x == 0.0 && it.z == 0.0 }
        // 世界坐标缺失时只能信 gx/gz。坐标有效但格子全是 0 或同区撞格时,改从 x/z 取格。
        val gridFromWorld = !useGrid && serverGridUntrusted(rooms)
        val built = ArrayList<SpawnedRoom>(rooms.size)
        val rawNames = ArrayList<String>(rooms.size)
        val cells = ArrayList<Pair<Int?, Int?>>(rooms.size)
        for (room in rooms) {
            val zone = canonicalZone(room.zone)
            if (zone == "Surface") continue
            val worldX: Double
            val worldZ: Double
            if (useGrid) {
                val gx = room.gx ?: continue
                val gz = room.gz ?: continue
                worldX = gx * 15.0
                worldZ = gz * 15.0
            } else {
                worldX = room.x
                worldZ = room.z
            }
            val (name, shape) = canonicalRoom(room.name, room.shape)
            val gx = room.gx
            val gz = room.gz
            val slot = if (gridFromWorld || gx == null || gz == null) {
                MapGenerator.worldGridSlot(worldX, worldZ)
            } else {
                gx to gz
            }
            built += SpawnedRoom(
                name = name,
                shape = shape,
                zone = zone,
                coordsX = slot.first,
                coordsZ = slot.second,
                rotY = rotToInt(room.rotY),
                worldX = worldX,
                worldY = room.y,
                worldZ = worldZ,
                conn = emptyList(),
            )
            rawNames += room.name
            cells += if (gridFromWorld) slot.first to slot.second else gx to gz
        }
        if (built.isEmpty()) {
            return Model(
                layout = MapLayoutUi(
                    rooms = emptyList(),
                    minX = 0.0,
                    maxX = 0.0,
                    minZ = 0.0,
                    maxZ = 0.0,
                    lightShiftDx = 0.0,
                    lightShiftDz = 0.0,
                ),
                usedGridFallback = useGrid,
                gridFromWorld = gridFromWorld,
                cells = emptyList(),
            )
        }
        val laid = MapGenerator.layoutFromGen(
            MapGenerator.attachConns(built) { it.coordsX to it.coordsZ },
        )
        val relabeled = laid.rooms.mapIndexed { index, room ->
            val label = ReplayMapLabels.displayName(rawNames[index], room.shape)
            if (label.isBlank()) room else room.copy(label = label)
        }
        return Model(
            layout = laid.copy(rooms = relabeled),
            usedGridFallback = useGrid,
            gridFromWorld = gridFromWorld,
            cells = cells,
        )
    }

    /**
     * 设施内玩家的显示坐标。地表、以及 gx/gz 为空的玩家返回 null(画到托盘上)。
     * 格子回退时玩家落到对应房间中心,否则用与房间相同的镜像/平移变换 x/z。
     * 玩家 gx/gz 与房间一样不可信(全图改由世界坐标取格,或格子是 0 但世界坐标落在别的格子)时,也用 x/z。
     */
    fun placePlayer(
        zoneCode: String,
        x: Double,
        z: Double,
        gx: Int?,
        gz: Int?,
        yaw: Int,
        model: Model,
    ): PlayerMark? {
        val zone = canonicalZone(zoneCode)
        if (zone == "Surface" || gx == null || gz == null) return null
        val facing = displayYaw(zone, yaw)
        val playerFromWorld = model.gridFromWorld || playerGridZeroed(gx, gz, x, z)
        if (model.usedGridFallback && !playerFromWorld) {
            val idx = model.cells.indexOfFirst { it.first == gx && it.second == gz }
            if (idx >= 0) {
                val room = model.rooms[idx]
                return PlayerMark(room.rx, room.rz, facing)
            }
            val (dx, dz) = toDisplay(zone, gx * 15.0, gz * 15.0, model.layout)
            return PlayerMark(dx, dz, facing)
        }
        val (dx, dz) = toDisplay(zone, x, z, model.layout)
        return PlayerMark(dx, dz, facing)
    }

    /**
     * 非地表、且带 gx/gz 的房间:格子全是 (0, 0),或同一区域多间房挤在同一格但世界坐标不同。
     * 这两种都说明服务器的 gx/gz 不能用来连走廊。
     */
    private fun serverGridUntrusted(rooms: List<ReplayRoomMeta>): Boolean {
        val onGrid = rooms.filter { room ->
            canonicalZone(room.zone) != "Surface" && room.gx != null && room.gz != null
        }
        if (onGrid.isEmpty()) return false
        if (onGrid.all { it.gx == 0 && it.gz == 0 }) return true
        return onGrid
            .groupBy { canonicalZone(it.zone) to (it.gx to it.gz) }
            .values
            .any { group -> group.size > 1 && group.map { it.x to it.z }.distinct().size > 1 }
    }

    /** gx/gz 停在原点,但世界坐标已经落到别的格子。 */
    private fun playerGridZeroed(gx: Int, gz: Int, x: Double, z: Double): Boolean {
        if (gx != 0 || gz != 0) return false
        val slot = MapGenerator.worldGridSlot(x, z)
        return slot.first != 0 || slot.second != 0
    }

    /** 非轻收容区在显示时被镜像,朝向跟着转 180°。 */
    fun displayYaw(zoneCode: String, yaw: Int): Int {
        val turned = if (canonicalZone(zoneCode) == "LightContainment") yaw else yaw + 180
        return ReplayEngine.normalizeYaw(turned)
    }

    /**
     * 地表/无格子玩家排在设施包围盒下方的一行。没有房间时单独排成一行,地图仍能框住他们。
     */
    fun trayPositions(rooms: List<MapRoomUi>, count: Int): List<Pair<Double, Double>> {
        if (count <= 0) return emptyList()
        val minX: Double
        val maxX: Double
        val rowZ: Double
        if (rooms.isEmpty()) {
            val span = (count * 18.0).coerceAtLeast(36.0)
            minX = -span / 2.0
            maxX = span / 2.0
            rowZ = 0.0
        } else {
            minX = rooms.minOf { it.rx - it.w / 2.0 }
            maxX = rooms.maxOf { it.rx + it.w / 2.0 }
            rowZ = rooms.maxOf { it.rz + it.d / 2.0 } + 30.0
        }
        val span = (maxX - minX).coerceAtLeast(15.0)
        return List(count) { index ->
            val t = if (count == 1) 0.5 else index.toDouble() / (count - 1).toDouble()
            (minX + span * t) to rowZ
        }
    }

    /** 房间包围盒加上托盘,给缩放复位用。没有内容时返回 null。 */
    fun framedBounds(rooms: List<MapRoomUi>, tray: List<Pair<Double, Double>>): DoubleArray? {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minZ = Double.POSITIVE_INFINITY
        var maxZ = Double.NEGATIVE_INFINITY
        var any = false
        for (room in rooms) {
            any = true
            minX = min(minX, room.rx - room.w / 2.0)
            maxX = max(maxX, room.rx + room.w / 2.0)
            minZ = min(minZ, room.rz - room.d / 2.0)
            maxZ = max(maxZ, room.rz + room.d / 2.0)
        }
        for ((x, z) in tray) {
            any = true
            minX = min(minX, x - 10.0)
            maxX = max(maxX, x + 10.0)
            minZ = min(minZ, z - 10.0)
            maxZ = max(maxZ, z + 10.0)
        }
        if (!any) return null
        return doubleArrayOf(minX, maxX, minZ, maxZ)
    }

    fun canonicalZone(raw: String): String = when (raw.trim().lowercase().replace("_", "").replace(" ", "")) {
        "lightcontainment", "lcz", "light" -> "LightContainment"
        "heavycontainment", "hcz", "heavy" -> "HeavyContainment"
        "entrance", "ez", "entrancezone" -> "Entrance"
        "surface", "outside" -> "Surface"
        else -> raw.trim()
    }

    private fun toDisplay(zone: String, x: Double, z: Double, layout: MapLayoutUi): Pair<Double, Double> {
        return if (zone == "LightContainment") {
            (x + layout.lightShiftDx) to (z + layout.lightShiftDz)
        } else {
            -x to -z
        }
    }

    private fun rotToInt(rot: Double): Int = if (rot.isNaN()) 0 else Math.round(rot).toInt()

    /** 走廊名收成 Unnamed+形状,具名房间对齐主地图的房间表,方便字形和开口模式对上。 */
    internal fun canonicalRoom(rawName: String, rawShape: String): Pair<String, String> {
        val stripped = ReplayMapLabels.stripInstanceSuffix(rawName)
        val corridor = ReplayMapLabels.corridorShapeOf(stripped)
        if (corridor != null) {
            val shape = when {
                corridor.isNotEmpty() -> corridor
                else -> knownShape(rawShape) ?: "Straight"
            }
            return "Unnamed" to shape
        }
        val name = lookupName(stripped)
        val shape = knownShape(rawShape) ?: shapeFor(name)
        return name to shape
    }

    private fun knownShape(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        KNOWN_SHAPES.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
        val fromWords = ReplayMapLabels.corridorShapeOf(trimmed)
        if (!fromWords.isNullOrEmpty()) return fromWords
        return null
    }

    private fun shapeFor(name: String): String {
        for (candidates in MapGenData.ZONE_CANDIDATES.values) {
            candidates.firstOrNull { it.name == name }?.let { return it.shape }
        }
        return "Endroom"
    }

    private fun lookupName(stripped: String): String {
        if (stripped.isEmpty()) return stripped
        canonicalNames.firstOrNull { it.equals(stripped, ignoreCase = true) }?.let { return it }
        val compact = stripped.replace(Regex("[^A-Za-z0-9]"), "")
        canonicalNames.firstOrNull { it.equals(compact, ignoreCase = true) }?.let { return it }
        val tail = compact.replace(Regex("^(?i)(hcz|lcz|ez)"), "")
        if (tail.isNotEmpty() && !tail.equals(compact, ignoreCase = true)) {
            val hits = canonicalNames.filter { name ->
                name.replace(Regex("^(?i)(hcz|lcz|ez)"), "").equals(tail, ignoreCase = true)
            }
            if (hits.size == 1) return hits[0]
        }
        return stripped
    }
}
