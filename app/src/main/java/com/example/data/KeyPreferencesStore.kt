package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.auth.CounterStore
import com.example.bridge.ResolvedPath
import com.example.model.AsleepPolicy
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.EventOutcome
import com.example.model.KeyEventLog
import com.example.model.PrivilegeMode
import com.example.model.RemoteOp

class KeyPreferencesStore(context: Context) : CounterStore {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  init {
    // Older builds kept the key as hex in SharedPreferences. Remove it.
    if (prefs.contains(LEGACY_PSK_HEX)) {
      prefs.edit().remove(LEGACY_PSK_HEX).commit()
    }
  }

  fun isKeyRevoked(): Boolean = prefs.getBoolean(KEY_REVOKED, false)

  fun saveKeyRevoked(revoked: Boolean) {
    prefs.edit().putBoolean(KEY_REVOKED, revoked).commit()
  }

  override fun load(): Long = prefs.getLong(KEY_LAST_COUNTER, 0L)

  /** Synchronous. Returns false when the write failed. */
  override fun commit(counter: Long): Boolean =
    prefs.edit().putLong(KEY_LAST_COUNTER, counter).commit()

  fun loadSettings(): BridgeSettings {
    val d = BridgeSettings()
    val ops = buildSet {
      add(RemoteOp.UNLOCK)
      add(RemoteOp.BOOT)
      if (prefs.getBoolean(KEY_ALLOW_LOCK, false)) add(RemoteOp.LOCK)
    }
    return BridgeSettings(
      mode = BridgeSettings.enumOrDefault(prefs.getString(KEY_MODE, null), d.mode),
      privilegeMode =
        BridgeSettings.enumOrDefault(prefs.getString(KEY_PRIVILEGE, null), d.privilegeMode),
      asleepPolicy =
        BridgeSettings.enumOrDefault(prefs.getString(KEY_ASLEEP, null), d.asleepPolicy),
      cansendPath = prefs.getString(KEY_CANSEND, d.cansendPath) ?: d.cansendPath,
      canInterface = prefs.getString(KEY_IFACE, d.canInterface) ?: d.canInterface,
      suArgv = prefs.getString(KEY_SU_ARGV, d.suArgv) ?: d.suArgv,
      enabledOps = ops,
      autoStartOnBoot = prefs.getBoolean(KEY_AUTO_START, d.autoStartOnBoot),
    ).validated() ?: d.copy(
      mode = BridgeSettings.enumOrDefault(prefs.getString(KEY_MODE, null), d.mode),
      enabledOps = ops,
      autoStartOnBoot = prefs.getBoolean(KEY_AUTO_START, d.autoStartOnBoot),
    )
  }

  fun saveSettings(s: BridgeSettings) {
    prefs
      .edit()
      .putString(KEY_MODE, s.mode.name)
      .putString(KEY_PRIVILEGE, s.privilegeMode.name)
      .putString(KEY_ASLEEP, s.asleepPolicy.name)
      .putString(KEY_CANSEND, s.cansendPath)
      .putString(KEY_IFACE, s.canInterface)
      .putString(KEY_SU_ARGV, s.suArgv)
      .putBoolean(KEY_ALLOW_LOCK, RemoteOp.LOCK in s.enabledOps)
      .putBoolean(KEY_AUTO_START, s.autoStartOnBoot)
      .apply()
  }

  fun loadLastWorkingPath(): ResolvedPath? = ResolvedPath.parse(prefs.getString(KEY_LAST_PATH, null))

  fun saveLastWorkingPath(p: ResolvedPath?) {
    prefs.edit().apply { if (p == null) remove(KEY_LAST_PATH) else putString(KEY_LAST_PATH, p.serialize()) }.apply()
  }

  fun loadRecentLogs(): List<KeyEventLog> {
    val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
    return raw
      .split("\n")
      .mapNotNull { line ->
        val parts = line.split("\t")
        if (parts.size < 6) return@mapNotNull null
        val id = parts[0].toLongOrNull() ?: return@mapNotNull null
        val ts = parts[1].toLongOrNull() ?: return@mapNotNull null
        val outcome = EventOutcome.entries.firstOrNull { it.name == parts[4] } ?: EventOutcome.INFO
        KeyEventLog(
          id = id,
          timestampMs = ts,
          source = parts[2],
          action = parts[3],
          outcome = outcome,
          detail = parts[5],
          counter = parts.getOrNull(6)?.toLongOrNull(),
          latencyMs = parts.getOrNull(7)?.toLongOrNull(),
        )
      }
  }

  fun saveRecentLogs(logs: List<KeyEventLog>) {
    val encoded =
      logs.take(MAX_PERSISTED_LOGS).joinToString("\n") { log ->
        fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
        listOf(
            log.id.toString(),
            log.timestampMs.toString(),
            clean(log.source),
            clean(log.action),
            log.outcome.name,
            clean(log.detail),
            log.counter?.toString() ?: "",
            log.latencyMs?.toString() ?: "",
          )
          .joinToString("\t")
      }
    prefs.edit().putString(KEY_LOGS, encoded).apply()
  }

  private companion object {
    const val PREFS_NAME = "s1_key_prefs"
    const val LEGACY_PSK_HEX = "psk_hex"
    const val KEY_REVOKED = "key_revoked"
    const val KEY_LAST_COUNTER = "last_counter"
    const val KEY_MODE = "bridge_mode"
    const val KEY_PRIVILEGE = "privilege_mode"
    const val KEY_ASLEEP = "asleep_policy"
    const val KEY_CANSEND = "cansend_path"
    const val KEY_IFACE = "can_interface"
    const val KEY_SU_ARGV = "su_argv"
    const val KEY_ALLOW_LOCK = "allow_lock"
    const val KEY_AUTO_START = "auto_start_boot"
    const val KEY_LAST_PATH = "last_working_path"
    const val KEY_LOGS = "recent_logs"
    const val MAX_PERSISTED_LOGS = 30
  }
}
