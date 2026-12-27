package com.example

import com.example.bridge.ResultText
import com.example.model.ResultCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultTextTest {
  private val forbidden = listOf("unlocked", "woke", "wake up", "waking", "woken", "wakes the scooter")

  @Test
  fun `no text claims unlock or wake`() {
    ResultText.allTexts().forEach { t ->
      forbidden.forEach { f -> assertFalse("'$t' contains '$f'", t.lowercase().contains(f)) }
    }
  }

  @Test
  fun `every code has text`() {
    ResultCode.entries.forEach { assertTrue(it.name, ResultText.text(it).isNotBlank()) }
  }

  @Test
  fun `asleep results say asleep and heuristic`() {
    val t = ResultText.text(ResultCode.SENT_APPEARS_ASLEEP).lowercase()
    assertTrue(t.contains("asleep"))
    assertTrue(t.contains("heuristic"))
    assertFalse(ResultText.text(ResultCode.SENT_APPEARS_ASLEEP) == ResultText.text(ResultCode.SENT_APPEARS_AWAKE))
  }

  @Test
  fun `sent results say not confirmed`() {
    assertTrue(ResultText.text(ResultCode.SENT_APPEARS_AWAKE).contains("not confirmed"))
  }
}
