package com.example.s1installer.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.s1installer.InstallerViewModel
import com.example.s1installer.model.InstallState
import com.example.s1installer.ui.AdbLogEntry
import com.example.s1installer.ui.AdbTerminalViewModel
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.TintedIconCircle
import com.example.s1installer.ui.theme.MoveOsThemePalette
import com.example.s1installer.ui.theme.monoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ShellPreset(val label: String, val command: String)

private val CONSOLE_PRESETS = listOf(
  ShellPreset("id -u", "id -u"),
  ShellPreset("scootermode", "getprop persist.ola.security.scootermode"),
  ShellPreset("meminfo", "cat /proc/meminfo | head -n 12"),
  ShellPreset("df -h /data", "df -h /data"),
  ShellPreset("which cansend", "which cansend"),
  ShellPreset("vcan0 flags", "cat /sys/class/net/vcan0/flags"),
  ShellPreset("packages", "pm list packages -3 -f"),
  ShellPreset("battery", "dumpsys battery"),
)

@Composable
fun ConsoleScreen(
  viewModel: InstallerViewModel,
  terminal: AdbTerminalViewModel,
  state: InstallState,
  onBack: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  val log by terminal.log.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var command by remember { mutableStateOf("") }
  var running by remember { mutableStateOf(false) }
  var sweeping by remember { mutableStateOf(false) }
  var sweepResult by remember { mutableStateOf<String?>(null) }
  val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

  val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
    if (uri == null) {
      Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
    } else {
      try {
        context.contentResolver.openOutputStream(uri)!!.use {
          it.write(formatTerminalLog(log).toByteArray(Charsets.UTF_8))
        }
        Toast.makeText(context, "Console log exported", Toast.LENGTH_SHORT).show()
      } catch (e: Exception) {
        Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
      }
    }
  }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SecondaryActionButton(
        label = "Back",
        onClick = onBack,
        icon = AppIcons.ChevronLeft,
      )
      Text(
        "Console",
        style = MaterialTheme.typography.titleMedium,
        color = palette.textPrimary,
      )
    }

    HairlineCard(cornerRadius = 22.dp) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          TintedIconCircle(
            icon = AppIcons.Terminal,
            tint = palette.accent,
            containerColor = palette.accentSoft,
            borderColor = palette.accentBorder,
            size = 40.dp,
            iconSize = 18.dp,
          )
          Text("Root Shell Console", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
        }
        StatusBadge(
          label = if (state is InstallState.Connected) state.ip else "Offline",
          tone = if (state is InstallState.Connected) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
        )
      }
      Spacer(Modifier.height(8.dp))
      Text(
        "Base64-wrapped gRPC ExecuteADBCommand (:50005). Scan bytes: ${viewModel.lastScanBytes}",
        style = monoStyle(11.5f),
        color = palette.textMuted,
      )
      sweepResult?.let {
        Spacer(Modifier.height(4.dp))
        Text("Last sweep: $it", style = monoStyle(11.5f), color = palette.textSecondary)
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryActionButton(
          label = if (sweeping) "Sweeping..." else "Discovery sweep",
          onClick = {
            sweeping = true
            scope.launch {
              val ip = withContext(Dispatchers.IO) { viewModel.findScooter() }
              sweepResult = ip ?: "No scooter found on /24"
              sweeping = false
            }
          },
          enabled = !sweeping && !viewModel.isBusy(),
          icon = AppIcons.Hotspot,
        )
        SecondaryActionButton(
          label = "Clear",
          onClick = terminal::clear,
          enabled = log.isNotEmpty(),
          icon = AppIcons.Trash,
        )
        SecondaryActionButton(
          label = "Export",
          onClick = {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            exporter.launch("ola-console-$stamp.txt")
          },
          enabled = log.isNotEmpty(),
          icon = AppIcons.FileText,
        )
      }
    }

    HairlineCard {
      Text("Quick Presets", style = MaterialTheme.typography.titleSmall, color = palette.textSecondary)
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CONSOLE_PRESETS.forEach { preset ->
          Box(
            modifier = Modifier
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(999.dp))
              .background(palette.bgElevated)
              .border(1.dp, palette.borderHairline, RoundedCornerShape(999.dp))
              .clickable(enabled = !running) {
                command = preset.command
                running = true
                scope.launch {
                  terminal.runCommand(preset.command)
                  running = false
                }
              }
              .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(preset.label, style = monoStyle(12f, FontWeight.Medium), color = palette.textPrimary)
          }
        }
      }
      Spacer(Modifier.height(12.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = command,
          onValueChange = { command = it },
          placeholder = { Text("Enter shell command", style = monoStyle(12.5f), color = palette.textMuted) },
          singleLine = true,
          textStyle = monoStyle(12.5f).copy(color = palette.textPrimary),
          shape = RoundedCornerShape(12.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.borderHairline,
            focusedContainerColor = palette.bgElevated,
            unfocusedContainerColor = palette.bgElevated,
            cursorColor = palette.accent,
          ),
          modifier = Modifier.weight(1f),
        )
        PrimaryActionButton(
          label = if (running) "..." else "Run",
          onClick = {
            val trimmed = command.trim()
            if (trimmed.isNotEmpty()) {
              running = true
              scope.launch {
                terminal.runCommand(trimmed)
                command = ""
                running = false
              }
            }
          },
          loading = running,
          enabled = command.isNotBlank() && !running,
        )
      }
    }

    HairlineCard(containerColor = palette.consoleBg) {
      if (log.isEmpty()) {
        Text(
          "No commands executed yet. Tap a preset chip or enter a shell command above.",
          style = monoStyle(12f),
          color = palette.textMuted,
          modifier = Modifier.padding(vertical = 12.dp),
        )
      } else {
        SelectionContainer {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            log.asReversed().forEachIndexed { idx, entry ->
              Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    "${fmt.format(Date(entry.timestampMs))}  $ ${entry.command}",
                    style = monoStyle(11.5f, FontWeight.SemiBold),
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                  )
                  Text(
                    if (entry.success) "OK" else "ERR",
                    style = monoStyle(10.5f, FontWeight.SemiBold),
                    color = if (entry.success) palette.connectedFg else palette.destructiveFg,
                  )
                }
                Text(
                  entry.resultText.ifBlank { "(empty output)" },
                  style = monoStyle(11.5f),
                  color = if (entry.success) palette.textSecondary else palette.destructiveFg,
                )
              }
              if (idx < log.lastIndex) HorizontalDivider(color = palette.dividerSubtle)
            }
          }
        }
      }
    }
  }
}

private fun formatTerminalLog(entries: List<AdbLogEntry>): String {
  val fullFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
  return entries.joinToString("\n") { e ->
    "${fullFmt.format(Date(e.timestampMs))}  ${if (e.success) "SUCCESS" else "FAILED"}  ${e.command}\n${e.resultText}\n"
  }
}
