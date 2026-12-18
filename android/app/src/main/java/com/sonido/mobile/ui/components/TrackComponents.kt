package com.sonido.mobile.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.sonido.mobile.data.UiStyle
import com.sonido.mobile.ui.theme.LocalSonidoSurfaces
import com.sonido.mobile.ui.theme.LocalSonidoUiStyle
import com.sonido.mobile.ui.theme.SonidoColors
import uniffi.sonido_core.TrackInfo

private val GOOGLE_SIZE_REGEX = Regex("""=(?:w\d+-h\d+|s\d+)[^\s/]*$""")
private val MZSTATIC_SIZE_REGEX = Regex("""/\d+x\d+bb""")
private val YTIMG_THUMB_REGEX = Regex("""(https?://i\.ytimg\.com/vi/[^/]+/)(default|mqdefault|hqdefault|sddefault)(\.jpg.*)""")

fun buildArtworkCandidates(url: String?, highRes: Boolean): List<String> {
    val raw = url?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    val candidates = ArrayList<String>(4)
    val googleDim = if (highRes) "=w1200-h1200-l95-rj" else "=w544-h544-l90-rj"
    if ((raw.contains("googleusercontent.com") || raw.contains("ggpht.com")) && GOOGLE_SIZE_REGEX.containsMatchIn(raw)) {
        candidates.add(GOOGLE_SIZE_REGEX.replace(raw, googleDim))
    } else if (raw.contains("mzstatic.com") && MZSTATIC_SIZE_REGEX.containsMatchIn(raw)) {
        val target = if (highRes) "/1200x1200bb" else "/600x600bb"
        candidates.add(MZSTATIC_SIZE_REGEX.replace(raw, target))
    } else {
        val ytMatch = YTIMG_THUMB_REGEX.matchEntire(raw)
        if (ytMatch != null && highRes) {
            val base = ytMatch.groupValues[1]
            val ext = ytMatch.groupValues[3]
            candidates.add("${base}maxresdefault$ext")
            candidates.add("${base}sddefault$ext")
            candidates.add("${base}hqdefault$ext")
        }
    }
    if (raw !in candidates) {
        candidates.add(raw)
    }
    return candidates
}

@Composable
fun CoverArt(
    coverUrl: String?,
    coverDataUrl: String?,
    size: Dp = 50.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val highRes = size >= 160.dp
    val candidates = remember(coverUrl, highRes) { buildArtworkCandidates(coverUrl, highRes) }
    var candidateIdx by remember(coverUrl, highRes) { mutableIntStateOf(0) }
    val activeUrl = candidates.getOrNull(candidateIdx)

    val decodedBitmap = remember(coverDataUrl) {
        coverDataUrl?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF273445), Color(0xFF141B26))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High
                )
            }
            activeUrl != null -> {
                val request = remember(activeUrl, highRes, context) {
                    ImageRequest.Builder(context)
                        .data(activeUrl)
                        .crossfade(160)
                        .apply {
                            if (highRes) {
                                size(Size.ORIGINAL)
                            }
                        }
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    onError = {
                        if (candidateIdx + 1 < candidates.size) {
                            candidateIdx += 1
                        }
                    }
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color(0xAAFFFFFF),
                    modifier = Modifier.size(size * 0.45f)
                )
            }
        }
    }
}

