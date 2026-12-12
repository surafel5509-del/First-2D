package dev.first2d.projects

import dev.first2d.engine.core.Point
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.tile.*

/** A complete sample built from the same data that users can author; no special-case game code. */
object Starfall {
    const val TITLE = "Starfall Ridge"
    private fun actor(key: String, name: String, x: Int, y: Int, width: Int, height: Int, role: Role,
                      c: Components = Components(), layer: Layer = Layer.MAIN) = GameObject(
        name, Transform(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat()),
        if (role == Role.PLAYER) pilot else Sprite(key), role, layer, components = c)

    fun create(name: String = TITLE): Project {
        val shard = Prefab("Sun shard", actor("gem", "Shard", 0, 0, 34, 34, Role.PICKUP,
            Components(dy = -9, periodMs = 1600, emission = Emission.SPARKS, rate = 5)))
        val marker = Prefab("Waystone", actor("beacon", "Marker", 0, 0, 40, 76, Role.BEACON,
            Components(emission = Emission.TRAIL, rate = 16)))
        val sentinel = Prefab("Drifter", actor("slime", "Drifter", 0, 0, 60, 40, Role.HAZARD,
            Components(dx = 48, periodMs = 2700, hitbox = 80)))
        val journey = route(shard, marker, sentinel)
        val vault = vault(shard, marker, sentinel)
        return Project(name, listOf(journey, vault), prefabs = listOf(shard, marker, sentinel),
            sounds = SoundPreset.entries.map { it.asset() })
    }

    private fun route(shard: Prefab, marker: Prefab, sentinel: Prefab): Scene {
        val map = mutableMapOf<Cell, Tile?>()
        for (x in 0..71) {
            if (x in 21..23 || x in 46..48) continue
            map[Cell(x, 14)] = Tile("sod", Collision.WALL)
            map[Cell(x, 15)] = Tile("loam", Collision.WALL)
            map[Cell(x, 16)] = Tile("basalt", Collision.WALL)
            if (x % 7 == 1 || x % 13 == 3) map[Cell(x, 13)] = Tile("flowers", Collision.PASS)
        }
        val actors = buildList {
            for ((i, x) in listOf(32, 487, 812, 1318, 1742, 1895, 2258).withIndex())
                add(actor("bush", "Bramble ${i + 1}", x, 420, 82, 61, Role.DECOR,
                    Components(emission = Emission.FIREFLIES, rate = 7), Layer.BACK))
            add(actor("grass", "Sky lift", 470, 251, 156, 39, Role.SOLID, Components(dx = 176, dy = -35, periodMs = 4100)))
            add(actor("grass", "East lift", 1680, 272, 152, 38, Role.SOLID, Components(dx = 112, dy = -92, periodMs = 4700)))
            add(actor("spring", "Launch pad", 1120, 430, 60, 40, Role.SPRING))
            add(marker.place(Point(990f, 410f), "First beacon"))
            add(marker.place(Point(1800f, 410f), "Last beacon"))
            for ((n, x) in listOf(368f, 1200f, 1992f).withIndex()) add(sentinel.place(Point(x, 428f), "Drifter ${n + 1}"))
            for ((n, x) in listOf(212f, 914f, 1736f).withIndex()) add(shard.place(Point(x, 404f), "Shard ${n + 1}"))
            add(actor("flag", "Vault entrance", 2210, 406, 65, 84, Role.GOAL, Components(emission = Emission.SPARKS)))
            add(actor("pilot", "Player", 99, 416, 64, 64, Role.PLAYER, Components(emission = Emission.TRAIL, rate = 8)))
        }
        return Scene("Beacon trail", Backdrop.RIDGE, actors, world = World(width = 2304), tiles = TileMap().paint(map),
            signals = listOf(Signal(Event.AFTER, Condition.MORE, Command.MESSAGE, "Jump over the drifters", millis = 1450)))
    }

    private fun vault(shard: Prefab, marker: Prefab, sentinel: Prefab): Scene {
        val cells = mutableMapOf<Cell, Tile?>()
        val stone = Tile("slate", Collision.PASS)
        val border = Tile("circuit", Collision.WALL)
        val wall = Tile("basalt", Collision.WALL)
        val water = Tile("lagoon", Collision.WALL)
        for (y in 0..21) for (x in 0..39) {
            val frame = (x == 0 || x == 39 || y == 0 || y == 21)
            val rib = x in 10..11 && y <= 14 || x in 23..24 && y >= 7 || x in 31..32 && y <= 13
            cells[Cell(x, y)] = when {
                frame -> if ((x + y) % 4 == 1) border else wall
                rib -> if (y % 3 == 1) border else wall
                (x in 1..3 && y in 8..12) || (x in 20..22 && y in 12..17) ||
                    (x == 38 && y in 10..12) -> water
                else -> stone
            }
        }
        val gate = actor("metal", "Vault gate", 1152, 242, 192, 42, Role.BLOCK,
            Components(emission = Emission.SPARKS, rate = 18))
        val actors = buildList {
            add(marker.place(Point(549f, 356f), "West beacon"))
            add(marker.place(Point(887f, 333f), "East beacon"))
            add(sentinel.place(Point(243f, 286f), "Drifter"))
            add(sentinel.place(Point(603f, 296f), "Patrol").copy(components = Components(dy = 141, hitbox = 75)))
            add(sentinel.place(Point(1099f, 348f), "Westbound").copy(components = Components(dy = 92, hitbox = 75)))
            for ((i, at) in listOf(Point(192f, 154f), Point(542f, 567f), Point(882f, 148f), Point(1148f, 570f)).withIndex()) {
                add(shard.place(at, "Shard ${i + 1}"))
            }
            add(gate)
            add(actor("flag", "Summit", 1148, 145, 65, 84, Role.GOAL, Components(emission = Emission.SPARKS, rate = 28)))
            add(actor("pilot", "Player", 110, 160, 54, 54, Role.PLAYER, Components(emission = Emission.TRAIL, rate = 20)))
        }
        val switch = actors.last { it.role == Role.PICKUP }
        return Scene("Lighthouse vault", Backdrop.NONE, actors, world = World(width = 1280, height = 704,
            speed = 264, topDown = true), tiles = TileMap().paint(cells), signals = listOf(
                Signal(Event.AFTER, Condition.MORE, Command.MESSAGE, "Find the four shards", millis = 1450),
                Signal(Event.ENTER, Condition.ALWAYS, Command.HIDE, gate.id, switch.id),
                Signal(Event.ENTER, Condition.ALWAYS, Command.MESSAGE, "Vault gate open", switch.id),
            ), ambientLight = .48f, lights = listOf(
                PointLight(192f, 156f, 188f, 0xffffcb82.toInt(), .9f),
                PointLight(544f, 566f, 196f, 0xff81c7ff.toInt(), .85f),
                PointLight(882f, 148f, 192f, 0xffffd38a.toInt(), .9f),
                PointLight(1148f, 568f, 196f, 0xff8bcfff.toInt(), .9f),
                PointLight(1162f, 242f, 232f, 0xfff4a748.toInt(), .7f),
            ))
    }
}
