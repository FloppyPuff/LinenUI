package linen.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenMotion
import linen.ui.theme.LinenUiFont
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.animateLinenColorAsState
import linen.ui.theme.rememberReducedMotion

/**
 * 纯 JVM 可测的输入框字数计数与截断逻辑。
 */
object LinenTextFieldMath {
    /**
     * 按字符数安全截断：避免切断 UTF-16 代理对（如 Emoji）产生孤立半角替代符 ``。
     */
    fun clampToMaxLength(input: String, maxLength: Int?): String {
        if (maxLength == null || maxLength < 0 || input.length <= maxLength) return input
        var end = maxLength
        if (end > 0 && end < input.length &&
            Character.isHighSurrogate(input[end - 1]) &&
            Character.isLowSurrogate(input[end])
        ) {
            end -= 1
        }
        return input.substring(0, end)
    }

    fun formatCounter(length: Int, maxLength: Int?): String? =
        if (maxLength != null && maxLength > 0) "${length.coerceAtLeast(0)} / $maxLength" else null

    fun isOverLimit(length: Int, maxLength: Int?): Boolean =
        maxLength != null && maxLength >= 0 && length > maxLength
}

/**
 * 系统级连续圆角输入框（`LinenTextField`）：
 * - 凹槽 `fieldFill` 底板 + 平滑聚焦/错误边框插值（自动感知 `LocalOnCardSurface` 与暗色层次）；
 * - 支持前缀/后缀图标、一键清除按钮、密码显隐切换、错误文案与字数计数；
 * - 遵循 `LocalReducedMotion` 与统一触感反馈。
 */
@Composable
fun LinenTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    helperText: String? = null,
    errorText: String? = null,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    showClearButton: Boolean = true,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 5,
    maxLength: Int? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val speed = rememberEffectiveMotionSpeed()
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var passwordVisible by remember { mutableStateOf(false) }

    val hasError = !errorText.isNullOrBlank()
    val shape = LinenCobaltRadius.FieldShape
    val containerColor = when {
        !enabled -> colors.well.copy(alpha = 0.65f)
        LocalOnCardSurface.current -> colors.well
        else -> colors.fieldFill
    }
    val targetBorder = when {
        !enabled -> Color.Transparent
        hasError -> colors.danger
        focused -> colors.cobalt
        else -> Color.Transparent
    }
    val animatedBorder by animateLinenColorAsState(
        targetValue = targetBorder,
        spatial = LinenMotion.Spatial.Micro,
        label = "fieldBorder",
    )
    val borderWidth = if (focused || hasError) 1.5.dp else 0.dp
    val visualTransformation = if (isPassword && !passwordVisible) {
        PasswordVisualTransformation()
    } else {
        VisualTransformation.None
    }
    val counterText = LinenTextFieldMath.formatCounter(value.length, maxLength)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (hasError) Modifier.semantics { error(errorText) } else Modifier,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = if (hasError) colors.danger else colors.secondary,
                style = LinenCobaltTypography.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val effectiveKeyboardOptions = if (isPassword && keyboardOptions == KeyboardOptions.Default) {
            KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            )
        } else if (isPassword) {
            keyboardOptions.copy(
                keyboardType = if (keyboardOptions.keyboardType == KeyboardType.Text || keyboardOptions.keyboardType == KeyboardType.Unspecified) {
                    KeyboardType.Password
                } else {
                    keyboardOptions.keyboardType
                },
                autoCorrectEnabled = false,
            )
        } else {
            keyboardOptions
        }
        BasicTextField(
            value = value,
            onValueChange = { incoming ->
                onValueChange(LinenTextFieldMath.clampToMaxLength(incoming, maxLength))
            },
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            maxLines = maxLines,
            interactionSource = interactionSource,
            keyboardOptions = effectiveKeyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            modifier = if (isPassword && !passwordVisible) Modifier.semantics { password() } else Modifier,
            textStyle = LinenCobaltTypography.field.copy(
                fontFamily = LinenUiFont,
                color = if (enabled) colors.ink else colors.tertiary,
            ),
            cursorBrush = SolidColor(if (hasError) colors.danger else colors.cobalt),
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(shape)
                        .background(containerColor, shape)
                        .border(borderWidth, animatedBorder, shape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = when {
                                hasError -> colors.danger
                                focused -> colors.cobalt
                                else -> colors.tertiary
                            },
                            modifier = Modifier
                                .padding(top = if (singleLine) 0.dp else 2.dp)
                                .size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                text = placeholder,
                                color = colors.tertiary,
                                style = LinenCobaltTypography.field.copy(fontFamily = LinenUiFont),
                                maxLines = if (singleLine) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }

                    if (isPassword) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(LinenCobaltRadius.PillShape)
                                .clickable(
                                    enabled = enabled,
                                    role = Role.Button,
                                ) {
                                    haptics.tick()
                                    passwordVisible = !passwordVisible
                                }
                                .semantics {
                                    contentDescription = if (passwordVisible) strings.hidePassword else strings.showPassword
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) LinenLineIcons.EyeOff else LinenLineIcons.Eye,
                                contentDescription = null,
                                tint = colors.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else if (showClearButton && enabled && !readOnly) {
                        val enterAnim = if (reducedMotion) {
                            fadeIn(snap())
                        } else {
                            fadeIn(LinenMotion.Effects.enterSpec(speed, LinenMotion.Spatial.Micro)) +
                                scaleIn(LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, speed), initialScale = 0.72f)
                        }
                        val exitAnim = if (reducedMotion) {
                            fadeOut(snap())
                        } else {
                            fadeOut(LinenMotion.Effects.exitSpec(speed, LinenMotion.Spatial.Micro)) +
                                scaleOut(LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, speed), targetScale = 0.72f)
                        }
                        AnimatedVisibility(
                            visible = value.isNotEmpty(),
                            enter = enterAnim,
                            exit = exitAnim,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(LinenCobaltRadius.PillShape)
                                        .background(colors.tertiary.copy(alpha = 0.22f))
                                        .clickable(role = Role.Button) {
                                            haptics.tick()
                                            onValueChange("")
                                        }
                                        .semantics { contentDescription = strings.clearInput },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = LinenLineIcons.Close,
                                        contentDescription = null,
                                        tint = colors.secondary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (trailingContent != null) {
                        Spacer(Modifier.width(8.dp))
                        trailingContent()
                    }
                }
            },
        )

        val bottomMessage = if (hasError) errorText else helperText
        if (!bottomMessage.isNullOrBlank() || counterText != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!bottomMessage.isNullOrBlank()) {
                    Text(
                        text = bottomMessage,
                        color = if (hasError) colors.danger else colors.tertiary,
                        style = LinenCobaltTypography.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (counterText != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = counterText,
                        color = if (hasError) colors.danger else colors.tertiary,
                        style = LinenCobaltTypography.monoSmall,
                    )
                }
            }
        }
    }
}

