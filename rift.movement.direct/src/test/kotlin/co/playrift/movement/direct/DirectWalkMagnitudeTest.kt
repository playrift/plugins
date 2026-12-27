package co.playrift.movement.direct

import co.playrift.movement.pathfinding.bfs.BfsPathfinding
import co.playrift.movement.pathfinding.bfs.BfsPathfindingSystem
import rift.components.ControlLayers
import rift.components.ControlScheme
import rift.components.Despawn
import rift.components.Facing
import rift.components.LineAxis
import rift.components.Movement
import rift.components.Moving
import rift.components.Position
import rift.components.Running
import rift.ecs.Anchor
import rift.ecs.AnonymousSystem
import rift.ecs.ComponentsTwo
import rift.ecs.system
import rift.entities.Actor
import rift.entities.Entity
import rift.entities.EntityTypeActor
import rift.scripting.spawn
import rift.scripting.teleport
import rift.testing.HeadlessWorld
import rift.world.Direction
import rift.world.StepType
import rift.world.Tile3
import rift.world.Tile4
import rift.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.jupiter.api.BeforeAll

class DirectWalkMagnitudeTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val LIGHT_SITE = OPEN_GROUND.transform(4, 28)
    private val EDGE_SITE = OPEN_GROUND.transform(8, 28)
    private val TAP_SITE = OPEN_GROUND.transform(12, 28)
    private val HELD_SITE = OPEN_GROUND.transform(16, 28)
    private val DROP_SITE = OPEN_GROUND.transform(20, 28)
    private val SPRING_BACK_SITE = OPEN_GROUND.transform(24, 28)
    private val WALK_CLICK_SITE = OPEN_GROUND.transform(28, 28)
    private val INTERACTION_CLICK_SITE = OPEN_GROUND.transform(32, 28)
    private val ROUNDING_SITE = OPEN_GROUND.transform(4, 40)
    private val LINE_SITE = OPEN_GROUND.transform(8, 40)
    private val OFF_LINE_SITE = OPEN_GROUND.transform(12, 40)
    private val RERISE_SITE = OPEN_GROUND.transform(16, 40)

    private const val WIRE_TURN = 65536.0
    private const val NORTH = 0.0
    private const val EAST = 0.25
    private const val SOUTH = 0.5
    private const val TEN_DEGREES = 1820 / WIRE_TURN
    private const val THIRTY_SEVEN_DEGREES = 6736 / WIRE_TURN
    private const val TWO_HUNDRED_DEGREES = 36409 / WIRE_TURN
    private const val SIXTY_DEGREES = 10923 / WIRE_TURN
    private const val FIFTEEN_UNITS = 15 / WIRE_TURN
    private const val SIXTEEN_UNITS = 16 / WIRE_TURN
    private const val ONE_UNIT_SHORT_OF_A_TURN = 65535 / WIRE_TURN

    private const val EAST_FACING = 1536
    private const val NORTH_FACING = 1024
    private const val THIRTY_SEVEN_DEGREES_FACING = 1235
    private const val TWO_HUNDRED_DEGREES_FACING = 114
    private const val SIXTY_DEGREES_FACING = 1365
    private const val ONE_PAST_NORTH_FACING = 1025

    private const val LIGHT_PUSH = 120
    private const val STEP_MAGNITUDE = 166
    private const val JUST_UNDER_STEP_MAGNITUDE = 165
    private const val PAST_STEP_MAGNITUDE = 200
    private const val FULL_PUSH = 255
    private const val SPRING_BACK_SAMPLE = 120

    private const val TELEPORT_CYCLES = 1
    private const val SETTLE_CYCLES = 4
    private const val HELD_CYCLES = 3
    private const val SAME_FACE_CYCLES = 2
    private const val ROUTE_LENGTH = 4
    private const val TARGET_DISTANCE = 4
    private const val SETTLE_LIMIT = 30
    private const val TILES_OFF_THE_LINE = 2

    private val intents = HashMap<Entity, FakeMoveIntent>()
    private val arrivals = HashMap<Entity, () -> Unit>()

    private val ArrivalSystem: AnonymousSystem<ComponentsTwo<EntityTypeActor, Position>> = system<ComponentsTwo<EntityTypeActor, Position>> {
      name = "DirectWalkMagnitudeTestArrivals"
      run { (_, position) ->
        arrivals.remove(position.entity)?.invoke()
      }
    }

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.pathfinding", "rift.movement.pathfinding.bfs", "rift.movement.direct", "rift.movement.direct.test")
      World.composeAnchor(Anchor.MovementPlan, DirectWalkSystem)
      World.composeAnchor(Anchor.MovementRoute, BfsPathfindingSystem)
      World.composeAnchor(Anchor.AfterInput, ArrivalSystem)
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

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun facingOf(actor: Actor): Int = actor.getComponent<Position>().facingAngle

  private fun walkingOf(actor: Actor): DirectWalking = actor.getComponent<DirectWalking>()

  private fun plannedTypeOf(actor: Actor): StepType = walkingOf(actor).plannedType

  private fun cycleTiles(actor: Actor, cycles: Int): List<Tile3> = (1..cycles).map {
    HeadlessWorld.cycle()
    tileOf(actor)
  }

  private fun walkUntil(actor: Actor, tile: Tile3): List<Tile3> {
    val tiles = ArrayList<Tile3>()
    for (cycle in 1..SETTLE_LIMIT) {
      HeadlessWorld.cycle()
      tiles.add(tileOf(actor))
      if (tileOf(actor) == tile) return tiles
    }

    return tiles
  }

  private fun eastWestLine(actor: Actor, row: Int) {
    actor.getComponent<ControlLayers>().script = ControlScheme(movement = Movement.AlongLine(LineAxis.EastWest, at = row, level = tileOf(actor).height))
  }

  @Test
  fun `a push under the step magnitude faces the stick's exact angle, east, thirty seven and two hundred degrees, and steps, queues and locks nothing`() {
    val actor = walkerAt(LIGHT_SITE, Direction.North)
    val intent = intentOf(actor)
    val angles = listOf(EAST to EAST_FACING, THIRTY_SEVEN_DEGREES to THIRTY_SEVEN_DEGREES_FACING, TWO_HUNDRED_DEGREES to TWO_HUNDRED_DEGREES_FACING)

    for ((towards, facing) in angles) {
      intent.push(towards, magnitude = LIGHT_PUSH)
      HeadlessWorld.cycle()

      assertEquals(LIGHT_SITE, tileOf(actor), "towards $towards")
      assertEquals(facing, facingOf(actor), "towards $towards")
      assertFalse(actor.hasComponent<Moving>(), "towards $towards")
      assertNull(walkingOf(actor).lock, "towards $towards")
      assertNull(walkingOf(actor).queued, "towards $towards")
    }

    HeadlessWorld.cycle(SAME_FACE_CYCLES)

    assertEquals(LIGHT_SITE, tileOf(actor))
    assertEquals(TWO_HUNDRED_DEGREES_FACING, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())
  }

  @Test
  fun `facing north, a push east at exactly the step magnitude walks one tile east, and one just under it only faces east`() {
    val stepper = walkerAt(EDGE_SITE, Direction.North)
    intentOf(stepper).push(EAST, magnitude = STEP_MAGNITUDE)
    HeadlessWorld.cycle()

    assertEquals(EDGE_SITE.transform(1, 0), tileOf(stepper))

    val turner = walkerAt(EDGE_SITE, Direction.North)
    intentOf(turner).push(EAST, magnitude = JUST_UNDER_STEP_MAGNITUDE)
    val tiles = cycleTiles(turner, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { EDGE_SITE }, tiles)
    assertEquals(EAST_FACING, facingOf(turner))
  }

  @Test
  fun `facing north, a quick tap east past the step magnitude walks one normal tile east, from standing and while moving north, with run on`() {
    val stander = walkerAt(TAP_SITE, Direction.North, running = true)
    val standing = intentOf(stander)
    standing.tap(EAST, magnitude = PAST_STEP_MAGNITUDE)
    HeadlessWorld.cycle()
    val standingType = plannedTypeOf(stander)
    standing.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(TAP_SITE.transform(1, 0), tileOf(stander))
    assertEquals(StepType.Normal, standingType)
    assertEquals(Direction.East.angle, facingOf(stander))

    val mover = walkerAt(TAP_SITE.transform(0, -1), Direction.North, running = true)
    val moving = intentOf(mover)
    moving.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(TAP_SITE, tileOf(mover))

    moving.release()
    moving.tap(EAST, magnitude = PAST_STEP_MAGNITUDE)
    HeadlessWorld.cycle()
    val movingType = plannedTypeOf(mover)
    moving.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(TAP_SITE.transform(1, 0), tileOf(mover))
    assertEquals(StepType.Normal, movingType)
  }

  @Test
  fun `held past the step magnitude, the first tile walks as a normal step and from the next centre it runs two tiles a tick with run on, or walks one with run off`() {
    val runner = walkerAt(HELD_SITE, Direction.North, running = true)
    intentOf(runner).push(NORTH, magnitude = PAST_STEP_MAGNITUDE)
    HeadlessWorld.cycle()

    assertEquals(HELD_SITE.transform(0, 1), tileOf(runner))
    assertEquals(StepType.Normal, plannedTypeOf(runner))

    val runTiles = cycleTiles(runner, 2)

    assertEquals(listOf(HELD_SITE.transform(0, 3), HELD_SITE.transform(0, 5)), runTiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(runner))

    val walker = walkerAt(HELD_SITE, Direction.North)
    intentOf(walker).push(NORTH, magnitude = PAST_STEP_MAGNITUDE)
    val walkTiles = cycleTiles(walker, HELD_CYCLES)

    assertEquals((1..HELD_CYCLES).map { north -> HELD_SITE.transform(0, north) }, walkTiles)
    assertEquals(StepType.Normal, plannedTypeOf(walker))
  }

  @Test
  fun `running north, a push dropping under the step magnitude mid run finishes the two run tiles planned, then at the next centre faces its exact angle and the lock clears`() {
    val actor = walkerAt(DROP_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(DROP_SITE.transform(0, 1), tileOf(actor))

    DirectWalk.walk(actor, actor.getComponent<Position>())
    val runTiles = listOf(DROP_SITE.transform(0, 2), DROP_SITE.transform(0, 3))
    assertEquals(runTiles, walkingOf(actor).planned.toList())

    intent.push(SIXTY_DEGREES, magnitude = LIGHT_PUSH)
    DirectWalk.walk(actor, actor.getComponent<Position>())

    assertEquals(runTiles, walkingOf(actor).planned.toList())

    HeadlessWorld.cycle()

    assertEquals(DROP_SITE.transform(0, 3), tileOf(actor))

    val tiles = cycleTiles(actor, 2)

    assertEquals(List(2) { DROP_SITE.transform(0, 3) }, tiles)
    assertEquals(SIXTY_DEGREES_FACING, facingOf(actor))
    assertNull(walkingOf(actor).lock)
  }

  @Test
  fun `facing north with run on, a push east to the full magnitude, then a sample of one hundred and twenty and the release in one tick, is a tap that walks one normal tile east`() {
    val actor = walkerAt(SPRING_BACK_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(EAST, magnitude = FULL_PUSH)
    intent.push(EAST, magnitude = SPRING_BACK_SAMPLE)
    intent.latchRelease()
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(SPRING_BACK_SITE.transform(1, 0), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `walking east with the stick held, a walk click that ends the push is walked to its end north while the stick stays held`() {
    val actor = walkerAt(WALK_CLICK_SITE, Direction.East)
    actor.addComponent(BfsPathfinding())
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle()
    val clicked = WALK_CLICK_SITE.transform(1, 0)
    assertEquals(clicked, tileOf(actor))

    val routeEnd = clicked.transform(0, ROUTE_LENGTH)
    arrivals[actor] = {
      intent.endedByClick()
      actor.replaceComponent(Moving(target = routeEnd))
    }
    val tiles = walkUntil(actor, routeEnd)

    assertEquals((1..ROUTE_LENGTH).map { north -> clicked.transform(0, north) }, tiles.distinct())

    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(routeEnd, tileOf(actor))
  }

  @Test
  fun `walking east with the stick held, an interaction click on a man to the north that ends the push walks to beside him while the stick stays held`() {
    val actor = walkerAt(INTERACTION_CLICK_SITE, Direction.East)
    actor.addComponent(BfsPathfinding())
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle()
    val clicked = INTERACTION_CLICK_SITE.transform(1, 0)
    assertEquals(clicked, tileOf(actor))

    val man = World.spawn(DirectMovementTestPackage.man, Tile4(clicked.transform(0, TARGET_DISTANCE), World.rootShardOf(actor)))
    val beside = clicked.transform(0, TARGET_DISTANCE - 1)
    arrivals[actor] = {
      intent.endedByClick()
      actor.replaceComponent(Moving(target = man))
    }
    val tiles = walkUntil(actor, beside)

    assertEquals((1 until TARGET_DISTANCE).map { north -> clicked.transform(0, north) }, tiles.distinct())

    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(beside, tileOf(actor))
    man.addComponent(Despawn())
  }

  @Test
  fun `a push under the step magnitude faces the rounded stick angle, fifteen units north of north as north, sixteen as one past it, and one short of a turn as north`() {
    val actor = walkerAt(ROUNDING_SITE, Direction.South)
    val intent = intentOf(actor)
    val angles = listOf(FIFTEEN_UNITS to NORTH_FACING, SIXTEEN_UNITS to ONE_PAST_NORTH_FACING, ONE_UNIT_SHORT_OF_A_TURN to NORTH_FACING)

    for ((towards, facing) in angles) {
      intent.push(towards, magnitude = LIGHT_PUSH)
      HeadlessWorld.cycle()

      assertEquals(facing, intent.facingAngle, "towards $towards")
      assertEquals(facing, facingOf(actor), "towards $towards")
      assertEquals(ROUNDING_SITE, tileOf(actor), "towards $towards")
    }
  }

  @Test
  fun `on an east west line, facing north, a light push thirty degrees off east, held, faces exactly east and steps nothing, and a light perpendicular push does nothing`() {
    val actor = walkerAt(LINE_SITE, Direction.North)
    eastWestLine(actor, LINE_SITE.z)
    val intent = intentOf(actor)
    intent.push(SIXTY_DEGREES, magnitude = LIGHT_PUSH)
    val alongTiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { LINE_SITE }, alongTiles)
    assertEquals(EAST_FACING, facingOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)
    intent.push(NORTH, magnitude = LIGHT_PUSH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { LINE_SITE }, tiles)
    assertEquals(EAST_FACING, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())
  }

  @Test
  fun `two tiles south of an east west line, facing east, a light push south away from it does nothing and a light push ten degrees east of north toward it, held, faces north and steps nothing`() {
    val actor = walkerAt(OFF_LINE_SITE, Direction.East)
    eastWestLine(actor, OFF_LINE_SITE.z + TILES_OFF_THE_LINE)
    val intent = intentOf(actor)
    intent.push(SOUTH, magnitude = LIGHT_PUSH)
    HeadlessWorld.cycle()

    assertEquals(OFF_LINE_SITE, tileOf(actor))
    assertEquals(EAST_FACING, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())

    intent.push(TEN_DEGREES, magnitude = LIGHT_PUSH)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals(List(HELD_CYCLES) { OFF_LINE_SITE }, tiles)
    assertEquals(NORTH_FACING, facingOf(actor))
  }

  @Test
  fun `facing north, a tapped push and a new push held east seen at once walk one normal tile for the tap, then the held push walks its first tile normal from the next centre and runs two tiles a tick with run on, or walks one with run off`() {
    val runner = walkerAt(RERISE_SITE, Direction.North, running = true)
    val running = intentOf(runner)
    running.tapThenPush(EAST)
    HeadlessWorld.cycle()

    assertEquals(RERISE_SITE.transform(1, 0), tileOf(runner))
    assertEquals(StepType.Normal, plannedTypeOf(runner))

    running.latchPassed()
    HeadlessWorld.cycle()

    assertEquals(RERISE_SITE.transform(2, 0), tileOf(runner))
    assertEquals(StepType.Normal, plannedTypeOf(runner))

    val runTiles = cycleTiles(runner, 2)

    assertEquals(listOf(RERISE_SITE.transform(4, 0), RERISE_SITE.transform(6, 0)), runTiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(runner))
    assertNull(walkingOf(runner).queued)

    val walker = walkerAt(RERISE_SITE, Direction.North)
    val walking = intentOf(walker)
    walking.tapThenPush(EAST)
    HeadlessWorld.cycle()

    assertEquals(RERISE_SITE.transform(1, 0), tileOf(walker))

    walking.latchPassed()
    val walkTiles = cycleTiles(walker, HELD_CYCLES)

    assertEquals((2..HELD_CYCLES + 1).map { east -> RERISE_SITE.transform(east, 0) }, walkTiles)
    assertEquals(StepType.Normal, plannedTypeOf(walker))
    assertNull(walkingOf(walker).queued)
  }
}
