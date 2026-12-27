package co.playrift.movement.direct

import rift.ecs.System
import rift.packages.MovementRule
import rift.packages.RiftPackage
import rift.packages.movement_rule

public object DirectMovementPackage : RiftPackage {
  private const val TILE_DIRECT_VERSION = 7

  override val systems: List<System<*, *>> = listOf(DirectWalkSystem)

  override fun load() {
    movement_rule(MovementRule.TileDirect, version = TILE_DIRECT_VERSION, pushThreshold = Pushes.STEP_MAGNITUDE)
    MoveTraces.announce()
  }
}
