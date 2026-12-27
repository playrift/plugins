package co.playrift.movement.direct

import rift.components.Identity
import rift.components.MovementLine
import rift.entities.Entity
import rift.world.Tile3
import rift.world.World
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal object MoveTraces {
  private const val SWITCH = "RIFT_MOVE_TRACE"
  private const val ON = "1"
  private const val PROPERTY_SWITCH = "rift.moveTrace"
  private const val PROPERTY_ON = "true"
  private const val ANNOUNCEMENT = "move-direct: on"
  private const val PREFIX = "move-direct"
  private const val NOTHING = "none"
  private const val WALK_PACE = "walk"
  private const val RUN_PACE = "run"
  private const val NO_FACE = "-"
  private const val NO_UPGRADE = "-"
  private const val FIELD_SEPARATOR = " "
  private const val TILE_SEPARATOR = ";"
  private const val COORDINATE_SEPARATOR = ","
  private const val SPACE_STAND_IN = "_"
  private const val STAMP_PATTERN = "yyyy/MM/dd HH:mm:ss.SSS"
  private const val STAMP_TAG = "[move-direct]"

  private val STAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern(STAMP_PATTERN).withZone(ZoneOffset.UTC)

  var enabled: Boolean = System.getenv(SWITCH) == ON || System.getProperty(PROPERTY_SWITCH) == PROPERTY_ON

  var write: (String) -> Unit = { line -> System.err.println(line) }

  var clock: Clock = Clock.systemUTC()

  private var announced: Boolean = false

  fun announce() {
    if (!enabled || announced) return

    announced = true
    write(stamped(ANNOUNCEMENT))
  }

  fun trace(entity: Entity, intent: MoveIntentReading, sectorBefore: Int?, sectorAfter: Int?, plan: Plan, running: Boolean, heldMillis: Int, magnitude: Int, decided: Decided, line: MovementLine?) {
    if (!enabled) return

    val fields = listOf(
      "t" to World.cycle,
      "player" to playerOf(entity),
      "seq" to intent.sequence,
      "sector_before" to (sectorBefore ?: NOTHING),
      "sector_after" to (sectorAfter ?: NOTHING),
      "planned" to tilesOf(plan.tiles),
      "run" to running,
      "pace" to (if (plan.runPace) RUN_PACE else WALK_PACE),
      "tap" to intent.tapped,
      "held" to heldMillis,
      "mag" to magnitude,
      "decided" to decided.traced,
      "face" to (plan.faced ?: NO_FACE),
      "line" to Lines.traced(line),
      "proj" to plan.projected.traced,
      "up" to (plan.upgradedFrom?.let { kind -> Pushes.decidedOf(kind).traced } ?: NO_UPGRADE),
    )

    write(stamped(PREFIX + FIELD_SEPARATOR + fields.joinToString(FIELD_SEPARATOR) { (key, value) -> "$key=$value" }))
  }

  private fun stamped(text: String): String = STAMP_FORMAT.format(clock.instant()) + FIELD_SEPARATOR + STAMP_TAG + FIELD_SEPARATOR + text

  private fun playerOf(entity: Entity): String {
    val name = entity.findComponent<Identity>()?.name
    if (name.isNullOrBlank()) return entity.uuid.toString()

    return name.replace(FIELD_SEPARATOR, SPACE_STAND_IN)
  }

  private fun tilesOf(tiles: List<Tile3>): String {
    if (tiles.isEmpty()) return NOTHING

    return tiles.joinToString(TILE_SEPARATOR) { tile -> listOf(tile.x, tile.z, tile.height).joinToString(COORDINATE_SEPARATOR) }
  }
}
