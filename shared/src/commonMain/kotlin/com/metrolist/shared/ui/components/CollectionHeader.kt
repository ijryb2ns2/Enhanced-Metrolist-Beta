package com.metrolist.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.go_back
import com.metrolist.shared.generated.resources.more_options
import com.metrolist.shared.generated.resources.search
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.navigationPopupSource
import com.metrolist.shared.ui.theme.uiEnhanced
import com.metrolist.shared.ui.tv.tvFocusHighlight
import org.jetbrains.compose.resources.stringResource

val CollectionHeaderHorizontalPadding = 16.dp

internal fun mediumCollectionArtworkSize(
    contentWidth: Dp,
    contentHeight: Dp,
): Dp =
    minOf(
        256.dp,
        (contentWidth - CollectionHeaderHorizontalPadding * 2 - 24.dp) * 0.4f,
        // Lazy headers have unbounded height; use the viewport to leave room for songs.
        contentHeight.coerceAtLeast(0.dp) * 0.4f,
    )

fun collectionCoverShape(): RoundedCornerShape = RoundedCornerShape(uiEnhanced(8.dp, 28.dp))

fun collectionInfoCardShape(): RoundedCornerShape = RoundedCornerShape(uiEnhanced(8.dp, 20.dp))

@Composable
internal fun CollectionHeader(
    isWide: Boolean,
    isMedium: Boolean,
    modifier: Modifier = Modifier,
    mediumArtworkSize: Dp = 176.dp,
    fullBleedTop: Boolean = false,
    editorial: Boolean = false,
    artwork: @Composable (Modifier, Dp) -> Unit,
    actions: @Composable (() -> Unit)? = null,
    descriptionSlot: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (editorial) {
        val horizontalPadding =
            when {
                isWide -> 28.dp
                isMedium -> 20.dp
                else -> CollectionHeaderHorizontalPadding
            }
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
                    .padding(top = if (isWide || isMedium) 12.dp else 8.dp, bottom = 18.dp),
        ) {
            if (isWide || isMedium) {
                val coverSize = if (isWide) 232.dp else maxOf(mediumArtworkSize, 184.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 28.dp else 22.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    artwork(Modifier.size(coverSize), 16.dp)
                    Column(
                        modifier = Modifier.weight(1f).padding(bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        content()
                        actions?.let {
                            Spacer(Modifier.height(14.dp))
                            it()
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    artwork(
                        Modifier
                            .fillMaxWidth(0.68f)
                            .widthIn(max = 264.dp)
                            .aspectRatio(1f),
                        16.dp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        content = content,
                    )
                    actions?.let {
                        Spacer(Modifier.height(18.dp))
                        it()
                    }
                }
            }
            descriptionSlot?.let { slot ->
                Spacer(Modifier.height(if (isWide || isMedium) 18.dp else 16.dp))
                slot()
            }
        }
        return
    }
    val headerModifier =
        when {
            isWide -> Modifier.fillMaxWidth()
            fullBleedTop && isMedium -> Modifier.fillMaxWidth().padding(bottom = 16.dp)
            fullBleedTop -> Modifier.fillMaxWidth().padding(bottom = 8.dp)
            isMedium -> Modifier.fillMaxWidth().padding(horizontal = CollectionHeaderHorizontalPadding, vertical = 16.dp)
            else -> Modifier.fillMaxWidth().padding(horizontal = CollectionHeaderHorizontalPadding).padding(vertical = 8.dp)
        }
    val bodyPadding =
        if (isWide) {
            Modifier.padding(start = 24.dp)
        } else {
            Modifier.padding(horizontal = CollectionHeaderHorizontalPadding)
        }
    Column(modifier.then(headerModifier)) {
        if (fullBleedTop) {
            Box(Modifier.fillMaxWidth()) {
                val aspect = if (isMedium && !isWide) 1.85f else 1f
                artwork(Modifier.fillMaxWidth().aspectRatio(aspect), 0.dp)
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.22f),
                                0.20f to Color.Transparent,
                            ),
                        ),
                )
            }
            Spacer(Modifier.height(16.dp))
            CollectionInfoCard(bodyPadding, content)
        } else if (isMedium && !isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                artwork(Modifier.size(mediumArtworkSize), uiEnhanced(8.dp, 16.dp))
                CollectionInfoCard(Modifier.weight(1f), content)
            }
        } else {
            artwork(Modifier.fillMaxWidth().aspectRatio(1f), uiEnhanced(8.dp, if (isWide) 20.dp else 28.dp))
            Spacer(Modifier.height(16.dp))
            CollectionInfoCard(content = content)
        }
        actions?.let {
            Spacer(Modifier.height(16.dp))
            if (fullBleedTop) {
                Box(bodyPadding) { it() }
            } else {
                it()
            }
        }
    }
}

