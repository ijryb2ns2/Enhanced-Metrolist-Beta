@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.constants.currentGridThumbnailHeight
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.n_song
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.albumTotalDuration
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.menu.artistLinksText
import com.metrolist.shared.ui.navigation.AlbumArtworkRole
import com.metrolist.shared.ui.navigation.AlbumArtworkSource
import com.metrolist.shared.ui.navigation.albumArtworkTransition
import com.metrolist.shared.ui.navigation.navigationPageSource
import org.jetbrains.compose.resources.pluralStringResource

@Composable
fun AlbumHeader(
    album: AlbumItem,
    songs: List<SongItem>,
    isWide: Boolean,
    modifier: Modifier = Modifier,
    onArtistClick: (String) -> Unit,
    description: String?,
    showMoreLabel: String,
    showLessLabel: String,
    isMedium: Boolean = false,
    mediumArtworkSize: Dp = 176.dp,
    fullBleedTop: Boolean = false,
    editorial: Boolean = false,
    actions: @Composable (() -> Unit)? = null,
    titleModifier: Modifier = Modifier,
    onArtworkPlaced: ((LayoutCoordinates) -> Unit)? = null,
) {
    val centered = editorial && !isWide && !isMedium
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    CollectionHeader(
        isWide = isWide,
        isMedium = isMedium,
        modifier = modifier,
        mediumArtworkSize = mediumArtworkSize,
        fullBleedTop = fullBleedTop,
        editorial = editorial,
        artwork = { artworkModifier, cornerRadius ->
            AlbumHeaderArtwork(album, artworkModifier, cornerRadius, onArtworkPlaced)
        },
        actions = actions,
        descriptionSlot =
            if (editorial && !description.isNullOrBlank()) {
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
        Text(
            text = album.title,
            modifier = if (centered) Modifier.fillMaxWidth().then(titleModifier) else titleModifier,
            style =
                if (editorial) {
                    when {
                        isWide -> MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
                        isMedium -> MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                    }
                } else {
                    MaterialTheme.typography.headlineMediumEmphasized
                },
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = textAlign,
            maxLines = if (editorial) 3 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = artistLinksText(album.artists, onArtistClick) ?: AnnotatedString(""),
            modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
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
        val meta = albumMetadataText(album, songs)
        if (meta.isNotBlank()) {
            Text(
                text = if (editorial) meta.uppercase() else meta,
                modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
                style =
                    if (editorial) {
                        (if (isWide || isMedium) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall).copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.8.sp,
                        )
                    } else {
                        MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Light,
                            letterSpacing = 1.2.sp,
                        )
                    },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!editorial) {
            AnimatedVisibility(
                visible = !description.isNullOrBlank(),
                enter =
                    expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit =
                    shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    ExpandableText(
                        text = description.orEmpty(),
                        collapsedMaxLines = 2,
                        showMoreText = showMoreLabel,
                        showLessText = showLessLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumHeaderArtwork(
    album: AlbumItem,
    modifier: Modifier,
    cornerRadius: Dp,
    onArtworkPlaced: ((LayoutCoordinates) -> Unit)? = null,
) {
    val shape = RoundedCornerShape(cornerRadius)
    AsyncImage(
        url = album.thumbnail ?: "",
        previewUrl = CollectionPreviews.album(album.id)?.thumbnail ?: album.thumbnail,
        modifier =
            Modifier
                .then(if (cornerRadius > 0.dp) Modifier.shadow(8.dp, shape) else Modifier)
                .albumArtworkTransition(album.id, AlbumArtworkRole.Header, cornerRadius)
                .then(
                    if (cornerRadius > 0.dp) {
                        Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
                    } else {
                        Modifier
                    },
                ).then(onArtworkPlaced?.let { callback -> Modifier.onGloballyPositioned(callback) } ?: Modifier)
                .then(modifier),
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        smartCrop = false,
    )
}

@Composable
private fun albumMetadataText(
    album: AlbumItem,
    songs: List<SongItem>,
): String {
    val songCount = album.songCount ?: songs.size.takeIf { it > 0 }
    val songsCountText = songCount?.let { pluralStringResource(Res.plurals.n_song, it, it) }
    val durationText = albumTotalDuration(album, songs)?.let { totalDurationText(it) }
    return listOfNotNull(
        album.type,
        songs.firstNotNullOfOrNull { it.genre?.takeIf(String::isNotBlank) },
        album.year,
        songsCountText,
        durationText,
    ).joinToString(" • ")
}

@Composable
fun OtherVersionItem(
    album: AlbumItem,
    sourceAlbumId: String,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbnailSize = currentGridThumbnailHeight()
    val token = "album:$sourceAlbumId:${album.id}"
    val artworkSource = AlbumArtworkSource(album, token) { onClick(token) }
    val coverShape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            modifier
                .width(thumbnailSize)
                .navigationPageSource()
                .clip(coverShape)
                .clickable {
                    artworkSource.select()
                },
        horizontalAlignment = Alignment.Start,
    ) {
        AsyncImage(
            url = album.thumbnail ?: "",
            modifier =
                artworkSource
                    .modifier(12.dp)
                    .size(thumbnailSize)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), coverShape),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            smartCrop = false,
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = album.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )

        Text(
            text = album.year ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
