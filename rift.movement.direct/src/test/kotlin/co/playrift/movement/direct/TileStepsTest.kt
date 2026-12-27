package co.playrift.movement.direct

import rift.world.Direction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TileStepsTest {
  companion object {
    private const val DEGREES_A_TURN = 360.0

    private val SECTORS = listOf(
      0.0 to Direction.North,
      0.125 to Direction.NorthEast,
      0.25 to Direction.East,
      0.375 to Direction.SouthEast,
      0.5 to Direction.South,
      0.625 to Direction.SouthWest,
      0.75 to Direction.West,
      0.875 to Direction.NorthWest,
    )
  }

  private fun turns(degrees: Double): Double = degrees / DEGREES_A_TURN

  private fun quantised(direction: Double, previous: Int?): Direction = TileSteps.directionOf(TileSteps.sectorOf(direction, previous))

  @Test
  fun `each of the eight sectors steps its own way`() {
    for ((direction, expected) in SECTORS) {
      val sector = TileSteps.sectorOf(direction, null)

      assertEquals(expected, TileSteps.directionOf(sector), "at $direction of a turn")
      assertEquals(expected, TileSteps.next(sector, direction) { true }, "at $direction of a turn")
    }

    assertEquals(Direction.North, quantised(turns(350.0), null))
    assertEquals(Direction.NorthEast, quantised(turns(30.5), null))
  }

  @Test
  fun `a new push is cardinal when twenty two and a half degrees or less off a cardinal, exactly twenty two and a half included, and diagonal otherwise`() {
    val expected = listOf(
      22.5 to Direction.North,
      22.6 to Direction.NorthEast,
      28.0 to Direction.NorthEast,
      30.0 to Direction.NorthEast,
      45.0 to Direction.NorthEast,
      67.4 to Direction.NorthEast,
      67.5 to Direction.East,
      337.5 to Direction.North,
      337.4 to Direction.NorthWest,
      285.1 to Direction.West,
      297.5 to Direction.NorthWest,
      314.0 to Direction.NorthWest,
    )

    for ((degrees, direction) in expected) assertEquals(direction, quantised(turns(degrees), null), "at $degrees degrees")
  }

  @Test
  fun `a kept sector, cardinal or diagonal, holds to thirty degrees off its centre, then the nearest sector`() {
    val north = TileSteps.sectorOf(0.0, null)
    val northEast = TileSteps.sectorOf(0.125, null)
    val east = TileSteps.sectorOf(0.25, null)

    assertEquals(Direction.North, quantised(turns(30.0), north))
    assertEquals(Direction.North, quantised(turns(331.0), north))
    assertEquals(Direction.NorthEast, quantised(turns(31.0), north))
    assertEquals(Direction.NorthWest, quantised(turns(329.0), north))

    assertEquals(Direction.NorthEast, quantised(turns(16.0), northEast))
    assertEquals(Direction.North, quantised(turns(14.0), northEast))
    assertEquals(Direction.NorthEast, quantised(turns(74.0), northEast))
    assertEquals(Direction.East, quantised(turns(76.0), northEast))

    assertEquals(Direction.East, quantised(turns(61.0), east))
    assertEquals(Direction.NorthEast, quantised(turns(50.0), east))
  }

  @Test
  fun `blocked diagonally, it slides along the cardinal half nearer the stick first, then the other`() {
    val northEast = TileSteps.sectorOf(0.125, null)

    assertEquals(Direction.North, TileSteps.next(northEast, turns(40.0)) { it != Direction.NorthEast })
    assertEquals(Direction.East, TileSteps.next(northEast, turns(50.0)) { it != Direction.NorthEast })
    assertEquals(Direction.East, TileSteps.next(northEast, turns(40.0)) { it == Direction.East })
    assertEquals(Direction.North, TileSteps.next(northEast, turns(50.0)) { it == Direction.North })
  }

  @Test
  fun `blocked diagonally with both halves open, the nearer half wins and an exact diagonal takes the anticlockwise half`() {
    val northEast = TileSteps.sectorOf(0.125, null)

    assertEquals(Direction.North, TileSteps.next(northEast, turns(30.0)) { it != Direction.NorthEast })
    assertEquals(Direction.East, TileSteps.next(northEast, turns(60.0)) { it != Direction.NorthEast })
    assertEquals(Direction.North, TileSteps.next(northEast, turns(45.0)) { it != Direction.NorthEast })
  }

  @Test
  fun `a north kept past the stick's turn to twenty five degrees, blocked straight on, stays and takes no slide`() {
    val north = TileSteps.sectorOf(0.0, null)
    val kept = TileSteps.sectorOf(turns(25.0), north)
    assertEquals(north, kept)

    assertNull(TileSteps.next(kept, turns(25.0)) { it != Direction.North })
  }

  @Test
  fun `a north kept past the stick's turn to twenty five degrees west, blocked straight on, stays and takes no slide`() {
    val north = TileSteps.sectorOf(0.0, null)
    val kept = TileSteps.sectorOf(turns(-25.0), north)
    assertEquals(north, kept)

    assertNull(TileSteps.next(kept, turns(-25.0)) { it != Direction.North })
  }

  @Test
  fun `a north blocked straight on and on its diagonal stays, taking no slide to the cardinal on the stick's side`() {
    val north = TileSteps.sectorOf(turns(20.0), null)
    assertEquals(Direction.North, TileSteps.directionOf(north))

    assertNull(TileSteps.next(north, turns(20.0)) { it == Direction.East })
    assertNull(TileSteps.next(north, turns(-20.0)) { it == Direction.West })
  }

  @Test
  fun `a cardinal blocked straight on stays wherever the stick is in its sector, whatever is open aside`() {
    val north = TileSteps.sectorOf(0.0, null)

    assertNull(TileSteps.next(north, turns(5.0)) { it != Direction.North })
    assertNull(TileSteps.next(north, turns(-5.0)) { it != Direction.North })
    assertNull(TileSteps.next(north, turns(10.0)) { it != Direction.North })
    assertNull(TileSteps.next(north, turns(11.0)) { it != Direction.North })
    assertNull(TileSteps.next(north, turns(22.5)) { it != Direction.North })
    assertNull(TileSteps.next(north, turns(-22.5)) { it != Direction.North })
  }

  @Test
  fun `blocked outright, there is no step`() {
    val east = TileSteps.sectorOf(0.25, null)
    val northEast = TileSteps.sectorOf(0.125, null)

    assertNull(TileSteps.next(east, 0.25) { it != Direction.East })
    assertNull(TileSteps.next(east, turns(115.0)) { false })
    assertNull(TileSteps.next(northEast, 0.125) { false })
  }
}
