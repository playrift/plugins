package co.playrift.movement.direct

import rift.components.Clipped
import rift.components.Position
import rift.ecs.Anchor
import rift.entities.Actor
import rift.entities.Entity
import rift.entities.Npc
import rift.scripting.spawn
import rift.scripting.teleport
import rift.testing.HeadlessWorld
import rift.world.Direction
import rift.world.Tile3
import rift.world.Tile4
import rift.world.World
import rift.world.WorldObjectShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.BeforeAll

class DirectWalkSectorTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)
    private val NEW_PAST_NORTHS_EDGE_SITE = OPEN_GROUND.transform(0, 112)
    private val NEW_INSIDE_NORTH_WEST_SITE = OPEN_GROUND.transform(4, 112)
    private val HELD_TURNED_NORTH_WEST_SITE = OPEN_GROUND.transform(8, 112)
    private val HELD_INSIDE_THE_HOLD_SITE = OPEN_GROUND.transform(12, 112)
    private val HELD_PAST_THE_HOLD_SITE = OPEN_GROUND.transform(16, 112)
    private val NEARLY_STRAIGHT_WALL_SITE = OPEN_GROUND.transform(0, 124)
    private val INSIDE_NORTH_WALL_SITE = OPEN_GROUND.transform(4, 124)
    private val PAST_NORTHS_EDGE_WALL_SITE = OPEN_GROUND.transform(8, 124)
    private val CORRIDOR_SITE = OPEN_GROUND.transform(12, 124)
    private val RUNNING_WALL_SITE = OPEN_GROUND.transform(16, 124)
    private val ONE_HALF_FREE_SITE = OPEN_GROUND.transform(20, 124)
    private val NEARER_NORTH_SITE = OPEN_GROUND.transform(24, 124)
    private val NEARER_EAST_SITE = OPEN_GROUND.transform(28, 124)

    private const val DEGREES_A_TURN = 360.0
    private const val NORTH = 0.0
    private const val NORTH_WEST = 0.875
    private const val NEARLY_STRAIGHT_NORTH = 5.0 / DEGREES_A_TURN
    private const val INSIDE_NORTH = 15.0 / DEGREES_A_TURN
    private const val PAST_NORTHS_EDGE_INSIDE_ITS_HOLD = 25.0 / DEGREES_A_TURN
    private const val JUST_PAST_NORTHS_EDGE = 27.0 / DEGREES_A_TURN
    private const val JUST_PAST_NORTHS_HOLD = 31.0 / DEGREES_A_TURN
    private const val NORTH_EAST_NEARER_NORTH = 35.0 / DEGREES_A_TURN
    private const val NORTH_EAST_NEARER_EAST = 55.0 / DEGREES_A_TURN
    private const val NORTH_WEST_NEAR_WESTS_EDGE = 297.5 / DEGREES_A_TURN
    private const val A_LITTLE_WEST_OF_NORTH = 348.0 / DEGREES_A_TURN

    private const val WEST_EDGE = 0
    private const val NORTH_EDGE = 1
    private const val EAST_EDGE = 2

    private const val CORRIDOR_LENGTH = 2
    private const val TELEPORT_CYCLES = 1
    private const val HELD_CYCLES = 2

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

  private fun walkerAt(tile: Tile3, facing: Direction = Direction.South): Actor {
    val actor = HeadlessWorld.login().actor
    intents[actor] = FakeMoveIntent(actor)

    actor.teleport(tile)
    HeadlessWorld.cycle(TELEPORT_CYCLES)
    assertEquals(tile, tileOf(actor))

    actor.getComponent<Position>().facingAngle = facing.angle
    return actor
  }

  private fun intentOf(actor: Actor): FakeMoveIntent = intents.getValue(actor)

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun facingOf(actor: Actor): Int = actor.getComponent<Position>().facingAngle

  private fun wall(actor: Actor, tile: Tile3, edge: Int) {
    World.spawn(DirectMovementTestPackage.castleWall, Tile4(tile, World.rootShardOf(actor)), WorldObjectShape.WALL_STRAIGHT, edge)
  }

  private fun clippedBody(actor: Actor, tile: Tile3): Npc {
    val body = World.spawn(DirectMovementTestPackage.man, Tile4(tile, World.rootShardOf(actor)))
    val clipped = body.findComponent<Clipped>()
    if (clipped == null) body.addComponent(Clipped())

    return body
  }

  private fun heldNorthThenTurned(site: Tile3, towards: Double): Actor {
    val actor = walkerAt(site)
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(site.transform(0, 1), tileOf(actor))

    intent.push(towards)
    HeadlessWorld.cycle()

    return actor
  }

  private fun underANorthWall(site: Tile3): Actor {
    val actor = walkerAt(site)
    wall(actor, site, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(site, Direction.North))
    assertFalse(view.canTraverse(site, Direction.NorthEast))
    assertTrue(view.canTraverse(site, Direction.East))

    return actor
  }

  @Test
  fun `a new push just past north's edge walks north east, as every sector is the same width`() {
    val actor = walkerAt(NEW_PAST_NORTHS_EDGE_SITE)
    intentOf(actor).push(JUST_PAST_NORTHS_EDGE)
    HeadlessWorld.cycle()

    assertEquals(NEW_PAST_NORTHS_EDGE_SITE.transform(1, 1), tileOf(actor))
  }

  @Test
  fun `a new push inside north west near west's edge walks north west`() {
    val actor = walkerAt(NEW_INSIDE_NORTH_WEST_SITE)
    intentOf(actor).push(NORTH_WEST_NEAR_WESTS_EDGE)
    HeadlessWorld.cycle()

    assertEquals(NEW_INSIDE_NORTH_WEST_SITE.transform(-1, 1), tileOf(actor))
  }

  @Test
  fun `a push held north and turned inside north west near west's edge walks north west`() {
    val actor = heldNorthThenTurned(HELD_TURNED_NORTH_WEST_SITE, NORTH_WEST_NEAR_WESTS_EDGE)

    assertEquals(HELD_TURNED_NORTH_WEST_SITE.transform(-1, 2), tileOf(actor))
  }

  @Test
  fun `a push held north and turned past north's edge but inside its hold still walks north`() {
    val actor = heldNorthThenTurned(HELD_INSIDE_THE_HOLD_SITE, PAST_NORTHS_EDGE_INSIDE_ITS_HOLD)

    assertEquals(HELD_INSIDE_THE_HOLD_SITE.transform(0, 2), tileOf(actor))
  }

  @Test
  fun `a push held north and turned just past north's hold walks north east`() {
    val actor = heldNorthThenTurned(HELD_PAST_THE_HOLD_SITE, JUST_PAST_NORTHS_HOLD)

    assertEquals(HELD_PAST_THE_HOLD_SITE.transform(1, 2), tileOf(actor))
  }

  @Test
  fun `standing under a wall to the north, a hold nearly straight north stays and faces north`() {
    val actor = underANorthWall(NEARLY_STRAIGHT_WALL_SITE)
    intentOf(actor).push(NEARLY_STRAIGHT_NORTH)
    HeadlessWorld.cycle(HELD_CYCLES)

    assertEquals(NEARLY_STRAIGHT_WALL_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing under a wall to the north, a hold well inside north stays and faces north`() {
    val actor = underANorthWall(INSIDE_NORTH_WALL_SITE)
    intentOf(actor).push(INSIDE_NORTH)
    HeadlessWorld.cycle(HELD_CYCLES)

    assertEquals(INSIDE_NORTH_WALL_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing under a wall to the north, a push just past north's edge, north east's, steps one tile east along the wall`() {
    val actor = underANorthWall(PAST_NORTHS_EDGE_WALL_SITE)
    intentOf(actor).push(PAST_NORTHS_EDGE_INSIDE_ITS_HOLD)
    HeadlessWorld.cycle()

    assertEquals(PAST_NORTHS_EDGE_WALL_SITE.transform(1, 0), tileOf(actor))
  }

  @Test
  fun `standing in a corridor one tile wide running north, a push in north east nearer north steps one tile north up the corridor`() {
    val actor = walkerAt(CORRIDOR_SITE)
    for (along in 0..CORRIDOR_LENGTH) {
      wall(actor, CORRIDOR_SITE.transform(-1, along), EAST_EDGE)
      wall(actor, CORRIDOR_SITE.transform(0, along), EAST_EDGE)
    }

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(CORRIDOR_SITE, Direction.East))
    assertFalse(view.canTraverse(CORRIDOR_SITE, Direction.West))
    assertFalse(view.canTraverse(CORRIDOR_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(CORRIDOR_SITE, Direction.North))

    intentOf(actor).push(NORTH_EAST_NEARER_NORTH)
    HeadlessWorld.cycle()

    assertEquals(CORRIDOR_SITE.transform(0, 1), tileOf(actor))
  }

  @Test
  fun `with run on, a held run north turned a little west of north into a wall stops and faces north, taking no slide`() {
    val actor = walkerAt(RUNNING_WALL_SITE)
    val first = RUNNING_WALL_SITE.transform(0, 1)
    wall(actor, first, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertTrue(view.canTraverse(RUNNING_WALL_SITE, Direction.North))
    assertFalse(view.canTraverse(first, Direction.North))
    assertTrue(view.canTraverse(first, Direction.West))

    val intent = intentOf(actor)
    intent.push(NORTH, running = true)
    HeadlessWorld.cycle()
    assertEquals(first, tileOf(actor))

    intent.push(A_LITTLE_WEST_OF_NORTH, running = true)
    HeadlessWorld.cycle()

    assertEquals(first, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing, a held push north west with north west and west walled off steps its free half, one tile north`() {
    val actor = walkerAt(ONE_HALF_FREE_SITE)
    wall(actor, ONE_HALF_FREE_SITE, WEST_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(ONE_HALF_FREE_SITE, Direction.NorthWest))
    assertFalse(view.canTraverse(ONE_HALF_FREE_SITE, Direction.West))
    assertTrue(view.canTraverse(ONE_HALF_FREE_SITE, Direction.North))

    intentOf(actor).push(NORTH_WEST)
    HeadlessWorld.cycle()

    assertEquals(ONE_HALF_FREE_SITE.transform(0, 1), tileOf(actor))
  }

  @Test
  fun `standing with north east alone blocked, a push in north east steps the half nearer the stick, north when nearer north and east when nearer east`() {
    val expected = listOf(
      Triple(NEARER_NORTH_SITE, NORTH_EAST_NEARER_NORTH, NEARER_NORTH_SITE.transform(0, 1)),
      Triple(NEARER_EAST_SITE, NORTH_EAST_NEARER_EAST, NEARER_EAST_SITE.transform(1, 0)),
    )

    for ((site, towards, stepped) in expected) {
      val actor = walkerAt(site)
      clippedBody(actor, site.transform(1, 1))

      val view = World.collisionView(actor)
      assertFalse(view.canTraverse(site, Direction.NorthEast))
      assertTrue(view.canTraverse(site, Direction.North))
      assertTrue(view.canTraverse(site, Direction.East))

      intentOf(actor).push(towards)
      HeadlessWorld.cycle()

      assertEquals(stepped, tileOf(actor), "towards $towards")
    }
  }
}
