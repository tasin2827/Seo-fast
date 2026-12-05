package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardBorderSapphire
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DeepSapphire
import com.example.ui.theme.DimSlateText
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.IceBlueText
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.RoyalBluePrimary
import com.example.ui.theme.SapphireInputBg
import com.example.ui.theme.ShimmerGoldCream
import com.example.ui.theme.SlateNavyCard
import com.example.ui.theme.WarmGold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Electric Royal Blue -> Cobalt -> Deep Sapphire gradient applied STRICTLY to all buttons
val ButtonGradientBrush: Brush = Brush.horizontalGradient(
    colors = listOf(
        ElectricBlue,
        CobaltBlue,
        DeepSapphire
    )
)

// Sapphire -> Gold gradient strictly for progress indicator bar
val WatchProgressGradientBrush: Brush = Brush.horizontalGradient(
    colors = listOf(
        RoyalBluePrimary,
        ElectricBlue,
        WarmGold
    )
)

@Composable
fun SapphireCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    borderColor: Color = CardBorderSapphire,
    containerColor: Color = SlateNavyCard,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun SapphireProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 9.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(SapphireInputBg)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(WatchProgressGradientBrush)
            )
        }
    }
}

@Composable
fun ShimmerGradientButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    testTag: String? = null,
    cornerRadius: Dp = 14.dp,
    height: Dp = 50.dp,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "btn_press_scale"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "btn_shimmer")
    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )

    val shape = RoundedCornerShape(cornerRadius)
    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier

    Box(
        modifier = taggedModifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.50f)
            .clip(shape)
            .background(ButtonGradientBrush, shape)
            .drawWithContent {
                drawContent()
                if (enabled) {
                    val width = size.width
                    val heightPx = size.height
                    val startX = width * shimmerProgress
                    val gleamWidth = width * 0.45f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                ShimmerGoldCream.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            start = Offset(startX - gleamWidth, 0f),
                            end = Offset(startX + gleamWidth, heightPx)
                        )
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = ShimmerGoldCream),
                enabled = enabled && !isLoading,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = CrispWhite,
                strokeWidth = 2.2.dp
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content
            )
        }
    }
}

@Composable
fun ShimmerSmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = true,
    testTag: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "small_btn_scale"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "small_btn_shimmer")
    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "small_shimmer_x"
    )

    val shape = RoundedCornerShape(12.dp)
    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier

    Box(
        modifier = taggedModifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (!enabled) 0.48f else if (selected) 1f else 0.72f)
            .clip(shape)
            .background(ButtonGradientBrush, shape)
            .drawWithContent {
                drawContent()
                if (enabled && selected) {
                    val width = size.width
                    val heightPx = size.height
                    val startX = width * shimmerProgress
                    val gleamWidth = width * 0.48f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                ShimmerGoldCream.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            start = Offset(startX - gleamWidth, 0f),
                            end = Offset(startX + gleamWidth, heightPx)
                        )
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = ShimmerGoldCream),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                if (text.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    color = CrispWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun HoldToStopShimmerButton(
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Long = 2000L,
    testTag: String = "hold_to_stop_button"
) {
    val scope = rememberCoroutineScope()
    var holdProgress by remember { mutableFloatStateOf(0f) }
    val animatedProgress by animateFloatAsState(
        targetValue = holdProgress,
        animationSpec = tween(durationMillis = 80),
        label = "hold_progress"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "hold_shimmer")
    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hold_shimmer_x"
    )
    val shape = RoundedCornerShape(14.dp)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .testTag(testTag)
                .fillMaxWidth()
                .height(52.dp)
                .graphicsLayer {
                    val s = if (holdProgress > 0f) 0.96f else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(shape)
                .background(ButtonGradientBrush, shape)
                .drawWithContent {
                    drawContent()
                    val width = size.width
                    val heightPx = size.height
                    val startX = width * shimmerProgress
                    val gleamWidth = width * 0.45f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                ShimmerGoldCream.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            start = Offset(startX - gleamWidth, 0f),
                            end = Offset(startX + gleamWidth, heightPx)
                        )
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            val job = scope.launch {
                                val stepMs = 40L
                                val steps = (holdDurationMs / stepMs).toInt().coerceAtLeast(1)
                                for (i in 1..steps) {
                                    delay(stepMs)
                                    holdProgress = i.toFloat() / steps.toFloat()
                                }
                                holdProgress = 1f
                                onStopConfirmed()
                                delay(120)
                                holdProgress = 0f
                            }
                            tryAwaitRelease()
                            job.cancel()
                            holdProgress = 0f
                        }
                    )
                }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (holdProgress > 0f) {
                    "HOLDING TO STOP (${(holdProgress * 100).toInt()}%)"
                } else {
                    "HOLD 2s TO STOP ENGINE"
                },
                color = CrispWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                fontFamily = MonoFontFamily
            )
        }
        if (animatedProgress > 0f) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = WarmGold,
                trackColor = SapphireInputBg
            )
        }
    }
}

@Composable
fun SapphireTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    testTag: String? = null
) {
    val taggedMod = if (testTag != null) modifier.testTag(testTag) else modifier
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = taggedMod.fillMaxWidth(),
        enabled = enabled,
        readOnly = readOnly,
        singleLine = singleLine,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = DimSlateText) } },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SapphireInputBg,
            unfocusedContainerColor = SapphireInputBg,
            disabledContainerColor = SapphireInputBg.copy(alpha = 0.6f),
            focusedBorderColor = ElectricBlue,
            unfocusedBorderColor = CardBorderSapphire,
            focusedLabelColor = IceBlueText,
            unfocusedLabelColor = DimSlateText,
            focusedTextColor = CrispWhite,
            unfocusedTextColor = CrispWhite,
            cursorColor = ElectricBlue
        )
    )
}

@Composable
fun PulsingStatusDot(
    active: Boolean,
    activeColor: Color = ElectricBlue,
    idleColor: Color = DimSlateText,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_dot")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val color by animateColorAsState(
        targetValue = if (active) activeColor else idleColor,
        label = "dot_color"
    )
    Box(
        modifier = modifier
            .size(11.dp)
            .graphicsLayer {
                if (active) {
                    scaleX = pulseScale
                    scaleY = pulseScale
                }
            }
            .clip(CircleShape)
            .background(color)
    )
}
