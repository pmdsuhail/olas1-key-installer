package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothConnected
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BleCapabilityReport
import com.example.bridge.ResultText
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.EventOutcome
import com.example.model.KeyEventLog
import com.example.model.ServiceRuntimeState
import com.example.model.WakeReading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MonitorTab(
  isWideLayout: Boolean,
  runtimeState: ServiceRuntimeState,
  capabilities: BleCapabilityReport,
  settings: BridgeSettings,
  logs: List<KeyEventLog>,
  onToggleService: () -> Unit,
  onRequestPermissions: () -> Unit,
  onEnableBluetooth: () -> Unit,
  onRefreshCapabilities: () -> Unit,
  onSimulateUnlock: () -> Unit,
  onSimulateReplay: () -> Unit,
  onCancelRun: () -> Unit,
  onClearLogs: () -> Unit,
  onCopyDiagnostics: () -> Unit,
) {
  if (isWideLayout) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      LazyColumn(
        modifier = Modifier.weight(1.05f),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        item {
          HeroReceiverCard(
            runtimeState = runtimeState,
            capabilities = capabilities,
            settings = settings,
            onToggleService = onToggleService,
            onCancelRun = onCancelRun,
          )
        }
        item {
          CapabilityCheckCard(
            capabilities = capabilities,
            onRequestPermissions = onRequestPermissions,
            onEnableBluetooth = onEnableBluetooth,
            onRefresh = onRefreshCapabilities,
          )
        }
        item {
          SelfTestCard(
            liveMode = settings.mode == BridgeMode.LIVE_CAN,
            onSimulateUnlock = onSimulateUnlock,
            onSimulateReplay = onSimulateReplay,
          )
        }
      }
      EventLogColumn(
        modifier = Modifier.weight(0.95f),
        logs = logs,
        onClearLogs = onClearLogs,
        onCopyDiagnostics = onCopyDiagnostics,
      )
    }
  } else {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        HeroReceiverCard(
          runtimeState = runtimeState,
          capabilities = capabilities,
          settings = settings,
          onToggleService = onToggleService,
          onCancelRun = onCancelRun,
        )
      }
      item {
        CapabilityCheckCard(
          capabilities = capabilities,
          onRequestPermissions = onRequestPermissions,
          onEnableBluetooth = onEnableBluetooth,
          onRefresh = onRefreshCapabilities,
        )
      }
      item {
        SelfTestCard(
          liveMode = settings.mode == BridgeMode.LIVE_CAN,
          onSimulateUnlock = onSimulateUnlock,
          onSimulateReplay = onSimulateReplay,
        )
      }
      item {
        EventLogHeader(
          count = logs.size,
          onClearLogs = onClearLogs,
          onCopyDiagnostics = onCopyDiagnostics,
        )
      }
      if (logs.isEmpty()) {
        item { EmptyEventLogCard() }
      } else {
        items(logs, key = { it.id }) { entry -> EventLogItem(entry = entry) }
      }
    }
  }
}

