package co.playrift.movement.direct

import rift.components.DirectedBy
import rift.components.MoveKind
import rift.components.Moving
import rift.entities.Entity
import rift.world.World

internal class FakeMoveIntent(private val body: Entity) : MoveIntentReading {
  companion object {
    const val HOLD_MILLIS = 1000
    const val TAP_MILLIS = 160
    const val FULL_PUSH = 255
    const val PUSH_THRESHOLD = 166
    private const val BEFORE_THE_FIRST_PUSH = -1
    private const val FULL_MAGNITUDE = 255.0
    private const val WIRE_TURN = 65536.0
    private const val HALF_WIRE_TURN = 32768
    private const val FACING_ROUNDING = 16
    private const val WIRE_ANGLE_MASK = 0xFFFF
    private const val FACING_SHIFT = 5
  }

  override var direction: Double = 0.0

  override var magnitude: Double = 0.0

  override var run: Boolean = false

  override var sequence: Int = 0

  override var lastAppliedSequence: Int = 0
    private set

  override var receivedAtTick: Int = 0

  override var tapped: Boolean = false
    private set

  override var pushSequence: Int = BEFORE_THE_FIRST_PUSH
    private set

  override var heldMillis: Int = 0
    private set

  override var kind: MoveKind? = null
    private set

  override var tappedKind: MoveKind? = null
    private set

  var timesMarkedApplied: Int = 0
    private set

  var timesMarkedRefused: Int = 0
    private set

  var refusedSequence: Int? = null
    private set

  private var pushLive: Boolean = false

  override val none: Boolean
    get() = magnitude == 0.0

  override val active: Boolean
    get() = !none && body.findComponent<DirectedBy>()?.held != true

  override val facingAngle: Int
    get() = ((Math.round(direction * WIRE_TURN).toInt() + HALF_WIRE_TURN + FACING_ROUNDING) and WIRE_ANGLE_MASK) shr FACING_SHIFT

  override fun markApplied() {
    if (!active) return

    timesMarkedApplied++
    lastAppliedSequence = sequence
  }

  override fun markRefused() {
    if (none) return

    timesMarkedRefused++
    refusedSequence = sequence
  }

  fun push(towards: Double, running: Boolean = false, heldMillis: Int = HOLD_MILLIS, magnitude: Int = FULL_PUSH, kind: MoveKind? = null) {
    val light = if (kind == null) magnitude < PUSH_THRESHOLD else kind == MoveKind.Rotate
    val starts = !light && !pushLive
    send(towards, running, magnitude)
    if (light) {
      if (!pushLive) this.kind = kind
      return
    }

    this.heldMillis = heldMillis
    this.kind = if (starts) kind else risen(this.kind, kind)
    pushLive = true
    if (starts) pushSequence = sequence
  }

  fun tap(towards: Double, running: Boolean = false, heldMillis: Int = TAP_MILLIS, magnitude: Int = FULL_PUSH, kind: MoveKind? = null, startingFromNone: Boolean = false) {
    send(towards, running, magnitude)
    if (startingFromNone && body.hasComponent<Moving>()) body.removeComponent<Moving>()

    this.heldMillis = heldMillis
    pushSequence = sequence
    pushLive = false
    tapped = true
    tappedKind = kind
    this.kind = null
  }

  fun tapThenPush(towards: Double, running: Boolean = false, magnitude: Int = FULL_PUSH, tappedKind: MoveKind? = null, kind: MoveKind? = null) {
    send(towards, running, magnitude)
    heldMillis = 0
    pushSequence = sequence
    pushLive = true
    tapped = true
    this.tappedKind = tappedKind
    this.kind = kind
  }

  fun latchPassed() {
    tapped = false
    tappedKind = null
  }

  fun latchRelease(heldMillis: Int = TAP_MILLIS) {
    this.heldMillis = heldMillis
    pushLive = false
    tapped = true
    tappedKind = kind
    kind = null
  }

  fun release(heldMillis: Int = this.heldMillis) {
    magnitude = 0.0
    tapped = false
    pushLive = false
    kind = null
    tappedKind = null
    this.heldMillis = heldMillis
    sequence++
    receivedAtTick = World.cycle
  }

  fun endedByClick() {
    magnitude = 0.0
    tapped = false
    pushLive = false
    kind = null
    tappedKind = null
  }

  private fun risen(kept: MoveKind?, sent: MoveKind?): MoveKind? {
    if (kept == null || sent == null) return sent ?: kept

    return maxOf(kept, sent)
  }

  private fun send(towards: Double, running: Boolean, magnitude: Int) {
    direction = towards
    this.magnitude = magnitude / FULL_MAGNITUDE
    run = running
    tapped = false
    tappedKind = null
    sequence++
    receivedAtTick = World.cycle
  }
}
