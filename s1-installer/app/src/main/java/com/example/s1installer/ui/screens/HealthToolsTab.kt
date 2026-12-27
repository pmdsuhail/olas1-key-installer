package com.example.s1installer.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.PropertyGroup
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.HairlineProgressBar
import com.example.s1installer.ui.components.KeyValueRow
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SectionHeader
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.theme.AccentEmeraldBorder
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.AccentEmeraldSubtle
import com.example.s1installer.ui.theme.BgCanvas
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BgSurface
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.StatusCrimsonBorder
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle

private val SETTINGS_SHORTCUTS = listOf(
  "Wi-Fi" to "android.settings.WIFI_SETTINGS",
  "Bluetooth" to "android.settings.BLUETOOTH_SETTINGS",
  "Apps" to "android.settings.APPLICATION_SETTINGS",
  "Display" to "android.settings.DISPLAY_SETTINGS",
  "Sound" to "android.settings.SOUND_SETTINGS",
  "Date & Time" to "android.settings.DATE_SETTINGS",
  "Location" to "android.settings.LOCATION_SOURCE_SETTINGS",
  "Dev Options" to "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
  "Storage" to "android.settings.INTERNAL_STORAGE_SETTINGS",
)

private enum class ServiceFilter(val label: String) {
  ALL("All"), RUNNING("Running"), STOPPED("Stopped")
}

