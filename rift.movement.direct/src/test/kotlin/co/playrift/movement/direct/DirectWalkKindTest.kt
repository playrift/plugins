package co.playrift.movement.direct

import rift.components.ControlLayers
import rift.components.ControlScheme
import rift.components.Facing
import rift.components.LineAxis
import rift.components.MoveKind
import rift.components.Movement
import rift.components.Moving
import rift.components.Position
import rift.components.Running
import rift.ecs.Anchor
import rift.entities.Actor
import rift.entities.Entity
import rift.scripting.teleport
import rift.testing.HeadlessWorld
import rift.world.Direction
import rift.world.StepType
import rift.world.Tile3
import rift.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.BeforeAll

class DirectWalkKindTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val SECTOR_SITE = OPEN_GROUND.transform(4, 52)
    private val NEAREST_SITE = OPEN_GROUND.transform(8, 52)
    private val ONE_FACE_SITE = OPEN_GROUND.transform(12, 52)
    private val FACE_THEN_STEP_SITE = OPEN_GROUND.transform(16, 52)
    private val STEP_TAP_SITE = OPEN_GROUND.transform(20, 52)
    private val DOUBLE_TAP_SITE = OPEN_GROUND.transform(24, 52)
    private val RUN_ON_SITE = OPEN_GROUND.transform(28, 52)
    private val RUN_OFF_SITE = OPEN_GROUND.transform(32, 52)
    private val WALKED_DOUBLE_TAP_SITE = OPEN_GROUND.transform(4, 64)
    private val FULL_HOLD_SITE = OPEN_GROUND.transform(8, 64)
    private val UPGRADE_SITE = OPEN_GROUND.transform(12, 64)
    private val DOUBLE_FROM_THE_START_SITE = OPEN_GROUND.transform(16, 64)
    private val LATE_UPGRADE_SITE = OPEN_GROUND.transform(20, 64)
    private val STEP_TO_RUN_SITE = OPEN_GROUND.transform(24, 64)
    private val PACE_SITE = OPEN_GROUND.transform(28, 64)
    private val LINE_SITE = OPEN_GROUND.transform(4, 76)
    private val EASED_RUN_SITE = OPEN_GROUND.transform(8, 76)
    private val WOBBLE_SITE = OPEN_GROUND.transform(32, 64)
    private val DOUBLE_WAITS_SITE = OPEN_GROUND.transform(12, 76)
    private val RERISE_SITE = OPEN_GROUND.transform(16, 76)
    private val SWUNG_DOUBLE_TAP_SITE = OPEN_GROUND.transform(20, 76)
    private val OWED_THEN_STEP_TAP_SITE = OPEN_GROUND.transform(24, 76)
    private val STEP_TAP_BESIDE_DOUBLE_RUN_ON_SITE = OPEN_GROUND.transform(28, 76)
    private val STEP_TAP_BESIDE_DOUBLE_RUN_OFF_SITE = OPEN_GROUND.transform(32, 76)
    private val RUN_OFF_UPGRADE_SITE = OPEN_GROUND.transform(4, 88)
    private val RUN_OFF_DOUBLE_FROM_THE_START_SITE = OPEN_GROUND.transform(8, 88)
    private val RUN_TAP_ON_SITE = OPEN_GROUND.transform(12, 88)
    private val RUN_TAP_OFF_SITE = OPEN_GROUND.transform(16, 88)
    private val SPRUNG_BACK_RUN_TAP_SITE = OPEN_GROUND.transform(20, 88)
    private val LATE_RUN_ON_SITE = OPEN_GROUND.transform(4, 100)
    private val LATE_RUN_OFF_SITE = OPEN_GROUND.transform(8, 100)
    private val ONE_DRAIN_FLICK_ON_SITE = OPEN_GROUND.transform(12, 100)
    private val ONE_DRAIN_FLICK_OFF_SITE = OPEN_GROUND.transform(16, 100)
    private val STEP_FIRST_FLICK_ON_SITE = OPEN_GROUND.transform(20, 100)
    private val STEP_FIRST_FLICK_OFF_SITE = OPEN_GROUND.transform(24, 100)

    private const val DEGREES_A_TURN = 360.0
    private const val NORTH = 0.0
    private const val EAST = 0.25
    private const val TWENTY_DEGREES = 20.0 / DEGREES_A_TURN
    private const val TWENTY_FIVE_DEGREES = 25.0 / DEGREES_A_TURN
    private const val THIRTY_DEGREES = 30.0 / DEGREES_A_TURN
    private const val THIRTY_FOUR_DEGREES = 34.0 / DEGREES_A_TURN
    private const val SIXTY_DEGREES = 60.0 / DEGREES_A_TURN
    private const val EIGHTY_DEGREES = 80.0 / DEGREES_A_TURN
    private const val HUNDRED_DEGREES = 100.0 / DEGREES_A_TURN
    private const val HUNDRED_AND_FORTY_DEGREES = 140.0 / DEGREES_A_TURN

    private const val LIGHT_PUSH = 120
    private const val WOBBLE_PUSH = 130
    private const val MID_PUSH = 200
    private const val EASED_PUSH = 240
    private const val UNDER_THE_RUN_LINE_PUSH = 250
    private const val STILL_RUNNING_PUSH = 245
    private const val SPRING_BACK_SAMPLE = 120
    private const val FULL_PUSH = 255

    private const val TELEPORT_CYCLES = 1
    private const val SETTLE_CYCLES = 4
    private const val HELD_CYCLES = 3
    private const val FULL_HOLD_CYCLES = 4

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

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun facingOf(actor: Actor): Int = actor.getComponent<Position>().facingAngle

  private fun plannedTypeOf(actor: Actor): StepType = actor.getComponent<DirectWalking>().plannedType

  private fun cycleTiles(actor: Actor, cycles: Int): List<Tile3> = (1..cycles).map {
    HeadlessWorld.cycle()
    tileOf(actor)
  }

  private fun north(site: Tile3, tiles: Int): Tile3 = site.transform(0, tiles)

  private fun east(site: Tile3, tiles: Int): Tile3 = site.transform(tiles, 0)

  @Test
  fun `facing south, a rotate push twenty degrees east of north faces north, twenty five degrees faces north east, and facing north thirty degrees holds north while thirty four gives way to north east`() {
    val held = walkerAt(SECTOR_SITE, Direction.South)
    val heldIntent = intentOf(held)
    heldIntent.push(TWENTY_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.North.angle, facingOf(held))
    assertEquals(SECTOR_SITE, tileOf(held))
    assertFalse(held.hasComponent<Moving>())

    heldIntent.push(THIRTY_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.North.angle, facingOf(held))

    heldIntent.push(THIRTY_FOUR_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.NorthEast.angle, facingOf(held))
    assertEquals(SECTOR_SITE, tileOf(held))

    val nearest = walkerAt(NEAREST_SITE, Direction.South)
    intentOf(nearest).push(TWENTY_FIVE_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.NorthEast.angle, facingOf(nearest))
    assertEquals(NEAREST_SITE, tileOf(nearest))
  }

  @Test
  fun `facing north, a rotate push held at eighty degrees turns east once, the engine's turn toward a direction, a hundred degrees turns nothing more, and a hundred and forty turns south east once`() {
    val actor = walkerAt(ONE_FACE_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(EIGHTY_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    val faces = (1..HELD_CYCLES).map {
      HeadlessWorld.cycle()
      actor.hasComponent<Facing>()
    }

    assertEquals(listOf(true, false, false), faces)
    assertEquals(Direction.East.angle, facingOf(actor))

    intent.push(HUNDRED_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertFalse(actor.hasComponent<Facing>())
    assertEquals(Direction.East.angle, facingOf(actor))

    intent.push(HUNDRED_AND_FORTY_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    val turnFaces = (1..2).map {
      HeadlessWorld.cycle()
      actor.hasComponent<Facing>()
    }

    assertEquals(listOf(true, false), turnFaces)
    assertEquals(Direction.SouthEast.angle, facingOf(actor))
    assertEquals(ONE_FACE_SITE, tileOf(actor))
  }

  @Test
  fun `facing north, a rotate push east faces east, and a step north planned at the next centre takes away that face, so the walk ends facing north`() {
    val actor = walkerAt(FACE_THEN_STEP_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(EAST, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.East.angle, facingOf(actor))

    intent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    DirectWalk.walk(actor, actor.getComponent<Position>())

    assertFalse(actor.hasComponent<Facing>())

    HeadlessWorld.cycle()
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(FACE_THEN_STEP_SITE, 1), tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `with run on, a tapped step walks one normal tile`() {
    val actor = walkerAt(STEP_TAP_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.tap(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()
    val plannedType = plannedTypeOf(actor)
    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(STEP_TAP_SITE, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedType)
  }

  @Test
  fun `with run on, a tapped double step runs two tiles in one tick and stops`() {
    val actor = walkerAt(DOUBLE_TAP_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.tap(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(north(DOUBLE_TAP_SITE, 2), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(DOUBLE_TAP_SITE, 2), tileOf(actor))
  }

  @Test
  fun `with run on, a held run runs two tiles a tick from the first centre`() {
    val actor = walkerAt(RUN_ON_SITE, Direction.North, running = true)
    intentOf(actor).push(NORTH, kind = MoveKind.Run)
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(north(RUN_ON_SITE, 2), north(RUN_ON_SITE, 4)), tiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run off, a held run walks one normal tile a tick from the first centre`() {
    val actor = walkerAt(RUN_OFF_SITE, Direction.North)
    intentOf(actor).push(NORTH, kind = MoveKind.Run)
    val tiles = cycleTiles(actor, HELD_CYCLES)

    assertEquals((1..HELD_CYCLES).map { tiles -> north(RUN_OFF_SITE, tiles) }, tiles)
    assertEquals(StepType.Normal, plannedTypeOf(actor))
  }

  @Test
  fun `with run off, a hard tap, a tapped double step, walks one normal tile and stops`() {
    val actor = walkerAt(WALKED_DOUBLE_TAP_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.tap(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(north(WALKED_DOUBLE_TAP_SITE, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.release()
    val tiles = cycleTiles(actor, SETTLE_CYCLES)

    assertEquals(List(SETTLE_CYCLES) { north(WALKED_DOUBLE_TAP_SITE, 1) }, tiles)
  }

  @Test
  fun `with run off, a hard tap east whose stick swings north at the next tick walks one tile east and then one north, owing no second tile east`() {
    val actor = walkerAt(SWUNG_DOUBLE_TAP_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.tap(EAST, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(east(SWUNG_DOUBLE_TAP_SITE, 1), tileOf(actor))

    intent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(east(SWUNG_DOUBLE_TAP_SITE, 1), 1), tileOf(actor))
  }

  @Test
  fun `with run off, a full hold, a double step raised to run at the next send, walks one tile a tick`() {
    val actor = walkerAt(FULL_HOLD_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()
    intent.push(NORTH, kind = MoveKind.Run)
    val tiles = listOf(tileOf(actor)) + cycleTiles(actor, FULL_HOLD_CYCLES - 1)

    assertEquals((1..FULL_HOLD_CYCLES).map { tiles -> north(FULL_HOLD_SITE, tiles) }, tiles)
    assertEquals(StepType.Normal, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, a held step raised to a double step at the next centre walks one more tile and then waits, ending where a double step from the start ends`() {
    val upgraded = walkerAt(UPGRADE_SITE, Direction.North, running = true)
    val upgradedIntent = intentOf(upgraded)
    upgradedIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(UPGRADE_SITE, 1), tileOf(upgraded))

    upgradedIntent.push(NORTH, kind = MoveKind.DoubleStep)
    val tiles = cycleTiles(upgraded, HELD_CYCLES)
    upgradedIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(List(HELD_CYCLES) { north(UPGRADE_SITE, 2) }, tiles)
    assertEquals(north(UPGRADE_SITE, 2), tileOf(upgraded))

    val doubled = walkerAt(DOUBLE_FROM_THE_START_SITE, Direction.North, running = true)
    val doubledIntent = intentOf(doubled)
    doubledIntent.push(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle(HELD_CYCLES)
    doubledIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(DOUBLE_FROM_THE_START_SITE, 2), tileOf(doubled))
  }

  @Test
  fun `with run on, a held step raised to a double step after the next centre is still a step, walking on one normal tile a tick`() {
    val actor = walkerAt(LATE_UPGRADE_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    val stepTiles = cycleTiles(actor, 2)

    intent.push(NORTH, kind = MoveKind.DoubleStep)
    val lateTiles = cycleTiles(actor, 2)

    assertEquals(listOf(north(LATE_UPGRADE_SITE, 1), north(LATE_UPGRADE_SITE, 2)), stepTiles)
    assertEquals(listOf(north(LATE_UPGRADE_SITE, 3), north(LATE_UPGRADE_SITE, 4)), lateTiles)
    assertEquals(StepType.Normal, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, a held step raised to run at the next centre runs two tiles a tick from that centre`() {
    val actor = walkerAt(STEP_TO_RUN_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(STEP_TO_RUN_SITE, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.push(NORTH, kind = MoveKind.Run)
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(north(STEP_TO_RUN_SITE, 3), north(STEP_TO_RUN_SITE, 5)), tiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `under an east west line, facing north, a rotate push thirty degrees off east faces east, and a tapped double step the same way runs two tiles east along it with run on`() {
    val actor = walkerAt(LINE_SITE, Direction.North, running = true)
    actor.getComponent<ControlLayers>().script = ControlScheme(movement = Movement.AlongLine(LineAxis.EastWest, at = LINE_SITE.z, level = LINE_SITE.height))
    val intent = intentOf(actor)
    intent.push(SIXTY_DEGREES, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    assertEquals(Direction.East.angle, facingOf(actor))
    assertEquals(LINE_SITE, tileOf(actor))

    intent.release()
    HeadlessWorld.cycle()
    intent.tap(SIXTY_DEGREES, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(east(LINE_SITE, 2), tileOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(east(LINE_SITE, 2), tileOf(actor))
  }

  @Test
  fun `with run on, a held run eased to two hundred and forty walks from the next centre, stays walking at two hundred and fifty, and runs again pushed back to full`() {
    val actor = walkerAt(PACE_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(PACE_SITE, 2), tileOf(actor))

    intent.push(NORTH, magnitude = EASED_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(PACE_SITE, 3), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.push(NORTH, magnitude = UNDER_THE_RUN_LINE_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(PACE_SITE, 4), tileOf(actor))

    intent.push(NORTH, magnitude = FULL_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(PACE_SITE, 6), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, a held run eased to two hundred and forty five still runs, eased to two hundred and forty walks, back to two hundred and fifty still walks, and back to full runs`() {
    val actor = walkerAt(EASED_RUN_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(EASED_RUN_SITE, 2), tileOf(actor))

    intent.push(NORTH, magnitude = STILL_RUNNING_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(EASED_RUN_SITE, 4), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))

    intent.push(NORTH, magnitude = EASED_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(EASED_RUN_SITE, 5), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.push(NORTH, magnitude = UNDER_THE_RUN_LINE_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(EASED_RUN_SITE, 6), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.push(NORTH, magnitude = FULL_PUSH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(EASED_RUN_SITE, 8), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `a held step whose stick wobbles to one hundred and thirty walks on one tile a tick, the kind deciding and not the magnitude`() {
    val actor = walkerAt(WOBBLE_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()
    intent.push(NORTH, magnitude = WOBBLE_PUSH, kind = MoveKind.Step)
    val tiles = listOf(tileOf(actor)) + cycleTiles(actor, 2)

    assertEquals((1..HELD_CYCLES).map { tiles -> north(WOBBLE_SITE, tiles) }, tiles)
  }

  @Test
  fun `with run on, a held double step runs its two tiles, plans nothing while it stays a double step, and runs on once raised to run`() {
    val actor = walkerAt(DOUBLE_WAITS_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, kind = MoveKind.DoubleStep)
    val doubleTiles = cycleTiles(actor, HELD_CYCLES)

    intent.push(NORTH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(List(HELD_CYCLES) { north(DOUBLE_WAITS_SITE, 2) }, doubleTiles)
    assertEquals(north(DOUBLE_WAITS_SITE, 4), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run on, a tapped double step and a new run push held east seen at once run the tap's two tiles, then the held push runs two tiles a tick from the next centre`() {
    val actor = walkerAt(RERISE_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.tapThenPush(EAST, tappedKind = MoveKind.DoubleStep, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(east(RERISE_SITE, 2), tileOf(actor))

    intent.latchPassed()
    val tiles = cycleTiles(actor, 2)

    assertEquals(listOf(east(RERISE_SITE, 4), east(RERISE_SITE, 6)), tiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))
  }

  @Test
  fun `with run off, a hard tap north and a step tap at the next tick, the step tap ending the walk under way as the engine's press from none does, walk the hard tap's one tile and then the step's one`() {
    val actor = walkerAt(OWED_THEN_STEP_TAP_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.tap(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(north(OWED_THEN_STEP_TAP_SITE, 1), tileOf(actor))

    intent.tap(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step, startingFromNone = true)
    HeadlessWorld.cycle()

    assertEquals(north(OWED_THEN_STEP_TAP_SITE, 2), tileOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(OWED_THEN_STEP_TAP_SITE, 2), tileOf(actor))
  }

  @Test
  fun `a tapped step and a new double step push seen at once are one double step, with run on it runs two tiles in one tick and plans nothing more while the push stays a double step, and with run off it walks one normal tile`() {
    val runOn = walkerAt(STEP_TAP_BESIDE_DOUBLE_RUN_ON_SITE, Direction.North, running = true)
    val runOnIntent = intentOf(runOn)
    runOnIntent.tapThenPush(NORTH, tappedKind = MoveKind.Step, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(north(STEP_TAP_BESIDE_DOUBLE_RUN_ON_SITE, 2), tileOf(runOn))
    assertEquals(StepType.ForcedRun, plannedTypeOf(runOn))

    runOnIntent.latchPassed()
    HeadlessWorld.cycle()
    runOnIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(STEP_TAP_BESIDE_DOUBLE_RUN_ON_SITE, 2), tileOf(runOn))

    val runOff = walkerAt(STEP_TAP_BESIDE_DOUBLE_RUN_OFF_SITE, Direction.North)
    val runOffIntent = intentOf(runOff)
    runOffIntent.tapThenPush(NORTH, tappedKind = MoveKind.Step, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(north(STEP_TAP_BESIDE_DOUBLE_RUN_OFF_SITE, 1), tileOf(runOff))
    assertEquals(StepType.Normal, plannedTypeOf(runOff))

    runOffIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(STEP_TAP_BESIDE_DOUBLE_RUN_OFF_SITE, 1), tileOf(runOff))
  }

  @Test
  fun `with run off, a held step raised to a double step at the next centre walks no more tiles, ending where a double step from the start ends, one tile on`() {
    val upgraded = walkerAt(RUN_OFF_UPGRADE_SITE, Direction.North)
    val upgradedIntent = intentOf(upgraded)
    upgradedIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(RUN_OFF_UPGRADE_SITE, 1), tileOf(upgraded))

    upgradedIntent.push(NORTH, kind = MoveKind.DoubleStep)
    val tiles = cycleTiles(upgraded, HELD_CYCLES)
    upgradedIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(List(HELD_CYCLES) { north(RUN_OFF_UPGRADE_SITE, 1) }, tiles)
    assertEquals(north(RUN_OFF_UPGRADE_SITE, 1), tileOf(upgraded))

    val doubled = walkerAt(RUN_OFF_DOUBLE_FROM_THE_START_SITE, Direction.North)
    val doubledIntent = intentOf(doubled)
    doubledIntent.push(NORTH, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle(HELD_CYCLES)
    doubledIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(RUN_OFF_DOUBLE_FROM_THE_START_SITE, 1), tileOf(doubled))
  }

  @Test
  fun `a held step raised to run after the next centre runs two tiles a tick from its next centre with run on and walks on one normal tile a tick with run off, re-planning no walked tile`() {
    val runOn = walkerAt(LATE_RUN_ON_SITE, Direction.North, running = true)
    val runOnIntent = intentOf(runOn)
    runOnIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    val runOnStepTiles = cycleTiles(runOn, 2)

    runOnIntent.push(NORTH, kind = MoveKind.Run)
    val runOnRunTiles = cycleTiles(runOn, 2)

    assertEquals(listOf(north(LATE_RUN_ON_SITE, 1), north(LATE_RUN_ON_SITE, 2)), runOnStepTiles)
    assertEquals(listOf(north(LATE_RUN_ON_SITE, 4), north(LATE_RUN_ON_SITE, 6)), runOnRunTiles)
    assertEquals(StepType.ForcedRun, plannedTypeOf(runOn))

    val runOff = walkerAt(LATE_RUN_OFF_SITE, Direction.North)
    val runOffIntent = intentOf(runOff)
    runOffIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    val runOffStepTiles = cycleTiles(runOff, 2)

    runOffIntent.push(NORTH, kind = MoveKind.Run)
    val runOffRunTiles = cycleTiles(runOff, 2)

    assertEquals(listOf(north(LATE_RUN_OFF_SITE, 1), north(LATE_RUN_OFF_SITE, 2)), runOffStepTiles)
    assertEquals(listOf(north(LATE_RUN_OFF_SITE, 3), north(LATE_RUN_OFF_SITE, 4)), runOffRunTiles)
    assertEquals(StepType.Normal, plannedTypeOf(runOff))
  }

  @Test
  fun `a rim flick seen in one drain, a step raised to run and let go before any plan, is a tapped run that runs two tiles in one tick with run on and walks one normal tile with run off`() {
    val runOn = walkerAt(ONE_DRAIN_FLICK_ON_SITE, Direction.North, running = true)
    val runOnIntent = intentOf(runOn)
    runOnIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    runOnIntent.push(NORTH, kind = MoveKind.Run)
    runOnIntent.latchRelease()
    HeadlessWorld.cycle()

    assertEquals(north(ONE_DRAIN_FLICK_ON_SITE, 2), tileOf(runOn))
    assertEquals(StepType.ForcedRun, plannedTypeOf(runOn))

    runOnIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(ONE_DRAIN_FLICK_ON_SITE, 2), tileOf(runOn))

    val runOff = walkerAt(ONE_DRAIN_FLICK_OFF_SITE, Direction.North)
    val runOffIntent = intentOf(runOff)
    runOffIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    runOffIntent.push(NORTH, kind = MoveKind.Run)
    runOffIntent.latchRelease()
    HeadlessWorld.cycle()

    assertEquals(north(ONE_DRAIN_FLICK_OFF_SITE, 1), tileOf(runOff))
    assertEquals(StepType.Normal, plannedTypeOf(runOff))

    runOffIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(ONE_DRAIN_FLICK_OFF_SITE, 1), tileOf(runOff))
  }

  @Test
  fun `with run on, a rim flick whose step planned one normal tile first and whose run and release arrive by the next centre ends two tiles on, the second at the run pace`() {
    val runOn = walkerAt(STEP_FIRST_FLICK_ON_SITE, Direction.North, running = true)
    val runOnIntent = intentOf(runOn)
    runOnIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(STEP_FIRST_FLICK_ON_SITE, 1), tileOf(runOn))
    assertEquals(StepType.Normal, plannedTypeOf(runOn))

    runOnIntent.push(NORTH, kind = MoveKind.Run)
    runOnIntent.latchRelease()
    HeadlessWorld.cycle()

    assertEquals(north(STEP_FIRST_FLICK_ON_SITE, 2), tileOf(runOn))
    assertEquals(StepType.ForcedRun, plannedTypeOf(runOn))

    runOnIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(STEP_FIRST_FLICK_ON_SITE, 2), tileOf(runOn))
  }

  @Test
  fun `with run off, a rim flick whose step planned one normal tile first and whose run and release arrive by the next centre ends one tile on`() {
    val runOff = walkerAt(STEP_FIRST_FLICK_OFF_SITE, Direction.North)
    val runOffIntent = intentOf(runOff)
    runOffIntent.push(NORTH, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    assertEquals(north(STEP_FIRST_FLICK_OFF_SITE, 1), tileOf(runOff))

    runOffIntent.push(NORTH, kind = MoveKind.Run)
    runOffIntent.latchRelease()
    HeadlessWorld.cycle()
    runOffIntent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(STEP_FIRST_FLICK_OFF_SITE, 1), tileOf(runOff))
  }

  @Test
  fun `with run on, a tapped run runs two tiles in one tick and stops`() {
    val actor = walkerAt(RUN_TAP_ON_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.tap(NORTH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(RUN_TAP_ON_SITE, 2), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(RUN_TAP_ON_SITE, 2), tileOf(actor))
  }

  @Test
  fun `with run off, a tapped run walks one normal tile and stops`() {
    val actor = walkerAt(RUN_TAP_OFF_SITE, Direction.North)
    val intent = intentOf(actor)
    intent.tap(NORTH, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    assertEquals(north(RUN_TAP_OFF_SITE, 1), tileOf(actor))
    assertEquals(StepType.Normal, plannedTypeOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(RUN_TAP_OFF_SITE, 1), tileOf(actor))
  }

  @Test
  fun `with run on, a run pushed to full whose stick springs back to one hundred and twenty and is let go in one tick is a tapped run at the run pace, running two tiles in one tick`() {
    val actor = walkerAt(SPRUNG_BACK_RUN_TAP_SITE, Direction.North, running = true)
    val intent = intentOf(actor)
    intent.push(NORTH, kind = MoveKind.Run)
    intent.push(NORTH, magnitude = SPRING_BACK_SAMPLE, kind = MoveKind.Run)
    intent.latchRelease()
    HeadlessWorld.cycle()

    assertEquals(north(SPRUNG_BACK_RUN_TAP_SITE, 2), tileOf(actor))
    assertEquals(StepType.ForcedRun, plannedTypeOf(actor))

    intent.release()
    HeadlessWorld.cycle(SETTLE_CYCLES)

    assertEquals(north(SPRUNG_BACK_RUN_TAP_SITE, 2), tileOf(actor))
  }
}
