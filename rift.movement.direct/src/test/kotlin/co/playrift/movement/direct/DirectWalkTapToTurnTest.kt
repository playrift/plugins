package co.playrift.movement.direct

import co.playrift.movement.pathfinding.bfs.BfsPathfinding
import co.playrift.movement.pathfinding.bfs.BfsPathfindingSystem
import rift.components.Clipped
import rift.components.Facing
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
import rift.entities.Npc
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

class DirectWalkTapToTurnTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val OPEN_SITE = OPEN_GROUND.transform(8, 0)
    private val GATE_SITE = OPEN_GROUND.transform(12, 0)
    private val FENCE_SITE = OPEN_GROUND.transform(16, 0)
    private val WALL_NORTH_SITE = OPEN_GROUND.transform(20, 0)
    private val MOVING_WALL_NORTH_SITE = OPEN_GROUND.transform(24, 0)
    private val DIAGONAL_STANDING_SITE = OPEN_GROUND.transform(8, 8)
    private val DIAGONAL_MOVING_SITE = OPEN_GROUND.transform(12, 8)
    private val MID_STEP_SITE = OPEN_GROUND.transform(16, 8)
    private val CONTENT_SITE = OPEN_GROUND.transform(24, 8)
    private val NEWEST_SITE = OPEN_GROUND.transform(20, 12)
    private val CONTENT_NEWEST_SITE = OPEN_GROUND.transform(8, 16)
    private val CONTENT_HELD_SITE = OPEN_GROUND.transform(12, 20)
    private val SAME_TICK_TOWARD_SITE = OPEN_GROUND.transform(28, 0)
    private val SAME_TICK_TURN_SITE = OPEN_GROUND.transform(32, 0)
    private val STANDING_RUN_SITE = OPEN_GROUND.transform(24, 16)

    private const val DEGREES_A_TURN = 360.0
    private const val NORTH = 0.0
    private const val NORTH_EAST = 0.125
    private const val EAST = 0.25
    private const val SOUTH = 0.5
    private const val FOUR_DEGREES = 4.0 / DEGREES_A_TURN
    private const val FIVE_DEGREES = 5.0 / DEGREES_A_TURN
    private const val FIFTEEN_DEGREES = 15.0 / DEGREES_A_TURN
    private const val TWENTY_DEGREES = 20.0 / DEGREES_A_TURN
    private const val TWENTY_TWO_DEGREES = 22.0 / DEGREES_A_TURN
    private const val THIRTY_DEGREES = 30.0 / DEGREES_A_TURN
    private const val MINUS_FIFTEEN_DEGREES = -15.0 / DEGREES_A_TURN
    private const val GATE_TAP_DEGREES = 285.1 / DEGREES_A_TURN
    private const val GATE_HOLD_DEGREES = 285.0 / DEGREES_A_TURN
    private const val FENCE_DEGREES = 297.0 / DEGREES_A_TURN

    private const val QUICK_TAP_MILLIS = 180
    private const val LIGHT_PUSH = 120
    private const val UNDECIDED_MILLIS = 120
    private const val DECIDED_LATER_MILLIS = 700
    private const val RELEASED_PAST_THRESHOLD_MILLIS = 350
    private const val THRESHOLD_MILLIS = 300
    private const val JUST_UNDER_THRESHOLD_MILLIS = 299
    private const val ALREADY_RELEASED_HOLD_MILLIS = 450

    private const val WEST_EDGE = 0
    private const val NORTH_EDGE = 1

    private const val TELEPORT_CYCLES = 1
    private const val SETTLE_CYCLES = 4
    private const val GATE_HELD_CYCLES = 3
    private const val CONTENT_STEPS = 3
    private const val ROUTE_LENGTH = 4
    private const val FIRST_SEND_MILLIS = 0
    private const val SETTLE_LIMIT = 30

    private val intents = HashMap<Entity, FakeMoveIntent>()
    private val arrivals = HashMap<Entity, () -> Unit>()

    private val ArrivalSystem: AnonymousSystem<ComponentsTwo<EntityTypeActor, Position>> = system<ComponentsTwo<EntityTypeActor, Position>> {
      name = "DirectWalkTapToTurnTestArrivals"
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

  private fun plannedTypeOf(actor: Actor): StepType = actor.getComponent<DirectWalking>().plannedType

  private fun wall(actor: Actor, tile: Tile3, edge: Int) {
    World.spawn(DirectMovementTestPackage.castleWall, Tile4(tile, World.rootShardOf(actor)), WorldObjectShape.WALL_STRAIGHT, edge)
  }

  private fun clippedBody(actor: Actor, tile: Tile3): Npc {
    val body = World.spawn(DirectMovementTestPackage.man, Tile4(tile, World.rootShardOf(actor)))
    val clipped = body.findComponent<Clipped>()
    if (clipped == null) body.addComponent(Clipped())

    return body
  }

  private fun cycleTiles(actor: Actor, cycles: Int): List<Tile3> = (1..cycles).map {
    HeadlessWorld.cycle()
    tileOf(actor)
  }

  private fun walkUntil(actor: Actor, tile: Tile3) {
    for (cycle in 1..SETTLE_LIMIT) {
      HeadlessWorld.cycle()
      if (tileOf(actor) == tile) return
    }
  }

  private fun contentSteps(actor: Actor): Tile3 {
    val from = tileOf(actor)
    val steps = Moving()
    actor.replaceComponent(steps)
    for (east in 1..CONTENT_STEPS) steps.addStep(from.transform(east, 0), StepType.Normal)

    return from.transform(CONTENT_STEPS, 0)
  }

  private fun clickRouteNorth(actor: Actor, from: Tile3): Tile3 {
    actor.addComponent(BfsPathfinding())
    val routeEnd = from.transform(0, ROUTE_LENGTH)
    actor.replaceComponent(Moving(target = routeEnd))

    return routeEnd
  }

  private fun arrives(actor: Actor, arrival: () -> Unit) {
    arrivals[actor] = arrival
  }

  private fun arrivesFromRest(actor: Actor, arrival: () -> Unit) {
    arrivals[actor] = {
      val walk = actor.findComponent<Moving>()
      if (walk != null) actor.removeComponent<Moving>()

      arrival()
    }
  }

  @Test
  fun `facing north, a quick tap four degrees off north walks one normal tile north, with run on too`() {
    for (running in listOf(false, true)) {
      val actor = walkerAt(OPEN_SITE, Direction.North, running)
      val intent = intentOf(actor)
      intent.tap(FOUR_DEGREES, heldMillis = QUICK_TAP_MILLIS)
      HeadlessWorld.cycle()
      val plannedType = plannedTypeOf(actor)

      intent.release()
      HeadlessWorld.cycle(SETTLE_CYCLES)

      assertEquals(OPEN_SITE.transform(0, 1), tileOf(actor), "running $running")
      assertEquals(StepType.Normal, plannedType, "running $running")
    }
  }

  @Test
  fun `facing north, a quick tap east walks one normal tile east and faces east, with no turn first`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.tap(EAST, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
    assertEquals(Direction.East.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `facing north, quick taps east of two hundred and ninety nine and of three hundred milliseconds each walk one normal tile east, as how long a push was held decides nothing`() {
    val tapper = walkerAt(OPEN_SITE, Direction.North)
    intentOf(tapper).tap(EAST, heldMillis = JUST_UNDER_THRESHOLD_MILLIS)
    HeadlessWorld.cycle()
    val tappedType = plannedTypeOf(tapper)
    intentOf(tapper).release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(tapper))
    assertEquals(StepType.Normal, tappedType)

    val holder = walkerAt(OPEN_SITE, Direction.North)
    intentOf(holder).tap(EAST, heldMillis = THRESHOLD_MILLIS)
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(holder)
    intentOf(holder).release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(holder))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `facing north, a push east already decided a hold at its first phase turns and walks east at once`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    intentOf(actor).push(EAST)

    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(OPEN_SITE.transform(1, 0), OPEN_SITE.transform(2, 0)), tiles)
    assertEquals(Direction.East.angle, facingOf(actor))
  }

  @Test
  fun `facing north, a push east held a hundred and twenty milliseconds at its first phase walks east at once, a tile a tick`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(EAST, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))

    intent.push(EAST, heldMillis = DECIDED_LATER_MILLIS)
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(OPEN_SITE.transform(2, 0), OPEN_SITE.transform(3, 0)), tiles)
  }

  @Test
  fun `facing north, a push east read at its first phase and released after it at three hundred and fifty milliseconds walks the one normal tile it took there and no more`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(EAST, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)
    assertEquals(OPEN_SITE.transform(1, 0), tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))

    intent.release(heldMillis = RELEASED_PAST_THRESHOLD_MILLIS)
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `a push east read once and released at three hundred or at two hundred and ninety nine milliseconds walks the one tile it took, either way`() {
    val holder = walkerAt(OPEN_SITE, Direction.North)
    intentOf(holder).push(EAST, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()
    intentOf(holder).release(heldMillis = THRESHOLD_MILLIS)
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(holder))

    val tapper = walkerAt(OPEN_SITE, Direction.North)
    intentOf(tapper).push(EAST, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()
    intentOf(tapper).release(heldMillis = JUST_UNDER_THRESHOLD_MILLIS)
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE.transform(1, 0), tileOf(tapper))
    assertEquals(Direction.East.angle, facingOf(tapper))
  }

  @Test
  fun `facing north, a push east first read already released past the threshold turns and walks one normal tile, with run on too`() {
    for (running in listOf(false, true)) {
      val actor = walkerAt(OPEN_SITE, Direction.North, running)
      val intent = intentOf(actor)
      intent.tap(EAST, heldMillis = ALREADY_RELEASED_HOLD_MILLIS)
      HeadlessWorld.cycle()
      val plannedType = plannedTypeOf(actor)

      intent.release()
      HeadlessWorld.cycle(SETTLE_CYCLES)

      assertEquals(OPEN_SITE.transform(1, 0), tileOf(actor), "running $running")
      assertEquals(StepType.Normal, plannedType, "running $running")
    }
  }

  @Test
  fun `with run on, facing north, a push north still undecided walks one normal tile and, held on, runs two tiles a tick from the next centre`() {
    val actor = walkerAt(OPEN_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, heldMillis = UNDECIDED_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(OPEN_SITE.transform(0, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.push(NORTH, heldMillis = DECIDED_LATER_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(OPEN_SITE.transform(0, 3), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `held north drifting to thirty degrees keeps walking north, and a new push at thirty degrees after the release is north east`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    intent.push(TWENTY_DEGREES)
    HeadlessWorld.cycle()
    intent.push(THIRTY_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(OPEN_SITE.transform(0, 3), tileOf(actor))

    intent.release()
    HeadlessWorld.cycle()
    intent.push(THIRTY_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(OPEN_SITE.transform(1, 4), tileOf(actor))
  }

  @Test
  fun `facing north with a lasting content face, a light push east turns the body east and the content face goes`() {
    val actor = walkerAt(OPEN_SITE, Direction.North)
    actor.replaceComponent(Facing(Direction.North.angle))
    HeadlessWorld.cycle()
    assertEquals(Direction.North.angle, facingOf(actor))

    val intent = intentOf(actor)
    intent.push(EAST, magnitude = LIGHT_PUSH)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(OPEN_SITE, tileOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))
  }

  @Test
  fun `with run on, standing facing north, a hold twenty degrees east of north whose second tile north is walled off walks the first tile north as a normal step and at the next centre stops there facing north, taking no slide`() {
    val actor = walkerAt(STANDING_RUN_SITE, Direction.North, running = true)
    val first = STANDING_RUN_SITE.transform(0, 1)
    wall(actor, first, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertTrue(view.canTraverse(STANDING_RUN_SITE, Direction.North))
    assertFalse(view.canTraverse(first, Direction.North))
    assertFalse(view.canTraverse(first, Direction.NorthEast))
    assertTrue(view.canTraverse(first, Direction.East))

    intentOf(actor).push(TWENTY_DEGREES)
    DirectWalk.walk(actor, actor.getComponent<Position>())

    assertEquals(listOf(first), actor.getComponent<DirectWalking>().planned.toList())
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    HeadlessWorld.cycle()
    assertEquals(first, tileOf(actor))

    DirectWalk.walk(actor, actor.getComponent<Position>())

    assertEquals(emptyList(), actor.getComponent<DirectWalking>().planned.toList())

    HeadlessWorld.cycle()

    assertEquals(first, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing at a gate with a wall to the west, facing south, a quick tap at two hundred and eighty five degrees turns west and does not slide`() {
    val actor = walkerAt(GATE_SITE, Direction.South)
    wall(actor, GATE_SITE, WEST_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(GATE_SITE, Direction.West))
    assertFalse(view.canTraverse(GATE_SITE, Direction.NorthWest))
    assertTrue(view.canTraverse(GATE_SITE, Direction.North))

    val intent = intentOf(actor)
    intent.tap(GATE_TAP_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(GATE_SITE, tileOf(actor))
    assertEquals(Direction.West.angle, facingOf(actor))
  }

  @Test
  fun `standing at a gate with a wall to the west, facing south, a hold at two hundred and eighty five degrees for three ticks turns west once and never slides`() {
    val actor = walkerAt(GATE_SITE, Direction.South)
    wall(actor, GATE_SITE, WEST_EDGE)
    assertFalse(World.collisionView(actor).canTraverse(GATE_SITE, Direction.West))

    intentOf(actor).push(GATE_HOLD_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(GATE_SITE, tileOf(actor))
    assertEquals(Direction.West.angle, facingOf(actor))
    assertTrue(actor.hasComponent<Facing>())

    val tiles = cycleTiles(actor, GATE_HELD_CYCLES - 1)

    assertEquals(List(GATE_HELD_CYCLES - 1) { GATE_SITE }, tiles)
    assertEquals(Direction.West.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())
  }

  @Test
  fun `walking north along a fence to the west, the stick swung to two hundred and ninety seven degrees, north west's, slides north as before`() {
    val start = FENCE_SITE.transform(0, -1)
    val actor = walkerAt(start, Direction.North)
    wall(actor, FENCE_SITE, WEST_EDGE)
    wall(actor, FENCE_SITE.transform(0, 1), WEST_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(FENCE_SITE, Direction.West))
    assertFalse(view.canTraverse(FENCE_SITE, Direction.NorthWest))
    assertTrue(view.canTraverse(FENCE_SITE, Direction.North))

    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(FENCE_SITE, tileOf(actor))

    intent.push(FENCE_DEGREES)
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(FENCE_SITE.transform(0, 1), FENCE_SITE.transform(0, 2)), tiles)
  }

  @Test
  fun `standing below a wall to the north, facing north, a quick tap fifteen degrees east walks no tile, does not slide and the face is no turn`() {
    val actor = walkerAt(WALL_NORTH_SITE, Direction.North)
    wall(actor, WALL_NORTH_SITE, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(WALL_NORTH_SITE, Direction.North))
    assertFalse(view.canTraverse(WALL_NORTH_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(WALL_NORTH_SITE, Direction.East))

    val intent = intentOf(actor)
    intent.tap(FIFTEEN_DEGREES, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(WALL_NORTH_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(WALL_NORTH_SITE, tileOf(actor))
  }

  @Test
  fun `standing below a wall to the north, facing south, a hold at five, fifteen, twenty two or minus fifteen degrees stays and faces north`() {
    for (towards in listOf(FIVE_DEGREES, FIFTEEN_DEGREES, TWENTY_TWO_DEGREES, MINUS_FIFTEEN_DEGREES)) {
      val actor = walkerAt(WALL_NORTH_SITE, Direction.South)
      wall(actor, WALL_NORTH_SITE, NORTH_EDGE)
      assertFalse(World.collisionView(actor).canTraverse(WALL_NORTH_SITE, Direction.North))

      val intent = intentOf(actor)
      intent.push(towards)
      val tiles = cycleTiles(actor, 2)
      intent.release()
      HeadlessWorld.cycle()

      assertEquals(listOf(WALL_NORTH_SITE, WALL_NORTH_SITE), tiles, "towards $towards")
      assertEquals(Direction.North.angle, facingOf(actor), "towards $towards")
    }
  }

  @Test
  fun `walked north to a wall, released, a new push fifteen degrees east into it is standing again, so it faces north and does not slide`() {
    val actor = walkerAt(WALL_NORTH_SITE.transform(0, -1), Direction.North)
    wall(actor, WALL_NORTH_SITE, NORTH_EDGE)
    assertFalse(World.collisionView(actor).canTraverse(WALL_NORTH_SITE, Direction.North))

    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(WALL_NORTH_SITE, tileOf(actor))

    intent.release()
    HeadlessWorld.cycle()
    intent.push(FIFTEEN_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(WALL_NORTH_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
    assertFalse(actor.hasComponent<Facing>())
  }

  @Test
  fun `walking north into a wall to the north, the stick turned fifteen degrees east stays and faces north, taking no slide`() {
    val actor = walkerAt(MOVING_WALL_NORTH_SITE.transform(0, -1), Direction.North)
    wall(actor, MOVING_WALL_NORTH_SITE, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(MOVING_WALL_NORTH_SITE, Direction.North))
    assertFalse(view.canTraverse(MOVING_WALL_NORTH_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(MOVING_WALL_NORTH_SITE, Direction.East))

    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(MOVING_WALL_NORTH_SITE, tileOf(actor))

    intent.push(FIFTEEN_DEGREES)
    HeadlessWorld.cycle()

    assertEquals(MOVING_WALL_NORTH_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing with north east alone refused, facing north east, a quick tap at forty five degrees steps one tile north, the anticlockwise half`() {
    val actor = walkerAt(DIAGONAL_STANDING_SITE, Direction.NorthEast)
    clippedBody(actor, DIAGONAL_STANDING_SITE.transform(1, 1))

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(DIAGONAL_STANDING_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(DIAGONAL_STANDING_SITE, Direction.North))
    assertTrue(view.canTraverse(DIAGONAL_STANDING_SITE, Direction.East))

    val intent = intentOf(actor)
    intent.tap(NORTH_EAST, heldMillis = QUICK_TAP_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(DIAGONAL_STANDING_SITE.transform(0, 1), tileOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(DIAGONAL_STANDING_SITE.transform(0, 1), tileOf(actor))
  }

  @Test
  fun `walking north east with north east alone refused ahead, the stick at forty five degrees slides north, the anticlockwise half, as before`() {
    val actor = walkerAt(DIAGONAL_MOVING_SITE.transform(-1, -1), Direction.NorthEast)
    clippedBody(actor, DIAGONAL_MOVING_SITE.transform(1, 1))

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(DIAGONAL_MOVING_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(DIAGONAL_MOVING_SITE, Direction.North))

    intentOf(actor).push(NORTH_EAST)
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(DIAGONAL_MOVING_SITE, DIAGONAL_MOVING_SITE.transform(0, 1)), tiles)
  }

  @Test
  fun `running east, a quick tap south pressed and released between two phases walks one normal tile south from the tile reached at the next centre`() {
    val actor = walkerAt(MID_STEP_SITE, Direction.East, running = true)
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle(2)
    assertEquals(MID_STEP_SITE.transform(3, 0), tileOf(actor))

    intent.release()
    intent.tap(SOUTH)
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(MID_STEP_SITE.transform(3, -1), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `running north, quick taps east and then south in one window walk only the newer, south`() {
    val actor = walkerAt(NEWEST_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle(2)
    assertEquals(NEWEST_SITE.transform(0, 3), tileOf(actor))

    intent.release()
    intent.tap(EAST)
    intent.release()
    intent.tap(SOUTH)
    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(NEWEST_SITE.transform(0, 2), tileOf(actor))
  }

  @Test
  fun `content steps laid in the tick a quick tap south arrives are walked to their end, and the tap then walks one normal tile south at the next centre`() {
    val actor = walkerAt(CONTENT_SITE, Direction.East)
    val intent = intentOf(actor)
    val stepsEnd = contentSteps(actor)
    intent.tap(SOUTH)
    HeadlessWorld.cycle()
    intent.release()

    walkUntil(actor, stepsEnd)
    assertEquals(stepsEnd, tileOf(actor))

    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(stepsEnd.transform(0, -1), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `content steps laid with a quick tap east, then laid again with a newer quick tap south, walk only the newer, south, at their end`() {
    val actor = walkerAt(CONTENT_NEWEST_SITE, Direction.East)
    val intent = intentOf(actor)
    contentSteps(actor)
    intent.tap(EAST)
    HeadlessWorld.cycle()
    intent.release()

    actor.removeComponent<Moving>()
    val stepsEnd = contentSteps(actor)
    intent.tap(SOUTH)
    HeadlessWorld.cycle()
    intent.release()

    walkUntil(actor, stepsEnd)
    assertEquals(stepsEnd, tileOf(actor))

    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(stepsEnd.transform(0, -1), tileOf(actor))
  }

  @Test
  fun `content steps laid in the tick a push south arrives are walked to their end, and the push still held there walks south from it`() {
    val actor = walkerAt(CONTENT_HELD_SITE, Direction.East)
    val intent = intentOf(actor)
    val stepsEnd = contentSteps(actor)
    intent.push(SOUTH)

    walkUntil(actor, stepsEnd)
    assertEquals(stepsEnd, tileOf(actor))

    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(stepsEnd.transform(0, -1), tileOf(actor))
  }

  @Test
  fun `walking a click route north, a push north from rest that ends the route as it arrives walks direct's one normal tile north in that same tick and the route takes no step`() {
    val actor = walkerAt(SAME_TICK_TOWARD_SITE, Direction.North)
    val routeEnd = clickRouteNorth(actor, SAME_TICK_TOWARD_SITE)
    val onTheWay = SAME_TICK_TOWARD_SITE.transform(0, 1)
    walkUntil(actor, onTheWay)
    assertEquals(onTheWay, tileOf(actor))

    val intent = intentOf(actor)
    arrivesFromRest(actor) { intent.push(NORTH, heldMillis = FIRST_SEND_MILLIS) }
    HeadlessWorld.cycle()

    assertEquals(onTheWay.transform(0, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    arrives(actor) { intent.release() }
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(onTheWay.transform(0, 1), tileOf(actor))
    assertTrue(tileOf(actor) != routeEnd)
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `walking a click route north, a push east from rest that ends the route as it arrives walks direct's one normal tile east in that same tick and the route takes no step`() {
    val actor = walkerAt(SAME_TICK_TURN_SITE, Direction.North)
    clickRouteNorth(actor, SAME_TICK_TURN_SITE)
    val onTheWay = SAME_TICK_TURN_SITE.transform(0, 1)
    walkUntil(actor, onTheWay)
    assertEquals(onTheWay, tileOf(actor))

    val intent = intentOf(actor)
    arrivesFromRest(actor) { intent.push(EAST, heldMillis = FIRST_SEND_MILLIS) }
    HeadlessWorld.cycle()

    assertEquals(onTheWay.transform(1, 0), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))
    assertEquals(Direction.East.angle, facingOf(actor))

    arrives(actor) { intent.release() }
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(onTheWay.transform(1, 0), tileOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }
}
