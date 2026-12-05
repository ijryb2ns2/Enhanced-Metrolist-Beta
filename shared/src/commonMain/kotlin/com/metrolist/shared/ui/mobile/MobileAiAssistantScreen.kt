/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("FunctionName", "ktlint:standard:no-wildcard-imports")

package com.metrolist.shared.ui.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.ai.AssistantCard
import com.metrolist.shared.ai.AssistantEngineUsed
import com.metrolist.shared.ai.MusicAssistantEngine
import com.metrolist.shared.ai.OnDeviceAiBridge
import com.metrolist.shared.ai.TasteSummary
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.*
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playlist.addSongsToLocalPlaylist
import com.metrolist.shared.playlist.createStoredLocalPlaylist
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.playback.PlaybackController
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MobileAiAssistantScreen(
    database: MusicDatabase,
    playbackController: PlaybackController,
    currentSong: SongItem?,
    queue: List<SongItem>,
    bottomContentPadding: Dp,
    onFeedback: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onPlaylistSaved: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val cards = remember { mutableStateListOf<AssistantCard>() }
    var inputText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }

    val heroTitle = stringResource(Res.string.ai_assistant_hero_title)
    val isChinese = remember(heroTitle) { heroTitle.any { it.code in 0x4E00..0x9FFF } }
    val useAppleModel = Settings.shared.aiAssistantUseAppleModel
    val appleReady = remember(useAppleModel) { useAppleModel && OnDeviceAiBridge.isAvailable }
    val engineBadgeText =
        if (appleReady) {
            stringResource(Res.string.ai_assistant_engine_apple)
        } else {
            stringResource(Res.string.ai_assistant_engine_builtin)
        }

    val savedPlaylistTemplate = stringResource(Res.string.ai_assistant_saved_playlist)
    val addedQueueTemplate = stringResource(Res.string.ai_assistant_added_queue)
    val appliedQueueMessage = stringResource(Res.string.ai_assistant_applied_queue)

    fun submitPrompt(prompt: String) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty() || isThinking) return
        inputText = ""
        keyboard?.hide()
        isThinking = true
        scope.launch {
            try {
                val result =
                    MusicAssistantEngine.handlePrompt(
                        prompt = cleaned,
                        database = database,
                        repository = GlobalYouTubeRepository.instance,
                        currentSong = currentSong,
                        queue = queue,
                        previousCard = cards.firstOrNull(),
                        useAppleModel = Settings.shared.aiAssistantUseAppleModel,
                        isChinese = isChinese,
                    )
                cards.add(0, result)
            } finally {
                isThinking = false
            }
        }
    }

    LaunchedEffect(cards.size) {
        if (cards.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp)
                    .imePadding(),
        ) {
            // Optional compact back bar when opened from top-bar shortcut (outside bottom tab mode)
            if (onBack != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            MetrolistIcons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.ai_assistant_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Engine status pill + clear button
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = engineBadgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (cards.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        modifier = Modifier.clip(CircleShape).clickable { cards.clear() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(Res.string.ai_assistant_clear),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Main frosted studio feed
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "thinking_banner") {
                    AnimatedVisibility(visible = isThinking, enter = fadeIn(), exit = fadeOut()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(Res.string.ai_assistant_thinking),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                if (cards.isEmpty() && !isThinking) {
                    item(key = "studio_landing") {
                        AiStudioLanding(
                            currentSong = currentSong,
                            isChinese = isChinese,
                            onRunPrompt = ::submitPrompt,
                        )
                    }
                }

                items(cards, key = { it.id }) { card ->
                    AiResultCard(
                        card = card,
                        isChinese = isChinese,
                        currentSongId = currentSong?.id,
                        onPlaySong = { song ->
                            playbackController.play(song, card.songs)
                            onOpenPlayer()
                        },
                        onPlayAll = {
                            if (card.songs.isNotEmpty()) {
                                playbackController.play(card.songs.first(), card.songs)
                                onOpenPlayer()
                            }
                        },
                        onAddToQueue = {
                            if (card.songs.isNotEmpty()) {
                                playbackController.addToQueue(card.songs)
                                onFeedback(addedQueueTemplate.replace("%1\$d", card.songs.size.toString()))
                            }
                        },
                        onSavePlaylist = {
                            if (card.songs.isNotEmpty()) {
                                val playlistName = card.suggestedPlaylistName?.ifBlank { card.title } ?: card.title
                                scope.launch {
                                    val created = createStoredLocalPlaylist(database, playlistName).getOrNull()
                                    if (created != null) {
                                        val added =
                                            addSongsToLocalPlaylist(
                                                database = database,
                                                playlistId = created.id,
                                                songs = card.songs,
                                                allowFirstDuplicate = true,
                                            )
                                        onPlaylistSaved()
                                        onFeedback(
                                            savedPlaylistTemplate
                                                .replace("%1\$s", created.name)
                                                .replace("%2\$d", added.addedCount.toString()),
                                        )
                                    }
                                }
                            }
                        },
                        onApplyQueueReorder = {
                            if (card.songs.size >= 2) {
                                playbackController.play(card.songs.first(), card.songs)
                                onFeedback(appliedQueueMessage)
                            }
                        },
                        onRemoveSong = { songId ->
                            val idx = cards.indexOfFirst { it.id == card.id }
                            if (idx >= 0) {
                                val updated = cards[idx].copy(songs = cards[idx].songs.filterNot { it.id == songId })
                                cards[idx] = updated
                            }
                        },
                    )
                }

                item(key = "bottom_spacer") {
                    Spacer(Modifier.height(6.dp))
                }
            }

            // Sleek floating frosted pill input bar (never clunky chat chrome)
            AiStudioInputBar(
                value = inputText,
                onValueChange = { inputText = it },
                enabled = !isThinking,
                onSubmit = { submitPrompt(inputText) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = bottomContentPadding + 10.dp,
                        ),
            )
        }
    }
}

@Composable
private fun AiStudioLanding(
    currentSong: SongItem?,
    isChinese: Boolean,
    onRunPrompt: (String) -> Unit,
) {
    val moodChips =
        remember(isChinese) {
            if (isChinese) {
                listOf(
                    "深夜開車聽的迷幻 R&B",
                    "專注讀書 Lo-Fi 輕音樂",
                    "運動重訓高能量節拍",
                    "下雨天微醺抒情歌",
                    "咖啡廳慵懶爵士",
                    "找歌：請幫我找復古 City Pop 經典",
                )
            } else {
                listOf(
                    "Late night dreamy R&B drive",
                    "Deep focus Lo-Fi study beats",
                    "High-energy gym workout hits",
                    "Rainy day melancholic indie",
                    "Warm cafe acoustic & jazz",
                    "Find song: retro Japanese City Pop",
                )
            }
        }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(Res.string.ai_assistant_hero_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = stringResource(Res.string.ai_assistant_hero_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 2x2 Frosted Quick Action Studio Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuickStudioCard(
                icon = MetrolistIcons.Outlined.BarChart,
                title = stringResource(Res.string.ai_assistant_action_taste),
                subtitle = stringResource(Res.string.ai_assistant_action_taste_desc),
                onClick = { onRunPrompt(if (isChinese) "分析我的聽歌品味" else "Analyze my music taste") },
                modifier = Modifier.weight(1f),
            )
            QuickStudioCard(
                icon = MetrolistIcons.Outlined.Radio,
                title = stringResource(Res.string.ai_assistant_action_similar),
                subtitle = currentSong?.title ?: stringResource(Res.string.ai_assistant_action_similar_desc),
                onClick = {
                    onRunPrompt(
                        if (isChinese) {
                            "找跟現在這首類似的歌"
                        } else {
                            "Curate songs similar to current song"
                        },
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuickStudioCard(
                icon = MetrolistIcons.Outlined.MusicNote,
                title = stringResource(Res.string.ai_assistant_action_latenight),
                subtitle = stringResource(Res.string.ai_assistant_action_latenight_desc),
                onClick = {
                    onRunPrompt(
                        if (isChinese) {
                            "幫我排深夜微醺迷幻 R&B 歌單"
                        } else {
                            "Late night dreamy R&B synth mix"
                        },
                    )
                },
                modifier = Modifier.weight(1f),
            )
            QuickStudioCard(
                icon = MetrolistIcons.Outlined.Shuffle,
                title = stringResource(Res.string.ai_assistant_action_reorder),
                subtitle = stringResource(Res.string.ai_assistant_action_reorder_desc),
                onClick = { onRunPrompt(if (isChinese) "幫我 DJ 重排目前佇列" else "Reorder current queue with DJ flow") },
                modifier = Modifier.weight(1f),
            )
        }

        // Scrollable mood prompt pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            moodChips.forEach { prompt ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.clip(CircleShape).clickable { onRunPrompt(prompt) },
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickStudioCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
        modifier = modifier.clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AiResultCard(
    card: AssistantCard,
    isChinese: Boolean,
    currentSongId: String?,
    onPlaySong: (SongItem) -> Unit,
    onPlayAll: () -> Unit,
    onAddToQueue: () -> Unit,
    onSavePlaylist: () -> Unit,
    onApplyQueueReorder: () -> Unit,
    onRemoveSong: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Subtle prompt tag + engine indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Text(
                        text = card.userPrompt,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text =
                        if (card.engineUsed == AssistantEngineUsed.APPLE_INTELLIGENCE) {
                            "Apple AI"
                        } else {
                            stringResource(Res.string.ai_assistant_tracks_count, card.songs.size)
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = card.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Taste DNA visual panel when available
            card.tasteSummary?.let { taste ->
                TasteDnaStrip(taste = taste, isChinese = isChinese)
            }

            // Real playable songs list
            if (card.songs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    card.songs.forEach { song ->
                        val isCurrent = song.id == currentSongId
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isCurrent) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
                                        },
                                    ).clickable { onPlaySong(song) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AsyncImage(
                                url = song.thumbnail,
                                modifier = Modifier.size(44.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentDescription = song.title,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle =
                                    buildString {
                                        append(song.artists.joinToString(", ") { it.name })
                                        song.duration?.takeIf { it > 0L }?.let { sec ->
                                            if (isNotEmpty()) append(" · ")
                                            append(formatTrackDuration(sec))
                                        }
                                    }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveSong(song.id) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.Filled.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                // Bottom Expressive Action Pills
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (card.canApplyQueueReorder) {
                        Button(
                            onClick = onApplyQueueReorder,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Outlined.Shuffle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.ai_assistant_apply_queue))
                        }
                    } else {
                        Button(
                            onClick = onPlayAll,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(Res.string.ai_assistant_play_all))
                        }
                        FilledTonalButton(
                            onClick = onAddToQueue,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(Res.string.ai_assistant_add_queue))
                        }
                        FilledTonalButton(
                            onClick = onSavePlaylist,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(Res.string.ai_assistant_save_playlist))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TasteDnaStrip(
    taste: TasteSummary,
    isChinese: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Stats & Tags pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (taste.totalPlays > 0) {
                TasteTagPill(stringResource(Res.string.ai_assistant_plays_count, taste.totalPlays))
            }
            if (taste.totalMinutes > 0) {
                TasteTagPill(MusicAssistantEngine.formatMinutesReadable(taste.totalMinutes, isChinese))
            }
            taste.tags.forEach { tag ->
                TasteTagPill(tag)
            }
        }

        // Top Artist avatar chips
        if (taste.topArtists.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                taste.topArtists.forEach { artist ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AsyncImage(
                                url = artist.thumbnailUrl,
                                modifier = Modifier.size(24.dp),
                                shape = CircleShape,
                                contentDescription = artist.name,
                            )
                            Text(
                                text = "${artist.name} · ${artist.playCount}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TasteTagPill(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun AiStudioInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSend = enabled && value.isNotBlank()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = MetrolistIcons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.ai_assistant_input_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSubmit() }),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            Box(
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ).clickable(enabled = canSend, onClick = onSubmit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MetrolistIcons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint =
                        if (canSend) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatTrackDuration(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return if (secs < 10L) "$mins:0$secs" else "$mins:$secs"
}
