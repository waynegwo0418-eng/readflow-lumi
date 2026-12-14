package com.huangder.lumibooks.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huangder.lumibooks.R
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.ui.components.LiquidGlassSegmentedControl
import com.huangder.lumibooks.ui.components.LiquidGlassSwitch
import com.huangder.lumibooks.ui.theme.AppColors
import com.huangder.lumibooks.ui.theme.AppRoundedCornerShape
import com.huangder.lumibooks.ui.theme.AppType

@Composable
internal fun ReadFlowReflowControls(
    settings: ReadFlowReflowSettings,
    onSettingsChange: (ReadFlowReflowSettings) -> Unit,
    eInkModeEnabled: Boolean = false,
    showHeader: Boolean = false,
    modifier: Modifier = Modifier
) {
    val modes = ReadFlowReflowMode.entries
    Column(modifier = modifier.fillMaxWidth()) {
        if (showHeader) {
            Text(
                text = stringResource(R.string.readflow_mode_title),
                fontSize = AppType.BodySmall,
                color = AppColors.TextPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.readflow_mode_hint),
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
        }
        LiquidGlassSegmentedControl(
            itemCount = modes.size,
            selectedIndex = settings.mode.ordinal,
            onSelected = { index ->
                onSettingsChange(settings.copy(mode = modes[index]))
            },
            modifier = Modifier.fillMaxWidth()
        ) { index, selected ->
            val labelRes = when (modes[index]) {
                ReadFlowReflowMode.ORIGINAL -> R.string.readflow_mode_original
                ReadFlowReflowMode.SENTENCE -> R.string.readflow_mode_sentence
                ReadFlowReflowMode.CASCADE -> R.string.readflow_mode_cascade
            }
            Text(
                text = stringResource(labelRes),
                fontSize = AppType.Footnote,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        AnimatedVisibility(
            visible = settings.isCascade,
            enter = if (eInkModeEnabled) EnterTransition.None else expandVertically(tween(200)) + fadeIn(tween(150)),
            exit = if (eInkModeEnabled) ExitTransition.None else shrinkVertically(tween(180)) + fadeOut(tween(100))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.readflow_rhythm_title),
                    fontSize = AppType.BodySmall,
                    color = AppColors.TextPrimary
                )
                Spacer(Modifier.height(8.dp))
                val rhythms = ReadFlowCascadeRhythm.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rhythms.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { rhythm ->
                                val selected = settings.rhythm == rhythm
                                val labelRes = when (rhythm) {
                                    ReadFlowCascadeRhythm.BALANCED -> R.string.readflow_rhythm_balanced
                                    ReadFlowCascadeRhythm.RELAXED -> R.string.readflow_rhythm_relaxed
                                    ReadFlowCascadeRhythm.WIDE -> R.string.readflow_rhythm_wide
                                    ReadFlowCascadeRhythm.EXPANSIVE -> R.string.readflow_rhythm_expansive
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(AppRoundedCornerShape(10.dp))
                                        .background(if (selected) AppColors.Accent.copy(alpha = 0.14f) else AppColors.BgGray)
                                        .then(
                                            if (selected) {
                                                Modifier.border(1.dp, AppColors.Accent, AppRoundedCornerShape(10.dp))
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable(
                                            indication = null,
                                            interactionSource = remember { MutableInteractionSource() }
                                        ) {
                                            onSettingsChange(settings.copy(rhythm = rhythm))
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        fontSize = AppType.Caption,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) AppColors.Accent else AppColors.TextPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.readflow_cascade_indent),
                            fontSize = AppType.BodySmall,
                            color = AppColors.TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.readflow_cascade_indent_hint),
                            fontSize = AppType.Caption,
                            color = AppColors.TextSecondary
                        )
                    }
                    LiquidGlassSwitch(
                        checked = settings.cascadeIndent,
                        onCheckedChange = { checked ->
                            onSettingsChange(settings.copy(cascadeIndent = checked))
                        }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = settings.isActive,
            enter = if (eInkModeEnabled) EnterTransition.None else expandVertically(tween(200)) + fadeIn(tween(150)),
            exit = if (eInkModeEnabled) ExitTransition.None else shrinkVertically(tween(180)) + fadeOut(tween(100))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.readflow_para_marker_title),
                    fontSize = AppType.BodySmall,
                    color = AppColors.TextPrimary
                )
                Spacer(Modifier.height(8.dp))
                val markers = ReadFlowParaMarkerStyle.entries
                LiquidGlassSegmentedControl(
                    itemCount = markers.size,
                    selectedIndex = settings.paraMarkerStyle.ordinal,
                    onSelected = { index ->
                        onSettingsChange(settings.copy(paraMarkerStyle = markers[index]))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { index, selected ->
                    val labelRes = when (markers[index]) {
                        ReadFlowParaMarkerStyle.BAR -> R.string.readflow_para_marker_bar
                        ReadFlowParaMarkerStyle.DOT -> R.string.readflow_para_marker_dot
                        ReadFlowParaMarkerStyle.DIVIDER -> R.string.readflow_para_marker_divider
                        ReadFlowParaMarkerStyle.NONE -> R.string.readflow_para_marker_none
                    }
                    Text(
                        text = stringResource(labelRes),
                        fontSize = AppType.Footnote,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
