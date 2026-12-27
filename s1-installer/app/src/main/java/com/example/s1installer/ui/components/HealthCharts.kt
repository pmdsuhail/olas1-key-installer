package com.example.s1installer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CellGroupVoltage
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.SohHistoryPoint
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.StatusAmber
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle
import java.util.Locale

/** Circular Health Score Gauge (0-100) rendered with flat hairline track and single status arc. */
@Composable
fun HealthScoreGauge(
  score: Int?,
  label: HealthLabel,
  size: Dp = 84.dp,
  modifier: Modifier = Modifier,
) {
  val reduced = rememberReducedMotion()
  val targetSweep = ((score ?: 0).coerceIn(0, 100) / 100f) * 270f
  val animatedSweep by animateFloatAsState(
    targetValue = targetSweep,
    animationSpec = tween(if (reduced) 0 else 250, easing = MotionEase),
    label = "gaugeSweep",
  )
  val arcColor = when (label) {
    HealthLabel.EXCELLENT, HealthLabel.GOOD -> AccentEmeraldBright
    HealthLabel.CHECK_SOON -> StatusAmber
    HealthLabel.ATTENTION -> StatusCrimson
    HealthLabel.OFFLINE -> TextMuted
  }
  Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.size(size)) {
      val strokePx = 6.dp.toPx()
      val inset = strokePx / 2f + 2.dp.toPx()
      val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
      drawArc(
        color = BorderHairline,
        startAngle = 135f,
        sweepAngle = 270f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
      )
      if (score != null) {
        drawArc(
          color = arcColor,
          startAngle = 135f,
          sweepAngle = animatedSweep,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
      }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        score?.toString() ?: "--",
        style = monoStyle(sizeSp = 22f, weight = FontWeight.SemiBold, lineHeightSp = 24f),
        color = if (score != null) TextPrimary else TextMuted,
      )
      Text(
        "/100",
        style = monoStyle(sizeSp = 10f, weight = FontWeight.Normal, lineHeightSp = 12f),
        color = TextMuted,
      )
    }
  }
}

/** Segmented 20-bar battery charge indicator. */
@Composable
fun SegmentedBatteryBar(
  levelPct: Int?,
  modifier: Modifier = Modifier,
) {
  val totalBars = 20
  val activeBars = levelPct?.let { ((it.coerceIn(0, 100) / 100f) * totalBars).toInt() } ?: 0
  val activeColor = when {
    levelPct == null -> BorderHairline
    levelPct <= 15 -> StatusCrimson
    levelPct <= 30 -> StatusAmber
    else -> AccentEmeraldBright
  }
  Row(
    modifier = modifier.fillMaxWidth().height(20.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    for (i in 0 until totalBars) {
      val filled = levelPct != null && i < activeBars
      Box(
        modifier = Modifier
          .weight(1f)
          .height(20.dp)
          .clip(RoundedCornerShape(3.dp))
          .background(if (filled) activeColor else BgElevated)
          .border(1.dp, if (filled) activeColor.copy(alpha = 0.25f) else BorderHairline, RoundedCornerShape(3.dp)),
      )
    }
  }
}

/** Thermal horizontal bar with Normal / Warm / Hot band semantics. */
@Composable
fun ThermalBarRow(
  label: String,
  tempC: Float?,
  normalMax: Float = 50f,
  warmMax: Float = 70f,
  maxScale: Float = 100f,
  awaitingLabel: String = "Awaiting BMS/CAN",
) {
  val (barColor, statusText) = when {
    tempC == null -> BorderHairline to awaitingLabel
    tempC >= warmMax -> StatusCrimson to "Hot"
    tempC >= normalMax -> StatusAmber to "Warm"
    else -> AccentEmeraldBright to "Normal"
  }
  val fraction = tempC?.let { (it / maxScale).coerceIn(0.04f, 1f) } ?: 0f
  Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          statusText,
          style = MaterialTheme.typography.labelSmall,
          color = if (tempC == null) TextMuted else barColor,
        )
        Text(
          tempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "--",
          style = monoStyle(12.5f, FontWeight.SemiBold),
          color = if (tempC == null) TextMuted else TextPrimary,
        )
      }
    }
    Canvas(modifier = Modifier.fillMaxWidth().height(6.dp)) {
      drawRoundRect(
        color = BgElevated,
        size = size,
        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
      )
      if (tempC != null) {
        drawRoundRect(
          color = barColor,
          size = Size(size.width * fraction, size.height),
          cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        )
      }
    }
  }
}

