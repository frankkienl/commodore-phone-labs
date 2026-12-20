package nl.frankkie.commodorephonelabs.leds

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import nl.frankkie.commodorephonelabs.R
import nl.frankkie.commodorephonelabs.ui.theme.CommodorePhoneLabsTheme
import kotlin.math.roundToInt

class LedsActivity : ComponentActivity() {

    private lateinit var controller: LedsController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller = LedsController(scope = lifecycleScope)
        controller.refreshDiagnostics()

        setContent {
            CommodorePhoneLabsTheme {
                LedsScreen(
                    state = controller.uiState,
                    onRefreshDiagnostics = { controller.refreshDiagnostics() },
                    onDismissDiagnostics = { controller.dismissDiagnostics() },
                    onSetChannelBrightness = { channel, brightness ->
                        controller.setChannelBrightness(channel, brightness)
                    },
                    onToggleChannel = { channel -> controller.toggleChannel(channel) },
                    onTurnAllOn = { brightness -> controller.turnAllOn(brightness) },
                    onTurnAllOff = { controller.turnAllOff() },
                    onToggleAnimation = { animation -> controller.startOrToggleAnimation(animation) },
                    onStopAnimation = { controller.stopAnimation(turnOff = true) },
                    onSetAnimationSpeed = { speed -> controller.setAnimationSpeed(speed) }
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        controller.onActivityStop()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedsScreen(
    state: LedsUiState,
    onRefreshDiagnostics: () -> Unit,
    onDismissDiagnostics: () -> Unit,
    onSetChannelBrightness: (LedChannel, Int) -> Unit,
    onToggleChannel: (LedChannel) -> Unit,
    onTurnAllOn: (Int) -> Unit,
    onTurnAllOff: () -> Unit,
    onToggleAnimation: (LedAnimation) -> Unit,
    onStopAnimation: () -> Unit,
    onSetAnimationSpeed: (Float) -> Unit
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Commodore LEDs",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    TextButton(
                        onClick = onRefreshDiagnostics,
                        enabled = !state.isCheckingHardware
                    ) {
                        Text("Test")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val cardModifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)

            if (state.diagnostics?.isVisible == true) {
                HardwareStatusCard(
                    state = state,
                    onDismissDiagnostics = onDismissDiagnostics,
                    onRefreshDiagnostics = onRefreshDiagnostics,
                    modifier = cardModifier
                )
            }

            LedPreviewAndQuickActionsCard(
                brightnessByChannel = state.brightnessByChannel,
                activeAnimation = state.activeAnimation,
                onToggleChannel = onToggleChannel,
                onTurnAllOn = onTurnAllOn,
                onTurnAllOff = onTurnAllOff,
                modifier = cardModifier
            )

            LedSlidersCard(
                brightnessByChannel = state.brightnessByChannel,
                onSetChannelBrightness = onSetChannelBrightness,
                onToggleChannel = onToggleChannel,
                modifier = cardModifier
            )

            AnimationsCard(
                activeAnimation = state.activeAnimation,
                animationSpeed = state.animationSpeed,
                onToggleAnimation = onToggleAnimation,
                onStopAnimation = onStopAnimation,
                onSetAnimationSpeed = onSetAnimationSpeed,
                modifier = cardModifier
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HardwareStatusCard(
    state: LedsUiState,
    onRefreshDiagnostics: () -> Unit,
    onDismissDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val diagnostics = state.diagnostics

    val hasError = state.lastError != null ||
            (diagnostics != null && diagnostics.status != HardwareStatus.READY && state.hardwareWriteSucceeded != true)

    val containerColor = when {
        state.isCheckingHardware -> MaterialTheme.colorScheme.surfaceContainerLow
        state.hardwareWriteSucceeded == true && state.lastError == null ->
            MaterialTheme.colorScheme.secondaryContainer

        hasError -> MaterialTheme.colorScheme.errorContainer
        diagnostics?.status == HardwareStatus.READY -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val contentColor = when {
        state.isCheckingHardware -> MaterialTheme.colorScheme.onSurface
        state.hardwareWriteSucceeded == true && state.lastError == null ->
            MaterialTheme.colorScheme.onSecondaryContainer

        hasError -> MaterialTheme.colorScheme.onErrorContainer
        diagnostics?.status == HardwareStatus.READY -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    ElevatedCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val title = when {
                    state.isCheckingHardware -> "Hardware controleren..."
                    state.lastError != null -> "Schrijven naar LEDs mislukt"
                    state.hardwareWriteSucceeded == true -> "LED-aansturing actief"
                    diagnostics?.status == HardwareStatus.READY -> "AW91xxx driver gereed"
                    diagnostics?.status == HardwareStatus.PERMISSION_DENIED -> "Geen schrijfrechten op sysfs"
                    else -> "LED-hardware niet beschikbaar"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (state.isCheckingHardware) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                }
                IconButton(onClick = onDismissDiagnostics) {
                    Icon(
                        painter = painterResource(R.drawable.close_small),
                        contentDescription = "close"
                    )
                }
            }

            if (state.lastError != null) {
                Text(
                    text = state.lastError,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!state.lastErrorDetail.isNullOrBlank()) {
                    Text(
                        text = state.lastErrorDetail,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else if (diagnostics != null) {
                Text(
                    text = diagnostics.summary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (diagnostics?.hint != null) {
                Text(
                    text = diagnostics.hint,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { showDetails = !showDetails },
                    colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
                ) {
                    Text(if (showDetails) "Verberg details" else "Hardware-details")
                }
                TextButton(
                    onClick = onRefreshDiagnostics,
                    enabled = !state.isCheckingHardware,
                    colors = ButtonDefaults.textButtonColors(contentColor = contentColor)
                ) {
                    Text("Opnieuw testen")
                }
            }

            if (showDetails && diagnostics != null) {
                HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DiagnosticRow("Driver-pad", diagnostics.driverPath)
                    DiagnosticRow("Reg-bestand", diagnostics.regPath)
                    DiagnosticRow(
                        "Status",
                        "map=${yesNo(diagnostics.driverDirExists)}, " +
                                "reg=${yesNo(diagnostics.regFileExists)}, " +
                                "r=${yesNo(diagnostics.regReadable)}, " +
                                "w=${yesNo(diagnostics.regWritable)}"
                    )
                    DiagnosticRow(
                        "hwen",
                        if (diagnostics.hwenFileExists) {
                            diagnostics.hwenValue ?: "onleesbaar"
                        } else {
                            "niet gevonden"
                        }
                    )
                    DiagnosticRow(
                        "/sys/class/leds",
                        if (!diagnostics.sysLedsExists) {
                            "niet beschikbaar"
                        } else if (diagnostics.availableSysLeds.isEmpty()) {
                            "leeg of niet leesbaar"
                        } else {
                            diagnostics.availableSysLeds.joinToString(", ")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun LedPreviewAndQuickActionsCard(
    brightnessByChannel: Map<LedChannel, Int>,
    activeAnimation: LedAnimation?,
    onToggleChannel: (LedChannel) -> Unit,
    onTurnAllOn: (Int) -> Unit,
    onTurnAllOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Commodore-regenboog",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (activeAnimation != null) {
                    Text(
                        text = activeAnimation.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF15161A))
                    .padding(vertical = 6.dp, horizontal = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (channel in LedChannel.entries) {
                        val brightness = brightnessByChannel[channel] ?: 0
                        LedIndicator(
                            channel = channel,
                            brightness = brightness,
                            onClick = { onToggleChannel(channel) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onTurnAllOn(LedChannel.MAX_BRIGHTNESS) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Aan", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { onTurnAllOn(128) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("50%", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onTurnAllOff,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Uit", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LedIndicator(
    channel: LedChannel,
    brightness: Int,
    onClick: () -> Unit
) {
    val baseColor = Color(channel.argbColor)
    val intensity = (brightness.coerceIn(0, 255)) / 255f
    val coreAlpha = 0.16f + intensity * 0.84f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp)
        ) {
            if (intensity > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    baseColor.copy(alpha = 0.65f * intensity),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(baseColor.copy(alpha = coreAlpha))
                    .border(
                        width = 1.5.dp,
                        color = if (intensity > 0.05f) {
                            Color.White.copy(alpha = 0.35f + intensity * 0.55f)
                        } else {
                            baseColor.copy(alpha = 0.45f)
                        },
                        shape = CircleShape
                    )
            )
        }
        Text(
            text = channel.displayName,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = Color(0xFFDADCE0)
        )
        Text(
            text = "${(intensity * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFF9AA0A6)
        )
    }
}

@Composable
private fun LedSlidersCard(
    brightnessByChannel: Map<LedChannel, Int>,
    onSetChannelBrightness: (LedChannel, Int) -> Unit,
    onToggleChannel: (LedChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Handmatige aansturing",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Schuif per kleur (0–255) of tik op een LED om aan/uit te schakelen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(2.dp))

            LedChannel.entries.forEachIndexed { index, channel ->
                val brightness = brightnessByChannel[channel] ?: 0
                val ledColor = Color(channel.argbColor)

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleChannel(channel) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(ledColor.copy(alpha = 0.25f + (brightness / 255f) * 0.75f))
                                    .border(1.dp, ledColor, CircleShape)
                            )
                            Text(
                                text = channel.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = channel.registerHex,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "%3d (0x%02x)".format(brightness, brightness),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Slider(
                        value = brightness.toFloat(),
                        onValueChange = { value ->
                            onSetChannelBrightness(channel, value.roundToInt())
                        },
                        valueRange = 0f..255f,
                        colors = SliderDefaults.colors(
                            thumbColor = ledColor,
                            activeTrackColor = ledColor,
                            inactiveTrackColor = ledColor.copy(alpha = 0.22f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (index < LedChannel.entries.lastIndex) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimationsCard(
    activeAnimation: LedAnimation?,
    animationSpeed: Float,
    onToggleAnimation: (LedAnimation) -> Unit,
    onStopAnimation: () -> Unit,
    onSetAnimationSpeed: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Animaties",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (activeAnimation != null) {
                    TextButton(onClick = onStopAnimation) {
                        Text("Stop")
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (animation in LedAnimation.entries) {
                    val isSelected = activeAnimation == animation
                    if (isSelected) {
                        Button(onClick = { onToggleAnimation(animation) }) {
                            Text(animation.displayName)
                        }
                    } else {
                        OutlinedButton(onClick = { onToggleAnimation(animation) }) {
                            Text(animation.displayName)
                        }
                    }
                }
            }

            if (activeAnimation != null) {
                Text(
                    text = activeAnimation.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Snelheid",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "%.1fx".format(animationSpeed),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = animationSpeed,
                    onValueChange = onSetAnimationSpeed,
                    valueRange = 0.4f..2.5f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun yesNo(flag: Boolean): String = if (flag) "ja" else "nee"
