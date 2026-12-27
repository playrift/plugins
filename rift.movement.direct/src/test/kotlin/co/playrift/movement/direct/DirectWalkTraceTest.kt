package co.playrift.movement.direct

import rift.components.ControlLayers
import rift.components.ControlScheme
import rift.components.Identity
import rift.components.LineAxis
import rift.components.MoveKind
import rift.components.Movement
import rift.components.Position
import rift.components.Running
import rift.ecs.Anchor
import rift.entities.Actor
import rift.entities.Entity
import rift.testing.HeadlessWorld
import rift.world.Direction
import rift.world.Tile3
import rift.world.World
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach

class DirectWalkTraceTest {
  companion object {
    private val SPAWN = Tile3(3200, 3200, 0)
    private val THREE_EAST = Tile3(3203, 3200, 0)

    private const val EAST = 0.25
    private const val NEAR_EAST = 0.18
    private const val NORTH_EAST = 0.125
    private const val NORTH = 0.0

    private const val FIXED_INSTANT = "2026-11-30T20:28:35.458Z"
    private const val STAMP = "2026/11/30 20:28:35.458 [move-direct] "
    private const val PREFIX = STAMP + "move-direct "
    private const val HELD_CYCLES = 3
    private const val RELEASED_CYCLES = 3
    private const val QUICK_TAP_MILLIS = 180
    private const val UNDECIDED_MILLIS = 120
    private const val DECIDED_LATER_MILLIS = 700
    private const val JUST_UNDER_THRESHOLD_MILLIS = 299
    private const val STEP_MAGNITUDE = 166
    private const val LIGHT_PUSH = 120
    private const val EAST_FACING = "1536"
    private const val NO_LINE = "-"
    private const val NOT_PROJECTED = "-"
    private const val NOT_UPGRADED = "-"
    private const val MID_PUSH = 200
    private const val EAST_SECTOR = "2"
    private const val SPAWN_ROW = "EastWest:3200"
    private const val ROW_TWO_NORTH = "EastWest:3202"
    private const val TOWARD_CYCLES = 3
    private const val ROWS_TO_THE_LINE = 2

    private val intents = HashMap<Entity, FakeMoveIntent>()
    private val lines = ArrayList<String>()

    private val engineEnabled = MoveTraces.enabled
    private val engineWrite = MoveTraces.write
    private val engineClock = MoveTraces.clock

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.pathfinding", "rift.movement.pathfinding.bfs", "rift.movement.direct")
      World.composeAnchor(Anchor.MovementPlan, DirectWalkSystem)
      MoveIntents.intentOf = { entity -> intents[entity] }
    }