/** 14-Cell Group Balance Visualizer (14S). Shows honest empty slots when BMS data is absent. */
@Composable
fun CellBalance14SChart(
  cells: List<CellGroupVoltage>,
  selectedCell: Int?,
  onSelectCell: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val hasData = cells.size == 14
  val minMv = cells.minOfOrNull { it.voltageMv } ?: 3600
  val maxMv = cells.maxOfOrNull { it.voltageMv } ?: 4200
  val rangeMv = (maxMv - minMv).coerceAtLeast(30)

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().height(92.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      for (idx in 1..14) {
        val cell = cells.firstOrNull { it.index == idx }
        val isSelected = selectedCell == idx
        val heightFraction = if (cell != null) {
          (0.28f + 0.72f * ((cell.voltageMv - minMv).toFloat() / rangeMv.toFloat())).coerceIn(0.2f, 1f)
        } else {
          0.32f
        }
        val barColor = when {
          !hasData -> BgElevated
          isSelected -> AccentEmeraldBright
          cell != null && cell.voltageMv - minMv > 40 -> StatusAmber
          else -> AccentEmeraldBright.copy(alpha = 0.7f)
        }
        Box(
          modifier = Modifier
            .weight(1f)
            .height(92.dp)
            .clickable { onSelectCell(idx) },
          contentAlignment = Alignment.BottomCenter,
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height((92f * heightFraction).dp)
              .clip(RoundedCornerShape(3.dp))
              .background(barColor)
              .border(
                width = 1.dp,
                color = if (isSelected) AccentEmeraldBright else BorderHairline,
                shape = RoundedCornerShape(3.dp),
              ),
          )
        }
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text("C1", style = monoStyle(10f), color = TextMuted)
      Text("C7", style = monoStyle(10f), color = TextMuted)
      Text("C14", style = monoStyle(10f), color = TextMuted)
    }
    if (!hasData) {
      Text(
        "Awaiting BMS/CAN · Stock Android head-unit ADB does not expose individual 14S cell group voltages.",
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
      )
    } else if (selectedCell != null) {
      val picked = cells.firstOrNull { it.index == selectedCell }
      Text(
        "Cell C$selectedCell: ${picked?.voltageMv ?: "--"} mV",
        style = monoStyle(12.5f, FontWeight.SemiBold),
        color = AccentEmeraldBright,
      )
    }
  }
}

/** 6-Month Battery Health Trend line chart with honest grid state when BMS history is unavailable. */
@Composable
fun SohTrendChart(
  history: List<SohHistoryPoint>,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(110.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(BgElevated)
        .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
        .padding(12.dp),
    ) {
      Canvas(modifier = Modifier.fillMaxWidth().height(86.dp)) {
        // Horizontal hairline reference lines (100%, 90%, 80%)
        val rows = 3
        for (i in 0 until rows) {
          val y = size.height * (i.toFloat() / (rows - 1).toFloat())
          drawLine(
            color = DividerSubtle,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
          )
        }
        if (history.size >= 2) {
          val minY = (history.minOf { it.sohPct } - 2f).coerceAtMost(80f)
          val maxY = 100f
          val span = (maxY - minY).coerceAtLeast(10f)
          val stepX = size.width / (history.size - 1)
          val path = Path()
          history.forEachIndexed { idx, pt ->
            val x = stepX * idx
            val y = size.height - ((pt.sohPct - minY) / span) * size.height
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = AccentEmeraldBright, radius = 3.5.dp.toPx(), center = Offset(x, y))
          }
          drawPath(path = path, color = AccentEmeraldBright, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
      }
      if (history.size < 2) {
        Column(
          modifier = Modifier.align(Alignment.Center),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text("Awaiting BMS/CAN history", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
          Spacer(Modifier.height(2.dp))
          Text("Trend populates once BMS SoH logs are bridged", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
      }
    }
    if (history.size >= 2) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        history.forEach { Text(it.monthLabel, style = monoStyle(10f), color = TextMuted) }
      }
    }
  }
}

/** Simple horizontal progress bar for service intervals, brake pads, or storage usage. */
@Composable
fun HairlineProgressBar(
  fraction: Float?,
  color: Color = AccentEmeraldBright,
  height: Dp = 6.dp,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.fillMaxWidth().height(height)) {
    drawRoundRect(
      color = BgElevated,
      size = size,
      cornerRadius = CornerRadius(height.toPx() / 2f, height.toPx() / 2f),
    )
    if (fraction != null) {
      drawRoundRect(
        color = color,
        size = Size(size.width * fraction.coerceIn(0f, 1f), size.height),
        cornerRadius = CornerRadius(height.toPx() / 2f, height.toPx() / 2f),
      )
    }
  }
}
