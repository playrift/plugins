package co.playrift.movement.direct

import rift.world.Direction
import kotlin.math.abs
import kotlin.math.roundToInt

internal object TileSteps {
  private const val SECTORS = 8
  private const val CARDINALS = 4
  private const val SECTOR_TURN = 1.0 / SECTORS
  private const val CARDINAL_TURN = 1.0 / CARDINALS
  private const val DEGREES_A_TURN = 360.0
  private const val HALF_WIDTH_DEGREES = 22.5
  private const val HOLD_DEGREES = 7.5
  private const val HALF_WIDTH_TURN = HALF_WIDTH_DEGREES / DEGREES_A_TURN
  private const val HELD_HALF_WIDTH_TURN = (HALF_WIDTH_DEGREES + HOLD_DEGREES) / DEGREES_A_TURN
  private const val FACING_HOLD_TURN = 10.0 / DEGREES_A_TURN
  private const val NOT_A_SECTOR = -1
  private const val WIRE_TURN = 65536.0
  private const val HALF_WIRE_TURN = 32768
  private const val FACING_ROUNDING = 16
  private const val WIRE_ANGLE_MASK = 0xFFFF
  private const val FACING_SHIFT = 5

  private val SECTOR_DIRECTIONS = listOf(
    Direction.North,
    Direction.NorthEast,
    Direction.East,
    Direction.SouthEast,
    Direction.South,
    Direction.SouthWest,
    Direction.West,
    Direction.NorthWest,
  )

  fun sectorOf(direction: Double, previous: Int?): Int {
    val nearest = nearestOf(direction)
    if (previous == null) return nearest

    val fromPrevious = turnsBetween(direction, centreOf(previous))
    if (fromPrevious <= HELD_HALF_WIDTH_TURN) return previous

    return nearest
  }

  fun facingSectorOf(direction: Double, facingAngle: Int): Int {
    val nearest = Math.floorMod((direction / SECTOR_TURN).roundToInt(), SECTORS)
    val faced = SECTOR_DIRECTIONS.indexOfFirst { sectorDirection -> sectorDirection.angle == facingAngle }
    if (faced == NOT_A_SECTOR) return nearest

    val fromFaced = turnsBetween(direction, centreOf(faced))
    if (fromFaced <= HALF_WIDTH_TURN + FACING_HOLD_TURN) return faced

    return nearest
  }

  fun directionOf(sector: Int): Direction = SECTOR_DIRECTIONS[Math.floorMod(sector, SECTORS)]

  fun facingAngleOf(direction: Double): Int = ((Math.round(direction * WIRE_TURN).toInt() + HALF_WIRE_TURN + FACING_ROUNDING) and WIRE_ANGLE_MASK) shr FACING_SHIFT

  fun next(sector: Int, direction: Double, canTraverse: (Direction) -> Boolean): Direction? {
    val straight = ahead(sector, canTraverse)
    if (straight != null) return straight
    if (!diagonal(sector)) return null

    return halvesNearerFirst(sector, direction).firstOrNull(canTraverse)
  }

  fun ahead(sector: Int, canTraverse: (Direction) -> Boolean): Direction? {
    val straight = directionOf(sector)
    if (!canTraverse(straight)) return null

    return straight
  }

  private fun nearestOf(direction: Double): Int {
    val cardinal = Math.floorMod((direction / CARDINAL_TURN).roundToInt(), CARDINALS) * (SECTORS / CARDINALS)
    val aside = turnsAside(direction, centreOf(cardinal))
    if (abs(aside) <= HALF_WIDTH_TURN) return cardinal

    val side = if (aside > 0) 1 else -1

    return Math.floorMod(cardinal + side, SECTORS)
  }

  private fun diagonal(sector: Int): Boolean = Math.floorMod(sector, 2) == 1

  private fun halvesNearerFirst(sector: Int, direction: Double): List<Direction> {
    val before = sector - 1
    val after = sector + 1
    val beforeIsNearer = turnsBetween(direction, centreOf(before)) <= turnsBetween(direction, centreOf(after))
    if (beforeIsNearer) return listOf(directionOf(before), directionOf(after))

    return listOf(directionOf(after), directionOf(before))
  }

  fun centreOf(sector: Int): Double = Math.floorMod(sector, SECTORS) * SECTOR_TURN

  fun turnsBetween(first: Double, second: Double): Double {
    val apart = abs(first - second) % 1.0

    return minOf(apart, 1.0 - apart)
  }

  private fun turnsAside(direction: Double, centre: Double): Double {
    val apart = (direction - centre) % 1.0
    if (apart > 0.5) return apart - 1.0
    if (apart < -0.5) return apart + 1.0

    return apart
  }
}
