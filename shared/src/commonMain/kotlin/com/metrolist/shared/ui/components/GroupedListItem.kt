package com.metrolist.shared.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp

@Composable
fun GroupedListItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isCurrent: Boolean = false,
    cardStyle: Boolean = false,
    content: @Composable () -> Unit,
) {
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
