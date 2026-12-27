package com.example.s1keylite.model

data class LiteUiState(
  val serviceRunning: Boolean = false,
  val advertising: Boolean = false,
  val connectedDevices: Int = 0,
  val bleError: String? = null,
  val busy: Boolean = false,
  val lastResultText: String = "No command yet",
  val keyProvisioned: Boolean = false,
  val pairingOpen: Boolean = false,
) {
  /** Paired means a key is stored. The fob proves it holds that key on every press. */
  val paired: Boolean
    get() = keyProvisioned
}
