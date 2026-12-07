@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.edit_playlist
import com.metrolist.shared.generated.resources.show_less
import com.metrolist.shared.generated.resources.show_more
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.playback.retainPlaybackKeyFocus
import com.metrolist.shared.utils.highResolutionArtworkUrl
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun PlaylistHeader(
    playlist: PlaylistItem?,
    onEdit: (() -> Unit)? = null,
    cover: DrawableResource? = null,
    previewThumbnail: String? = null,
    isWide: Boolean,
    modifier: Modifier = Modifier,
    songCountLabel: String,
    onAuthorClick: ((String) -> Unit)? = null,
    fallbackIcon: ImageVector? = null,
    isMedium: Boolean = false,
    mediumArtworkSize: Dp = 176.dp,
    fullBleedTop: Boolean = false,
    editorial: Boolean = false,
    titleModifier: Modifier = Modifier,
    actions: @Composable (() -> Unit)? = null,
    artworkShadow: Boolean = false,
    onArtworkPlaced: ((LayoutCoordinates) -> Unit)? = null,
) {
    val centered = editorial && !isWide && !isMedium
    val description = playlist?.description?.takeIf(String::isNotBlank)
    val showMoreLabel = if (editorial && description != null) stringResource(Res.string.show_more) else ""
    val showLessLabel = if (editorial && description != null) stringResource(Res.string.show_less) else ""
    val titleStyle =
        if (editorial) {
            when {
                isWide -> MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                isMedium -> MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                else -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            }
        } else {
            MaterialTheme.typography.headlineMediumEmphasized
        }
    CollectionHeader(
        isWide = isWide,
        isMedium = isMedium,
        modifier = modifier,
        mediumArtworkSize = mediumArtworkSize,
        fullBleedTop = fullBleedTop,
        editorial = editorial,
        artwork = { artworkModifier, cornerRadius ->
            val shape = RoundedCornerShape(cornerRadius)
            PlaylistHeaderArtwork(
                playlist = playlist,
                cover = cover ?: playlist?.let(::libraryCover),
                previewThumbnail = previewThumbnail,
                fallbackIcon = fallbackIcon,
                modifier =
                    artworkModifier
                        .then(if (artworkShadow && cornerRadius > 0.dp) Modifier.shadow(8.dp, shape) else Modifier)
                        .then(onArtworkPlaced?.let { cb -> Modifier.onGloballyPositioned(cb) } ?: Modifier)
                        .clip(shape)
                        .then(
                            if (editorial && cornerRadius > 0.dp) {
                                Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
                            } else {
                                Modifier
                            },
                        ),
            )
        },
        actions = actions,
        descriptionSlot =
            if (editorial && description != null) {
                {
                    ExpandableText(
                        text = description,
                        collapsedMaxLines = 2,
                        showMoreText = showMoreLabel,
                        showLessText = showLessLabel,
                        editorialMoreLabel = true,
                    )
                }
            } else {
                null
            },
    ) {
        PlaylistTitleAndDescription(
            playlist = playlist,
            style = titleStyle,
            onEdit = onEdit,
            metadataLabel = songCountLabel,
            onAuthorClick = onAuthorClick,
            titleModifier = titleModifier,
            editorial = editorial,
            centered = centered,
            isWide = isWide,
            isMedium = isMedium,
        )
    }
}

