package co.playrift.movement.direct

import rift.components.Facing
import rift.components.MoveKind
import rift.components.MovementLine
import rift.components.Moving
import rift.components.Position
import rift.components.Running
import rift.entities.Entity
import rift.world.CollisionView
import rift.world.Direction
import rift.world.StepType
import rift.world.Tile3
import rift.world.World

internal object DirectWalk {
  private const val WALK_STEPS = 1
  private const val RUN_STEPS = 2
  private const val MOST_STEPS_LEFT_TO_PLAN = 0
  private const val NO_STEPS = 0
  private const val UPGRADE_WINDOW_CYCLES = 1

  fun walk(entity: Entity, position: Position) {
    val intent = MoveIntents.intentOf(entity)
    if (intent == null || !held(intent)) {
      release(entity, position, intent)
      return
    }

    val walking = entity.findComponent<DirectWalking>() ?: entity.addComponent(DirectWalking())
    val line = Lines.lineOf(entity, position.tile)
    val sectorBefore = walking.lock?.sector
    val decided = Pushes.decidedOf(intent)
    val kind = Pushes.kindOf(intent)
    val fresh = fresh(walking.lock, intent)
    val runPace = runPace(entity, intent, walking, fresh)
    if (!walking.started) start(entity, intent, walking)

    val plan = when {
      walking.refused -> Plan(emptyList(), runPace, null, Projected.Free)
      kind == MoveKind.Rotate -> turn(entity, position, intent, walking, line, eightWays = true)
      kind != null -> stride(entity, position, intent, walking, kind, fresh, line)
      decided == Decided.Face -> turn(entity, position, intent, walking, line, eightWays = false)
      else -> step(entity, position, intent, walking, fresh, runPace, line)
    }

    MoveTraces.trace(entity, intent, sectorBefore, walking.lock?.sector, plan, running(entity, intent), intent.heldMillis, Pushes.magnitudeOf(intent), decided, line)
  }

  private fun held(intent: MoveIntentReading): Boolean = intent.active

  private fun fresh(lock: Lock?, intent: MoveIntentReading): Boolean {
    if (lock == null) return true

    return lock.tapped || lock.pushSequence != intent.pushSequence
  }

  private fun release(entity: Entity, position: Position, intent: MoveIntentReading?) {
    val walking = entity.findComponent<DirectWalking>()
    if (walking == null) return

    val lock = walking.lock

    forget(walking)
    walking.started = false
    walking.refused = false

    trim(entity, walking)

    if (intent == null || !intent.none) return

    val moving = entity.findComponent<Moving>()
    if (routeOfAnother(walking, moving)) return
    if (ownStepsLeft(walking, moving) > MOST_STEPS_LEFT_TO_PLAN) return

    val queued = walking.queued
    if (queued == null) return

    walking.queued = null
    val line = Lines.lineOf(entity, position.tile)
    val projection = Lines.project(line, position.tile, queued.direction)
    if (projection.projected == Projected.Drop) {
      MoveTraces.trace(entity, intent, lock?.sector, null, dropped(), running(entity, intent), queued.heldMillis, queued.magnitude, queued.decided, line)
      return
    }

    val sector = TileSteps.sectorOf(projection.direction, null)
    val stride = queuedStrideOf(queued.kind, running(entity, intent))
    val plan = playQueued(entity, position, moving, walking, sector, projection.direction, stride, free = line == null, projected = projection.projected)

    MoveTraces.trace(entity, intent, lock?.sector, sector, plan, running(entity, intent), queued.heldMillis, queued.magnitude, queued.decided, line)
  }

  private fun forget(walking: DirectWalking) {
    walking.lock = null
    walking.moved = false
  }

  private fun dropped(): Plan = Plan(emptyList(), runPace = false, faced = null, projected = Projected.Drop)

  private fun trim(entity: Entity, walking: DirectWalking) {
    val moving = entity.findComponent<Moving>()
    val stepsLeft = ownStepsLeft(walking, moving)
    if (moving == null || stepsLeft <= 1) return

    val underWay = walking.planned.first()
    moving.clear()
    moving.addStep(underWay, walking.plannedType)
    walking.planned.clear()
    walking.planned.add(underWay)
  }

  private fun start(entity: Entity, intent: MoveIntentReading, walking: DirectWalking) {
    walking.started = true
    walking.refused = !StickStart.admitted(entity)
    if (walking.refused) intent.markRefused()
  }

