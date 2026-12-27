package co.playrift.movement.direct

import rift.components.ControlLayers
import rift.components.ControlScheme
import rift.components.Facing
import rift.components.LineAxis
import rift.components.Movement
import rift.components.Position
import rift.components.Running
import rift.ecs.Anchor
import rift.entities.Actor
import rift.entities.Entity
import rift.scripting.spawn
import rift.scripting.teleport
import rift.testing.HeadlessWorld
import rift.world.Direction
import rift.world.StepType
import rift.world.Tile3
import rift.world.Tile4
import rift.world.World
import rift.world.WorldObjectShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

class DirectWalkLineTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val ALONG_SITE = OPEN_GROUND.transform(4, 4)
    private val PERPENDICULAR_SITE = OPEN_GROUND.transform(8, 4)
    private val OTHER_WAY_SITE = OPEN_GROUND.transform(12, 4)
    private val BLOCKED_SITE = OPEN_GROUND.transform(16, 4)
    private val RUN_SITE = OPEN_GROUND.transform(20, 4)
    private val NO_LINE_SITE = OPEN_GROUND.transform(24, 4)
    private val SWING_SITE = OPEN_GROUND.transform(28, 4)
    private val ZERO_SEND_SITE = OPEN_GROUND.transform(32, 4)
    private val RAW_SWING_SITE = OPEN_GROUND.transform(4, 12)
    private val TOWARD_SITE = OPEN_GROUND.transform(8, 12)
    private val AWAY_SITE = OPEN_GROUND.transform(12, 12)
    private val OTHER_LEVEL_SITE = OPEN_GROUND.transform(16, 12)

    private const val DEGREES_A_TURN = 360.0
    private const val NORTH = 0.0
    private const val EAST = 0.25
    private const val SOUTH = 0.5
    private const val THIRTY_DEGREES = 30.0 / DEGREES_A_TURN
    private const val TWENTY_DEGREES = 20.0 / DEGREES_A_TURN
    private const val FIFTY_DEGREES = 50.0 / DEGREES_A_TURN
    private const val SIXTY_DEGREES = 60.0 / DEGREES_A_TURN
    private const val OTHER_WAY_DEGREES = 220.0 / DEGREES_A_TURN

    private const val ALONG_HELD_MILLIS = 400
    private const val QUICK_TAP_MILLIS = 180
    private const val UNDECIDED_MILLIS = 120
    private const val DECIDED_LATER_MILLIS = 350

    private const val GROUND_LEVEL = 0
    private const val UPPER_LEVEL = 1
    private const val TILES_OFF_THE_LINE = 2
    private const val EAST_EDGE = 2

    private const val TELEPORT_CYCLES = 1
    private const val SETTLE_CYCLES = 4
    private const val HELD_CYCLES = 2
    private const val TOWARD_CYCLES = 4

    private val intents = HashMap<Entity, FakeMoveIntent>()

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.pathfinding", "rift.movement.pathfinding.bfs", "rift.movement.direct", "rift.movement.direct.test")
      World.composeAnchor(Anchor.MovementPlan, DirectWalkSystem)
      MoveIntents.intentOf = { entity -> intents[entity] }
    }
  }

  private fun walkerAt(tile: Tile3, facing: Direction, running: Boolean = false): Actor {
    val actor = HeadlessWorld.login().actor
    intents[actor] = FakeMoveIntent(actor)
    if (running) actor.addComponent(Running())

    actor.teleport(tile)
    HeadlessWorld.cycle(TELEPORT_CYCLES)
    assertEquals(tile, tileOf(actor))

    actor.getComponent<Position>().facingAngle = facing.angle
    return actor
  }

  private fun eastWestLine(actor: Actor, row: Int, level: Int = GROUND_LEVEL) {
    val layers = actor.getComponent<ControlLayers>()
    layers.script = ControlScheme(movement = Movement.AlongLine(LineAxis.EastWest, at = row, level = level))

    val line = layers.line
    assertNotNull(line)
    assertEquals(LineAxis.EastWest, line.axis)
    assertEquals(row, line.at)
    assertEquals(level, line.level)
  }

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun facingOf(actor: Actor): Int = actor.getComponent<Position>().facingAngle

  private fun plannedOf(actor: Actor): List<Tile3> = actor.getComponent<DirectWalking>().planned.toList()

  private fun cycleTiles(actor: Actor, cycles: Int): List<Tile3> = (1..cycles).map {
    HeadlessWorld.cycle()
    tileOf(actor)
  }

  private fun wall(actor: Actor, tile: Tile3, edge: Int) {
    World.spawn(DirectMovementTestPackage.castleWall, Tile4(tile, World.rootShardOf(actor)), WorldObjectShape.WALL_STRAIGHT, edge)
  }

  @Test
  fun `on an east west line, a push thirty or sixty degrees off its east toward north, held four hundred milliseconds, walks along the line east`() {
    for (offEast in listOf(THIRTY_DEGREES, SIXTY_DEGREES)) {
      val actor = walkerAt(ALONG_SITE, Direction.North)
      eastWestLine(actor, ALONG_SITE.z)
      intentOf(actor).push(EAST - offEast, heldMillis = ALONG_HELD_MILLIS)

      val tiles = cycleTiles(actor, HELD_CYCLES)

      assertEquals(listOf(ALONG_SITE.transform(1, 0), ALONG_SITE.transform(2, 0)), tiles, "off east $offEast")
      assertEquals(Direction.East.angle, facingOf(actor), "off east $offEast")
    }
  }

  @Test
  fun `on an east west line, facing east, a perpendicular push north, tapped or held, stands and does not turn`() {
    val actor = walkerAt(PERPENDICULAR_SITE, Direction.East)
    eastWestLine(actor, PERPENDICULAR_SITE.z)
    val intent = intentOf(actor)
    intent.tap(NORTH, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(PERPENDICULAR_SITE, tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)
    intent.push(NORTH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { PERPENDICULAR_SITE }, tiles)
    assertEquals(Direction.East.angle, facingOf(actor))
    assertEquals(emptyList(), plannedOf(actor))
  }

  @Test
  fun `on an east west line, facing east, a quick tap the other way along it at two hundred and twenty degrees walks one normal tile west along the line, with no turn first`() {
    val actor = walkerAt(OTHER_WAY_SITE, Direction.East)
    eastWestLine(actor, OTHER_WAY_SITE.z)
    val intent = intentOf(actor)
    intent.tap(OTHER_WAY_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    val plannedType = actor.getComponent<DirectWalking>().plannedType
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OTHER_WAY_SITE.transform(-1, 0), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
    assertEquals(Direction.West.angle, facingOf(actor))
  }

  @Test
  fun `walking east along an east west line into a wall, the stick twenty degrees toward north faces east and takes no slide off the line`() {
    val start = BLOCKED_SITE.transform(-1, 0)
    val actor = walkerAt(start, Direction.East)
    eastWestLine(actor, BLOCKED_SITE.z)
    wall(actor, BLOCKED_SITE, EAST_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(BLOCKED_SITE, Direction.East))
    assertTrue(view.canTraverse(BLOCKED_SITE, Direction.North))

    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle()
    assertEquals(BLOCKED_SITE, tileOf(actor))

    intent.push(EAST - TWENTY_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(BLOCKED_SITE, tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))
    assertEquals(emptyList(), plannedOf(actor))
  }

  @Test
  fun `with run on, on an east west line, a hold fifty degrees off its east walks its first tile along the line and then runs two tiles along it in a tick`() {
    val actor = walkerAt(RUN_SITE, Direction.East, running = true)
    eastWestLine(actor, RUN_SITE.z)
    intentOf(actor).push(EAST - FIFTY_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(RUN_SITE.transform(1, 0), tileOf(actor))
    assertEquals(StepType.Normal, actor.getComponent<DirectWalking>().plannedType)

    HeadlessWorld.cycle()

    assertEquals(RUN_SITE.transform(3, 0), tileOf(actor))
    assertEquals(StepType.ForcedRun, actor.getComponent<DirectWalking>().plannedType)
  }

  @Test
  fun `with no line, facing north, a quick tap at two hundred and twenty degrees walks one tile south west and a hold north walks north, free of any line`() {
    val actor = walkerAt(NO_LINE_SITE, Direction.North)
    assertNull(actor.getComponent<ControlLayers>().line)

    val intent = intentOf(actor)
    intent.tap(OTHER_WAY_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    val southWest = NO_LINE_SITE.transform(-1, -1)
    assertEquals(southWest, tileOf(actor))
    assertEquals(Direction.SouthWest.angle, facingOf(actor))

    intent.push(NORTH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(listOf(southWest.transform(0, 1), southWest.transform(0, 2)), tiles)
  }

  @Test
  fun `walking east along an east west line, the stick swung north stops at the next centre and does not turn`() {
    val actor = walkerAt(SWING_SITE, Direction.East)
    eastWestLine(actor, SWING_SITE.z)
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle()
    assertEquals(SWING_SITE.transform(1, 0), tileOf(actor))

    intent.push(NORTH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { SWING_SITE.transform(1, 0) }, tiles)
    assertEquals(Direction.East.angle, facingOf(actor))
    assertEquals(emptyList(), plannedOf(actor))
  }

  @Test
  fun `on an east west line, facing east, a held push north let go and then a quick tap along the line is a fresh push, a tap, so it walks one tile west`() {
    val actor = walkerAt(ZERO_SEND_SITE, Direction.East)
    eastWestLine(actor, ZERO_SEND_SITE.z)
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()

    assertEquals(ZERO_SEND_SITE, tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))

    intent.release()
    HeadlessWorld.cycle()
    intent.tap(OTHER_WAY_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(ZERO_SEND_SITE.transform(-1, 0), tileOf(actor))
    assertEquals(Direction.West.angle, facingOf(actor))
  }

  @Test
  fun `on an east west line, facing west, a push swung north and then back toward east with no release stands for the perpendicular and then walks east along the line`() {
    val actor = walkerAt(RAW_SWING_SITE, Direction.West)
    eastWestLine(actor, RAW_SWING_SITE.z)
    val intent = intentOf(actor)
    intent.push(NORTH, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(RAW_SWING_SITE, tileOf(actor))
    assertEquals(Direction.West.angle, facingOf(actor))

    intent.push(EAST - TWENTY_DEGREES, heldMillis = DECIDED_LATER_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(RAW_SWING_SITE.transform(1, 0), tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))
  }

  @Test
  fun `two tiles south of an east west line, a push north walks two tiles onto the line and stops there, and then only a push along it walks`() {
    val actor = walkerAt(TOWARD_SITE, Direction.North)
    val onTheLine = TOWARD_SITE.transform(0, TILES_OFF_THE_LINE)
    eastWestLine(actor, onTheLine.z)
    val intent = intentOf(actor)
    intent.push(NORTH)

    val tiles = cycleTiles(actor, TOWARD_CYCLES)

    assertEquals(listOf(TOWARD_SITE.transform(0, 1), onTheLine, onTheLine, onTheLine), tiles)
    assertEquals(emptyList(), plannedOf(actor))

    intent.push(SOUTH)
    HeadlessWorld.cycle()

    assertEquals(onTheLine, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
    assertEquals(emptyList(), plannedOf(actor))

    intent.push(EAST)
    HeadlessWorld.cycle()

    assertEquals(onTheLine.transform(1, 0), tileOf(actor))
  }

  @Test
  fun `two tiles south of an east west line, facing north, a push south away from it, tapped or held, stands and does not turn`() {
    val actor = walkerAt(AWAY_SITE, Direction.North)
    eastWestLine(actor, AWAY_SITE.z + TILES_OFF_THE_LINE)
    val intent = intentOf(actor)
    intent.tap(SOUTH, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(AWAY_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)
    intent.push(SOUTH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { AWAY_SITE }, tiles)
    assertEquals(Direction.North.angle, facingOf(actor))
    assertEquals(emptyList(), plannedOf(actor))
  }

  @Test
  fun `with an east west line on another level, facing north, a quick tap at two hundred and twenty degrees walks one tile south west and a hold north walks off the row, free of the line`() {
    val actor = walkerAt(OTHER_LEVEL_SITE, Direction.North)
    eastWestLine(actor, OTHER_LEVEL_SITE.z, level = UPPER_LEVEL)
    val intent = intentOf(actor)
    intent.tap(OTHER_WAY_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    val southWest = OTHER_LEVEL_SITE.transform(-1, -1)
    assertEquals(southWest, tileOf(actor))
    assertEquals(Direction.SouthWest.angle, facingOf(actor))

    intent.push(NORTH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(listOf(southWest.transform(0, 1), southWest.transform(0, 2)), tiles)
  }
}
