package com.example.s1installer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.RideMode
import com.example.s1installer.model.SafetyCheckItem
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.CellBalance14SChart
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.HairlineProgressBar
import com.example.s1installer.ui.components.KeyValueRow
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.SectionHeader
import com.example.s1installer.ui.components.SegmentedBatteryBar
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.SohTrendChart
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.ThermalBarRow
import com.example.s1installer.ui.theme.AccentEmerald
import com.example.s1installer.ui.theme.AccentEmeraldBorder
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.AccentEmeraldSubtle
import com.example.s1installer.ui.theme.BgCanvas
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.StatusAmber
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HealthOverviewTab(
  snapshot: DiagnosticSnapshot?,
  selectedMode: RideMode,
  onSelectMode: (RideMode) -> Unit,
) {
  val battery = snapshot?.battery
  val health = snapshot?.health
  val levelPct = battery?.levelPct

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Segmented 20-bar battery gauge + Ride Mode selector
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text("Battery Charge", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
          Text(
            battery?.status?.ifBlank { "Awaiting HAL" } ?: "Offline",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
        Text(
          levelPct?.let { "$it%" } ?: "--",
          style = monoStyle(22f, FontWeight.SemiBold),
          color = TextPrimary,
        )
      }
      Spacer(Modifier.height(10.dp))
      SegmentedBatteryBar(levelPct = levelPct)
      Spacer(Modifier.height(14.dp))
      Text("Ride Mode Estimator", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
      Spacer(Modifier.height(8.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RideMode.entries.forEach { mode ->
          val active = mode == selectedMode
          Box(
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(if (active) AccentEmeraldSubtle else BgElevated)
              .border(1.dp, if (active) AccentEmeraldBorder else BorderHairline, RoundedCornerShape(8.dp))
              .clickable { onSelectMode(mode) }
              .padding(horizontal = 4.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                mode.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) AccentEmeraldBright else TextPrimary,
                maxLines = 1,
              )
              val est = health?.estimatedRangeKm(mode)
              Text(
                est?.let { "$it km" } ?: mode.maxSpeedLabel,
                style = monoStyle(10f),
                color = if (active) AccentEmeraldBright.copy(alpha = 0.85f) else TextMuted,
                maxLines = 1,
              )
            }
          }
        }
      }
      if (health?.baseRangeNormalKm == null) {
        Spacer(Modifier.height(8.dp))
        Text(
          "Estimated range shows Awaiting VHAL until BMS remaining-range telemetry is bridged.",
          style = MaterialTheme.typography.bodySmall,
          color = TextMuted,
        )
      }
    }

    // Key battery facts
    HairlineCard {
      SectionHeader("Key Battery Facts")
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("State of Health", health?.sohPercent?.let { "${"%.1f".format(Locale.US, it)}%" } ?: "--", if (health?.sohPercent != null) "BMS reported" else "Awaiting BMS/CAN", Modifier.weight(1f))
        MetricCell("Charge Cycles", health?.cycleCount?.let { "$it" } ?: "--", if (health?.cycleCount != null) "of ${health.ratedCycles}" else "Awaiting BMS/CAN", Modifier.weight(1f))
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Usable Capacity", health?.usableCapacityKwh?.let { "${"%.2f".format(Locale.US, it)} kWh" } ?: "--", if (health?.usableCapacityKwh != null) "Measured" else "Awaiting BMS/CAN", Modifier.weight(1f))
        MetricCell("Cell Balance", health?.cellDeltaMv?.let { "$it mV" } ?: "--", if (health?.cellDeltaMv != null) "Δ max-min" else "Awaiting BMS/CAN", Modifier.weight(1f))
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell(
          "Pack Voltage",
          battery?.voltageMv?.let { "${"%.2f".format(Locale.US, it / 1000f)} V" } ?: "--",
          if (battery?.voltageMv != null) "HAL (${battery.voltageMv} mV)" else "Awaiting HAL",
          Modifier.weight(1f),
        )
        MetricCell(
          "Battery Temp",
          (health?.batteryTempC ?: battery?.tempC)?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "--",
          if (battery?.tempC != null) "HAL thermal" else "Awaiting BMS/HAL",
          Modifier.weight(1f),
        )
      }
    }

    // Temperatures + Power stats
    HairlineCard {
      SectionHeader("Thermal Overview")
      Spacer(Modifier.height(10.dp))
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThermalBarRow("Electric Motor", health?.motorTempC, normalMax = 65f, warmMax = 90f, maxScale = 120f)
        ThermalBarRow("Controller (MCU)", health?.mcuTempC, normalMax = 60f, warmMax = 80f, maxScale = 100f)
        ThermalBarRow("Battery Pack", health?.batteryTempC ?: battery?.tempC, normalMax = 40f, warmMax = 50f, maxScale = 70f, awaitingLabel = "Awaiting BMS/HAL")
        ThermalBarRow("Onboard Charger (OBC)", health?.obcTempC, normalMax = 55f, warmMax = 75f, maxScale = 95f)
        ThermalBarRow("Ambient Air", health?.ambientTempC, normalMax = 38f, warmMax = 45f, maxScale = 60f, awaitingLabel = "Awaiting VHAL")
      }
      Spacer(Modifier.height(12.dp))
      HorizontalDivider(color = DividerSubtle)
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Peak Power", health?.peakPowerKw?.let { "${"%.1f".format(Locale.US, it)} kW" } ?: "--", "Awaiting VHAL", Modifier.weight(1f))
        MetricCell("Torque", health?.torqueNm?.let { "$it Nm" } ?: "--", "Awaiting VHAL", Modifier.weight(1f))
        MetricCell("Regen Avg", health?.regenAvgPct?.let { "${"%.0f".format(Locale.US, it)}%" } ?: "--", "Awaiting VHAL", Modifier.weight(1f))
      }
    }

    // Tires & Brakes
    HairlineCard {
      SectionHeader("Tires & Brakes")
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell(
          "Front Tire",
          health?.frontPsi?.let { "${"%.1f".format(Locale.US, it)} PSI" } ?: "--",
          if (health?.frontPsi != null) "Target 29–33 PSI" else "Awaiting TPMS",
          Modifier.weight(1f),
        )
        MetricCell(
          "Rear Tire",
          health?.rearPsi?.let { "${"%.1f".format(Locale.US, it)} PSI" } ?: "--",
          if (health?.rearPsi != null) "Target 32–36 PSI" else "Awaiting TPMS",
          Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(10.dp))
      KeyValueRow("Front / Rear Tread", if (health?.frontTreadPct != null && health.rearTreadPct != null) "${health.frontTreadPct}% / ${health.rearTreadPct}%" else "Awaiting inspection", valueColor = TextSecondary)
      Spacer(Modifier.height(6.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Brake Pads Estimate", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text(health?.brakePadPct?.let { "$it% left" } ?: "Awaiting VHAL", style = monoStyle(12f), color = TextMuted)
      }
      Spacer(Modifier.height(4.dp))
      HairlineProgressBar(fraction = health?.brakePadPct?.let { it / 100f })
    }

    // Ownership & Savings
    HairlineCard {
      SectionHeader("Ownership & Savings")
      Spacer(Modifier.height(6.dp))
      KeyValueRow("Est. Fuel Saved vs Petrol", health?.fuelSavedInr?.let { "INR $it" } ?: "Awaiting VHAL", valueColor = if (health?.fuelSavedInr != null) AccentEmeraldBright else TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("CO2 Avoided", health?.co2AvoidedKg?.let { "${"%.1f".format(Locale.US, it)} kg" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Regen Energy Recovered", health?.regenRecoveredKwh?.let { "${"%.1f".format(Locale.US, it)} kWh" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Avg Efficiency", health?.avgEfficiencyWhKm?.let { "${"%.0f".format(Locale.US, it)} Wh/km" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Next Service", health?.nextServiceKm?.let { "$it km" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Warranty Status", health?.warrantyStatus ?: "Verify in Ola app", valueColor = TextMuted, isMono = false)
    }
  }
}

@Composable
fun BatteryChargeTab(snapshot: DiagnosticSnapshot?) {
  val liveSoc = snapshot?.battery?.levelPct
  var useHypercharger by remember { mutableStateOf(false) }
  var targetPct by remember { mutableIntStateOf(80) }
  var manualSoc by remember(liveSoc) { mutableFloatStateOf((liveSoc ?: 35).toFloat()) }
  var selectedCell by remember { mutableStateOf<Int?>(null) }

  val packKwh = snapshot?.health?.usableCapacityKwh ?: 4.0f
  val chargerKw = if (useHypercharger) 3.2f else 0.75f
  val tariffInrPerKwh = 8.0f
  val deltaPct = (targetPct - manualSoc.roundToInt()).coerceAtLeast(0)
  val rawKwh = packKwh * (deltaPct / 100f)
  val kwhWithLoss = rawKwh * 1.08f // ~8% AC/DC conversion loss
  val minutesNeeded = ((kwhWithLoss / chargerKw) * 60f).roundToInt()
  val hrs = minutesNeeded / 60
  val mins = minutesNeeded % 60
  val estCostInr = kwhWithLoss * tariffInrPerKwh

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // Interactive Charging Time & Cost Estimator
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Charge Time & Cost Estimator", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        StatusBadge(
          label = if (liveSoc != null) "Live SoC" else "Manual SoC",
          tone = if (liveSoc != null) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        SelectorChip(
          label = "Home 750W AC",
          selected = !useHypercharger,
          onClick = { useHypercharger = false },
          modifier = Modifier.weight(1f),
        )
        SelectorChip(
          label = "Hyper 3.2kW DC",
          selected = useHypercharger,
          onClick = { useHypercharger = true },
          modifier = Modifier.weight(1f),
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(80, 90, 100).forEach { pct ->
          SelectorChip(
            label = "Target $pct%",
            selected = targetPct == pct,
            onClick = { targetPct = pct },
            modifier = Modifier.weight(1f),
          )
        }
      }
      Spacer(Modifier.height(10.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Current Charge", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text("${manualSoc.roundToInt()}% -> $targetPct%", style = monoStyle(12.5f, FontWeight.SemiBold), color = TextPrimary)
      }
      Slider(
        value = manualSoc,
        onValueChange = { manualSoc = it },
        valueRange = 0f..100f,
        colors = SliderDefaults.colors(
          thumbColor = AccentEmeraldBright,
          activeTrackColor = AccentEmerald,
          inactiveTrackColor = BgElevated,
        ),
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Est. Time", if (deltaPct == 0) "Charged" else "${hrs}h ${mins}m", "${chargerKw} kW rate", Modifier.weight(1f))
        MetricCell("Energy Added", "${"%.2f".format(Locale.US, kwhWithLoss)} kWh", "Incl. ~8% loss", Modifier.weight(1f))
        MetricCell("Est. Cost", "INR ${"%.0f".format(Locale.US, estCostInr)}", "@ INR 8/kWh", Modifier.weight(1f))
      }
    }

    // Last charge session
    HairlineCard {
      SectionHeader("Last Charge Session")
      Spacer(Modifier.height(6.dp))
      val last = snapshot?.health?.lastChargeSession
      if (last == null) {
        Text("Awaiting BMS/CAN · Session history is not exposed by stock head-unit ADB.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
      } else {
        KeyValueRow("Range", "${last.startPct}% -> ${last.endPct}%")
        KeyValueRow("Energy Added", "${"%.2f".format(Locale.US, last.energyAddedKwh)} kWh")
        KeyValueRow("Duration", "${last.durationMin} min")
        KeyValueRow("Charger", last.chargerLabel, isMono = false)
      }
    }

    // 6-Month Battery Health Trend
    HairlineCard {
      SectionHeader("6-Month Battery Health Trend")
      Spacer(Modifier.height(8.dp))
      SohTrendChart(history = snapshot?.health?.sohHistory.orEmpty())
    }

    // 14-Cell Group Balance Visualizer (14S)
    HairlineCard {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("14-Cell Group Balance (14S)", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Text(
          snapshot?.health?.cellDeltaMv?.let { "Δ $it mV" } ?: "Δ -- mV",
          style = monoStyle(12f, FontWeight.SemiBold),
          color = TextMuted,
        )
      }
      Spacer(Modifier.height(10.dp))
      CellBalance14SChart(
        cells = snapshot?.health?.cellVoltagesMv.orEmpty(),
        selectedCell = selectedCell,
        onSelectCell = { selectedCell = it },
      )
    }
  }
}

@Composable
fun MotorDriveTab(snapshot: DiagnosticSnapshot?) {
  val health = snapshot?.health
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    HairlineCard {
      SectionHeader("6-Sensor Thermal Monitoring")
      Spacer(Modifier.height(10.dp))
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ThermalBarRow("Electric Motor", health?.motorTempC, normalMax = 65f, warmMax = 90f, maxScale = 120f)
        ThermalBarRow("MCU / Inverter", health?.mcuTempC, normalMax = 60f, warmMax = 80f, maxScale = 100f)
        ThermalBarRow("Battery Pack", health?.batteryTempC ?: snapshot?.battery?.tempC, normalMax = 40f, warmMax = 50f, maxScale = 70f, awaitingLabel = "Awaiting BMS/HAL")
        ThermalBarRow("Onboard Charger (OBC)", health?.obcTempC, normalMax = 55f, warmMax = 75f, maxScale = 95f)
        ThermalBarRow("Dashboard CPU / SoC", health?.cpuTempC, normalMax = 60f, warmMax = 78f, maxScale = 100f, awaitingLabel = "No thermal zone")
        ThermalBarRow("Cellular Modem", health?.modemTempC, normalMax = 55f, warmMax = 72f, maxScale = 95f, awaitingLabel = "No thermal zone")
      }
    }

    HairlineCard {
      SectionHeader("Ride Mode Usage Mix")
      Spacer(Modifier.height(8.dp))
      val mix = health?.rideModeMix
      if (mix == null) {
        HairlineProgressBar(fraction = null, height = 10.dp)
        Spacer(Modifier.height(8.dp))
        Text("Awaiting VHAL · Mode distribution requires vehicle trip telemetry.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
      } else {
        Row(modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
          Box(Modifier.weight(mix.ecoPct.coerceAtLeast(1f)).height(10.dp).background(AccentEmeraldBright))
          Box(Modifier.weight(mix.normalPct.coerceAtLeast(1f)).height(10.dp).background(AccentEmerald))
          Box(Modifier.weight(mix.sportPct.coerceAtLeast(1f)).height(10.dp).background(StatusAmber))
          Box(Modifier.weight(mix.hyperPct.coerceAtLeast(1f)).height(10.dp).background(StatusCrimson))
        }
      }
    }

    HairlineCard {
      SectionHeader("Drivetrain & Trip Stats")
      Spacer(Modifier.height(6.dp))
      KeyValueRow("Odometer", health?.odometerKm?.let { "$it km" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Trip A", health?.tripAKm?.let { "${"%.1f".format(Locale.US, it)} km" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Avg Efficiency", health?.avgEfficiencyWhKm?.let { "${"%.0f".format(Locale.US, it)} Wh/km" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Regen Energy Recovered", health?.regenRecoveredKwh?.let { "${"%.1f".format(Locale.US, it)} kWh" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Top Speed Recorded", health?.topSpeedKmh?.let { "$it km/h" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Drivetrain Condition", if (health?.motorTempC != null) "Active monitoring" else "Awaiting BMS/CAN", valueColor = TextSecondary, isMono = false)
    }
  }
}

@Composable
fun ChecksServiceTab(
  snapshot: DiagnosticSnapshot?,
  checks: List<SafetyCheckItem>,
  isRunningSelfCheck: Boolean,
) {
  val health = snapshot?.health
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("10-System Safety Self-Check", style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        val passCount = checks.count { it.status == CheckStatus.PASS }
        StatusBadge(
          label = if (isRunningSelfCheck) "Scanning" else "$passCount/${checks.size} Pass",
          tone = if (passCount >= 3 && !isRunningSelfCheck) BadgeTone.HEALTHY else BadgeTone.NEUTRAL,
        )
      }
      Spacer(Modifier.height(10.dp))
      checks.forEachIndexed { idx, item ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (item.status == CheckStatus.RUNNING) {
            SkeletonBlock(modifier = Modifier.size(20.dp), height = 20.dp, cornerRadius = 10.dp)
          } else {
            val (icon, tint) = when (item.status) {
              CheckStatus.PASS -> AppIcons.CheckCircle to AccentEmeraldBright
              CheckStatus.ATTENTION -> AppIcons.AlertTriangle to StatusAmber
              CheckStatus.ALERT -> AppIcons.XCircle to StatusCrimson
              else -> AppIcons.Clock to TextMuted
            }
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(item.systemName, style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.status == CheckStatus.RUNNING) {
              Spacer(Modifier.height(4.dp))
              SkeletonBlock(modifier = Modifier.fillMaxWidth(0.75f), height = 10.dp)
            } else {
              Text(item.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
          }
          Text(item.sourceLabel, style = monoStyle(10f), color = TextMuted)
        }
        if (idx < checks.lastIndex) HorizontalDivider(color = DividerSubtle)
      }
    }

    HairlineCard {
      SectionHeader("Maintenance & Service")
      Spacer(Modifier.height(8.dp))
      val serviceFraction = if (health?.odometerKm != null && health.nextServiceKm != null && health.serviceIntervalKm > 0) {
        ((health.serviceIntervalKm - health.nextServiceKm).toFloat() / health.serviceIntervalKm.toFloat()).coerceIn(0f, 1f)
      } else null
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Next Service Progress", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text(health?.nextServiceKm?.let { "$it km left" } ?: "Awaiting VHAL", style = monoStyle(12f), color = TextMuted)
      }
      Spacer(Modifier.height(6.dp))
      HairlineProgressBar(fraction = serviceFraction)
      Spacer(Modifier.height(10.dp))
      KeyValueRow("Tire Tread (F / R)", if (health?.frontTreadPct != null && health.rearTreadPct != null) "${health.frontTreadPct}% / ${health.rearTreadPct}%" else "Awaiting inspection", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Brake Pad Wear", health?.brakePadPct?.let { "$it% remaining" } ?: "Awaiting VHAL", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Active Faults", health?.activeFaultCount?.toString() ?: "Awaiting BMS/CAN", valueColor = TextMuted)
      HorizontalDivider(color = DividerSubtle)
      KeyValueRow("Warranty", health?.warrantyStatus ?: "Check Ola Electric app", valueColor = TextMuted, isMono = false)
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
  Box(
    modifier = modifier
      .heightIn(min = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) AccentEmeraldSubtle else BgCanvas)
      .border(1.dp, if (selected) AccentEmeraldBorder else BorderHairline, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      label,
      style = MaterialTheme.typography.labelMedium,
      color = if (selected) AccentEmeraldBright else TextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
