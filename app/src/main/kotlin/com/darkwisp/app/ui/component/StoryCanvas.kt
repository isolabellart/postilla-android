package com.darkwisp.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import com.darkwisp.app.nostr.Stories
import com.darkwisp.app.nostr.StoryTextBackground
import com.darkwisp.app.nostr.StoryTextFont
import com.darkwisp.app.nostr.StoryTextOverlay
import kotlin.math.roundToInt

/*
 * Geometry and look of MiaLuna story texts (`story-text` tags), ported from
 * MiaLuna's `story_text_view.dart` so a story looks the same in both apps:
 *
 * - x / y are the centre of the text as fractions of the *picture*, never of the
 *   screen: the picture is fitted whole (contain) and texts follow it.
 * - s = 1 is a letter size of 6.2 % of the picture's width; a text wraps at 86 %.
 * - The size follows the picture, not the user's font-size setting, so a text
 *   wraps the same way for everybody.
 */

/** Letter size, as a fraction of the picture's width, for scale 1. */
internal const val STORY_TEXT_BASE_SIZE = 0.062f

/** The widest a story text may grow, as a fraction of the picture's width. */
internal const val STORY_TEXT_MAX_WIDTH = 0.86f

/** Fallback when a story declares no `dim` and the media has not loaded yet. */
internal const val STORY_DEFAULT_ASPECT = 9f / 16f

/** Width over height of an imeta `dim` value (`1080x1920`), or null. */
internal fun storyAspect(dim: String?): Float? {
    val parts = dim?.lowercase()?.split('x') ?: return null
    if (parts.size != 2) return null
    val w = parts[0].trim().toFloatOrNull() ?: return null
    val h = parts[1].trim().toFloatOrNull() ?: return null
    if (w <= 0f || h <= 0f || !w.isFinite() || !h.isFinite()) return null
    return (w / h).coerceIn(0.2f, 5f)
}

/**
 * The rectangle a picture of [aspect] occupies when shown whole inside the
 * available space. Everything placed in [content] (media, texts, the tappable
 * card of a shared post) uses this rectangle as its coordinate system.
 */
@Composable
internal fun StoryMediaFrame(
    aspect: Float?,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier.aspectRatio(aspect ?: STORY_DEFAULT_ASPECT),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/** A story text drawn for a picture [mediaWidthPx] pixels wide. */
@Composable
internal fun StoryTextSticker(
    item: StoryTextOverlay,
    mediaWidthPx: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val sizePx = (mediaWidthPx * STORY_TEXT_BASE_SIZE * item.scale.toFloat()).coerceAtLeast(1f)
    val color = Color(item.colorRgb or 0xFF000000.toInt())
    val pill: Color? = when (item.background) {
        StoryTextBackground.NONE -> null
        StoryTextBackground.SOLID -> color
        StoryTextBackground.VEIL -> Color.Black.copy(alpha = 0.55f)
    }
    // Flutter's estimateBrightnessForColor: light when (L + 0.05)^2 > 0.15.
    val letters = if (item.background == StoryTextBackground.SOLID) {
        val l = color.luminance()
        if ((l + 0.05f) * (l + 0.05f) > 0.15f) Color.Black else Color.White
    } else color

    val (family, weight, style) = when (item.font) {
        StoryTextFont.CLASSIC -> Triple(FontFamily.SansSerif, FontWeight.SemiBold, FontStyle.Normal)
        StoryTextFont.BOLD -> Triple(FontFamily.SansSerif, FontWeight.Black, FontStyle.Normal)
        StoryTextFont.SERIF -> Triple(FontFamily.Serif, FontWeight.Bold, FontStyle.Normal)
        StoryTextFont.MONO -> Triple(FontFamily.Monospace, FontWeight.SemiBold, FontStyle.Normal)
        StoryTextFont.ITALIC -> Triple(FontFamily.SansSerif, FontWeight.SemiBold, FontStyle.Italic)
    }
    val textStyle = with(density) {
        TextStyle(
            color = letters,
            // toSp() divides by fontScale too, so the user's text size does not apply.
            fontSize = sizePx.toSp(),
            lineHeight = 1.2.em,
            fontFamily = family,
            fontWeight = weight,
            fontStyle = style,
            textAlign = TextAlign.Center,
            shadow = if (pill == null) {
                Shadow(color = Color.Black.copy(alpha = 0.54f), offset = Offset.Zero, blurRadius = sizePx * 0.25f)
            } else null
        )
    }

    val shaped = if (pill != null) {
        with(density) {
            modifier
                .clip(RoundedCornerShape((sizePx * 0.35f).toDp()))
                .background(pill)
                .padding(horizontal = (sizePx * 0.5f).toDp(), vertical = (sizePx * 0.25f).toDp())
        }
    } else modifier

    Text(text = underlineHashtags(item.text), style = textStyle, modifier = shaped)
}

/** Hashtags in story texts are underlined, as in MiaLuna, so they read as links. */
private fun underlineHashtags(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    Stories.hashtagRanges(text).forEach { range ->
        addStyle(SpanStyle(textDecoration = TextDecoration.Underline), range.first, range.last + 1)
    }
}

/**
 * Places [content] (one story text) centred on its x / y spot of the picture,
 * turned by its rotation. Must fill the [StoryMediaFrame].
 */
@Composable
internal fun PlacedStoryText(
    item: StoryTextOverlay,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val placeable = measurables.first().measure(
            Constraints(maxWidth = (w * STORY_TEXT_MAX_WIDTH).roundToInt().coerceAtLeast(1))
        )
        layout(w, h) {
            val cx = (item.x.toFloat() * w).roundToInt()
            val cy = (item.y.toFloat() * h).roundToInt()
            placeable.placeWithLayer(cx - placeable.width / 2, cy - placeable.height / 2) {
                rotationZ = Math.toDegrees(item.rotation).toFloat()
            }
        }
    }
}

/** Every text of a story, laid over its picture. Must fill the [StoryMediaFrame]. */
@Composable
internal fun BoxWithConstraintsScope.StoryTextOverlayLayer(overlays: List<StoryTextOverlay>) {
    if (overlays.isEmpty()) return
    val widthPx = constraints.maxWidth.toFloat()
    overlays.forEach { item ->
        PlacedStoryText(item) { StoryTextSticker(item, widthPx) }
    }
}