  private fun turn(entity: Entity, position: Position, intent: MoveIntentReading, walking: DirectWalking, line: MovementLine?, eightWays: Boolean): Plan {
    val moving = entity.findComponent<Moving>()
    if (routeOfAnother(walking, moving)) {
      walking.moving = null
      walking.planned.clear()
      return Plan(emptyList(), runPace = false, faced = null, projected = Projected.Free)
    }

    if (ownStepsLeft(walking, moving) > MOST_STEPS_LEFT_TO_PLAN) return Plan(emptyList(), runPace = false, faced = null, projected = Projected.Free)

    applied(intent, walking)
    forget(walking)
    walking.queued = null

    val projection = Lines.project(line, position.tile, intent.direction)
    if (projection.projected == Projected.Drop) return dropped()

    if (eightWays) {
      val sector = eightWaySectorOf(position, intent, projection)

      return Plan(emptyList(), runPace = false, faced = face(entity, position, walking, sector), projected = projection.projected)
    }

    val angle = if (projection.projected == Projected.Free) intent.facingAngle else TileSteps.facingAngleOf(projection.direction)

    return Plan(emptyList(), runPace = false, faced = faceAngle(entity, position, walking, angle), projected = projection.projected)
  }

  private fun eightWaySectorOf(position: Position, intent: MoveIntentReading, projection: Projection): Int {
    if (projection.projected == Projected.Free) return TileSteps.facingSectorOf(intent.direction, position.facingAngle)

    return TileSteps.sectorOf(projection.direction, null)
  }

  private fun stride(entity: Entity, position: Position, intent: MoveIntentReading, walking: DirectWalking, kind: MoveKind, fresh: Boolean, line: MovementLine?): Plan {
    val found = entity.findComponent<Moving>()
    val moving = if (fresh && found == null) keepOwed(entity, position, walking) else found
    if (routeOfAnother(walking, moving)) {
      walking.moving = null
      walking.planned.clear()
      if (fresh) queue(walking, intent)
      return Plan(emptyList(), runPace = false, faced = null, projected = Projected.Free)
    }

    val stepsLeft = ownStepsLeft(walking, moving)
    if (stepsLeft > MOST_STEPS_LEFT_TO_PLAN) {
      if (fresh) queue(walking, intent)
      return Plan(emptyList(), runPace = false, faced = null, projected = Projected.Free)
    }

    val projection = Lines.project(line, position.tile, intent.direction)
    if (projection.projected == Projected.Drop) {
      applied(intent, walking)
      forget(walking)
      return Plan(emptyList(), runPace = false, faced = null, projected = Projected.Drop)
    }

    val lock = lockFor(walking, intent, projection.direction, fresh)
    val raised = raisedOf(lock, kind, fresh)
    val upgradedFrom = if (fresh || raised == lock.kind) null else lock.kind
    val inRunBand = Pushes.runBandOf(intent, fresh || upgradedFrom != null || lock.inRunBand)
    val doubled = !fresh && lock.doubled
    val stride = strideOf(raised, upgradedFrom, doubled, running(entity, intent), inRunBand, Pushes.tapLeads(intent))
    val plannedCycle = if (fresh) World.cycle else lock.plannedCycle
    walking.lock = lock.copy(kind = raised, plannedCycle = plannedCycle, doubled = raised == MoveKind.DoubleStep, inRunBand = inRunBand)

    applied(intent, walking)

    if (stride.steps == NO_STEPS) {
      return Plan(emptyList(), runPace = false, faced = null, projected = projection.projected, upgradedFrom = upgradedFrom)
    }

    val stepType = if (stride.runPace) StepType.ForcedRun else StepType.Normal
    val tiles = plan(position.tile, stepCountOf(stride.steps, projection), lock.sector, projection.direction, line == null, World.collisionView(entity))
    if (tiles.isNotEmpty()) walking.moved = true

    return planned(entity, position, moving, walking, tiles, stepType, lock.sector, stride.runPace, projection.projected).copy(upgradedFrom = upgradedFrom)
  }

  private fun keepOwed(entity: Entity, position: Position, walking: DirectWalking): Moving? {
    val walked = walking.planned.indexOf(position.tile)
    if (walked < 0) return null

    val owed = walking.planned.drop(walked + 1)
    if (owed.isEmpty()) return null

    addSteps(entity, null, walking, owed, walking.plannedType)

    return walking.moving
  }

