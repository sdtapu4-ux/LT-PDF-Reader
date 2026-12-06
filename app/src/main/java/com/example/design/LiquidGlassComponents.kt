package com.example.design

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AnimationProfile
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GlassMidnightBase
import com.example.ui.theme.GlassMidnightDeep
import com.example.ui.theme.LocalAnimationProfile
import com.example.ui.theme.VioletAccent
import kotlin.math.cos
import kotlin.math.sin

object DevicePerformanceAdvisor {
    fun recommendedProfile(context: Context): AnimationProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        return when {
            pm?.isPowerSaveMode == true -> AnimationProfile.BATTERY_SAVER
            am?.isLowRamDevice == true || totalRamGb <= 3.5 -> AnimationProfile.BALANCED
            else -> AnimationProfile.FULL
        }
    }
}

@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    darkTheme: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val profile = LocalAnimationProfile.current
    val animatedPhase = if (profile == AnimationProfile.FULL || profile == AnimationProfile.BALANCED) {
        val transition = rememberInfiniteTransition(label = "liquid_ambient")
        val duration = if (profile == AnimationProfile.FULL) 14000 else 24000
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = duration, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        phase
    } else {
        0.6f
    }

    val baseBg = if (darkTheme) GlassMidnightDeep else MaterialTheme.colorScheme.background
    val secondaryBg = if (darkTheme) GlassMidnightBase else Color(0xFFE0EEFF)
    val cyanAlpha = if (darkTheme) 0.16f else 0.18f
    val blueAlpha = if (darkTheme) 0.18f else 0.14f
    val violetAlpha = if (darkTheme) 0.15f else 0.12f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(baseBg, secondaryBg, baseBg)
                )
            )
            .drawBehind {
                val w = size.width
                val h = size.height
                val driftX = if (profile == AnimationProfile.BATTERY_SAVER || profile == AnimationProfile.REDUCED_MOTION) 0f else cos(animatedPhase) * w * 0.08f
                val driftY = if (profile == AnimationProfile.BATTERY_SAVER || profile == AnimationProfile.REDUCED_MOTION) 0f else sin(animatedPhase) * h * 0.05f

                // Cyan top-left refractive orb
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(CyanGlow.copy(alpha = cyanAlpha), Color.Transparent),
                        center = Offset(w * 0.18f + driftX, h * 0.14f + driftY),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.18f + driftX, h * 0.14f + driftY)
                )

                // Electric blue center-right ambient orb
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ElectricBlue.copy(alpha = blueAlpha), Color.Transparent),
                        center = Offset(w * 0.85f - driftX, h * 0.42f - driftY),
                        radius = w * 0.68f
                    ),
                    radius = w * 0.68f,
                    center = Offset(w * 0.85f - driftX, h * 0.42f - driftY)
                )

                // Soft violet bottom glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(VioletAccent.copy(alpha = violetAlpha), Color.Transparent),
                        center = Offset(w * 0.35f + driftX * 0.5f, h * 0.86f),
                        radius = w * 0.75f
                    ),
                    radius = w * 0.75f,
                    center = Offset(w * 0.35f + driftX * 0.5f, h * 0.86f)
                )
            },
        content = content
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentColor: Color = CyanGlow,
    elevated: Boolean = false,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background == GlassMidnightDeep
    val fillStart = if (isDark) {
        if (elevated) Color(0xB8182E52) else Color(0x94132645)
    } else {
        if (elevated) Color(0xF2FFFFFF) else Color(0xCCFFFFFF)
    }
    val fillEnd = if (isDark) {
        if (elevated) Color(0x990D1B33) else Color(0x780B162B)
    } else {
        if (elevated) Color(0xD9F0F7FF) else Color(0xB8E8F1FF)
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            accentColor.copy(alpha = if (isDark) 0.52f else 0.45f),
            Color.White.copy(alpha = if (isDark) 0.14f else 0.75f),
            VioletAccent.copy(alpha = if (isDark) 0.32f else 0.25f)
        )
    )

    val interactionSource = remember { MutableInteractionSource() }
    val tagModifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
    val clickModifier = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor.copy(alpha = 0.25f)),
                onClick = onClick
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(tagModifier)
            .shadow(
                elevation = if (elevated) 14.dp else 6.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.18f),
                spotColor = VioletAccent.copy(alpha = 0.18f)
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(fillStart, fillEnd)))
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(clickModifier)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GlassTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = actions
            )
        }
    }
}

@Composable
fun GlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accentColor: Color = CyanGlow,
    testTag: String? = null
) {
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accentColor,
            contentColor = GlassMidnightDeep,
            disabledContainerColor = accentColor.copy(alpha = 0.25f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(tagMod)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GlassBadge(
    text: String,
    color: Color = CyanGlow,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun FloatingGlassBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            shape = RoundedCornerShape(28.dp),
            elevated = true,
            accentColor = CyanGlow,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
fun AnimatedSplashOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val profile = LocalAnimationProfile.current
    val pulse by animateFloatAsState(
        targetValue = if (visible) 1f else 1.08f,
        animationSpec = if (profile == AnimationProfile.REDUCED_MOTION || profile == AnimationProfile.BATTERY_SAVER) {
            tween(0)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)
        },
        label = "splash_scale"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(450)),
        modifier = modifier
    ) {
        LiquidGlassBackground(darkTheme = true) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(32.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .clip(RoundedCornerShape(30.dp))
                            .border(
                                1.5.dp,
                                Brush.linearGradient(listOf(CyanGlow, VioletAccent)),
                                RoundedCornerShape(30.dp)
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_lt_pdf_icon),
                            contentDescription = "LT PDF Reader Emblem",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "LT PDF READER",
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "ULTIMATE LIQUID GLASS PDF SUITE",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanGlow
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    GlassBadge(text = "OFFLINE-FIRST • BY LT TAPU SUTRADHAR", color = VioletAccent)
                }
            }
        }
    }
}
