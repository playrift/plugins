package co.playrift.movement.direct

import rift.components.Position
import rift.entities.Actor
import rift.entities.Entity
import rift.testing.HeadlessWorld
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll

class MoveTracePropertyTest {
  companion object {
    private const val EAST = 0.25
    private const val STAMP_END = " [move-direct] "
    private const val LINE_START = "move-direct t="
    private const val ANNOUNCEMENT = "move-direct: on"

    private val intents = HashMap<Entity, FakeMoveIntent>()
    private val captured = ByteArrayOutputStream()
    private val standardError = System.err

    @JvmStatic
    @BeforeAll
    fun start() {
      System.setErr(PrintStream(captured, true))
      HeadlessWorld.start()
      HeadlessWorld.load("rift.actions.queue", "rift.movement.direct")
      MoveIntents.intentOf = { entity -> intents[entity] }
    }

    @JvmStatic
    @AfterAll
    fun finish() {
      System.setErr(standardError)
    }
  }

  private fun errorLines(): List<String> = captured.toString().lines()

  @Test
  fun `with the system property rift moveTrace true, a held stick writes a move-direct line to System err`() {
    val actor: Actor = HeadlessWorld.login().actor
    val intent = FakeMoveIntent(actor)
    intents[actor] = intent
    intent.push(EAST)

    DirectWalk.walk(actor, actor.getComponent<Position>())

    val lines = errorLines().filter { line -> line.substringAfter(STAMP_END, "").startsWith(LINE_START) }
    assertEquals(1, lines.size, errorLines().joinToString("\n"))
    assertTrue(lines.single().contains(" planned=3201,3200,0 "), lines.single())
  }

  @Test
  fun `with the system property rift moveTrace true, the loaded package says once on System err that its move trace is on`() {
    assertEquals(1, errorLines().count { line -> line.substringAfter(STAMP_END, "") == ANNOUNCEMENT }, errorLines().joinToString("\n"))
  }
}
