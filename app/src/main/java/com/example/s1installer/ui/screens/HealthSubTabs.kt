package com.example.s1installer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CanProbeResult
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.SafetyCheckItem
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.KeyValueRow
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SectionHeader
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.ThermalBarRow
import com.example.s1installer.ui.theme.MoveOsThemePalette
import com.example.s1installer.ui.theme.monoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HealthOverviewTab(
  snapshot: DiagnosticSnapshot?,
  safetyChecks: List<SafetyCheckItem>,
  isConnected: Boolean,
  onCopyReport: () -> Unit,
  onShareReport: () -> Unit,
) {
  val palette = MoveOsThemePalette
  val battery = snapshot?.battery
  val levelPct = battery?.levelPct

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // 1. Clean shareable Health Report summary card with Copy & Share buttons
    HealthReportSummaryCard(
      snapshot = snapshot,
      safetyChecks = safetyChecks,
      isConnected = isConnected,
      onCopyReport = onCopyReport,
      onShareReport = onShareReport,
    )

    // 2. Clean percentage-only Battery Charge readout
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Battery Charge", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
          Text(
            battery?.status?.ifBlank { "Waiting for scooter" } ?: "Connect scooter to read battery",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
          )
        }
        val pctColor = when {
          levelPct == null -> palette.textMuted
          levelPct <= 15 -> palette.destructiveFg
          levelPct <= 30 -> palette.awaitingFg
          else -> palette.textPrimary
        }
        Text(
          levelPct?.let { "$it%" } ?: "--",
          style = monoStyle(36f, FontWeight.SemiBold, lineHeightSp = 40f),
          color = pctColor,
        )
      }
      if (battery?.voltageMv != null || battery?.tempC != null) {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricCell(
            "Voltage",
            battery.voltageMv?.let { "${"%.2f".format(Locale.US, it / 1000f)} V" } ?: "--",
            if (battery.voltageMv != null) "Live reading" else "Not available",
            Modifier.weight(1f),
          )
          MetricCell(
            "Battery Temp",
            battery.tempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "--",
            if (battery.tempC != null) "Live reading" else "Not available",
            Modifier.weight(1f),
          )
        }
      }
    }

    // 3. Live CAN Check card (strictly honest)
    LiveCanProbeCard(probe = snapshot?.canProbe, isConnected = isConnected)

    // 4. Real Temperature Sensors (only show actual reported sensors)
    HairlineCard {
      SectionHeader("Temperatures")
      Spacer(Modifier.height(8.dp))
      val thermals = snapshot?.thermals.orEmpty()
      if (thermals.isEmpty() && battery?.tempC == null) {
        Text(
          "No temperature readings yet. Connect your scooter and tap Refresh.",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textMuted,
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          battery?.tempC?.let {
            ThermalBarRow("Battery Pack", it, normalMax = 40f, warmMax = 50f, maxScale = 70f)
          }
          thermals.take(6).forEach { zone ->
            ThermalBarRow(
              label = zone.type.ifBlank { zone.name }.replace("_", " ").replaceFirstChar { it.uppercase() },
              tempC = zone.tempC,
              normalMax = 60f,
              warmMax = 78f,
              maxScale = 100f,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HealthReportSummaryCard(
  snapshot: DiagnosticSnapshot?,
  safetyChecks: List<SafetyCheckItem>,
  isConnected: Boolean,
  onCopyReport: () -> Unit,
  onShareReport: () -> Unit,
) {
  val palette = MoveOsThemePalette
  val score = remember(snapshot, safetyChecks) { snapshot?.computeHealthScore(safetyChecks) }
  val passCount = remember(safetyChecks) { safetyChecks.count { it.status == CheckStatus.PASS } }
  val timeLabel = remember(snapshot?.timestampMs) {
    snapshot?.timestampMs?.let { SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(it)) }
  }
  val mainStorage = snapshot?.storage?.firstOrNull { it.mountPoint == "/data" } ?: snapshot?.storage?.firstOrNull()

  HairlineCard(cornerRadius = 20.dp) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          "Scooter Health Report",
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          timeLabel?.let { "Updated $it" } ?: if (isConnected) "Tap Refresh to generate report" else "Offline summary",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.size(8.dp))
      StatusBadge(
        label = score?.label?.display ?: "Offline",
        tone = when (score?.label) {
          HealthLabel.EXCELLENT, HealthLabel.GOOD -> BadgeTone.HEALTHY
          HealthLabel.CHECK_SOON -> BadgeTone.WARM
          HealthLabel.ATTENTION -> BadgeTone.HOT
          else -> BadgeTone.NEUTRAL
        },
      )
    }

    Spacer(Modifier.height(10.dp))
    HorizontalDivider(color = palette.dividerSubtle)
    Spacer(Modifier.height(6.dp))

    if (snapshot == null) {
      Text(
        "Connect your scooter to fill this card with real battery, temperature, memory, and live CAN readings ready to copy or share.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
      )
    } else {
      KeyValueRow("Scooter", snapshot.device.model.ifBlank { "Ola S1" }, isMono = false)
      HorizontalDivider(color = palette.dividerSubtle)
      KeyValueRow(
        "Software",
        snapshot.canGrpc.swVersion.ifBlank { snapshot.device.moveOsVersion.ifBlank { "Not reported" } },
      )
      HorizontalDivider(color = palette.dividerSubtle)
      KeyValueRow(
        "Battery",
        buildList {
          snapshot.battery.levelPct?.let { add("$it%") }
          snapshot.battery.health.ifBlank { null }?.let { add(it) }
          snapshot.battery.tempC?.let { add("${"%.1f".format(Locale.US, it)}°C") }
        }.joinToString(" · ").ifBlank { "Not reported" },
      )
      HorizontalDivider(color = palette.dividerSubtle)
      KeyValueRow(
        "Live CAN Check",
        if (snapshot.canProbe.active) "Active (${snapshot.canProbe.frameCount} frames)" else "No live frames",
        valueColor = if (snapshot.canProbe.active) palette.connectedFg else palette.textSecondary,
        isMono = false,
      )
      HorizontalDivider(color = palette.dividerSubtle)
      KeyValueRow(
        "Memory / Storage",
        buildList {
          snapshot.ram?.let { add("${it.freeMb} MB RAM free") }
          mainStorage?.let { add("${it.available} free") }
        }.joinToString(" · ").ifBlank { "Not reported" },
      )
      HorizontalDivider(color = palette.dividerSubtle)
      KeyValueRow(
        "Checks Passing",
        "$passCount of ${safetyChecks.size}",
        valueColor = if (passCount == safetyChecks.size && safetyChecks.isNotEmpty()) palette.connectedFg else palette.textPrimary,
      )
      Spacer(Modifier.height(8.dp))
      Text(
        "Not available from scooter yet: cell-by-cell voltages, charge cycles, pack health %, motor temp, brakes, side stand, and lights.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textMuted,
      )
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      SecondaryActionButton(
        label = "Copy",
        onClick = onCopyReport,
        icon = AppIcons.Copy,
        modifier = Modifier
          .weight(1f)
          .testTag("copy_health_report_button"),
      )
      SecondaryActionButton(
        label = "Share",
        onClick = onShareReport,
        icon = AppIcons.Share,
        modifier = Modifier
          .weight(1f)
          .testTag("share_health_report_button"),
      )
    }
  }
}

@Composable
private fun LiveCanProbeCard(
  probe: CanProbeResult?,
  isConnected: Boolean,
) {
  val palette = MoveOsThemePalette
  HairlineCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        "Live CAN Check",
        style = MaterialTheme.typography.titleMedium,
        color = palette.textPrimary,
        modifier = Modifier.weight(1f),
      )
      StatusBadge(
        label = when {
          probe == null || (!isConnected && !probe.active) -> "Offline"
          probe.active -> "Active"
          else -> "No frames"
        },
        tone = when {
          probe?.active == true -> BadgeTone.HEALTHY
          isConnected -> BadgeTone.WARM
          else -> BadgeTone.NEUTRAL
        },
      )
    }
    Spacer(Modifier.height(8.dp))
    if (probe == null || (!isConnected && !probe.active)) {
      Text(
        "Connect your scooter to check whether live battery data is flowing.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textMuted,
      )
    } else {
      Text(
        probe.statusMessage.ifBlank { "No live frames received during this check." },
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
      )
      if (probe.active) {
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          MetricCell("Frames Seen", "${probe.frameCount}", probe.source.ifBlank { "Live check" }, Modifier.weight(1f))
          MetricCell(
            "Battery IDs",
            if (probe.seenBatteryIds.isNotEmpty()) "${probe.seenBatteryIds.size}" else "0",
            if (probe.seenBatteryIds.isNotEmpty()) probe.seenBatteryIds.take(3).joinToString(", ") else "None matched",
            Modifier.weight(1f),
          )
        }
        Spacer(Modifier.height(8.dp))
        Text(
          "Live frames are detected, but exact cell-by-cell battery health decoding is not included yet so no guessed numbers are shown.",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textMuted,
        )
      }
    }
  }
}