@Composable
private fun HeroReceiverCard(
  runtimeState: ServiceRuntimeState,
  capabilities: BleCapabilityReport,
  settings: BridgeSettings,
  onToggleService: () -> Unit,
  onCancelRun: () -> Unit,
) {
  val accentColor by
    animateColorAsState(
      targetValue =
        when {
          runtimeState.isAdvertising -> MaterialTheme.colorScheme.primary
          runtimeState.isServiceRunning -> MaterialTheme.colorScheme.tertiary
          else -> MaterialTheme.colorScheme.secondary
        },
      label = "hero_accent",
    )

  val infinite = rememberInfiniteTransition(label = "ble_pulse")
  val pulseAlpha by
    infinite.animateFloat(
      initialValue = 0.14f,
      targetValue = 0.34f,
      animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
      label = "pulse_alpha",
    )

  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth().drawBehind {
          val glowAlpha = if (runtimeState.isAdvertising) pulseAlpha else 0.10f
          drawCircle(
            brush =
              Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = glowAlpha), Color.Transparent),
                center = Offset(size.width * 0.85f, size.height * 0.22f),
                radius = size.maxDimension * 0.65f,
              ),
            center = Offset(size.width * 0.85f, size.height * 0.22f),
            radius = size.maxDimension * 0.65f,
          )
        }
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text =
                when {
                  runtimeState.isAdvertising -> "GATT SERVER ACTIVE"
                  runtimeState.isServiceRunning -> "SERVICE RUNNING (NO ADV)"
                  else -> "RECEIVER STANDBY"
                },
              style = MaterialTheme.typography.labelMedium,
              color = accentColor,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text =
                if (runtimeState.isAdvertising) "Listening for ESP32 Key"
                else "Tap Start to host BLE Key Service",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.16f),
            modifier = Modifier.size(52.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  when {
                    runtimeState.connectedDevices > 0 -> Icons.Outlined.BluetoothConnected
                    runtimeState.isAdvertising -> Icons.Outlined.Bluetooth
                    else -> Icons.Outlined.BluetoothDisabled
                  },
                contentDescription = "Bluetooth receiver state",
                tint = accentColor,
                modifier = Modifier.size(26.dp),
              )
            }
          }
        }

        if (!runtimeState.advertisingError.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.small,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = runtimeState.advertisingError,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          TelemetryTile(
            modifier = Modifier.weight(1.6f).testTag("awake_tile"),
            label = "AWAKE HEURISTIC",
            value =
              when (runtimeState.wakeNow) {
                WakeReading.AWAKE -> "appears awake"
                WakeReading.ASLEEP -> "appears asleep"
                WakeReading.UNKNOWN -> "unknown"
              },
          )
          TelemetryTile(
            modifier = Modifier.weight(1f),
            label = "CLIENTS",
            value = runtimeState.connectedDevices.toString(),
          )
          TelemetryTile(
            modifier = Modifier.weight(1.1f),
            label = "BRIDGE",
            value = settings.mode.label,
          )
        }
        Text(
          text = "Awake state is a screen heuristic (PowerManager.isInteractive). This app never wakes the scooter.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "LAST RESULT",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = runtimeState.lastResult.text,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 3,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("last_result_text"),
            )
          }
          Spacer(modifier = Modifier.width(12.dp))
          if (runtimeState.busy) {
            OutlinedButton(
              onClick = onCancelRun,
              modifier = Modifier.height(48.dp).testTag("cancel_run_button"),
            ) {
              Text("Cancel run")
            }
            Spacer(modifier = Modifier.width(8.dp))
          }
          Button(
            onClick = onToggleService,
            modifier =
              Modifier.height(48.dp).testTag("toggle_ble_service_button"),
            colors =
              if (runtimeState.isServiceRunning) {
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.error,
                  contentColor = MaterialTheme.colorScheme.onError,
                )
              } else {
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                )
              },
          ) {
            Icon(
              imageVector =
                if (runtimeState.isServiceRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (runtimeState.isServiceRunning) "Stop" else "Start BLE",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TelemetryTile(modifier: Modifier = Modifier, label: String, value: String) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapabilityCheckCard(
  capabilities: BleCapabilityReport,
  onRequestPermissions: () -> Unit,
  onEnableBluetooth: () -> Unit,
  onRefresh: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Hardware & Permissions", style = MaterialTheme.typography.titleMedium)
          Text(
            text = capabilities.deviceSummary,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("refresh_capabilities_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = "Refresh Bluetooth hardware status",
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        StatusPill("BLE Feature", capabilities.bleSupported)
        StatusPill("BT Enabled", capabilities.adapterEnabled)
        StatusPill("Advertiser", capabilities.advertiserAvailable)
        StatusPill("Permissions", capabilities.missingPermissions.isEmpty())
      }

      if (capabilities.missingPermissions.isNotEmpty() || !capabilities.adapterEnabled) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (capabilities.missingPermissions.isNotEmpty()) {
            FilledTonalButton(
              onClick = onRequestPermissions,
              modifier = Modifier.height(48.dp).testTag("grant_permissions_button"),
            ) {
              Text("Grant BLE Permissions")
            }
          }
          if (!capabilities.adapterEnabled && capabilities.bluetoothSupported) {
            OutlinedButton(
              onClick = onEnableBluetooth,
              modifier = Modifier.height(48.dp).testTag("enable_bluetooth_button"),
            ) {
              Text("Enable BT")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatusPill(label: String, ok: Boolean) {
  val bg =
    if (ok) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.errorContainer
  val fg =
    if (ok) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onErrorContainer

  Surface(shape = MaterialTheme.shapes.small, color = bg) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = fg,
        modifier = Modifier.size(14.dp),
      )
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg)
    }
  }
}

@Composable
private fun SelfTestCard(
  liveMode: Boolean,
  onSimulateUnlock: () -> Unit,
  onSimulateReplay: () -> Unit,
) {
  var confirm by remember { mutableStateOf(false) }
  if (confirm) {
    AlertDialog(
      onDismissRequest = { confirm = false },
      title = { Text("Run self-test unlock?") },
      text = { Text("Live CAN mode is on. This sends one real CAN unlock frame (0x6A1#01).") },
      confirmButton = {
        TextButton(onClick = { confirm = false; onSimulateUnlock() }) { Text("Send") }
      },
      dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
  }
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Protocol self-test", style = MaterialTheme.typography.titleMedium)
      Text(
        text = "Signs a command locally and runs it through nonce, HMAC, counter and the bridge. In dry-run mode nothing is sent. Needs a provisioned key.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FilledTonalButton(
          onClick = { if (liveMode) confirm = true else onSimulateUnlock() },
          modifier = Modifier.weight(1f).height(48.dp).testTag("simulate_unlock_button"),
        ) {
          Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Sim Unlock", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
          onClick = onSimulateReplay,
          modifier = Modifier.weight(1f).height(48.dp).testTag("simulate_replay_button"),
        ) {
          Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Test Replay", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun EventLogColumn(
  modifier: Modifier = Modifier,
  logs: List<KeyEventLog>,
  onClearLogs: () -> Unit,
  onCopyDiagnostics: () -> Unit,
) {
  Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    EventLogHeader(
      count = logs.size,
      onClearLogs = onClearLogs,
      onCopyDiagnostics = onCopyDiagnostics,
    )
    if (logs.isEmpty()) {
      EmptyEventLogCard()
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
      ) {
        items(logs, key = { it.id }) { entry -> EventLogItem(entry = entry) }
      }
    }
  }
}

@Composable
private fun EventLogHeader(
  count: Int,
  onClearLogs: () -> Unit,
  onCopyDiagnostics: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = "Event Log ($count)",
      style = MaterialTheme.typography.titleLarge,
    )
    Row {
      IconButton(
        onClick = onCopyDiagnostics,
        modifier = Modifier.testTag("copy_diagnostics_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.ContentCopy,
          contentDescription = "Copy diagnostics report",
        )
      }
      IconButton(
        onClick = onClearLogs,
        modifier = Modifier.testTag("clear_logs_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = "Clear event logs",
        )
      }
    }
  }
}

@Composable
private fun EmptyEventLogCard() {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Key,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(32.dp),
      )
      Text("No key events yet", style = MaterialTheme.typography.titleMedium)
      Text(
        text = "Start the BLE receiver or tap Sim Unlock to test challenge-response authentication.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun EventLogItem(entry: KeyEventLog) {
  val badgeColor =
    when (entry.outcome) {
      EventOutcome.SENT,
      EventOutcome.DRY_RUN -> MaterialTheme.colorScheme.primary
      EventOutcome.AUTH_REJECTED,
      EventOutcome.REPLAY_BLOCKED,
      EventOutcome.RATE_LIMITED,
      EventOutcome.BRIDGE_ERROR -> MaterialTheme.colorScheme.error
      EventOutcome.REFUSED -> MaterialTheme.colorScheme.tertiary
      EventOutcome.INFO -> MaterialTheme.colorScheme.secondary
    }

  val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
  val timeText = formatter.format(Date(entry.timestampMs))

  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = CircleShape,
            color = badgeColor,
            modifier = Modifier.size(8.dp),
          ) {}
          Text(
            text = entry.action,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        Text(
          text =
            buildString {
              append(timeText)
              if (entry.latencyMs != null) append(" · ${entry.latencyMs}ms")
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = "${entry.source} · ${entry.detail}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
