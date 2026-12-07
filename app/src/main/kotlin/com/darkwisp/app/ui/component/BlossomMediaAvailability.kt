package com.darkwisp.app.ui.component

import androidx.compose.runtime.Composable
import com.darkwisp.app.repo.EventRepository

/**
 * Keep Blossom network checks out of the feed's composition and scroll path.
 *
 * The media loader already knows when a request fails; until a failure-aware
 * fallback is wired into the individual media loaders, the safest behaviour is
 * to render the original URL immediately and never issue speculative HEAD/Range
 * probes for every item entering the viewport.
 */
@Composable
internal fun BlossomMediaAvailabilityGate(
    meta: MediaMeta,
    eventRepo: EventRepository?,
    authorPubkey: String?,
    content: @Composable (MediaMeta) -> Unit
) {
    content(meta)
}
