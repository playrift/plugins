package co.playrift.movement.direct

import rift.components.Moving
import rift.components.Position
import rift.entities.Actor
import rift.testing.HeadlessWorld
import rift.world.StepType
import rift.world.Tile3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.BeforeAll

class DirectWalkQueueTest {
  companion object {
    private val SPAWN = Tile3(3200, 3200, 0)
    private val ONE_EAST = Tile3(3201, 3200, 0)
    private val TWO_EAST = Tile3(3202, 3200, 0)
    private val THREE_EAST = Tile3(3203, 3200, 0)
    private val FOUR_EAST = Tile3(3204, 3200, 0)
    private val ONE_EAST_ONE_NORTH = Tile3(3201, 3201, 0)

    private const val EAST = 0.25
    private const val NORTH = 0.0
    private const val DRAIN_CYCLES = 4
    private const val ROUTE_DRAIN_CYCLES = 8

    private val intents = HashMap<Actor, FakeMoveIntent>()

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.direct")
      MoveIntents.intentOf = { entity -> intents[entity] }
    }
  }

  private fun walker(): Actor {
    val actor = HeadlessWorld.login().actor
    assertEquals(SPAWN, tileOf(actor))

    intents[actor] = FakeMoveIntent(actor)
    return actor
  }

  private fun tileOf(actor: Actor): Tile3 = actor.getComponent<Position>().tile

  private fun plan(actor: Actor, times: Int) {
    repeat(times) { DirectWalk.walk(actor, actor.getComponent<Position>()) }
  }

  @Test
  fun `with any of its own steps left it adds none`() {
    val actor = walker()
    intents.getValue(actor).push(EAST)

    plan(actor, 3)
    HeadlessWorld.cycle(DRAIN_CYCLES)
    assertEquals(ONE_EAST, tileOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `released, it finishes the step under way and clears the rest of its own`() {
    val actor = walker()
    val intent = intents.getValue(actor)
    intent.push(EAST)
    plan(actor, 2)

    intent.release()
    plan(actor, 1)
    HeadlessWorld.cycle(DRAIN_CYCLES)
    assertEquals(ONE_EAST, tileOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `turned from east to north during a step, the next step goes north from the tile it reaches`() {
    val actor = walker()
    val intent = intents.getValue(actor)
    intent.push(EAST)
    plan(actor, 2)
    HeadlessWorld.cycle()
    assertEquals(ONE_EAST, tileOf(actor))

    intent.push(NORTH)
    plan(actor, 1)
    HeadlessWorld.cycle(DRAIN_CYCLES)
    assertEquals(ONE_EAST_ONE_NORTH, tileOf(actor))
  }

  @Test
  fun `released during a step, it takes no further step once at the tile centre`() {
    val actor = walker()
    val intent = intents.getValue(actor)
    intent.push(EAST)
    plan(actor, 2)
    HeadlessWorld.cycle()
    assertEquals(ONE_EAST, tileOf(actor))

    intent.release()
    plan(actor, 1)
    HeadlessWorld.cycle(DRAIN_CYCLES)
    assertEquals(ONE_EAST, tileOf(actor))
    assertFalse(actor.hasComponent<Moving>())
  }

  @Test
  fun `steps it did not add are never cleared, and a push seen while they are walked steps once they end`() {
    val actor = walker()
    val intent = intents.getValue(actor)
    val moving = actor.addComponent(Moving())
    moving.addStep(ONE_EAST, StepType.Normal)
    moving.addStep(TWO_EAST, StepType.Normal)
    moving.addStep(THREE_EAST, StepType.Normal)

    intent.push(EAST)
    plan(actor, 1)
    intent.release()
    plan(actor, 1)
    val tiles = (1..ROUTE_DRAIN_CYCLES).map {
      HeadlessWorld.cycle()
      plan(actor, 1)
      tileOf(actor)
    }

    assertEquals(listOf(ONE_EAST, TWO_EAST, THREE_EAST, FOUR_EAST), tiles.distinct())
    assertEquals(FOUR_EAST, tileOf(actor))
  }
}
