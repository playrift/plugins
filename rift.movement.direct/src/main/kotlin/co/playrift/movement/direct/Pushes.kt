package co.playrift.movement.direct

import rift.components.MoveKind
import kotlin.math.roundToInt

internal enum class Decided(val traced: String) {
  Tap("tap"),
  Step("step"),
  Face("face"),
  Rotate("rotate"),
  Double("double"),
  Run("run"),
}

internal object Pushes {
  const val STEP_MAGNITUDE = 166
  private const val KEEP_RUNNING_MAGNITUDE = 241
  private const val RUN_AGAIN_MAGNITUDE = 255
  private const val FULL_MAGNITUDE = 255.0

  fun magnitudeOf(intent: MoveIntentReading): Int = (intent.magnitude * FULL_MAGNITUDE).roundToInt()

  fun kindOf(intent: MoveIntentReading): MoveKind? {
    if (!intent.tapped) return intent.kind

    val tappedKind = intent.tappedKind
    val kind = intent.kind
    if (tappedKind == null || kind == null) return tappedKind

    return maxOf(tappedKind, kind)
  }

  fun tapLeads(intent: MoveIntentReading): Boolean {
    if (!intent.tapped) return false

    val tappedKind = intent.tappedKind
    val kind = intent.kind
    if (tappedKind == null || kind == null) return true

    return tappedKind > kind
  }

  fun decidedOf(intent: MoveIntentReading): Decided {
    val kind = kindOf(intent)
    if (kind != null) return decidedOf(kind)
    if (intent.tapped) return Decided.Tap
    if (magnitudeOf(intent) >= STEP_MAGNITUDE) return Decided.Step

    return Decided.Face
  }

  fun decidedOf(kind: MoveKind): Decided = when (kind) {
    MoveKind.Rotate -> Decided.Rotate
    MoveKind.Step -> Decided.Step
    MoveKind.DoubleStep -> Decided.Double
    MoveKind.Run -> Decided.Run
  }

  fun runBandOf(intent: MoveIntentReading, wasInRunBand: Boolean): Boolean {
    if (tapLeads(intent)) return true

    val magnitude = magnitudeOf(intent)
    if (wasInRunBand) return magnitude >= KEEP_RUNNING_MAGNITUDE

    return magnitude >= RUN_AGAIN_MAGNITUDE
  }
}
