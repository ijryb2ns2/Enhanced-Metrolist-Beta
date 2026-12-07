package com.metrolist.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun GroupedListItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isCurrent: Boolean = false,
    cardStyle: Boolean = false,
    flatDivider: Boolean = false,
    dividerStartIndent: Dp = 44.dp,
    content: @Composable () -> Unit,
) {
    if (flatDivider) {
        val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        val rowBg =
            when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> Color.Transparent
            }
        Column(modifier = modifier.fillMaxWidth()) {
            if (index == 0) {
                HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(rowBg),
            ) {
                content()
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = if (index < count - 1) dividerStartIndent else 0.dp),
                thickness = 0.5.dp,
                color = dividerColor,
            )
        }
        return
    }
    val topRadius = if (index == 0) 16.dp else 4.dp
    val bottomRadius = if (index == count - 1) 16.dp else 4.dp
    val cardShape = RoundedCornerShape(14.dp)

    val colors =
        animateCurrentSongColors(
            isCurrent = isCurrent,
            container =
                when {
                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                    cardStyle -> MaterialTheme.colorScheme.surfaceContainerLow
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
        )

    val gap =
        when {
            cardStyle -> 8.dp
            index < count - 1 -> 3.dp
            else -> 0.dp
        }
    Box(modifier.padding(bottom = gap)) {
        Surface(
            modifier = if (cardStyle) Modifier.fillMaxWidth().shadow(1.5.dp, cardShape) else Modifier.fillMaxWidth(),
            shape =
                when {
                    cardStyle -> {
                        cardShape
                    }

                    isCurrent -> {
                        CircleShape
                    }

                    else -> {
                        RoundedCornerShape(
                            topStart = topRadius,
                            topEnd = topRadius,
                            bottomStart = bottomRadius,
                            bottomEnd = bottomRadius,
                        )
                    }
                },
            color = colors.container,
            content = content,
        )
    }
}
