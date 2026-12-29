package com.example.s1installer.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.MotionNormalMs
import com.example.s1installer.ui.theme.MoveOsThemePalette
import com.example.s1installer.ui.theme.monoStyle
import com.example.s1installer.ui.theme.numericSansStyle
import kotlinx.coroutines.delay

@Composable
fun rememberReducedMotion(): Boolean {
  val context = LocalContext.current
  return remember(context) {
    try {
      Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
      false
    }
  }
}

/** Staggered fade + subtle vertical slide entrance for cards. */
@Composable
fun StaggeredEntrance(
  index: Int,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val reduced = rememberReducedMotion()
  var visible by remember { mutableStateOf(reduced) }
  LaunchedEffect(reduced) {
    if (!reduced) {
      delay((index * 45L).coerceAtMost(240L))
      visible = true
    }
  }
  val alpha by animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = tween(durationMillis = if (reduced) 0 else MotionNormalMs, easing = MotionEase),
    label = "staggerAlpha",
  )
  val offsetY by animateDpAsState(
    targetValue = if (visible) 0.dp else 10.dp,
    animationSpec = tween(durationMillis = if (reduced) 0 else MotionNormalMs, easing = MotionEase),
    label = "staggerOffset",
  )
  Box(
    modifier = modifier.graphicsLayer {
      this.alpha = alpha
      this.translationY = offsetY.toPx()
    },
  ) {
    content()
  }
}

/**
 * Elevated card: pure white + soft ambient shadow in Light mode,
 * matte charcoal gray + subtle hairline border in Dark mode.
 */
@Composable
fun HairlineCard(
  modifier: Modifier = Modifier,
  containerColor: Color? = null,
  borderColor: Color? = null,
  cornerRadius: Dp = 20.dp,
  contentPadding: PaddingValues = PaddingValues(18.dp),
  content: @Composable ColumnScope.() -> Unit,
) {
  val palette = MoveOsThemePalette
  val shape = RoundedCornerShape(cornerRadius)
  val shadowMod = if (!palette.isDark) {
    Modifier.shadow(
      elevation = 10.dp,
      shape = shape,
      clip = false,
      ambientColor = palette.shadowColor,
      spotColor = palette.shadowColor,
    )
  } else {
    Modifier
  }
  Surface(
    modifier = modifier.fillMaxWidth().then(shadowMod),
    shape = shape,
    color = containerColor ?: palette.bgSurface,
    border = BorderStroke(1.dp, borderColor ?: palette.borderHairline),
    shadowElevation = 0.dp,
    tonalElevation = 0.dp,
  ) {
    Column(modifier = Modifier.padding(contentPadding), content = content)
  }
}

/** Soft tinted circular icon container matching MoveOS aesthetic. */
@Composable
fun TintedIconCircle(
  icon: ImageVector,
  contentDescription: String? = null,
  tint: Color? = null,
  containerColor: Color? = null,
  borderColor: Color? = null,
  size: Dp = 40.dp,
  iconSize: Dp = 19.dp,
) {
  val palette = MoveOsThemePalette
  Box(
    modifier = Modifier
      .size(size)
      .clip(CircleShape)
      .background(containerColor ?: palette.accentSoft)
      .border(1.dp, borderColor ?: palette.accentBorder.copy(alpha = if (palette.isDark) 0.5f else 0.7f), CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = tint ?: palette.accent,
      modifier = Modifier.size(iconSize),
    )
  }
}

/** Smooth expanding concentric ripple around the hotspot icon while searching for the scooter. */
@Composable
fun HotspotRippleIcon(
  isSearching: Boolean,
  isConnected: Boolean,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  val reduced = rememberReducedMotion()
  val circleSize = 44.dp
  val rippleCanvasSize = 68.dp
  val ringColor = if (isConnected) palette.connectedFg else palette.accent

  Box(modifier = modifier.size(rippleCanvasSize), contentAlignment = Alignment.Center) {
    if (isSearching && !reduced) {
      val transition = rememberInfiniteTransition(label = "hotspotRipple")
      val p1 = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "ripple1",
      )
      val p2 = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, delayMillis = 750, easing = LinearEasing), RepeatMode.Restart),
        label = "ripple2",
      )
      Canvas(modifier = Modifier.size(rippleCanvasSize)) {
        val maxR = size.minDimension / 2f
        val baseR = 20.dp.toPx()
        listOf(p1.value, p2.value).forEach { progress ->
          val radius = baseR + (maxR - baseR) * progress
          val alpha = (1f - progress) * 0.45f
          drawCircle(
            color = ringColor.copy(alpha = alpha),
            radius = radius,
            style = Stroke(width = 1.6.dp.toPx()),
          )
        }
      }
    }
    TintedIconCircle(
      icon = AppIcons.Hotspot,
      tint = if (isConnected) palette.connectedFg else palette.accent,
      containerColor = if (isConnected) palette.connectedBg else palette.accentSoft,
      borderColor = if (isConnected) palette.connectedBorder else palette.accentBorder,
      size = circleSize,
      iconSize = 20.dp,
    )
  }
}