@Composable
fun BatteryChargeTab(snapshot: DiagnosticSnapshot?) {
  val palette = MoveOsThemePalette
  val battery = snapshot?.battery
  val liveSoc = battery?.levelPct
  var useHypercharger by remember { mutableStateOf(false) }
  var targetPct by remember { mutableIntStateOf(80) }
  var manualSoc by remember(liveSoc) { mutableFloatStateOf((liveSoc ?: 35).toFloat()) }

  val packKwh = snapshot?.health?.usableCapacityKwh ?: 4.0f
  val chargerKw = if (useHypercharger) 3.2f else 0.75f
  val tariffInrPerKwh = 8.0f
  val deltaPct = (targetPct - manualSoc.roundToInt()).coerceAtLeast(0)
  val rawKwh = packKwh * (deltaPct / 100f)
  val kwhWithLoss = rawKwh * 1.08f
  val minutesNeeded = ((kwhWithLoss / chargerKw) * 60f).roundToInt()
  val hrs = minutesNeeded / 60
  val mins = minutesNeeded % 60
  val estCostInr = kwhWithLoss * tariffInrPerKwh

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Real Battery Details card (no empty fake SoH/Cycle/Cell widgets)
    HairlineCard {
      SectionHeader("Real Battery Readings")
      Spacer(Modifier.height(6.dp))
      if (battery == null || (battery.levelPct == null && battery.voltageMv == null && battery.health.isBlank())) {
        Text(
          "Connect your scooter to see real battery charge, voltage, temperature, and charging status.",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textMuted,
        )
      } else {
        KeyValueRow("Charge", battery.levelPct?.let { "$it%" } ?: "Not reported")
        HorizontalDivider(color = palette.dividerSubtle)
        KeyValueRow("Health Status", battery.health.ifBlank { "Not reported" }, isMono = false)
        HorizontalDivider(color = palette.dividerSubtle)
        KeyValueRow("Voltage", battery.voltageMv?.let { "${"%.2f".format(Locale.US, it / 1000f)} V" } ?: "Not reported")
        HorizontalDivider(color = palette.dividerSubtle)
        KeyValueRow("Temperature", battery.tempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "Not reported")
        HorizontalDivider(color = palette.dividerSubtle)
        KeyValueRow("Charging State", battery.status.ifBlank { "Not reported" }, isMono = false)
        if (battery.plugged.isNotBlank()) {
          HorizontalDivider(color = palette.dividerSubtle)
          KeyValueRow("Power Source", battery.plugged, isMono = false)
        }
      }
      Spacer(Modifier.height(10.dp))
      Text(
        "Detailed cell-by-cell voltages, charge cycle count, and 6-month wear history are not currently provided by the scooter or decoded yet.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textMuted,
      )
    }

    // Live CAN battery stream probe
    LiveCanProbeCard(probe = snapshot?.canProbe, isConnected = snapshot != null)

    // Handy offline/live Charging Time Calculator
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Charging Estimator", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary, modifier = Modifier.weight(1f))
        StatusBadge(
          label = if (liveSoc != null) "Live %" else "Calculator",
          tone = if (liveSoc != null) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SelectorChip(
          label = "Home Charger",
          selected = !useHypercharger,
          onClick = { useHypercharger = false },
          modifier = Modifier.weight(1f),
        )
        SelectorChip(
          label = "Fast Charger",
          selected = useHypercharger,
          onClick = { useHypercharger = true },
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(80, 90, 100).forEach { pct ->
          SelectorChip(
            label = "To $pct%",
            selected = targetPct == pct,
            onClick = { targetPct = pct },
            modifier = Modifier.weight(1f),
          )
        }
      }
      Spacer(Modifier.height(10.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Current Charge", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        Text("${manualSoc.roundToInt()}% → $targetPct%", style = monoStyle(12.5f, FontWeight.SemiBold), color = palette.textPrimary)
      }
      Slider(
        value = manualSoc,
        onValueChange = { manualSoc = it },
        valueRange = 0f..100f,
        colors = SliderDefaults.colors(
          thumbColor = palette.accent,
          activeTrackColor = palette.accent,
          inactiveTrackColor = palette.bgElevated,
        ),
      )
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 330.dp
        if (narrow) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              MetricCell("Est. Time", if (deltaPct == 0) "Full" else "${hrs}h ${mins}m", "$chargerKw kW", Modifier.weight(1f))
              MetricCell("Energy", "${"%.2f".format(Locale.US, kwhWithLoss)} kWh", "Approx.", Modifier.weight(1f))
            }
            MetricCell("Est. Cost", "₹${"%.0f".format(Locale.US, estCostInr)}", "At ₹8 per unit", Modifier.fillMaxWidth())
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            MetricCell("Est. Time", if (deltaPct == 0) "Full" else "${hrs}h ${mins}m", "$chargerKw kW", Modifier.weight(1f))
            MetricCell("Energy", "${"%.2f".format(Locale.US, kwhWithLoss)} kWh", "Approx.", Modifier.weight(1f))
            MetricCell("Est. Cost", "₹${"%.0f".format(Locale.US, estCostInr)}", "At ₹8/unit", Modifier.weight(1f))
          }
        }
      }
    }
  }
}

