package co.playrift.movement.direct

import rift.components.Clipped
import rift.components.Despawn
import rift.components.Moving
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

class DirectWalkSlideTest {
  companion object {
    private val OPEN_GROUND = Tile3(136, 160, 0)

    private val CORRIDOR_START = OPEN_GROUND.transform(-4, -5)
    private val EDGE_WALL_SITE = OPEN_GROUND.transform(-1, -5)
    private val DEAD_ZONE_SITE = OPEN_GROUND.transform(2, -5)
    private val CLIPPED_SITE = OPEN_GROUND.transform(-1, 0)
    private val RELEASE_SITE = OPEN_GROUND.transform(2, 0)
    private val RUN_SITE = OPEN_GROUND.transform(2, 2)
    private val RUN_WALK_START = RUN_SITE.transform(0, -1)
    private val STANDING_RUN_SITE = OPEN_GROUND.transform(-3, 6)

    private const val CORRIDOR_LENGTH = 4
    private const val CORRIDOR_WALKED = 3

    private const val NORTH = 0.0
    private const val NORTH_EAST = 0.125
    private const val DEGREES_A_TURN = 360.0
    private const val PAST_NORTHS_HOLD_TOWARDS_NORTH_EAST = 35.0 / DEGREES_A_TURN
    private const val INSIDE_THE_DEAD_ZONE = 5.0 / DEGREES_A_TURN
    private const val NORTH_A_LITTLE_EAST = 20.0 / DEGREES_A_TURN

    private const val NORTH_EDGE = 1
    private const val EAST_EDGE = 2

    private const val TELEPORT_CYCLES = 1
    private const val HELD_CYCLES = 2
    private const val AFTER_RELEASE_CYCLES = 4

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

  private fun walkerAt(tile: Tile3): Actor {
    val actor = HeadlessWorld.login().actor
    intents[actor] = FakeMoveIntent(actor)

    actor.teleport(tile)
    HeadlessWorld.cycle(TELEPORT_CYCLES)
    assertEquals(tile, tileOf(actor))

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

  private fun walkNorthIntoThenTurn(actor: Actor, site: Tile3, towards: Double) {
    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(site, tileOf(actor))

    intent.push(towards)
    HeadlessWorld.cycle()
  }

  @Test
  fun `a stick walking north and turned diagonally walks a corridor one tile wide, one tile a tick`() {
    val actor = walkerAt(CORRIDOR_START)
    for (along in 0..CORRIDOR_LENGTH) {
      wall(actor, CORRIDOR_START.transform(-1, along), EAST_EDGE)
      wall(actor, CORRIDOR_START.transform(0, along), EAST_EDGE)
    }

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(CORRIDOR_START, Direction.East))
    assertFalse(view.canTraverse(CORRIDOR_START, Direction.West))
    assertFalse(view.canTraverse(CORRIDOR_START, Direction.NorthEast))
    assertTrue(view.canTraverse(CORRIDOR_START, Direction.North))

    val intent = intentOf(actor)
    intent.push(NORTH)
    val tiles = (1..CORRIDOR_WALKED).map {
      HeadlessWorld.cycle()
      intent.push(NORTH_EAST)
      tileOf(actor)
    }

    assertEquals((1..CORRIDOR_WALKED).map { along -> CORRIDOR_START.transform(0, along) }, tiles)
  }

  @Test
  fun `a wall on the edge to the north refuses north, and a stick that walked into it turned past north's hold toward north east slides along it`() {
    val actor = walkerAt(EDGE_WALL_SITE.transform(0, -1))
    wall(actor, EDGE_WALL_SITE, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(EDGE_WALL_SITE, Direction.North))
    assertFalse(view.isBlocked(EDGE_WALL_SITE.transform(0, 1)))
    assertFalse(view.canTraverse(EDGE_WALL_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(EDGE_WALL_SITE, Direction.East))

    walkNorthIntoThenTurn(actor, EDGE_WALL_SITE, PAST_NORTHS_HOLD_TOWARDS_NORTH_EAST)

    assertEquals(EDGE_WALL_SITE.transform(1, 0), tileOf(actor))
  }

  @Test
  fun `a wall dead ahead with the stick within ten degrees of north stays a wall, with no step and facing north`() {
    val actor = walkerAt(DEAD_ZONE_SITE)
    wall(actor, DEAD_ZONE_SITE, NORTH_EDGE)
    assertFalse(World.collisionView(actor).canTraverse(DEAD_ZONE_SITE, Direction.North))

    actor.getComponent<Position>().facingAngle = Direction.South.angle
    intentOf(actor).push(INSIDE_THE_DEAD_ZONE)
    HeadlessWorld.cycle(HELD_CYCLES)

    assertEquals(DEAD_ZONE_SITE, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `a clipped body on the tile to the north blocks north like a wall, and the stick that walked up to it turned east slides past it`() {
    val actor = walkerAt(CLIPPED_SITE.transform(0, -1))
    val ahead = CLIPPED_SITE.transform(0, 1)
    assertTrue(World.collisionView(actor).canTraverse(CLIPPED_SITE.transform(0, -1), Direction.North))
    assertTrue(World.collisionView(actor).canTraverse(CLIPPED_SITE, Direction.North))

    val body = clippedBody(actor, ahead)
    val view = World.collisionView(actor)
    assertFalse(view.canTraverse(CLIPPED_SITE, Direction.North))
    assertFalse(view.canTraverse(CLIPPED_SITE, Direction.NorthEast))
    assertTrue(view.canTraverse(CLIPPED_SITE, Direction.East))

    walkNorthIntoThenTurn(actor, CLIPPED_SITE, PAST_NORTHS_HOLD_TOWARDS_NORTH_EAST)

    assertEquals(CLIPPED_SITE.transform(1, 0), tileOf(actor))
    body.addComponent(Despawn())
  }

  @Test
  fun `released after a slide, the player stops at the centre of the tile it slid to`() {
    val actor = walkerAt(RELEASE_SITE.transform(0, -1))
    wall(actor, RELEASE_SITE, NORTH_EDGE)

    walkNorthIntoThenTurn(actor, RELEASE_SITE, PAST_NORTHS_HOLD_TOWARDS_NORTH_EAST)
    assertEquals(RELEASE_SITE.transform(1, 0), tileOf(actor))

    intentOf(actor).release()
    HeadlessWorld.cycle(AFTER_RELEASE_CYCLES)

    assertEquals(RELEASE_SITE.transform(1, 0), tileOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `walking and then running a little east of north, a second tile blocked straight on stops on the first tile facing north, as a step would`() {
    val actor = walkerAt(RUN_WALK_START)
    val first = RUN_SITE.transform(0, 1)
    wall(actor, first, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertTrue(view.canTraverse(RUN_WALK_START, Direction.North))
    assertTrue(view.canTraverse(RUN_SITE, Direction.North))
    assertFalse(view.canTraverse(first, Direction.North))
    assertFalse(view.canTraverse(first, Direction.NorthEast))
    assertTrue(view.canTraverse(first, Direction.East))

    val intent = intentOf(actor)
    intent.push(NORTH)
    HeadlessWorld.cycle()
    assertEquals(RUN_SITE, tileOf(actor))

    intent.push(NORTH_A_LITTLE_EAST, running = true)
    HeadlessWorld.cycle()

    assertEquals(first, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }

  @Test
  fun `standing, a held run push a little east of north whose second tile is blocked straight on walks the first tile as a normal step and stops on it at the next centre facing north, as a moving walk does`() {
    val actor = walkerAt(STANDING_RUN_SITE)
    val first = STANDING_RUN_SITE.transform(0, 1)
    wall(actor, first, NORTH_EDGE)

    val view = World.collisionView(actor)
    assertTrue(view.canTraverse(STANDING_RUN_SITE, Direction.North))
    assertFalse(view.canTraverse(first, Direction.North))
    assertFalse(view.canTraverse(first, Direction.NorthEast))
    assertTrue(view.canTraverse(first, Direction.East))

    intentOf(actor).push(NORTH_A_LITTLE_EAST, running = true)
    HeadlessWorld.cycle()

    assertEquals(first, tileOf(actor))

    HeadlessWorld.cycle()

    assertEquals(emptyList(), actor.getComponent<DirectWalking>().planned.toList())
    assertEquals(first, tileOf(actor))
    assertEquals(Direction.North.angle, facingOf(actor))
  }
}
