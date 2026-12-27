package com.example.s1installer.ui

data class TapResult(val taps: List<Long>, val triggered: Boolean)

/** Appends [now], drops taps older than [windowMs], and triggers once [required] taps fall in the window. */
fun registerTap(taps: List<Long>, now: Long, windowMs: Long = 3500, required: Int = 7): TapResult {
  val filtered = (taps + now).filter { it >= now - windowMs }
  return TapResult(filtered, filtered.size >= required)
}