@Composable
fun ChecksServiceTab(
  snapshot: DiagnosticSnapshot?,
  checks: List<SafetyCheckItem>,
  isRunningSelfCheck: Boolean,
) {
  val palette = MoveOsThemePalette
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Scooter Checks", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary, modifier = Modifier.weight(1f))
        val passCount = checks.count { it.status == CheckStatus.PASS }
        StatusBadge(
          label = if (isRunningSelfCheck) "Checking" else "$passCount/${checks.size} Good",
          tone = if (passCount >= 4 && !isRunningSelfCheck) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
        )
      }
      Spacer(Modifier.height(10.dp))
      checks.forEachIndexed { idx, item ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (item.status == CheckStatus.RUNNING) {
            SkeletonBlock(modifier = Modifier.size(20.dp), height = 20.dp, cornerRadius = 10.dp)
          } else {
            val (icon, tint) = when (item.status) {
              CheckStatus.PASS -> AppIcons.CheckCircle to palette.connectedFg
              CheckStatus.ATTENTION -> AppIcons.AlertTriangle to palette.awaitingFg
              CheckStatus.ALERT -> AppIcons.XCircle to palette.destructiveFg
              else -> AppIcons.Clock to palette.textMuted
            }
            val statusLabel = when (item.status) {
              CheckStatus.PASS -> "Pass"
              CheckStatus.ATTENTION -> "Needs attention"
              CheckStatus.ALERT -> "Alert"
              else -> "Pending"
            }
            Icon(icon, contentDescription = statusLabel, tint = tint, modifier = Modifier.size(18.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(item.systemName, style = MaterialTheme.typography.labelLarge, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.status == CheckStatus.RUNNING) {
              Spacer(Modifier.height(4.dp))
              SkeletonBlock(modifier = Modifier.fillMaxWidth(0.75f), height = 10.dp)
            } else {
              Text(item.detail, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
          Text(item.sourceLabel, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
        }
        if (idx < checks.lastIndex) HorizontalDivider(color = palette.dividerSubtle)
      }
    }

    HairlineCard {
      SectionHeader("Not Available Yet")
      Spacer(Modifier.height(6.dp))
      Text(
        "This scooter does not currently share the following readings over the connection, so they are left out instead of showing empty placeholders:",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textSecondary,
      )
      Spacer(Modifier.height(8.dp))
      Text(
        "• Individual battery cell voltages & balance\n" +
          "• Charge cycle count & pack health %\n" +
          "• Motor & charger temperatures\n" +
          "• Brake pad wear, side stand & lights\n" +
          "• Ride history, odometer & range estimate",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textMuted,
      )
      if (snapshot != null && snapshot.device.uptime.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = palette.dividerSubtle)
        Spacer(Modifier.height(6.dp))
        KeyValueRow("Dashboard Uptime", snapshot.device.uptime)
      }
    }
  }
}

@Composable
private fun SelectorChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  Box(
    modifier = modifier
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(if (selected) palette.accentSoft else palette.bgElevated)
      .border(1.dp, if (selected) palette.accentBorder else palette.borderHairline, RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      label,
      style = MaterialTheme.typography.labelMedium,
      color = if (selected) palette.accent else palette.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
