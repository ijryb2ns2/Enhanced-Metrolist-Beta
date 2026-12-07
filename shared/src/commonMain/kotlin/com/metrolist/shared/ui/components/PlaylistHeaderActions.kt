@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_download
import com.metrolist.shared.generated.resources.add_to_favorites
import com.metrolist.shared.generated.resources.remove_from_favorites
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import org.jetbrains.compose.resources.stringResource

@Composable
fun PlaylistHeaderActions(
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    playLabel: String,
    shuffleLabel: String,
    showPlayback: Boolean,
    isFavorite: Boolean,
    onFavorite: (() -> Unit)?,
    buttonHeight: Dp,
    cardStyle: Boolean = false,
    onDownload: (() -> Unit)? = null,
    centered: Boolean = false,
) {
    val circleFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val circleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val activeFill = MaterialTheme.colorScheme.onSurface
    val activeTint = MaterialTheme.colorScheme.surface
    val inactiveTint = MaterialTheme.colorScheme.onSurface

    val actionsRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement =
                if (centered) {
                    Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                } else {
                    Arrangement.spacedBy(12.dp)
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showPlayback) {
                // Circular Shuffle button (圖2 editorial order: Shuffle circle → solid Play pill → secondary circles).
                Box(
                    modifier =
                        Modifier
                            .size(buttonHeight)
                            .clip(CircleShape)
                            .background(circleFill)
                            .border(0.5.dp, circleBorder, CircleShape)
                            .tvFocusHighlight(CircleShape)
                            .clickable(onClick = onShuffle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Rounded.Shuffle,
                        contentDescription = shuffleLabel,
                        tint = inactiveTint,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Prominent monochrome Play pill (black pill on Light Mode, white pill on Dark Mode).
                Row(
                    modifier =
                        Modifier
                            .then(if (centered) Modifier.weight(1f, fill = false).widthIn(min = 136.dp, max = 212.dp) else Modifier)
                            .height(buttonHeight)
                            .clip(CircleShape)
                            .background(activeFill)
                            .tvFocusHighlight(CircleShape)
                            .clickable(onClick = onPlayAll)
                            .padding(horizontal = if (centered) 28.dp else 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Default.PlayArrow,
                        contentDescription = null,
                        tint = activeTint,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = playLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = activeTint,
                        maxLines = 1,
                    )
                }
            }

            if (onFavorite != null) {
                Box(
                    modifier =
                        Modifier
                            .size(buttonHeight)
                            .clip(CircleShape)
                            .background(if (isFavorite) activeFill else circleFill)
                            .then(
                                if (!isFavorite) Modifier.border(0.5.dp, circleBorder, CircleShape) else Modifier,
                            ).tvFocusHighlight(CircleShape)
                            .clickable(onClick = onFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isFavorite) MetrolistIcons.Filled.Favorite else MetrolistIcons.Default.FavoriteBorder,
                        contentDescription =
                            stringResource(if (isFavorite) Res.string.remove_from_favorites else Res.string.add_to_favorites),
                        tint = if (isFavorite) activeTint else inactiveTint,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            if (onDownload != null) {
                Box(
                    modifier =
                        Modifier
                            .size(buttonHeight)
                            .clip(CircleShape)
                            .background(circleFill)
                            .border(0.5.dp, circleBorder, CircleShape)
                            .tvFocusHighlight(CircleShape)
                            .clickable(onClick = onDownload),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Outlined.Download,
                        contentDescription = stringResource(Res.string.action_download),
                        tint = inactiveTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    if (cardStyle) {
        val cardShape = RoundedCornerShape(16.dp)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                actionsRow()
            }
        }
    } else {
        actionsRow()
    }
}

@Composable
internal fun HeaderPlaybackButtons(
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    playLabel: String,
    shuffleLabel: String,
    buttonHeight: Dp,
    modifier: Modifier = Modifier,
    playFirst: Boolean = false,
    tonalShuffle: Boolean = false,
    enabled: Boolean = true,
) {
    val activeFill = MaterialTheme.colorScheme.onSurface
    val activeTint = MaterialTheme.colorScheme.surface
    val shuffleFill = MaterialTheme.colorScheme.surfaceContainerHigh
    val shuffleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val entries =
            if (playFirst) {
                listOf(
                    Triple(onPlayAll, MetrolistIcons.Default.PlayArrow, playLabel),
                    Triple(onShuffle, MetrolistIcons.Rounded.Shuffle, shuffleLabel),
                )
            } else {
                listOf(
                    Triple(onShuffle, MetrolistIcons.Rounded.Shuffle, shuffleLabel),
                    Triple(onPlayAll, MetrolistIcons.Default.PlayArrow, playLabel),
                )
            }
        entries.forEachIndexed { index, (callback, icon, label) ->
            val isPlay = (index == 0) == playFirst
            if (isPlay) {
                Row(
                    modifier =
                        Modifier
                            .height(buttonHeight)
                            .clip(CircleShape)
                            .background(activeFill)
                            .clickable(enabled = enabled, onClick = callback)
                            .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(icon, null, tint = activeTint, modifier = Modifier.size(20.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = activeTint,
                        maxLines = 1,
                    )
                }
            } else {
                Box(
                    modifier =
                        Modifier
                            .size(buttonHeight)
                            .clip(CircleShape)
                            .background(shuffleFill)
                            .border(0.5.dp, shuffleBorder, CircleShape)
                            .clickable(enabled = enabled, onClick = callback),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