@Composable
private fun PlaylistHeaderArtwork(
    playlist: PlaylistItem?,
    cover: DrawableResource?,
    previewThumbnail: String?,
    fallbackIcon: ImageVector?,
    modifier: Modifier,
) {
    when {
        cover != null -> {
            Image(painterResource(cover), null, modifier, contentScale = ContentScale.Crop)
        }

        !playlist?.customThumbnail.isNullOrBlank() -> {
            PlaylistCoverImage(url = playlist.customThumbnail, modifier = modifier)
        }

        playlist?.isLocal == true -> {
            LocalPlaylistArtwork(playlist.artworkThumbnails, modifier, fallbackUrl = playlist.thumbnail)
        }

        playlist?.thumbnail.isNullOrBlank() && fallbackIcon != null -> {
            Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(fallbackIcon, null, Modifier.fillMaxWidth(0.4f).aspectRatio(1f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        else -> {
            PlaylistCoverImage(
                url = playlist?.thumbnail?.let(::highResolutionArtworkUrl),
                previewUrl = previewThumbnail,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun PlaylistTitleAndDescription(
    playlist: PlaylistItem?,
    style: TextStyle,
    onEdit: (() -> Unit)?,
    metadataLabel: String,
    onAuthorClick: ((String) -> Unit)?,
    titleModifier: Modifier = Modifier,
    editorial: Boolean = false,
    centered: Boolean = false,
    isWide: Boolean = false,
    isMedium: Boolean = false,
) {
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    val metadataVisible = remember(playlist?.id) { MutableTransitionState(false) }
    metadataVisible.targetState = metadataLabel.isNotBlank()
    val description = playlist?.description
    val descriptionVisible = remember(playlist?.id) { MutableTransitionState(false) }
    descriptionVisible.targetState = !editorial && !description.isNullOrBlank()
    Column(
        modifier = Modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = if (editorial) Arrangement.spacedBy(4.dp) else Arrangement.Top,
    ) {
        Row(
            modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start,
        ) {
            ExpandablePlaylistTitle(
                title = playlist?.title.orEmpty(),
                style = style,
                playlistId = playlist?.id,
                textAlign = textAlign,
                collapsedMaxLines = if (editorial) 3 else 2,
                modifier =
                    (if (centered && onEdit == null) Modifier.fillMaxWidth() else Modifier.weight(1f, fill = !centered))
                        .then(titleModifier),
            )
            if (onEdit != null) {
                IconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes()) {
                    Icon(MetrolistIcons.Default.Edit, contentDescription = stringResource(Res.string.edit_playlist))
                }
            }
        }
        playlist?.author?.takeIf(String::isNotBlank)?.let { author ->
            val authorId = playlist.authorId
            val clickable =
                if (authorId != null && onAuthorClick != null) {
                    Modifier.clickable(role = Role.Button) { onAuthorClick(authorId) }
                } else {
                    Modifier
                }
            Row(
                modifier = clickable,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
            ) {
                playlist.authorThumbnail?.let { thumbnail ->
                    AsyncImage(url = thumbnail, smartCrop = false, modifier = Modifier.size(22.dp).clip(CircleShape))
                }
                Text(
                    text = author,
                    style =
                        if (editorial) {
                            (if (isWide) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium).copy(
                                fontWeight = FontWeight.Medium,
                            )
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                    color = if (editorial) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f) else MaterialTheme.colorScheme.primary,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedVisibility(
            visibleState = metadataVisible,
            enter =
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit =
                shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Text(
                text = if (editorial) metadataLabel.uppercase() else metadataLabel,
                style =
                    if (editorial) {
                        (if (isWide || isMedium) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall).copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.8.sp,
                        )
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedVisibility(
            visibleState = descriptionVisible,
            enter =
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit =
                shrinkVertically(
                    MaterialTheme.motionScheme.defaultSpatialSpec(),
                ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                SelectionContainer(modifier = Modifier.retainPlaybackKeyFocus()) {
                    Text(
                        description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandablePlaylistTitle(
    title: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    playlistId: String? = null,
    collapsedMaxLines: Int = 2,
    textAlign: TextAlign = TextAlign.Start,
) {
    var isExpanded by remember(playlistId, title) { mutableStateOf(false) }
    var canExpand by remember(playlistId, title) { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Text(
        text = title,
        style = style,
        textAlign = textAlign,
        maxLines = if (isExpanded) Int.MAX_VALUE else collapsedMaxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layoutResult ->
            canExpand = layoutResult.hasVisualOverflow || layoutResult.lineCount > collapsedMaxLines
        },
        modifier =
            modifier
                .animateContentSize()
                .focusOutline(RoundedCornerShape(8.dp))
                .then(
                    if (canExpand || isExpanded) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                        ) {
                            isExpanded = !isExpanded
                        }
                    } else {
                        Modifier
                    },
                ),
    )
}
