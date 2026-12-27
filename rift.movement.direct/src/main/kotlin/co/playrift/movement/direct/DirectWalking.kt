package co.playrift.movement.direct

import rift.components.Facing
import rift.components.MoveKind
import rift.components.Moving
import rift.ecs.Component
import rift.world.StepType
import rift.world.Tile3

internal class DirectWalking : Component() {
  var lock: Lock? = null

  var moved: Boolean = false

  var queued: QueuedPush? = null

  var moving: Moving? = null

  val planned: ArrayDeque<Tile3> = ArrayDeque()

  var plannedType: StepType = StepType.Normal

  var lastAppliedSequence: Int? = null

  var started: Boolean = false

  var refused: Boolean = false

  var placedFacing: Facing? = null
}

internal data class Lock(val pushSequence: Int, val sector: Int, val tapped: Boolean, val kind: MoveKind? = null, val plannedCycle: Int = 0, val doubled: Boolean = false, val inRunBand: Boolean = true)

internal data class QueuedPush(val direction: Double, val pushSequence: Int, val heldMillis: Int, val magnitude: Int, val decided: Decided, val kind: MoveKind?)
