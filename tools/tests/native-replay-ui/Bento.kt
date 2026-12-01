package com.pricealert.dossier.ui.bento
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
enum class BentoButtonVariant { ACTION, VIOLET, GHOST, QUIET, ROSE }
@Composable fun BentoChip(text: String, modifier: Modifier = Modifier, active: Boolean = false, outline: Boolean = false, dot: Boolean = false, sm: Boolean = false, onClick: (() -> Unit)? = null) {}
@Composable fun BentoGlyph(name: String, modifier: Modifier = Modifier, size: Dp = 20.dp, tint: Color = Color(), decorated: Boolean = true) {}
@Composable fun BentoHint(text: String, modifier: Modifier = Modifier) {}
@Composable fun BentoLabel(text: String, modifier: Modifier = Modifier) {}
@Composable fun BentoInput(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    placeholder: String = "", password: Boolean = false, singleLine: Boolean = true, minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text, icon: String = "", error: Boolean = false, enabled: Boolean = true, compact: Boolean = false,
    trailing: (@Composable () -> Unit)? = null) {}
@Composable fun BentoPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, variant: BentoButtonVariant = BentoButtonVariant.ACTION,
    leadingIcon: String? = null, enabled: Boolean = true, leadingIconBare: Boolean = false) {}
@Composable fun BentoTickMark(modifier: Modifier = Modifier, size: Dp = 28.dp) {}
@Composable fun BentoSheet(title: String, eyebrow: String?, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {}