@Composable
fun TrackRow(
    track: TrackInfo,
    isActive: Boolean,
    darkTheme: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    offlineLyricsMode: String? = null
) {
    val uiStyle = LocalSonidoUiStyle.current
    val surfaces = LocalSonidoSurfaces.current
    val isSolid = uiStyle == UiStyle.SOLID_EXPRESSIVE
    val activeBg = when {
        isSolid && darkTheme -> Color(0xFF282B20)
        isSolid -> Color(0xFFE7E2D4)
        darkTheme -> Color(0x22FFFFFF)
        else -> Color(0x16285F73)
    }
    val activeBorder = if (!isSolid && isActive && darkTheme) Color(0x36FFFFFF) else Color.Transparent
    val titleColor = when {
        isActive && isSolid && darkTheme -> Color.White
        isActive && isSolid -> SonidoColors.InkDark
        isActive && darkTheme -> SonidoColors.AcidLime
        isActive -> SonidoColors.HomeTeal
        darkTheme -> Color.White
        else -> SonidoColors.InkDark
    }
    val subColor = if (darkTheme) Color(0xFFB3BCC8) else SonidoColors.InkMuted

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isActive) activeBg else Color.Transparent)
            .border(if (activeBorder != Color.Transparent) 0.8.dp else 0.dp, activeBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(
            coverUrl = track.coverUrl,
            coverDataUrl = track.coverDataUrl,
            size = 48.dp,
            cornerRadius = 10.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = track.title,
                    color = titleColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.cached) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Offline",
                        tint = if (darkTheme) SonidoColors.AcidLime else SonidoColors.HomeTeal,
                        modifier = Modifier.size(14.dp)
                    )
                    val lyricsBadge = when (offlineLyricsMode) {
                        "word" -> "WORD"
                        "line" -> "LINE"
                        else -> null
                    }
                    if (lyricsBadge != null) {
                        val badgeTint = if (offlineLyricsMode == "word") {
                            if (darkTheme) SonidoColors.AcidLime else SonidoColors.HomeTeal
                        } else {
                            Color(0xFF60A5FA)
                        }
                        Text(
                            text = lyricsBadge,
                            color = badgeTint,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(badgeTint.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = buildString {
                    append(track.artist)
                    if (track.album.isNotBlank() && track.album != track.artist) {
                        append(" · ${track.album}")
                    }
                },
                color = subColor,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isActive && isSolid) {
            Text(
                text = "● Now Playing",
                color = if (darkTheme) Color(0xFF1F2217) else Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (darkTheme) SonidoColors.SolidWarmPeach else Color(0xFF2E3323))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
        IconButton(onClick = onMoreClick) {
            if (!isSolid && darkTheme) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (isActive) Color(0x36C9FA3B) else Color(0x1EFFFFFF))
                        .border(0.75.dp, if (isActive) SonidoColors.AcidLime.copy(alpha = 0.65f) else Color(0x2CFFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isActive) {
                        EqualizerBarsIndicator(isPlaying = true, color = SonidoColors.AcidLime)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Track options",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Track options",
                    tint = subColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionsSheet(
    track: TrackInfo,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onPlayNow: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onDownload: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArt(track.coverUrl, track.coverDataUrl, size = 52.dp, cornerRadius = 12.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${track.artist} • ${track.source.uppercase()}",
                        color = LocalSonidoSurfaces.current.inkMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            ListItem(
                leadingContent = { Icon(Icons.Rounded.PlayArrow, null) },
                onClick = { onPlayNow(); onDismiss() },
                content = { Text("Play Now") }
            )
            ListItem(
                leadingContent = { Icon(Icons.Rounded.QueuePlayNext, null) },
                onClick = { onPlayNext(); onDismiss() },
                content = { Text("Play Next") }
            )
            ListItem(
                leadingContent = { Icon(Icons.Rounded.AddToQueue, null) },
                onClick = { onAddToQueue(); onDismiss() },
                content = { Text("Add to Queue") }
            )
            ListItem(
                leadingContent = {
                    Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null)
                },
                onClick = { onToggleLike(); onDismiss() },
                content = { Text(if (isLiked) "Remove from Liked" else "Save to Liked") }
            )
            if (track.source != "local") {
                ListItem(
                    leadingContent = { Icon(Icons.Rounded.Download, null) },
                    onClick = {
                        if (!track.cached) onDownload()
                        onDismiss()
                    },
                    content = { Text(if (track.cached) "Saved Offline" else "Download for Offline") }
                )
            }
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}