  private fun raisedOf(lock: Lock, kind: MoveKind, fresh: Boolean): MoveKind {
    val kept = lock.kind
    if (fresh || kept == null) return kind
    if (kind <= kept) return kept
    if (kind == MoveKind.Run) return kind

    val insideWindow = World.cycle <= lock.plannedCycle + UPGRADE_WINDOW_CYCLES
    if (insideWindow) return kind

    return kept
  }

  private fun strideOf(kind: MoveKind, upgradedFrom: MoveKind?, doubled: Boolean, running: Boolean, inRunBand: Boolean, tapLeads: Boolean): Stride = when (kind) {
    MoveKind.Rotate -> Stride(NO_STEPS, runPace = false)
    MoveKind.Step -> Stride(WALK_STEPS, runPace = false)
    MoveKind.DoubleStep -> when {
      upgradedFrom == MoveKind.Step && running -> Stride(WALK_STEPS, runPace = true)
      upgradedFrom == MoveKind.Step -> Stride(NO_STEPS, runPace = false)
      doubled -> Stride(NO_STEPS, runPace = false)
      running -> Stride(RUN_STEPS, runPace = true)
      else -> Stride(WALK_STEPS, runPace = false)
    }
    MoveKind.Run -> when {
      upgradedFrom == MoveKind.Step && tapLeads && running -> Stride(WALK_STEPS, runPace = true)
      upgradedFrom == MoveKind.Step && tapLeads -> Stride(NO_STEPS, runPace = false)
      running && inRunBand -> Stride(RUN_STEPS, runPace = true)
      else -> Stride(WALK_STEPS, runPace = false)
    }
  }

  private fun queuedStrideOf(kind: MoveKind?, running: Boolean): Stride {
    if (kind == null) return Stride(WALK_STEPS, runPace = false)

    return strideOf(kind, upgradedFrom = null, doubled = false, running = running, inRunBand = true, tapLeads = true)
  }

  private fun step(entity: Entity, position: Position, intent: MoveIntentReading, walking: DirectWalking, fresh: Boolean, runPace: Boolean, line: MovementLine?): Plan {
    val moving = entity.findComponent<Moving>()
    if (routeOfAnother(walking, moving)) {
      walking.moving = null
      walking.planned.clear()
      if (fresh) queue(walking, intent)
      return Plan(emptyList(), runPace, null, Projected.Free)
    }

    val stepsLeft = ownStepsLeft(walking, moving)
    if (stepsLeft > MOST_STEPS_LEFT_TO_PLAN) {
      if (fresh) queue(walking, intent)
      return Plan(emptyList(), runPace, null, Projected.Free)
    }

    val projection = Lines.project(line, position.tile, intent.direction)
    if (projection.projected == Projected.Drop) {
      applied(intent, walking)
      forget(walking)
      return Plan(emptyList(), runPace, null, Projected.Drop)
    }

    val lock = lockFor(walking, intent, projection.direction, fresh)
    walking.lock = lock

    applied(intent, walking)

    val stepCount = stepCountOf(if (runPace) RUN_STEPS else WALK_STEPS, projection)
    val stepType = if (runPace) StepType.ForcedRun else StepType.Normal
    val tiles = plan(position.tile, stepCount, lock.sector, projection.direction, line == null, World.collisionView(entity))
    if (tiles.isNotEmpty()) walking.moved = true

    return planned(entity, position, moving, walking, tiles, stepType, lock.sector, runPace, projection.projected)
  }

  private fun stepCountOf(stepCount: Int, projection: Projection): Int {
    if (projection.projected != Projected.Toward) return stepCount

    return minOf(stepCount, projection.tilesToLine)
  }

  private fun lockFor(walking: DirectWalking, intent: MoveIntentReading, direction: Double, fresh: Boolean): Lock {
    val kept = walking.lock
    if (fresh || kept == null) return begin(walking, intent, direction)

    return kept.copy(sector = TileSteps.sectorOf(direction, kept.sector))
  }

  private fun begin(walking: DirectWalking, intent: MoveIntentReading, direction: Double): Lock {
    walking.moved = false
    walking.queued = null

    return Lock(intent.pushSequence, TileSteps.sectorOf(direction, null), Pushes.tapLeads(intent))
  }

  private fun queue(walking: DirectWalking, intent: MoveIntentReading) {
    walking.queued = QueuedPush(intent.direction, intent.pushSequence, intent.heldMillis, Pushes.magnitudeOf(intent), Pushes.decidedOf(intent), Pushes.kindOf(intent))
  }