@Composable
fun CollectionInfoCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = collectionInfoCardShape(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailBackButton(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    IconButton(
        onClick = onBackClick,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp).then(modifier).tvFocusHighlight(CircleShape),
        shapes = IconButtonDefaults.shapes(),
    ) {
        Icon(
            MetrolistIcons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(Res.string.go_back),
            tint = tint,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollectionHeaderNavigation(
    onBackClick: (() -> Unit)?,
    onMoreOptions: (() -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    selectionControls: (@Composable () -> Unit)? = null,
    chromeAutoHide: Boolean = false,
    overlayChrome: Boolean = false,
    reserveTopSpace: Boolean = false,
    chromeScrimVisible: Boolean = false,
    moreOverArtwork: Boolean = true,
    topInset: Dp = 0.dp,
    onSearchClick: (() -> Unit)? = null,
    floatingEditorialChrome: Boolean = false,
    content: @Composable () -> Unit,
) {
    var chromeVisible by remember { mutableStateOf(true) }
    val chromeScrollConnection =
        remember(chromeAutoHide) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (chromeAutoHide) {
                        when {
                            available.y < -8f -> chromeVisible = false
                            available.y > 8f -> chromeVisible = true
                        }
                    }
                    return Offset.Zero
                }
            }
        }
    val chromeTopPadding by
        animateDpAsState(
            targetValue =
                when {
                    onBackClick == null -> 0.dp
                    overlayChrome -> if (reserveTopSpace) topInset + 64.dp else 0.dp
                    !chromeAutoHide || chromeVisible -> 64.dp
                    else -> 0.dp
                },
            label = "collectionChromeTopPadding",
        )
    val scrimAlpha by
        animateFloatAsState(
            targetValue = if (overlayChrome && (chromeScrimVisible || reserveTopSpace)) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "collectionChromeScrimAlpha",
        )
    Box(Modifier.fillMaxSize().nestedScroll(chromeScrollConnection)) {
        if (selectionControls != null) {
            Column(Modifier.fillMaxSize()) {
                Box(if (overlayChrome && topInset > 0.dp) Modifier.padding(top = topInset) else Modifier) {
                    selectionControls()
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            }
        } else {
            Box(Modifier.padding(top = chromeTopPadding)) { content() }
            if (onBackClick != null) {
                AnimatedVisibility(
                    visible = !chromeAutoHide || chromeVisible || reserveTopSpace,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                ) {
                    val surfaceColor = MaterialTheme.colorScheme.surface
                    val pillFill = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
                    val pillBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                    if (floatingEditorialChrome) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .drawBehind { drawRect(surfaceColor, alpha = scrimAlpha) }
                                .padding(top = if (overlayChrome) topInset else 0.dp)
                                .height(60.dp),
                        ) {
                            if (title != null) {
                                Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.CenterStart) { title() }
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 16.dp)
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(pillFill)
                                        .border(0.5.dp, pillBorder, CircleShape)
                                        .tvFocusHighlight(CircleShape)
                                        .clickable(onClick = onBackClick),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.Filled.ChevronLeft,
                                    contentDescription = stringResource(Res.string.go_back),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            if (onSearchClick != null || onMoreOptions != null) {
                                Row(
                                    modifier =
                                        Modifier
                                            .align(Alignment.CenterEnd)
                                            .padding(end = 16.dp)
                                            .height(40.dp)
                                            .clip(CircleShape)
                                            .background(pillFill)
                                            .border(0.5.dp, pillBorder, CircleShape),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (onSearchClick != null) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(width = if (onMoreOptions != null) 42.dp else 40.dp, height = 40.dp)
                                                    .clip(CircleShape)
                                                    .tvFocusHighlight(CircleShape)
                                                    .clickable(onClick = onSearchClick),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = MetrolistIcons.Default.Search,
                                                contentDescription = stringResource(Res.string.search),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                    if (onSearchClick != null && onMoreOptions != null) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .width(0.5.dp)
                                                    .height(18.dp)
                                                    .background(pillBorder),
                                        )
                                    }
                                    if (onMoreOptions != null) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .size(width = if (onSearchClick != null) 42.dp else 40.dp, height = 40.dp)
                                                    .clip(CircleShape)
                                                    .tvFocusHighlight(CircleShape)
                                                    .navigationPopupSource()
                                                    .clickable(onClick = onMoreOptions),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = MetrolistIcons.Filled.MoreHoriz,
                                                contentDescription = stringResource(Res.string.more_options),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (scrimAlpha > 0.02f) {
                                HorizontalDivider(
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f * scrimAlpha),
                                )
                            }
                        }
                    } else {
                        val backTint =
                            if (overlayChrome) {
                                lerp(Color.White, MaterialTheme.colorScheme.onSurface, scrimAlpha)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        val backModifier =
                            if (overlayChrome) {
                                Modifier.drawBehind { drawCircle(Color.Black, alpha = 0.4f * (1f - scrimAlpha)) }
                            } else {
                                Modifier
                            }
                        val styleMoreOverArtwork = overlayChrome && moreOverArtwork
                        val moreTint =
                            if (styleMoreOverArtwork) {
                                lerp(Color.White, MaterialTheme.colorScheme.onSurface, scrimAlpha)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        val moreModifier =
                            if (styleMoreOverArtwork) {
                                Modifier.drawBehind { drawCircle(Color.Black, alpha = 0.4f * (1f - scrimAlpha)) }
                            } else {
                                Modifier
                            }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    if (overlayChrome) {
                                        Modifier.drawBehind { drawRect(surfaceColor, alpha = scrimAlpha) }.padding(top = topInset)
                                    } else {
                                        Modifier
                                    },
                                ).height(64.dp),
                        ) {
                            if (title != null) {
                                Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.CenterStart) { title() }
                            }
                            DetailBackButton(onBackClick, modifier = backModifier, tint = backTint)
                            if (onMoreOptions != null) {
                                IconButton(
                                    onClick = onMoreOptions,
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(end = 8.dp, top = 8.dp)
                                            .then(moreModifier)
                                            .tvFocusHighlight(CircleShape)
                                            .navigationPopupSource(),
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        MetrolistIcons.Default.MoreVert,
                                        stringResource(Res.string.more_options),
                                        tint = moreTint,
                                    )
                                }
                            }
                        }
                    }
                }
                if (chromeAutoHide && !chromeVisible && !reserveTopSpace) {
                    // Re-trigger: while the bar is hidden, tapping the bare top edge brings it back.
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .height(48.dp)
                            .clickable(interactionSource = null, indication = null) { chromeVisible = true },
                    )
                }
            }
        }
    }
}
