package com.sonido.mobile.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.components.CoverArt
import com.sonido.mobile.ui.components.TrackRow
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import com.sonido.mobile.ui.theme.toComposeColor
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.TrackInfo
import kotlin.math.roundToInt

@Composable
fun QueueSheet(
    queue: List<TrackInfo>,
    queueIndex: Int,
    currentTrack: TrackInfo?,
    palette: ColorPalette,
    shuffleEnabled: Boolean,
    autoAddEnabled: Boolean,
    onClose: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAutoAdd: () -> Unit,
    onTrackMore: (TrackInfo) -> Unit
) {
    val uiStyle = LocalSonidoUiStyle.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    val primary = palette.primary.toComposeColor()
    val accent = palette.accent.toComposeColor()

    val listState = rememberLazyListState()
    LaunchedEffect(queueIndex) {
        if (queueIndex in queue.indices) {
            runCatching { listState.scrollToItem(queueIndex) }
        }
    }

    var rawDragY by remember { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(targetValue = rawDragY, label = "queueDragY")

    fun handleRelease(velocityY: Float = 0f) {
        if (rawDragY > 110f || (rawDragY > 24f && velocityY > 500f)) {
            rawDragY = 0f
            onClose()
        } else {
            rawDragY = 0f
        }
    }

    val nestedScroll = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (rawDragY > 0f && available.y < 0f) {
                    val consumed = available.y.coerceAtLeast(-rawDragY)
                    rawDragY = (rawDragY + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                if (atTop && available.y > 0f && source == NestedScrollSource.UserInput) {
                    rawDragY = (rawDragY + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    rawDragY = (rawDragY + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (rawDragY > 0f) {
                    handleRelease(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (rawDragY > 0f) {
                    handleRelease(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedDragY.roundToInt()) }
            .nestedScroll(nestedScroll)
    ) {
        if (!isSolid && currentTrack != null) {
            CoverArt(
                coverUrl = currentTrack.coverUrl,
                coverDataUrl = currentTrack.coverDataUrl,
                size = 900.dp,
                cornerRadius = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(54.dp)
                    .alpha(0.66f)
            )
        }

        val backdropColors = if (isSolid) {
            listOf(
                lerp(Color(0xFF1A1E24), primary, 0.58f),
                lerp(Color(0xFF101318), primary, 0.36f),
                Color(0xFF0A0D10)
            )
        } else {
            listOf(
                lerp(Color(0xCC0A0C12), primary, 0.32f),
                Color(0xEC06080D),
                Color(0xF5030407)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(backdropColors))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Draggable Header + Handle (swipe down anywhere here closes Queue)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                rawDragY = (rawDragY + dragAmount).coerceAtLeast(0f)
                            },
                            onDragEnd = { handleRelease() },
                            onDragCancel = { rawDragY = 0f }
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Drag Handle Bar
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.42f))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Up Next",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "${queue.size} ${if (queue.size == 1) "track" else "tracks"} in queue · swipe down to close",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (shuffleEnabled) {
                                        if (isSolid) SonidoColors.SolidWarmPeach else accent.copy(alpha = 0.40f)
                                    } else {
                                        Color.White.copy(alpha = 0.14f)
                                    }
                                )
                                .clickable { onToggleShuffle() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                "Shuffle",
                                tint = if (shuffleEnabled && isSolid) SonidoColors.InkDark else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (autoAddEnabled) {
                                        if (isSolid) SonidoColors.SolidWarmPeach else accent.copy(alpha = 0.40f)
                                    } else {
                                        Color.White.copy(alpha = 0.14f)
                                    }
                                )
                                .clickable { onToggleAutoAdd() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AllInclusive,
                                "Auto-Add",
                                tint = if (autoAddEnabled && isSolid) SonidoColors.InkDark else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(
                                    width = if (isSolid) 0.dp else 0.8.dp,
                                    color = Color.White.copy(alpha = 0.28f),
                                    shape = CircleShape
                                )
                                .clickable { onClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                "Close queue",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Queue is empty",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(queue, key = { idx, t -> "q_${idx}_${t.id}" }) { idx, item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                TrackRow(
                                    track = item,
                                    isActive = idx == queueIndex,
                                    darkTheme = true,
                                    onClick = { onPlayAt(idx) },
                                    onMoreClick = { onTrackMore(item) }
                                )
                            }
                            if (queue.size > 1) {
                                IconButton(
                                    onClick = { onRemoveAt(idx) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove from queue",
                                        tint = Color.White.copy(alpha = 0.56f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
