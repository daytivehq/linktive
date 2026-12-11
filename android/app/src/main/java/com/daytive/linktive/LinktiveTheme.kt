package com.daytive.linktive

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val lightColors = lightColorScheme(
    primary = Color(0xFF1459C6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF),
    onPrimaryContainer = Color(0xFF123268),
    secondary = Color(0xFF495B73),
    secondaryContainer = Color(0xFFE8EDF4),
    onSecondaryContainer = Color(0xFF263850),
    background = Color(0xFFF7F9FC),
    surface = Color(0xFFF7F9FC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F3F8),
    surfaceContainer = Color(0xFFEAF0F7),
    surfaceContainerHigh = Color(0xFFE5EBF4),
    surfaceContainerHighest = Color(0xFFDFE7F1),
    onSurface = Color(0xFF14223A),
    onSurfaceVariant = Color(0xFF4D5D75),
    outline = Color(0xFF728199),
    outlineVariant = Color(0xFFD9E1EC),
    inverseSurface = Color(0xFF253249),
    inverseOnSurface = Color(0xFFF0F4FC),
    inversePrimary = Color(0xFFADC7FF),
    error = Color(0xFFAD2635),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFADC7FF),
    onPrimary = Color(0xFF072F68),
    primaryContainer = Color(0xFF233D66),
    onPrimaryContainer = Color(0xFFDCE8FF),
    secondary = Color(0xFFB9C6DC),
    secondaryContainer = Color(0xFF27364D),
    onSecondaryContainer = Color(0xFFE0E9F8),
    background = Color(0xFF121A27),
    surface = Color(0xFF121A27),
    surfaceContainerLowest = Color(0xFF101722),
    surfaceContainerLow = Color(0xFF192332),
    surfaceContainer = Color(0xFF1E2A3C),
    surfaceContainerHigh = Color(0xFF253248),
    surfaceContainerHighest = Color(0xFF2D3C52),
    onSurface = Color(0xFFEEF3FC),
    onSurfaceVariant = Color(0xFFB0BFD5),
    outline = Color(0xFF8191AA),
    outlineVariant = Color(0xFF304057),
    inverseSurface = Color(0xFFE2EAF7),
    inverseOnSurface = Color(0xFF253249),
    inversePrimary = Color(0xFF1459C6),
    error = Color(0xFFFFB4AB),
)

private val defaults = Typography()
private fun TextStyle.withFontPadding() = copy(platformStyle = PlatformTextStyle(includeFontPadding = true))

private val typography = Typography(
    headlineMedium = defaults.headlineMedium.copy(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold).withFontPadding(),
    headlineSmall = defaults.headlineSmall.copy(fontSize = 24.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold).withFontPadding(),
    titleLarge = defaults.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold).withFontPadding(),
    titleMedium = defaults.titleMedium.copy(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold).withFontPadding(),
    bodyLarge = defaults.bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = defaults.bodyMedium.copy(lineHeight = 22.sp, letterSpacing = 0.sp),
    bodySmall = defaults.bodySmall.copy(lineHeight = 18.sp, letterSpacing = 0.sp),
    labelLarge = defaults.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelMedium = defaults.labelMedium.copy(lineHeight = 17.sp, letterSpacing = 0.sp),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

internal val ScreenGutter = 20.dp
internal val SectionGap = 20.dp
internal val ScreenPadding = PaddingValues(horizontal = ScreenGutter, vertical = 16.dp)

@Composable
internal fun LinktiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        typography = typography,
        shapes = shapes,
        content = content,
    )
}

internal val favoriteColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFF6CB72) else Color(0xFF825700)

@Composable
internal fun Section(
    divided: Boolean = false,
    emphasized: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (divided) HorizontalDivider(Modifier.padding(bottom = 16.dp))
        val background = if (emphasized) {
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large).padding(16.dp)
        } else Modifier
        Column(Modifier.fillMaxWidth().then(background), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(onClick, modifier, enabled, shape = MaterialTheme.shapes.medium, content = content)
}

@Composable
internal fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick, modifier, enabled, shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        content = content,
    )
}

@Composable
internal fun LinkField(
    value: String,
    onValueChange: (String) -> Unit,
    label: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = label, modifier = modifier,
        placeholder = placeholder, supportingText = supportingText, leadingIcon = leadingIcon,
        trailingIcon = trailingIcon, enabled = enabled, singleLine = singleLine, minLines = minLines,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, visualTransformation = visualTransformation,
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    )
}