/**
 * 胶囊搜索栏（`LinenSearchBar`）：
 * - 位于顶栏同级兄弟层且开启模糊时自动呈现 `REALTIME_GLASS` 透光质感；
 * - 位于卡片或源层内部时自动降级为干净的凹槽实体胶囊，零自引用风险。
 */
@Composable
fun LinenSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    onSearch: ((String) -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val resolvedPlaceholder = placeholder ?: strings.searchPlaceholder
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val speed = rememberEffectiveMotionSpeed()
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = LinenCobaltRadius.PillShape

    val glassMode = resolveButtonGlassMode(
        hasBackdrop = LocalGlassBackdrop.current != null,
        blurEnabled = LocalGlassBlurEnabled.current,
        reducedMotion = reducedMotion,
        onCardSurface = LocalOnCardSurface.current,
        enabled = enabled,
        glassButtonsEnabled = LocalGlassButtonsEnabled.current,
    )
    val animatedBorder by animateLinenColorAsState(
        targetValue = if (focused) colors.cobalt else Color.Transparent,
        spatial = LinenMotion.Spatial.Micro,
        label = "searchBorder",
    )
    val searchFill = when {
        LocalOnCardSurface.current -> colors.well
        !colors.isDark -> colors.bgPressed.copy(alpha = 0.72f)
        else -> colors.fieldFill
    }
    val surfaceModifier = if (glassMode == ButtonGlassMode.REALTIME_GLASS) {
        Modifier.linenGlassSurface(
            shape = shape,
            preset = LinenGlassPreset.PEBBLE_BUTTON,
            elevation = 6.dp,
        )
    } else {
        Modifier
            .clip(shape)
            .background(searchFill, shape)
            .then(
                if (animatedBorder.alpha > 0.001f) {
                    Modifier.border(1.5.dp, animatedBorder, shape)
                } else {
                    Modifier
                },
            )
    }

    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        enabled = enabled,
        singleLine = true,
        interactionSource = interactionSource,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke(query) }),
        textStyle = LinenCobaltTypography.field.copy(
            fontFamily = LinenUiFont,
            color = if (enabled) colors.ink else colors.tertiary,
        ),
        cursorBrush = SolidColor(colors.cobalt),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(surfaceModifier)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = LinenLineIcons.Search,
                    contentDescription = null,
                    tint = if (focused) colors.cobalt else colors.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(9.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = resolvedPlaceholder,
                            color = colors.tertiary,
                            style = LinenCobaltTypography.field.copy(fontFamily = LinenUiFont),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                AnimatedVisibility(
                    visible = query.isNotEmpty() && enabled,
                    enter = if (reducedMotion) fadeIn(snap()) else fadeIn(LinenMotion.Effects.enterSpec(speed, LinenMotion.Spatial.Micro)),
                    exit = if (reducedMotion) fadeOut(snap()) else fadeOut(LinenMotion.Effects.exitSpec(speed, LinenMotion.Spatial.Micro)),
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(LinenCobaltRadius.PillShape)
                            .background(colors.tertiary.copy(alpha = 0.22f))
                            .clickable(role = Role.Button) {
                                haptics.tick()
                                onQueryChange("")
                            }
                            .semantics { contentDescription = strings.clearSearch },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = LinenLineIcons.Close,
                            contentDescription = null,
                            tint = colors.secondary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        },
    )
}
