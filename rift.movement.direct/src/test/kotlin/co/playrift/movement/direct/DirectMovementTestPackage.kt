package co.playrift.movement.direct

import rift.assets.Asset
import rift.assets.NpcDefinition
import rift.assets.WorldObjectDefinition
import rift.ecs.System
import rift.packages.RiftPackage

object DirectMovementTestPackage : RiftPackage {
  override val systems: List<System<*, *>> = emptyList()

  val man: NpcDefinition get() = Asset.of(DirectMovementTestPackage, "npc", "man")

  val castleWall: WorldObjectDefinition get() = Asset.of(DirectMovementTestPackage, "worldobject", "castlewall")

  override fun load() {}
}
