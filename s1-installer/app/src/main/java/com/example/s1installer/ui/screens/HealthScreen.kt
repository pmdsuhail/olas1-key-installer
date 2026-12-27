package com.example.s1installer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.RideMode
import com.example.s1installer.model.SafetyCheckItem
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.HealthScoreGauge
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.rememberReducedMotion
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle
import java.util.Locale

private enum class HealthSubTab(val label: String) {
  OVERVIEW("Overview"),
  BATTERY("Battery"),
  MOTOR("Motor"),
  CHECKS("Checks"),
  TOOLS("Tools"),
}

@Composable
fun HealthScreen(
  snapshot: DiagnosticSnapshot?,
  isConnected: Boolean,
  isRefreshing: Boolean,
  selectedMode: RideMode,
  safetyChecks: List<SafetyCheckItem>,
  isRunningSelfCheck: Boolean,
  isTakingScreenshot: Boolean,
  screenshotBytes: ByteArray?,
  onSelectMode: (RideMode) -> Unit,
  onRefresh: () -> Unit,
  onRunSelfCheck: () -> Unit,
  onExportReport: () -> Unit,
  onOpenConsole: () -> Unit,
  onTakeScreenshot: () -> Unit,
  onClearScreenshot: () -> Unit,
  onApplyServMode: () -> Unit,
  onRebootDashboard: () -> Unit,
  onOpenSetting: (String, String) -> Unit,
) {
  var activeSubTab by remember { mutableStateOf(HealthSubTab.OVERVIEW) }
  val reduced = rememberReducedMotion()
  val scoreResult = remember(snapshot, safetyChecks) {
    snapshot?.computeHealthScore(safetyChecks)
  }
  val activeAlertCount = remember(safetyChecks, snapshot) {
    safetyChecks.count { it.status == CheckStatus.ALERT || it.status == CheckStatus.ATTENTION } +
      (snapshot?.health?.activeFaultCount ?: 0)
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Hero Health Card (always visible)
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        HealthScoreGauge(
          score = scoreResult?.score,
          label = scoreResult?.label ?: HealthLabel.OFFLINE,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              snapshot?.health?.profileName ?: "Ola S1 Pro",
              style = MaterialTheme.typography.titleLarge,
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            StatusBadge(
              label = scoreResult?.label?.display ?: "Offline",
              tone = when (scoreResult?.label) {
                HealthLabel.EXCELLENT, HealthLabel.GOOD -> BadgeTone.HEALTHY
                HealthLabel.CHECK_SOON -> BadgeTone.WARM
                HealthLabel.ATTENTION -> BadgeTone.HOT
                else -> BadgeTone.NEUTRAL
              },
            )
          }
          Text(
            snapshot?.health?.profileDetail ?: "Connect scooter to read live telemetry",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            if (scoreResult != null) {
              "${scoreResult.liveSignalsCount}/${scoreResult.totalSignalsCount} live signals · $activeAlertCount alerts"
            } else {
              "Odo -- · Service -- · 0 alerts"
            },
            style = monoStyle(11f),
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (isRefreshing) {
        Spacer(Modifier.height(10.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 8.dp)
      }

      Spacer(Modifier.height(12.dp))
      // Actions: 1 clear primary CTA + 2 secondary hairline actions
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        PrimaryActionButton(
          label = if (isRunningSelfCheck) "Checking..." else "Run self-check",
          onClick = {
            activeSubTab = HealthSubTab.CHECKS
            onRunSelfCheck()
          },
          enabled = !isRunningSelfCheck,
          icon = AppIcons.ShieldCheck,
          modifier = Modifier.weight(1.2f),
        )
        SecondaryActionButton(
          label = "Export",
          onClick = onExportReport,
          icon = AppIcons.FileText,
          modifier = Modifier.weight(0.9f),
        )
        SecondaryActionButton(
          label = "Refresh",
          onClick = onRefresh,
          enabled = isConnected && !isRefreshing,
          icon = AppIcons.Refresh,
          modifier = Modifier.weight(0.9f),
        )
      }

      Spacer(Modifier.height(12.dp))
      // 4-cell glance strip (compact labels so nothing truncates on small phones)
      val chargeVal = snapshot?.battery?.levelPct?.let { "$it%" } ?: "--"
      val rangeEst = snapshot?.health?.estimatedRangeKm(selectedMode)?.let { "$it km" } ?: selectedMode.label
      val sohVal = snapshot?.health?.sohPercent?.let { "${it.toInt()}%" } ?: snapshot?.battery?.health?.ifBlank { null } ?: "--"
      val motorVal = snapshot?.health?.motorTempC?.let { "${"%.0f".format(Locale.US, it)}°C" }
        ?: snapshot?.health?.cpuTempC?.let { "${"%.0f".format(Locale.US, it)}°C" }
        ?: "--"
      val mcuSub = snapshot?.health?.mcuTempC?.let { "MCU ${"%.0f".format(Locale.US, it)}°C" }
        ?: if (snapshot?.health?.motorTempC == null && snapshot?.health?.cpuTempC != null) "SoC live" else "Awaiting"
      val tireVal = if (snapshot?.health?.frontPsi != null && snapshot.health.rearPsi != null) {
        "${"%.0f".format(Locale.US, snapshot.health.frontPsi)}/${"%.0f".format(Locale.US, snapshot.health.rearPsi)}"
      } else "--"

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Charge", chargeVal, rangeEst, Modifier.weight(1f))
        MetricCell("Health", sohVal, snapshot?.health?.cycleCount?.let { "$it cyc" } ?: "Awaiting", Modifier.weight(1f))
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Motor", motorVal, mcuSub, Modifier.weight(1f))
        MetricCell("Tires PSI", tireVal, if (snapshot?.health?.frontPsi != null) "F / R" else "Awaiting", Modifier.weight(1f))
      }
    }

    // 5 Customer Sub-Tabs with animated bottom underline indicator
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        HealthSubTab.entries.forEach { tab ->
          val active = tab == activeSubTab
          Column(
            modifier = Modifier
              .heightIn(min = 48.dp)
              .clickable { activeSubTab = tab }
              .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(
              tab.label,
              style = MaterialTheme.typography.labelLarge,
              color = if (active) TextPrimary else TextMuted,
              maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            Box(
              modifier = Modifier
                .width(if (active) 32.dp else 0.dp)
                .height(2.dp)
                .background(AccentEmeraldBright),
            )
          }
        }
      }
      HorizontalDivider(color = DividerSubtle)
    }

    Crossfade(
      targetState = activeSubTab,
      animationSpec = tween(if (reduced) 0 else MotionFastMs, easing = MotionEase),
      label = "healthSubTabFade",
    ) { tab ->
      when (tab) {
        HealthSubTab.OVERVIEW -> HealthOverviewTab(snapshot, selectedMode, onSelectMode)
        HealthSubTab.BATTERY -> BatteryChargeTab(snapshot)
        HealthSubTab.MOTOR -> MotorDriveTab(snapshot)
        HealthSubTab.CHECKS -> ChecksServiceTab(snapshot, safetyChecks, isRunningSelfCheck)
        HealthSubTab.TOOLS -> HealthToolsTab(
          snapshot = snapshot,
          isConnected = isConnected,
          isTakingScreenshot = isTakingScreenshot,
          screenshotBytes = screenshotBytes,
          onTakeScreenshot = onTakeScreenshot,
          onClearScreenshot = onClearScreenshot,
          onExportReport = onExportReport,
          onOpenConsole = onOpenConsole,
          onApplyServMode = onApplyServMode,
          onRebootDashboard = onRebootDashboard,
          onOpenSetting = onOpenSetting,
        )
      }
    }
  }
}
