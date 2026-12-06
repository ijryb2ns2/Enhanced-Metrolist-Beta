@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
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
) {
    val actionsRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showPlayback) {
                HeaderPlaybackButtons(onPlayAll, onShuffle, playLabel, shuffleLabel, buttonHeight, Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onFavorite != null) {
                ToggleButton(
                    checked = isFavorite,
                    onCheckedChange = { onFavorite() },
                    modifier = Modifier.height(buttonHeight).width(48.dp).tvFocusHighlight(CircleShape),
                    shapes =
                        ToggleButtonShapes(
                            shape = CircleShape,
                            pressedShape = CircleShape,
                            checkedShape = CircleShape,
                        ),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(
                        if (isFavorite) MetrolistIcons.Filled.Favorite else MetrolistIcons.Default.FavoriteBorder,
                        stringResource(if (isFavorite) Res.string.remove_from_favorites else Res.string.add_to_favorites),
                        Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    if (cardStyle) {
        val cardShape = RoundedCornerShape(16.dp)
        Surface(
            modifier = Modifier.fillMaxWidth().shadow(2.dp, cardShape),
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
                // Reference format: a solid white pill carrying the play glyph and its label.
                Row(
                    modifier =
                        Modifier
                            .height(buttonHeight)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .clickable(enabled = enabled, onClick = callback)
                            .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(icon, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, color = Color.Black, maxLines = 1)
                }
            } else {
                Box(
                    modifier =
                        Modifier
                            .size(buttonHeight)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(enabled = enabled, onClick = callback),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