    @JvmStatic
    @AfterAll
    fun finish() {
      MoveTraces.enabled = engineEnabled
      MoveTraces.write = engineWrite
      MoveTraces.clock = engineClock
    }
  }

  @BeforeEach
  fun traceIntoLines() {
    lines.clear()
    MoveTraces.enabled = true
    MoveTraces.write = { line -> lines.add(line) }
    MoveTraces.clock = Clock.fixed(Instant.parse(FIXED_INSTANT), ZoneOffset.UTC)
  }

  private fun walker(): Actor {
    intents.clear()
    val actor = HeadlessWorld.login().actor
    assertEquals(SPAWN, tileOf(actor))

    intents[actor] = FakeMoveIntent(actor)
    return actor
  }

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun playerOf(actor: Actor): String {
    val name = actor.findComponent<Identity>()?.name
    if (name.isNullOrBlank()) return actor.uuid.toString()

    return name.replace(" ", "_")
  }

  private fun fieldsOf(line: String): Map<String, String> {
    assertTrue(line.startsWith(PREFIX), line)

    return line.removePrefix(PREFIX).split(" ").associate { field -> field.substringBefore("=") to field.substringAfter("=") }
  }

  private fun facingNorth(actor: Actor) {
    actor.getComponent<Position>().facingAngle = Direction.North.angle
  }

  private fun eastWestLine(actor: Actor, row: Int) {
    actor.getComponent<ControlLayers>().script = ControlScheme(movement = Movement.AlongLine(LineAxis.EastWest, at = row, level = SPAWN.height))
  }

  private fun assertLine(line: String, sectorBefore: String, sectorAfter: String, planned: String, run: String, pace: String, tap: String, held: String, magnitude: String, decided: String, face: String, movementLine: String = NO_LINE, projected: String = NOT_PROJECTED, upgraded: String = NOT_UPGRADED) {
    val fields = fieldsOf(line)
    assertEquals(listOf("t", "player", "seq", "sector_before", "sector_after", "planned", "run", "pace", "tap", "held", "mag", "decided", "face", "line", "proj", "up"), fields.keys.toList(), line)
    assertEquals(sectorBefore, fields["sector_before"], line)
    assertEquals(sectorAfter, fields["sector_after"], line)
    assertEquals(planned, fields["planned"], line)
    assertEquals(run, fields["run"], line)
    assertEquals(pace, fields["pace"], line)
    assertEquals(tap, fields["tap"], line)
    assertEquals(held, fields["held"], line)
    assertEquals(magnitude, fields["mag"], line)
    assertEquals(decided, fields["decided"], line)
    assertEquals(face, fields["face"], line)
    assertEquals(movementLine, fields["line"], line)
    assertEquals(projected, fields["proj"], line)
    assertEquals(upgraded, fields["up"], line)
  }

  @Test
  fun `with tracing on, a held stick writes one line a tick with its kept sector before and after and the tiles it planned`() {
    val actor = walker()
    val intent = intentOf(actor)
    intent.push(EAST)

    HeadlessWorld.cycle(HELD_CYCLES)
    assertEquals(THREE_EAST, tileOf(actor))
    assertEquals(HELD_CYCLES, lines.size, lines.joinToString("\n"))

    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "2", planned = "3202,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[2], sectorBefore = "2", sectorAfter = "2", planned = "3203,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")

    val fields = lines.map(::fieldsOf)
    val ticks = fields.map { field -> field.getValue("t").toInt() }
    assertEquals(listOf(ticks[0], ticks[0] + 1, ticks[0] + 2), ticks)
    assertEquals(List(HELD_CYCLES) { playerOf(actor) }, fields.map { field -> field["player"] })
    assertEquals(List(HELD_CYCLES) { intent.sequence.toString() }, fields.map { field -> field["seq"] })
  }

  @Test
  fun `each line starts with the UTC time in the engine's log format and move-direct, then the tick as t`() {
    val actor = walker()
    intentOf(actor).push(EAST)

    HeadlessWorld.cycle()

    assertEquals(1, lines.size, lines.joinToString("\n"))
    val line = lines.single()
    assertEquals(STAMP + "move-direct t=", line.substringBefore("t=") + "t=", line)
    assertTrue(fieldsOf(line).getValue("t").toIntOrNull() != null, line)
  }

  @Test
  fun `the line shows the kept sector holding inside its hysteresis and giving way past it`() {
    val actor = walker()
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle()

    intent.push(NEAR_EAST)
    HeadlessWorld.cycle()

    intent.push(NORTH_EAST)
    HeadlessWorld.cycle()

    assertEquals(3, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "2", planned = "3202,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[2], sectorBefore = "2", sectorAfter = "1", planned = "3202,3201,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
  }

  @Test
  fun `running, the first tick's line plans its one walking tile and the next plans both run steps of the tick and says so`() {
    val actor = walker()
    intentOf(actor).push(EAST, running = true)

    HeadlessWorld.cycle(2)

    assertEquals(2, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "true", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "2", planned = "3202,3200,0;3203,3200,0", run = "true", pace = "run", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
  }

  @Test
  fun `with the run orb on, a held push's first tick says pace walk, its next pace run and no tap, and a quick tap's tick says pace walk and a tap`() {
    val actor = walker()
    actor.addComponent(Running())
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle(2)

    intent.release()
    HeadlessWorld.cycle(RELEASED_CYCLES)

    intent.tap(EAST)
    HeadlessWorld.cycle()

    assertEquals(3, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "true", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "2", planned = "3202,3200,0;3203,3200,0", run = "true", pace = "run", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[2], sectorBefore = "none", sectorAfter = "2", planned = "3204,3200,0", run = "true", pace = "walk", tap = "true", held = "160", magnitude = "255", decided = "tap", face = "-")
  }

  @Test
  fun `facing north, a quick tap east plans its one tile east, says it was held so long, its magnitude and decided a tap`() {
    val actor = walker()
    facingNorth(actor)
    intentOf(actor).tap(EAST, heldMillis = QUICK_TAP_MILLIS)

    HeadlessWorld.cycle()

    assertEquals(1, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "true", held = "180", magnitude = "255", decided = "tap", face = "-")
  }

  @Test
  fun `decided is tap for a tapped push whatever its held time, step for a push at the step magnitude and face for one under it, which writes the fine angle it faced`() {
    val tapper = walker()
    facingNorth(tapper)
    intentOf(tapper).tap(EAST, heldMillis = JUST_UNDER_THRESHOLD_MILLIS)
    HeadlessWorld.cycle()

    val stepper = walker()
    facingNorth(stepper)
    intentOf(stepper).push(EAST, heldMillis = UNDECIDED_MILLIS, magnitude = STEP_MAGNITUDE)
    HeadlessWorld.cycle()

    val turner = walker()
    facingNorth(turner)
    intentOf(turner).push(EAST, magnitude = LIGHT_PUSH)
    HeadlessWorld.cycle()

    assertEquals(3, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "true", held = "299", magnitude = "255", decided = "tap", face = "-")
    assertLine(lines[1], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "120", magnitude = "166", decided = "step", face = "-")
    assertLine(lines[2], sectorBefore = "none", sectorAfter = "none", planned = "none", run = "false", pace = "walk", tap = "false", held = "0", magnitude = "120", decided = "face", face = EAST_FACING)
  }

  @Test
  fun `facing north, a light push east writes its fine face, and the same push past the step magnitude writes its tile`() {
    val actor = walker()
    facingNorth(actor)
    val intent = intentOf(actor)
    intent.push(EAST, magnitude = LIGHT_PUSH)
    HeadlessWorld.cycle()

    intent.push(EAST, heldMillis = DECIDED_LATER_MILLIS)
    HeadlessWorld.cycle()

    assertEquals(2, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "none", planned = "none", run = "false", pace = "walk", tap = "false", held = "0", magnitude = "120", decided = "face", face = EAST_FACING)
    assertLine(lines[1], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "700", magnitude = "255", decided = "step", face = "-")
  }

  @Test
  fun `a quick tap north seen while its own tile east is under way writes no tile, and its tile north at the next centre as a tap`() {
    val actor = walker()
    val intent = intentOf(actor)
    intent.push(EAST)
    DirectWalk.walk(actor, actor.getComponent<Position>())

    intent.release()
    intent.tap(NORTH, heldMillis = QUICK_TAP_MILLIS)
    DirectWalk.walk(actor, actor.getComponent<Position>())

    intent.release()
    HeadlessWorld.cycle(RELEASED_CYCLES)

    assertEquals(3, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "2", planned = "none", run = "false", pace = "walk", tap = "true", held = "180", magnitude = "255", decided = "tap", face = "-")
    assertLine(lines[2], sectorBefore = "none", sectorAfter = "0", planned = "3201,3201,0", run = "false", pace = "walk", tap = "false", held = "180", magnitude = "255", decided = "tap", face = "-")
    assertEquals(intent.sequence.toString(), fieldsOf(lines[2])["seq"], lines[2])
  }

  @Test
  fun `under an east west line, a push along it says the line and along, a perpendicular push says drop and plans nothing, and a push toward the line from off it says toward until on it`() {
    val alongWalker = walker()
    facingNorth(alongWalker)
    eastWestLine(alongWalker, SPAWN.z)
    val alongIntent = intentOf(alongWalker)
    alongIntent.push(NORTH_EAST)
    HeadlessWorld.cycle()
    alongIntent.push(NORTH)
    HeadlessWorld.cycle()

    assertEquals(2, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-", movementLine = SPAWN_ROW, projected = "along")
    assertLine(lines[1], sectorBefore = "2", sectorAfter = "none", planned = "none", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-", movementLine = SPAWN_ROW, projected = "drop")

    lines.clear()
    val towardWalker = walker()
    facingNorth(towardWalker)
    eastWestLine(towardWalker, SPAWN.z + ROWS_TO_THE_LINE)
    intentOf(towardWalker).push(NORTH)
    HeadlessWorld.cycle(TOWARD_CYCLES)

    assertEquals(TOWARD_CYCLES, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "0", planned = "3200,3201,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-", movementLine = ROW_TWO_NORTH, projected = "toward")
    assertLine(lines[1], sectorBefore = "0", sectorAfter = "0", planned = "3200,3202,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-", movementLine = ROW_TWO_NORTH, projected = "toward")
    assertLine(lines[2], sectorBefore = "0", sectorAfter = "none", planned = "none", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "step", face = "-", movementLine = ROW_TWO_NORTH, projected = "drop")
  }

  @Test
  fun `with kinds, decided is the kind, rotate writing the sector it faced, step and run their tiles, a raise from step to run says up step, and a tapped double step says double`() {
    val actor = walker()
    facingNorth(actor)
    val intent = intentOf(actor)
    intent.push(EAST, magnitude = LIGHT_PUSH, kind = MoveKind.Rotate)
    HeadlessWorld.cycle()

    intent.push(EAST, magnitude = MID_PUSH, kind = MoveKind.Step)
    HeadlessWorld.cycle()

    intent.push(EAST, kind = MoveKind.Run)
    HeadlessWorld.cycle()

    val tapper = walker()
    facingNorth(tapper)
    intentOf(tapper).tap(EAST, kind = MoveKind.DoubleStep)
    HeadlessWorld.cycle()

    assertEquals(4, lines.size, lines.joinToString("\n"))
    assertLine(lines[0], sectorBefore = "none", sectorAfter = "none", planned = "none", run = "false", pace = "walk", tap = "false", held = "0", magnitude = "120", decided = "rotate", face = EAST_SECTOR)
    assertLine(lines[1], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "200", decided = "step", face = "-")
    assertLine(lines[2], sectorBefore = "2", sectorAfter = "2", planned = "3202,3200,0", run = "false", pace = "walk", tap = "false", held = "1000", magnitude = "255", decided = "run", face = "-", upgraded = "step")
    assertLine(lines[3], sectorBefore = "none", sectorAfter = "2", planned = "3201,3200,0", run = "false", pace = "walk", tap = "true", held = "160", magnitude = "255", decided = "double", face = "-")
  }

  @Test
  fun `released, the stick writes no line`() {
    val actor = walker()
    val intent = intentOf(actor)
    intent.push(EAST)
    HeadlessWorld.cycle(2)
    assertEquals(2, lines.size, lines.joinToString("\n"))

    intent.release()
    lines.clear()
    HeadlessWorld.cycle(RELEASED_CYCLES)

    assertEquals(emptyList(), lines)
  }

  @Test
  fun `with tracing off, a held stick walks and writes nothing`() {
    val actor = walker()
    MoveTraces.enabled = false
    intentOf(actor).push(EAST)

    HeadlessWorld.cycle(HELD_CYCLES)

    assertEquals(THREE_EAST, tileOf(actor))
    assertEquals(emptyList(), lines)
  }
}
