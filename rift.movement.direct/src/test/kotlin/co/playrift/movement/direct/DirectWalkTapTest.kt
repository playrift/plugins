package co.playrift.movement.direct

import rift.components.Moving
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
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

class DirectWalkTapTest {
  companion object {
    private val SPAWN = Tile3(3200, 3200, 0)
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val DIAGONAL_SLIDE_SITE = OPEN_GROUND.transform(-4, 3)
    private val DIAGONAL_SLIDE_START = DIAGONAL_SLIDE_SITE.transform(0, -1)
    private val CARDINAL_SLIDE_SITE = OPEN_GROUND.transform(-1, 3)
    private val CARDINAL_SLIDE_START = CARDINAL_SLIDE_SITE.transform(-1, 0)
    private val SECTOR_SITE = OPEN_GROUND.transform(2, -2)

    private const val SECTORS = 8
    private const val NORTH = 0.0
    private const val EAST = 0.25
    private const val DEGREES_A_TURN = 360.0
    private const val TWENTY_TWO_AND_A_HALF_DEGREES = 22.5 / DEGREES_A_TURN
    private const val THIRTY_AND_A_HALF_DEGREES = 30.5 / DEGREES_A_TURN
    private const val FIFTY_NINE_AND_A_HALF_DEGREES = 59.5 / DEGREES_A_TURN
    private const val TWENTY_DEGREES = 20.0 / DEGREES_A_TURN

    private const val NORTH_EDGE = 1
    private const val EAST_EDGE = 2

    private const val TELEPORT_CYCLES = 1
    private const val AFTER_TAP_CYCLES = 4
    private const val HELD_CYCLES = 3

    private val intents = HashMap<Entity, FakeMoveIntent>()

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.direct", "rift.movement.direct.test")
      World.composeAnchor(Anchor.MovementPlan, DirectWalkSystem)
      MoveIntents.intentOf = { entity -> intents[entity] }
    }
  }

  private fun walker(running: Boolean): Actor {
    val actor = HeadlessWorld.login().actor
    assertEquals(SPAWN, tileOf(actor))

    intents[actor] = FakeMoveIntent(actor)
    if (running) actor.addComponent(Running())

    return actor
  }

  private fun walkerAt(tile: Tile3): Actor {
    val actor = walker(running = true)

    actor.teleport(tile)
    HeadlessWorld.cycle(TELEPORT_CYCLES)
    assertEquals(tile, tileOf(actor))

    return actor
  }

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun plannedTypeOf(actor: Actor): StepType = actor.getComponent<DirectWalking>().plannedType

  private fun wall(actor: Actor, tile: Tile3, edge: Int) {
    World.spawn(DirectMovementTestPackage.castleWall, Tile4(tile, World.rootShardOf(actor)), WorldObjectShape.WALL_STRAIGHT, edge)
  }

  private fun facingOf(actor: Actor): Int = actor.getComponent<Position>().facingAngle

  private fun stepOf(from: Tile3, direction: Direction): Tile3 = from.transform(direction.getDeltaX(), direction.getDeltaZ())

  private fun face(actor: Actor, direction: Direction) {
    actor.getComponent<Position>().facingAngle = direction.angle
  }

  private fun walkThere(actor: Actor, towards: Double, there: Tile3) {
    val intent = intentOf(actor)
    intent.push(towards)
    HeadlessWorld.cycle()
    assertEquals(there, tileOf(actor))
  }

  private fun tapThenSettle(actor: Actor, towards: Double): StepType {
    val intent = intentOf(actor)
    intent.tap(towards)
    HeadlessWorld.cycle()

    val plannedType = plannedTypeOf(actor)
    intent.release()
    HeadlessWorld.cycle(AFTER_TAP_CYCLES)

    return plannedType
  }

  @Test
  fun `with run on, a quick tap north facing north walks exactly one tile north as a normal step`() {
    val actor = walker(running = true)
    face(actor, Direction.North)

    val plannedType = tapThenSettle(actor, NORTH)

    assertEquals(SPAWN.transform(0, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `with run on, a quick tap at each of the eight sectors facing its way on open ground walks the sector's one tile as a normal step`() {
    for (sector in 0 until SECTORS) {
      val actor = walkerAt(SECTOR_SITE)
      face(actor, TileSteps.directionOf(sector))

      val plannedType = tapThenSettle(actor, sector.toDouble() / SECTORS)

      assertEquals(stepOf(SECTOR_SITE, TileSteps.directionOf(sector)), tileOf(actor), "sector $sector")
      assertEquals(StepType.Normal, plannedType, "sector $sector")
    }
  }

  @Test
  fun `with run on, a quick tap thirty and a half or fifty nine and a half degrees off north facing north east walks the one tile north east as a normal step`() {
    for (towards in listOf(THIRTY_AND_A_HALF_DEGREES, FIFTY_NINE_AND_A_HALF_DEGREES)) {
      val actor = walker(running = true)
      face(actor, Direction.NorthEast)

      val plannedType = tapThenSettle(actor, towards)

      assertEquals(SPAWN.transform(1, 1), tileOf(actor), "towards $towards")
      assertEquals(StepType.Normal, plannedType, "towards $towards")
    }
  }

  @Test
  fun `with run on, a quick tap twenty two and a half degrees off north straight after a push north's first tile, a new push while moving, walks one tile north as twenty two and a half degrees is north's`() {
    val actor = walker(running = true)
    intentOf(actor).push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(SPAWN.transform(0, 1), tileOf(actor))

    val plannedType = tapThenSettle(actor, TWENTY_TWO_AND_A_HALF_DEGREES)

    assertEquals(SPAWN.transform(0, 2), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `with run on, a stick held north three ticks walks its first tile and runs two a tick after, five tiles north`() {
    val actor = walker(running = true)
    intentOf(actor).push(NORTH)

    HeadlessWorld.cycle(HELD_CYCLES)

    assertEquals(SPAWN.transform(0, 1 + 2 * (HELD_CYCLES - 1)), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, running north and then a quick tap east at the next centre finishes the run tiles and walks one tile east`() {
    val actor = walkerAt(SPAWN.transform(0, -1))
    intentOf(actor).push(NORTH)
    HeadlessWorld.cycle(2)
    assertEquals(SPAWN.transform(0, 2), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
    assertTrue(World.collisionView(actor).canTraverse(SPAWN.transform(0, 2), Direction.East))

    val plannedType = tapThenSettle(actor, EAST)

    assertEquals(SPAWN.transform(1, 2), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `with run on, a quick tap north facing north and then north held from the next tick walks one tile, then the held push's first tile, and then runs two a tick`() {
    val actor = walker(running = true)
    face(actor, Direction.North)
    val intent = intentOf(actor)
    intent.tap(NORTH)
    HeadlessWorld.cycle()
    assertEquals(SPAWN.transform(0, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.release()
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(SPAWN.transform(0, 2), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    HeadlessWorld.cycle()
    assertEquals(SPAWN.transform(0, 4), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, a push north's first tile and then a quick tap thirty and a half degrees off north with north east refused and north open slides one walk tile north`() {
    val actor = walkerAt(DIAGONAL_SLIDE_START)
    wall(actor, DIAGONAL_SLIDE_SITE, EAST_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(DIAGONAL_SLIDE_SITE, Direction.NorthEast))
    assertFalse(view.canTraverse(DIAGONAL_SLIDE_SITE, Direction.East))
    assertTrue(view.canTraverse(DIAGONAL_SLIDE_SITE, Direction.North))

    walkThere(actor, NORTH, DIAGONAL_SLIDE_SITE)
    intentOf(actor).release()

    val plannedType = tapThenSettle(actor, THIRTY_AND_A_HALF_DEGREES)

    assertEquals(DIAGONAL_SLIDE_SITE.transform(0, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `with run on, a push east's first tile and then a quick tap twenty degrees off north with a wall on the north edge stays and faces north, taking no slide`() {
    val actor = walkerAt(CARDINAL_SLIDE_START)
    wall(actor, CARDINAL_SLIDE_SITE, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(CARDINAL_SLIDE_SITE, Direction.North))
    assertFalse(view.canTraverse(CARDINAL_SLIDE_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(CARDINAL_SLIDE_SITE, Direction.East))

    walkThere(actor, EAST, CARDINAL_SLIDE_SITE)
    intentOf(actor).release()

    tapThenSettle(actor, TWENTY_DEGREES)

    assertEquals(CARDINAL_SLIDE_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `with run off, a quick tap north facing north walks one tile and a stick held north walks one tile a tick`() {
    val tapper = walker(running = false)
    face(tapper, Direction.North)

    val plannedType = tapThenSettle(tapper, NORTH)

    assertEquals(SPAWN.transform(0, 1), tileOf(tapper))
    assertEquals(StepType.Normal, plannedType)

    val holder = walker(running = false)
    intentOf(holder).push(NORTH)
    val tiles = (1..HELD_CYCLES).map {
      HeadlessWorld.cycle()
      tileOf(holder)
    }

    assertEquals((1..HELD_CYCLES).map { north -> SPAWN.transform(0, north) }, tiles)
  }
}
