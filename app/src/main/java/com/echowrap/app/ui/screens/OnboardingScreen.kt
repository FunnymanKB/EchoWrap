package com.echowrap.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.echowrap.app.data.prefs.AccentPreset
import com.echowrap.app.ui.theme.EchoColors

@Composable
fun OnboardingScreen(
    initialName: String,
    selectedAccent: AccentPreset,
    onSelectAccent: (AccentPreset) -> Unit,
    onComplete: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }

    val pulseTransition = rememberInfiniteTransition(label = "thermalPulse")
    val drift by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EchoColors.BgDark)
    ) {
        // Subtle animated thermal glow backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(selectedAccent.hex).copy(alpha = 0.28f),
                        Color(0xFF8B5CF6).copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * (0.25f + 0.35f * drift), size.height * 0.18f),
                    radius = size.width * 0.85f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF4D6D).copy(alpha = 0.22f),
                        Color(0xFF22D3EE).copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * (0.8f - 0.3f * drift), size.height * 0.88f),
                    radius = size.width * 0.8f
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "ECHOWRAP",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentGreen,
                    fontWeight = FontWeight.Black
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "How would you like\nto be called?",
                    style = MaterialTheme.typography.headlineLarge,
                    color = EchoColors.TextPrimary
                )
                Text(
                    text = "We'll store your name locally on your device for your Wrapped stories and personal recaps. Zero internet required.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary
                )

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 40) name = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Enter your name (e.g. Anas)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EchoColors.AccentGreen,
                        unfocusedBorderColor = EchoColors.BorderSubtle,
                        focusedContainerColor = EchoColors.SurfaceCard,
                        unfocusedContainerColor = EchoColors.SurfaceCard
                    )
                )

                val previewName = name.trim().ifEmpty { "Listener" }
                Text(
                    text = "Wrapped preview: \"Buckle up, $previewName\"",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentMint
                )

                Spacer(Modifier.height(18.dp))

                Text(
                    text = "Pick your vibe",
                    style = MaterialTheme.typography.titleMedium,
                    color = EchoColors.TextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccentPreset.entries.forEach { preset ->
                        val isSelected = preset == selectedAccent
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(preset.hex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 0.dp,
                                    color = if (isSelected) EchoColors.TextPrimary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onSelectAccent(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = preset.label,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { onComplete(name.trim().ifEmpty { "Listener" }) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EchoColors.AccentGreen,
                    contentColor = EchoColors.OnAccent
                )
            ) {
                Text(
                    text = "Enter EchoWrap",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.size(8.dp))
                Icon(Icons.Rounded.ArrowForward, contentDescription = null)
            }
        }
    }
}
