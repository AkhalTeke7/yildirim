package com.pricealert.dossier.ui.components
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
@Composable fun DossierButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {}
@Composable fun DossierTextField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, placeholder: String = "") {}
