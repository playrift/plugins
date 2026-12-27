package co.playrift.movement.direct

import rift.packages.MovementRule
import rift.testing.HeadlessWorld
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.jupiter.api.BeforeAll

class DirectMovementPackageTest {
  companion object {
    private const val TILE_DIRECT_VERSION = 7

    @JvmStatic
    @BeforeAll
    fun start() {
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.direct")
    }
  }

  @Test
  fun `loaded, it claims the tile direct movement rule at version 7`() {
    val rules = HeadlessWorld.movementRules()

    assertEquals(TILE_DIRECT_VERSION, rules[MovementRule.TileDirect])
  }
}