  private fun playQueued(entity: Entity, position: Position, moving: Moving?, walking: DirectWalking, sector: Int, direction: Double, stride: Stride, free: Boolean, projected: Projected): Plan {
    val tiles = plan(position.tile, stride.steps, sector, direction, free, World.collisionView(entity))
    val stepType = if (stride.runPace) StepType.ForcedRun else StepType.Normal

    return planned(entity, position, moving, walking, tiles, stepType, sector, stride.runPace, projected)
  }

  private fun planned(entity: Entity, position: Position, moving: Moving?, walking: DirectWalking, tiles: List<Tile3>, stepType: StepType, sector: Int, runPace: Boolean, projected: Projected): Plan {
    if (tiles.isEmpty()) return Plan(tiles, runPace, face(entity, position, walking, sector), projected)

    addSteps(entity, moving, walking, tiles, stepType)

    return Plan(tiles, runPace, null, projected)
  }

  private fun running(entity: Entity, intent: MoveIntentReading): Boolean = entity.hasComponent<Running>() || intent.run

  private fun runPace(entity: Entity, intent: MoveIntentReading, walking: DirectWalking, fresh: Boolean): Boolean = running(entity, intent) && !intent.tapped && !fresh && walking.moved

  private fun routeOfAnother(walking: DirectWalking, moving: Moving?): Boolean = moving != null && moving !== walking.moving && (moving.target != null || moving.hasDestination())

  private fun plan(from: Tile3, stepCount: Int, sector: Int, direction: Double, free: Boolean, collisionView: CollisionView): List<Tile3> {
    if (stepCount == 0) return emptyList()

    val canTraverse = { step: Direction -> collisionView.canTraverse(from, step) }
    val next = if (free) TileSteps.next(sector, direction, canTraverse) else TileSteps.ahead(sector, canTraverse)
    if (next == null) return emptyList()

    val tile = from.transform(next.getDeltaX(), next.getDeltaZ())

    return listOf(tile) + plan(tile, stepCount - 1, sector, direction, free, collisionView)
  }

  private fun addSteps(entity: Entity, moving: Moving?, walking: DirectWalking, tiles: List<Tile3>, stepType: StepType) {
    unface(entity, walking)

    val own = ownMoving(entity, moving, walking)
    for (tile in tiles) own.addStep(tile, stepType)

    walking.planned.addAll(tiles)
    walking.plannedType = stepType
  }

  private fun ownMoving(entity: Entity, moving: Moving?, walking: DirectWalking): Moving {
    if (moving != null && moving === walking.moving) return moving

    val fresh = Moving()
    if (moving == null) entity.addComponent(fresh) else entity.replaceComponent(fresh)

    walking.moving = fresh
    walking.planned.clear()
    return fresh
  }

  private fun ownStepsLeft(walking: DirectWalking, moving: Moving?): Int {
    if (moving == null || moving !== walking.moving) {
      walking.planned.clear()
      return 0
    }

    val stepsLeft = moving.stepsLeft
    while (walking.planned.size > stepsLeft) walking.planned.removeFirst()

    return stepsLeft
  }

  private fun face(entity: Entity, position: Position, walking: DirectWalking, sector: Int): Int {
    val direction = TileSteps.directionOf(sector)
    if (position.facingAngle != direction.angle) place(entity, walking, Facing.toward(direction))

    return sector
  }

  private fun faceAngle(entity: Entity, position: Position, walking: DirectWalking, angle: Int): Int {
    if (position.facingAngle != angle) place(entity, walking, Facing.toward(angle = angle))

    return angle
  }

  private fun place(entity: Entity, walking: DirectWalking, facing: Facing) {
    entity.replaceComponent(facing)
    walking.placedFacing = facing
  }

  private fun unface(entity: Entity, walking: DirectWalking) {
    val placed = walking.placedFacing
    if (placed == null) return

    walking.placedFacing = null
    if (entity.findComponent<Facing>() === placed) entity.removeComponent<Facing>()
  }

  private fun applied(intent: MoveIntentReading, walking: DirectWalking) {
    if (intent.sequence == intent.lastAppliedSequence) return

    intent.markApplied()
    walking.lastAppliedSequence = intent.sequence
  }
}

internal data class Plan(val tiles: List<Tile3>, val runPace: Boolean, val faced: Int?, val projected: Projected, val upgradedFrom: MoveKind? = null)

internal data class Stride(val steps: Int, val runPace: Boolean)