/**
 * Crisp white primary button with dark ink, subtle dark border, spring-press feedback,
 * and morphing spinner state while busy/connecting.
 */
@Composable
fun PrimaryActionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  loading: Boolean = false,
  shimmer: Boolean = false,
  icon: ImageVector? = null,
) {
  val palette = MoveOsThemePalette
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val reduced = rememberReducedMotion()
  val scale by animateFloatAsState(
    targetValue = if (pressed && !reduced) 0.97f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
    label = "primaryBtnSpring",
  )

  val activeBorder = if (palette.isDark) Color(0xFF3A3A3A) else Color(0xFF3F3F46).copy(alpha = 0.45f)
  val disabledBorder = palette.borderHairline.copy(alpha = 0.6f)
  val shape = RoundedCornerShape(12.dp)
  Button(
    onClick = onClick,
    enabled = enabled && !loading,
    interactionSource = interaction,
    shape = shape,
    border = BorderStroke(1.dp, if (enabled || loading) activeBorder else disabledBorder),
    colors = ButtonDefaults.buttonColors(
      containerColor = Color.White,
      contentColor = Color(0xFF111111),
      disabledContainerColor = if (loading) Color.White else palette.bgElevated,
      disabledContentColor = if (loading) Color(0xFF111111) else palette.textMuted,
    ),
    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
    modifier = modifier
      .heightIn(min = 50.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .clip(shape),
  ) {
    AnimatedContent(
      targetState = loading,
      transitionSpec = { (fadeIn(tween(160)) + scaleIn(initialScale = 0.85f)) togetherWith fadeOut(tween(120)) },
      label = "btnMorph",
    ) { isLoading ->
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (isLoading) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = Color(0xFF111111),
          )
          Spacer(Modifier.width(8.dp))
          Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
          if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
          }
          Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

/** Crisp white secondary button with subtle dark border and spring-press scale feedback. */
@Composable
fun SecondaryActionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
  contentColor: Color? = null,
  borderColor: Color? = null,
  containerColor: Color? = null,
) {
  val palette = MoveOsThemePalette
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val reduced = rememberReducedMotion()
  val scale by animateFloatAsState(
    targetValue = if (pressed && !reduced) 0.97f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "secBtnSpring",
  )
  val defaultBorder = if (palette.isDark) Color(0xFF3A3A3A) else Color(0xFF3F3F46).copy(alpha = 0.42f)
  val resolvedContainer = containerColor ?: Color.White
  val resolvedContent = contentColor ?: Color(0xFF111111)
  val resolvedBorder = (borderColor ?: defaultBorder).copy(alpha = if (enabled) 1f else 0.55f)
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interaction,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, resolvedBorder),
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = resolvedContainer,
      contentColor = resolvedContent,
      disabledContainerColor = palette.bgElevated.copy(alpha = 0.65f),
      disabledContentColor = palette.textMuted,
    ),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      },
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
      Spacer(Modifier.width(7.dp))
    }
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** Sleek MoveOS-style segmented pill navigation control with sliding active indicator. */
@Composable
fun MoveOsSegmentedNav(
  items: List<Pair<String, ImageVector>>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  val reduced = rememberReducedMotion()
  val trackShape = RoundedCornerShape(999.dp)
  val thumbShape = RoundedCornerShape(999.dp)

  BoxWithConstraints(
    modifier = modifier
      .fillMaxWidth()
      .height(50.dp)
      .clip(trackShape)
      .background(palette.segmentTrack)
      .border(1.dp, palette.borderHairline, trackShape)
      .padding(4.dp),
  ) {
    val tabWidth = maxWidth / items.size.coerceAtLeast(1)
    val thumbOffset by animateDpAsState(
      targetValue = tabWidth * selectedIndex,
      animationSpec = if (reduced) tween(0) else spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
      ),
      label = "segmentThumbOffset",
    )

    // Sliding active pill indicator
    Box(
      modifier = Modifier
        .offset(x = thumbOffset)
        .width(tabWidth)
        .fillMaxHeight()
        .then(
          if (!palette.isDark) {
            Modifier.shadow(4.dp, thumbShape, false, palette.shadowColor, palette.shadowColor)
          } else Modifier,
        )
        .clip(thumbShape)
        .background(palette.segmentThumb)
        .border(1.dp, if (palette.isDark) palette.borderHairline else Color.Transparent, thumbShape),
    )

    Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
      items.forEachIndexed { index, (label, icon) ->
        val selected = index == selectedIndex
        val fg = if (selected) palette.accent else palette.textSecondary
        Row(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(thumbShape)
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
            ) { onSelect(index) },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(15.dp),
          )
          Spacer(Modifier.width(5.dp))
          Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

enum class BadgeTone { NEUTRAL, HEALTHY, WARM, HOT }

@Composable
fun StatusBadge(
  label: String,
  tone: BadgeTone,
  modifier: Modifier = Modifier,
  showDot: Boolean = true,
) {
  val palette = MoveOsThemePalette
  val (bg, border, fg) = when (tone) {
    BadgeTone.HEALTHY -> Triple(palette.connectedBg, palette.connectedBorder, palette.connectedFg)
    BadgeTone.WARM -> Triple(palette.awaitingBg, palette.awaitingBorder, palette.awaitingFg)
    BadgeTone.HOT -> Triple(palette.destructiveBg, palette.destructiveBorder, palette.destructiveFg)
    BadgeTone.NEUTRAL -> Triple(palette.bgElevated, palette.borderHairline, palette.textSecondary)
  }
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(999.dp))
      .background(bg)
      .border(1.dp, border, RoundedCornerShape(999.dp))
      .padding(horizontal = 10.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    if (showDot) {
      Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
    }
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Neutral shimmering skeleton placeholder. */
@Composable
fun SkeletonBlock(
  modifier: Modifier = Modifier,
  height: Dp = 14.dp,
  cornerRadius: Dp = 8.dp,
) {
  val palette = MoveOsThemePalette
  val reduced = rememberReducedMotion()
  val alpha = if (reduced) {
    0.65f
  } else {
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val anim by transition.animateFloat(
      initialValue = 0.4f,
      targetValue = 0.9f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 900, easing = LinearEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "skeletonAlpha",
    )
    anim
  }
  Box(
    modifier = modifier
      .height(height)
      .alpha(alpha)
      .clip(RoundedCornerShape(cornerRadius))
      .background(palette.bgElevated),
  )
}

@Composable
fun MetricCell(
  label: String,
  value: String,
  subLabel: String,
  modifier: Modifier = Modifier,
  valueColor: Color? = null,
  onClick: (() -> Unit)? = null,
) {
  val palette = MoveOsThemePalette
  val shape = RoundedCornerShape(14.dp)
  val base = modifier
    .clip(shape)
    .background(palette.bgElevated)
    .border(1.dp, palette.borderHairline, shape)
  val clickableMod = if (onClick != null) base.clickable(onClick = onClick) else base
  Column(
    modifier = clickableMod.padding(horizontal = 12.dp, vertical = 11.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      color = palette.textMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      value,
      style = numericSansStyle(sizeSp = 17f, weight = FontWeight.SemiBold),
      color = valueColor ?: palette.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      subLabel,
      style = MaterialTheme.typography.bodySmall,
      color = palette.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun KeyValueRow(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  valueColor: Color? = null,
  isMono: Boolean = true,
) {
  val palette = MoveOsThemePalette
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      label,
      style = MaterialTheme.typography.bodySmall,
      color = palette.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 12.dp),
    )
    Text(
      value,
      style = if (isMono) monoStyle(12.5f, FontWeight.Medium) else MaterialTheme.typography.bodySmall,
      color = valueColor ?: palette.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun SectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
) {
  val palette = MoveOsThemePalette
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      title,
      style = MaterialTheme.typography.titleMedium,
      color = palette.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailing != null) trailing()
  }
}
