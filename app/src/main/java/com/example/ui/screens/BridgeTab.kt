package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.bridge.ResultText
import com.example.model.AsleepPolicy
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.ProbeReport
import com.example.model.PrivilegeMode
import com.example.model.RemoteOp

@Composable
fun BridgeTab(
  settings: BridgeSettings,
  errors: Map<String, String>,
  probe: ProbeReport?,
  isProbing: Boolean,
  onSave: (BridgeSettings) -> Boolean,
  onRunProbe: () -> Unit,
  onSendTestUnlock: () -> Unit,
  onSendTestLock: () -> Unit,
) {
  var mode by remember(settings) { mutableStateOf(settings.mode) }
  var privilege by remember(settings) { mutableStateOf(settings.privilegeMode) }
  var asleep by remember(settings) { mutableStateOf(settings.asleepPolicy) }
  var allowLock by remember(settings) { mutableStateOf(RemoteOp.LOCK in settings.enabledOps) }
  var allowBoot by remember(settings) { mutableStateOf(RemoteOp.BOOT in settings.enabledOps) }
  var autoStart by remember(settings) { mutableStateOf(settings.autoStartOnBoot) }
  var cansend by remember(settings) { mutableStateOf(settings.cansendPath) }
  var iface by remember(settings) { mutableStateOf(settings.canInterface) }
  var su by remember(settings) { mutableStateOf(settings.suArgv) }
  var confirmTest by remember { mutableStateOf(false) }
  var confirmLockTest by remember { mutableStateOf(false) }
  val lockTestEnabled = isLockTestEnabled(settings)

  if (confirmLockTest && lockTestEnabled) {
    AlertDialog(
      onDismissRequest = { confirmLockTest = false },
      title = { Text("Send test lock now?") },
      text = {
        Text(
          if (settings.mode == BridgeMode.LIVE_CAN)
            "This sends a real CAN frame: one lock frame (0x6A1#02) on ${settings.canInterface}. It only means something if the scooter is awake."
          else "Dry-run mode: nothing is sent to the CAN bus."
        )
      },
      confirmButton = {
        TextButton(onClick = { confirmLockTest = false; onSendTestLock() }, modifier = Modifier.testTag("confirm_test_lock_button")) {
          Text("Send")
        }
      },
      dismissButton = { TextButton(onClick = { confirmLockTest = false }) { Text("Cancel") } },
    )
  }

  if (confirmTest) {
    AlertDialog(
      onDismissRequest = { confirmTest = false },
      title = { Text("Send test unlock now?") },
      text = {
        Text(
          if (settings.mode == BridgeMode.LIVE_CAN)
            "This sends a real CAN frame: one unlock frame (0x6A1#01) on ${settings.canInterface}. It only means something if the scooter is awake."
          else "Dry-run mode: nothing is sent to the CAN bus."
        )
      },
      confirmButton = {
        TextButton(onClick = { confirmTest = false; onSendTestUnlock() }, modifier = Modifier.testTag("confirm_test_unlock_button")) {
          Text("Send")
        }
      },
      dismissButton = { TextButton(onClick = { confirmTest = false }) { Text("Cancel") } },
    )
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      SectionCard {
        Text("Command bridge", style = MaterialTheme.typography.titleLarge)
        Text(
          "Unlock sends CAN 0x6A1#01 once. Boot sends 0x6A1#05 once. Lock sends 0x6A1#02 once and is off unless enabled below.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RadioGroup("Mode", BridgeMode.entries, mode, { it.label }, "bridge_mode") { mode = it }
        RadioGroup("Privilege", PrivilegeMode.entries, privilege, { it.label }, "privilege") { privilege = it }
        RadioGroup("When the head unit appears asleep", AsleepPolicy.entries, asleep, { it.label }, "asleep") { asleep = it }
        SwitchRow("Allow remote lock", "Off by default. A stray lock while riding has no software guard.", allowLock) { allowLock = it }
        SwitchRow("Allow remote boot", "On by default. Sends CAN 0x6A1#05 once.", allowBoot) { allowBoot = it }
        SwitchRow("Auto-start on boot", "Starts the BLE service after boot or app update", autoStart) { autoStart = it }
        OutlinedTextField(
          value = cansend, onValueChange = { cansend = it }, label = { Text("cansend path") },
          singleLine = true, isError = errors.containsKey("cansendPath"),
          supportingText = { errors["cansendPath"]?.let { Text(it) } },
          modifier = Modifier.fillMaxWidth().testTag("cansend_input"),
        )
        OutlinedTextField(
          value = iface, onValueChange = { iface = it }, label = { Text("CAN interface") },
          singleLine = true, isError = errors.containsKey("canInterface"),
          supportingText = { errors["canInterface"]?.let { Text(it) } },
          modifier = Modifier.fillMaxWidth().testTag("interface_input"),
        )
        OutlinedTextField(
          value = su, onValueChange = { su = it }, label = { Text("su command") },
          singleLine = true, isError = errors.containsKey("suArgv"),
          supportingText = { errors["suArgv"]?.let { Text(it) } },
          modifier = Modifier.fillMaxWidth().testTag("su_input"),
        )
        Button(
          onClick = {
            onSave(
              settings.copy(
                mode = mode,
                privilegeMode = privilege,
                asleepPolicy = asleep,
                cansendPath = cansend.trim(),
                canInterface = iface.trim(),
                suArgv = su.trim(),
                enabledOps = BridgeSettings.buildEnabledOps(allowLock, allowBoot),
                autoStartOnBoot = autoStart,
              )
            )
          },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_bridge_button"),
        ) {
          Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Save settings")
        }
      }
    }

    item {
      SectionCard {
        Text("Environment probe", style = MaterialTheme.typography.titleMedium)
        Text(
          "Read-only. Checks the CAN interface, su and cansend. Sends no CAN frame.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(
          onClick = onRunProbe,
          enabled = !isProbing,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("run_probe_button"),
        ) {
          if (isProbing) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          else Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(if (isProbing) "Probing…" else "Run probe")
        }
        if (probe != null) {
          Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              ProbeLine("${settings.canInterface} exists", probe.vcanExists)
              ProbeLine("${settings.canInterface} is up", probe.vcanUp)
              ProbeLine("direct: cansend found", probe.directCansend)
              ProbeLine("su gives uid=0", probe.suWorks)
              ProbeLine("su: cansend found", probe.suCansend)
              ProbeLine("BLE advertising supported", probe.bleAdvertiseSupported)
              Text("Direct: ${probe.directUid ?: "no shell result"}", style = MaterialTheme.typography.labelSmall)
              probe.suArgv?.let { Text("su form: $it (${probe.suUid})", style = MaterialTheme.typography.labelSmall) }
              Text("Awake: ${ResultText.wakeLabel(probe.awake)}", style = MaterialTheme.typography.labelSmall)
              Text("Recommended path: ${probe.recommendedPath}", style = MaterialTheme.typography.labelMedium)
              probe.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
          }
        }
      }
    }

    item {
      SectionCard {
        Text("End-to-end test", style = MaterialTheme.typography.titleMedium)
        Text(
          "Signs an unlock command locally and runs it through the full pipeline. Needs a provisioned key.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = { confirmTest = true },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("send_test_unlock_button"),
        ) {
          Text("Send test unlock now")
        }
        OutlinedButton(
          onClick = { confirmLockTest = true },
          enabled = lockTestEnabled,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("send_test_lock_button"),
        ) {
          Text("Send test lock now")
        }
        if (!lockTestEnabled) {
          Text(
            "Lock test is off. Turn on Allow remote lock and save settings to enable it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

/** The lock test button follows the saved settings, never the unsaved Allow remote lock toggle. */
internal fun isLockTestEnabled(saved: BridgeSettings): Boolean = RemoteOp.LOCK in saved.enabledOps

@Composable
private fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

@Composable
private fun <T> RadioGroup(
  title: String,
  options: List<T>,
  selected: T,
  label: (T) -> String,
  tagPrefix: String,
  onSelect: (T) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    options.forEach { opt ->
      Row(
        modifier = Modifier.fillMaxWidth().clickable { onSelect(opt) }.testTag("${tagPrefix}_$opt"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = opt == selected, onClick = { onSelect(opt) })
        Text(label(opt), style = MaterialTheme.typography.bodyLarge)
      }
    }
  }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun ProbeLine(label: String, ok: Boolean) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Text(
      if (ok) "YES" else "NO",
      style = MaterialTheme.typography.labelSmall,
      color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
