package co.playrift.movement.direct

import rift.components.ControlLayers
import rift.components.LineAxis
import rift.components.MovementLine
import rift.entities.Entity
import rift.world.Tile3

internal enum class Projected(val traced: String) {
  Along("along"),
  Toward("toward"),
  Drop("drop"),
  Free("-"),
}

internal data class Projection(val projected: Projected, val direction: Double, val tilesToLine: Int)

internal object Lines {
  private const val ALONG_TURN = 67.5 / 360.0
  private const val QUARTER_TURN = 0.25
  private const val HALF_TURN = 0.5
  private const val NORTH = 0.0
  private const val EAST = 0.25
  private const val SOUTH = 0.5
  private const val WEST = 0.75
  private const val NO_LINE = "-"
  private const val AXIS_SEPARATOR = ":"

  fun lineOf(entity: Entity, tile: Tile3): MovementLine? {
    val line = entity.findComponent<ControlLayers>()?.line
    if (line == null || line.level != tile.height) return null

    return line
  }

  fun project(line: MovementLine?, tile: Tile3, direction: Double): Projection {
    if (line == null) return Projection(Projected.Free, direction, 0)

    val tilesToLine = line.distanceTo(tile)
    val first = if (line.axis == LineAxis.EastWest) EAST else NORTH
    val second = first + HALF_TURN
    if (TileSteps.turnsBetween(direction, first) <= ALONG_TURN) return Projection(Projected.Along, first, tilesToLine)
    if (TileSteps.turnsBetween(direction, second) <= ALONG_TURN) return Projection(Projected.Along, second, tilesToLine)

    val toward = towardOf(line, tile)
    if (toward != null && TileSteps.turnsBetween(direction, toward) < QUARTER_TURN) return Projection(Projected.Toward, toward, tilesToLine)

    return Projection(Projected.Drop, direction, tilesToLine)
  }

  fun traced(line: MovementLine?): String {
    if (line == null) return NO_LINE

    return line.axis.name + AXIS_SEPARATOR + line.at
  }

  private fun towardOf(line: MovementLine, tile: Tile3): Double? {
    if (line.distanceTo(tile) == 0) return null

    if (line.axis == LineAxis.EastWest) return if (line.at > tile.z) NORTH else SOUTH

    return if (line.at > tile.x) EAST else WEST
  }
}