@Composable
fun HealthToolsTab(
  snapshot: DiagnosticSnapshot?,
  isConnected: Boolean,
  isTakingScreenshot: Boolean,
  screenshotBytes: ByteArray?,
  onTakeScreenshot: () -> Unit,
  onClearScreenshot: () -> Unit,
  onExportReport: () -> Unit,
  onOpenConsole: () -> Unit,
  onApplyServMode: () -> Unit,
  onRebootDashboard: () -> Unit,
  onOpenSetting: (String, String) -> Unit,
) {
  val context = LocalContext.current
  var showRebootConfirm by remember { mutableStateOf(false) }
  var advancedExpanded by remember { mutableStateOf(false) }
  var serviceFilter by remember { mutableStateOf(ServiceFilter.ALL) }
  var propGroup by remember { mutableStateOf(PropertyGroup.ALL) }
  var propSearch by remember { mutableStateOf("") }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Customer Actions
    HairlineCard {
      SectionHeader("Dashboard Actions")
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SecondaryActionButton(
          label = if (isTakingScreenshot) "Capturing..." else "Screenshot",
          onClick = onTakeScreenshot,
          enabled = isConnected && !isTakingScreenshot,
          icon = AppIcons.Camera,
          modifier = Modifier.weight(1f),
        )
        SecondaryActionButton(
          label = "Export Report",
          onClick = onExportReport,
          icon = AppIcons.FileText,
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SecondaryActionButton(
          label = "Open Console",
          onClick = onOpenConsole,
          icon = AppIcons.Terminal,
          modifier = Modifier.weight(1f),
        )
        SecondaryActionButton(
          label = "Apply serv Mode",
          onClick = onApplyServMode,
          enabled = isConnected,
          icon = AppIcons.Wrench,
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(8.dp))
      SecondaryActionButton(
        label = "Reboot Dashboard",
        onClick = { showRebootConfirm = true },
        enabled = isConnected,
        icon = AppIcons.Power,
        contentColor = StatusCrimson,
        borderColor = StatusCrimsonBorder,
        modifier = Modifier.fillMaxWidth(),
      )
      if (isTakingScreenshot) {
        Spacer(Modifier.height(8.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 8.dp)
      }
    }

    // 9 Android Settings Shortcuts
    HairlineCard {
      SectionHeader("Head-Unit Settings Shortcuts")
      Spacer(Modifier.height(10.dp))
      SETTINGS_SHORTCUTS.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
          row.forEach { (label, action) ->
            Box(
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(BgElevated)
                .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
                .clickable(enabled = isConnected) { onOpenSetting(label, action) }
                .padding(horizontal = 6.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isConnected) TextPrimary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    // Collapsible Advanced System & Developer Diagnostics
    HairlineCard {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clip(RoundedCornerShape(8.dp))
          .clickable { advancedExpanded = !advancedExpanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Advanced System & Developer Diagnostics", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
          Text("CAN/gRPC probe, MoveOS services & getprop inspector", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Icon(
          if (advancedExpanded) AppIcons.ChevronDown else AppIcons.ChevronRight,
          contentDescription = null,
          tint = TextSecondary,
          modifier = Modifier.size(18.dp),
        )
      }

      AnimatedVisibility(visible = advancedExpanded, enter = expandVertically(), exit = shrinkVertically()) {
        Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          HorizontalDivider(color = DividerSubtle)
          if (snapshot == null) {
            Text("Connect to the scooter and refresh Health to inspect head-unit internals.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
          } else {
            // CAN & Head Unit Probe
            Text("CAN & Head Unit Probe", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
            KeyValueRow("MoveOS (GetSwVersion)", snapshot.canGrpc.swVersion.ifBlank { snapshot.device.moveOsVersion.ifBlank { "Awaiting gRPC" } })
            KeyValueRow("Build ID", snapshot.device.buildId.ifBlank { "--" })
            KeyValueRow("Android / API", "${snapshot.device.androidVersion.ifBlank { "?" }} (API ${snapshot.device.apiLevel.ifBlank { "?" }})")
            KeyValueRow("RAM", snapshot.ram?.let { "${it.usedMb}/${it.totalMb} MB (cache ${it.cachedMb} MB)" } ?: "--")
            KeyValueRow("gRPC :50005", if (snapshot.canGrpc.grpc50005Reachable) "Reachable" else "Unreachable", valueColor = if (snapshot.canGrpc.grpc50005Reachable) AccentEmeraldBright else StatusCrimson)
            KeyValueRow("ADB :5555", if (snapshot.canGrpc.adb5555Reachable) "Reachable" else "Closed", valueColor = if (snapshot.canGrpc.adb5555Reachable) AccentEmeraldBright else TextMuted)
            KeyValueRow("vcan0", "${if (snapshot.canGrpc.vcan0Up) "UP" else "DOWN"} (${snapshot.canGrpc.vcan0Flags.ifBlank { "n/a" }})")
            KeyValueRow("cansend", snapshot.canGrpc.cansendPath.ifBlank { "Not found" })
            KeyValueRow("Scooter Mode", snapshot.canGrpc.scooterMode.ifBlank { snapshot.device.scooterMode.ifBlank { "--" } })
            KeyValueRow("Wi-Fi / CCM", "${snapshot.networkBt.wifiIp.ifBlank { "no IP" }} / ${snapshot.networkBt.ccmStatus.ifBlank { "--" }}")
            KeyValueRow("Bluetooth SoC", snapshot.networkBt.btSoc.ifBlank { "--" })
            KeyValueRow("Quectel Modem", snapshot.device.quectelModem.ifBlank { "--" })
            KeyValueRow("Kernel / Uptime", "${snapshot.device.kernel.ifBlank { "?" }} · ${snapshot.device.uptime.ifBlank { "?" }}")
            KeyValueRow("SELinux / Display", "${snapshot.device.selinux.ifBlank { "?" }} · ${snapshot.device.displayResolution.ifBlank { "?" }}")

            if (snapshot.storage.isNotEmpty()) {
              HorizontalDivider(color = DividerSubtle)
              Text("Storage Partitions", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
              snapshot.storage.forEach { p ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(p.mountPoint, style = monoStyle(12f, FontWeight.SemiBold), color = TextPrimary)
                    Text("${p.used} / ${p.size} (${p.usePercent}%)", style = monoStyle(11.5f), color = TextSecondary)
                  }
                  HairlineProgressBar(fraction = p.usePercent / 100f)
                }
              }
            }

            // Filterable MoveOS services
            HorizontalDivider(color = DividerSubtle)
            Text("MoveOS Services (${snapshot.services.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              ServiceFilter.entries.forEach { f ->
                FilterPill(label = f.label, selected = serviceFilter == f, onClick = { serviceFilter = f })
              }
            }
            val shownServices = snapshot.services.filter {
              when (serviceFilter) {
                ServiceFilter.ALL -> true
                ServiceFilter.RUNNING -> it.running
                ServiceFilter.STOPPED -> !it.running
              }
            }
            shownServices.forEach { svc ->
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(svc.name, style = monoStyle(11.5f), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(if (svc.pid.isNotBlank()) "PID ${svc.pid} · ${svc.category}" else svc.category, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                StatusBadge(
                  label = if (svc.running) "Running" else "Stopped",
                  tone = if (svc.running) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
                )
              }
            }

            // Searchable & grouped getprop list
            HorizontalDivider(color = DividerSubtle)
            Text("Properties Inspector (${snapshot.properties.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              PropertyGroup.entries.forEach { g ->
                FilterPill(label = g.label, selected = propGroup == g, onClick = { propGroup = g })
              }
            }
            OutlinedTextField(
              value = propSearch,
              onValueChange = { propSearch = it },
              placeholder = { Text("Filter key or value", color = TextMuted) },
              singleLine = true,
              textStyle = monoStyle(12f).copy(color = TextPrimary),
              shape = RoundedCornerShape(8.dp),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BorderHairline,
                unfocusedBorderColor = BorderHairline,
                focusedContainerColor = BgCanvas,
                unfocusedContainerColor = BgCanvas,
              ),
              modifier = Modifier.fillMaxWidth(),
            )
            val filteredProps = remember(snapshot.properties, propGroup, propSearch) {
              snapshot.properties.filter { entry ->
                val groupOk = propGroup == PropertyGroup.ALL || entry.group == propGroup
                val searchOk = propSearch.isBlank() || entry.key.contains(propSearch, true) || entry.value.contains(propSearch, true)
                groupOk && searchOk
              }.take(80)
            }
            filteredProps.forEach { entry ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(6.dp))
                  .clickable {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText(entry.key, "${entry.key}=${entry.value}"))
                    Toast.makeText(context, "Copied ${entry.key}", Toast.LENGTH_SHORT).show()
                  }
                  .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(entry.key, style = monoStyle(11f, FontWeight.Medium), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(entry.value.ifBlank { "(empty)" }, style = monoStyle(10.5f), color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(AppIcons.Copy, contentDescription = "Copy", tint = TextMuted, modifier = Modifier.size(14.dp))
              }
              HorizontalDivider(color = DividerSubtle)
            }
          }
        }
      }
    }
  }

  if (showRebootConfirm) {
    AlertDialog(
      containerColor = BgSurface,
      titleContentColor = TextPrimary,
      textContentColor = TextSecondary,
      onDismissRequest = { showRebootConfirm = false },
      title = { Text("Reboot dashboard?") },
      text = { Text("This restarts the scooter's Android head unit. Temporary RAM ADB bind-mounts will clear until reconnected.") },
      confirmButton = {
        TextButton(onClick = {
          showRebootConfirm = false
          onRebootDashboard()
        }) { Text("Reboot", color = StatusCrimson) }
      },
      dismissButton = { TextButton(onClick = { showRebootConfirm = false }) { Text("Cancel", color = TextSecondary) } },
    )
  }

  screenshotBytes?.let { bytes ->
    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
    Dialog(
      onDismissRequest = onClearScreenshot,
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        shape = RoundedCornerShape(12.dp),
        color = BgSurface,
        border = BorderStroke(1.dp, BorderHairline),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Dashboard Screenshot", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            TextButton(onClick = onClearScreenshot) { Text("Close", color = TextSecondary) }
          }
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Scooter dashboard screenshot",
              contentScale = ContentScale.FillWidth,
              modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, BorderHairline, RoundedCornerShape(8.dp)),
            )
          } else {
            Text("Unable to decode PNG data.", style = MaterialTheme.typography.bodySmall, color = StatusCrimson)
          }
        }
      }
    }
  }
}

@Composable
private fun FilterPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) AccentEmeraldSubtle else BgCanvas)
      .border(1.dp, if (selected) AccentEmeraldBorder else BorderHairline, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) AccentEmeraldBright else TextSecondary,
      maxLines = 1,
    )
  }
}
