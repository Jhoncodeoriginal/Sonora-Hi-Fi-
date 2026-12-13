package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioDspSettings
import com.example.model.EqConstants
import com.example.model.EqPreset
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    dspSettings: AudioDspSettings,
    presets: List<EqPreset>,
    onClose: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onBandChanged: (Int, Float) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    onBassBoostChanged: (Int) -> Unit,
    onVirtualizerChanged: (Int) -> Unit,
    onBalanceChanged: (Float) -> Unit,
    onCrossfadeChanged: (Int) -> Unit
) {
    BackHandler(onBack = onClose)
    var showSaveDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("eq_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.eq_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = dspSettings.equalizerEnabled,
                    onCheckedChange = onToggleEq,
                    modifier = Modifier.testTag("eq_master_switch")
                )
            }

            // Preset selector & save custom profile button
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.eq_presets),
                        style = MaterialTheme.typography.titleMedium
                    )
                    OutlinedButton(
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.testTag("eq_save_preset_btn")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.eq_save_custom))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = dspSettings.selectedPresetId == preset.id,
                            onClick = { onSelectPreset(preset) },
                            label = { Text(preset.name) },
                            trailingIcon = if (preset.isCustom) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier
                                            .size(16.dp)
                                            .pointerInput(preset.id) {
                                                detectTapGestures { onDeleteCustomPreset(preset.id) }
                                            }
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("eq_preset_${preset.id}")
                        )
                    }
                }
            }

            // 10-Band Graphic Equalizer Board with Live Curve Visualization
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "+12 dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "10 BANDAS · DYNAMICS DSP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "-12 dB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                    ) {
                        val curveColor = if (dspSettings.equalizerEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        }
                        val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)

                        // Frequency response curve background
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val centerY = size.height / 2f
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, centerY),
                                end = Offset(size.width, centerY),
                                strokeWidth = 2f
                            )
                            val bandStep = size.width / 10f
                            val path = Path()
                            val fillPath = Path()
                            dspSettings.bandLevelsDb.forEachIndexed { idx, db ->
                                val x = bandStep * idx + bandStep / 2f
                                val norm = ((12f - db.coerceIn(-12f, 12f)) / 24f).coerceIn(0f, 1f)
                                val y = norm * size.height
                                if (idx == 0) {
                                    path.moveTo(x, y)
                                    fillPath.moveTo(x, size.height)
                                    fillPath.lineTo(x, y)
                                } else {
                                    path.lineTo(x, y)
                                    fillPath.lineTo(x, y)
                                }
                            }
                            fillPath.lineTo(size.width - bandStep / 2f, size.height)
                            fillPath.close()

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        curveColor.copy(alpha = 0.22f),
                                        curveColor.copy(alpha = 0.0f)
                                    )
                                )
                            )
                            drawPath(
                                path = path,
                                color = curveColor,
                                style = Stroke(width = 4f, cap = StrokeCap.Round)
                            )
                        }

                        // 10 Interactive Vertical Faders
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            for (i in 0 until 10) {
                                val db = dspSettings.bandLevelsDb.getOrElse(i) { 0f }
                                VerticalEqFader(
                                    gainDb = db,
                                    enabled = dspSettings.equalizerEnabled,
                                    onGainChange = { newDb -> onBandChanged(i, newDb) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("eq_band_$i")
                                )
                            }
                        }
                    }

                    // Frequency & Gain Readouts
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        for (i in 0 until 10) {
                            val db = dspSettings.bandLevelsDb.getOrElse(i) { 0f }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = EqConstants.BAND_LABELS[i],
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (db >= 0f) "+${db.roundToInt()}" else "${db.roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Bass Boost, Virtualizer & Stereo Channel Balance Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Bass Boost
                    DspSliderRow(
                        icon = Icons.Rounded.Speaker,
                        label = stringResource(R.string.eq_bass_boost),
                        valueText = "${dspSettings.bassBoostStrength / 10}%",
                        value = dspSettings.bassBoostStrength.toFloat(),
                        valueRange = 0f..1000f,
                        onValueChange = { onBassBoostChanged(it.roundToInt()) },
                        testTag = "eq_bass_boost_slider"
                    )

                    // Virtualizer
                    DspSliderRow(
                        icon = Icons.Rounded.SpatialAudio,
                        label = stringResource(R.string.eq_virtualizer),
                        valueText = "${dspSettings.virtualizerStrength / 10}%",
                        value = dspSettings.virtualizerStrength.toFloat(),
                        valueRange = 0f..1000f,
                        onValueChange = { onVirtualizerChanged(it.roundToInt()) },
                        testTag = "eq_virtualizer_slider"
                    )

                    // Stereo L/R Balance
                    val balanceText = when {
                        abs(dspSettings.channelBalance) < 0.04f -> "Centro"
                        dspSettings.channelBalance < 0f -> "Izq ${(-dspSettings.channelBalance * 100).roundToInt()}%"
                        else -> "Der ${(dspSettings.channelBalance * 100).roundToInt()}%"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.eq_balance),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = balanceText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (abs(dspSettings.channelBalance) >= 0.04f) {
                                    TextButton(onClick = { onBalanceChanged(0f) }) {
                                        Text("Centrar")
                                    }
                                }
                            }
                        }
                        Slider(
                            value = dspSettings.channelBalance,
                            onValueChange = onBalanceChanged,
                            valueRange = -1f..1f,
                            modifier = Modifier.testTag("eq_balance_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("L", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("C", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("R", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Gapless & Crossfade Card (0 to 12 seconds)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val crossfadeLabel = if (dspSettings.crossfadeSeconds == 0) {
                        stringResource(R.string.eq_gapless_active)
                    } else {
                        "${dspSettings.crossfadeSeconds} s"
                    }
                    DspSliderRow(
                        icon = Icons.Rounded.GraphicEq,
                        label = stringResource(R.string.eq_crossfade),
                        valueText = crossfadeLabel,
                        value = dspSettings.crossfadeSeconds.toFloat(),
                        valueRange = 0f..12f,
                        steps = 11,
                        onValueChange = { onCrossfadeChanged(it.roundToInt()) },
                        testTag = "eq_crossfade_slider"
                    )
                    Text(
                        text = "0s activa reproducción pura sin pausas (Gapless). De 1s a 12s realiza fundido cruzado dual-deck.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showSaveDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(stringResource(R.string.eq_save_custom)) },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text(stringResource(R.string.eq_custom_name_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("eq_custom_preset_name")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (presetName.isNotBlank()) {
                            onSaveCustomPreset(presetName)
                            showSaveDialog = false
                        }
                    },
                    enabled = presetName.isNotBlank(),
                    modifier = Modifier.testTag("eq_custom_preset_confirm")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun VerticalEqFader(
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)

    Box(
        modifier = modifier
            .pointerInput(enabled) {
                detectTapGestures { offset ->
                    val fraction = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                    onGainChange((fraction * 24f) - 12f)
                }
            }
            .pointerInput(enabled) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val fraction = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                    onGainChange((fraction * 24f) - 12f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val padY = 14f
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val norm = ((12f - gainDb.coerceIn(-12f, 12f)) / 24f).coerceIn(0f, 1f)
            val thumbY = padY + norm * usableH
            val midY = size.height / 2f

            // Background rail
            drawLine(
                color = trackColor,
                start = Offset(centerX, padY),
                end = Offset(centerX, size.height - padY),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            // Active fill from 0 dB center to thumb
            drawLine(
                color = activeColor,
                start = Offset(centerX, midY),
                end = Offset(centerX, thumbY),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )
            // Thumb knob
            drawCircle(
                color = activeColor,
                radius = 11f,
                center = Offset(centerX, thumbY)
            )
        }
    }
}

@Composable
private fun DspSliderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(text = label, style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.testTag(testTag)
        )
    }
}
