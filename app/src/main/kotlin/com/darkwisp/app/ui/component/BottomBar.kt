package com.darkwisp.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.CurrencyBitcoin
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.darkwisp.app.R
import com.darkwisp.app.Routes

enum class BottomTab(
    val route: String,
    val labelResId: Int,
    val selectedIcon: ImageVector?,
    val unselectedIcon: ImageVector?,
    val selectedIconRes: Int? = null,
    val unselectedIconRes: Int? = null
) {
    HOME(Routes.FEED, R.string.nav_home, Icons.Outlined.Home, Icons.Outlined.Home),
    WALLET(Routes.WALLET, R.string.nav_wallet, null, null, R.drawable.ic_wallet, R.drawable.ic_wallet_outlined),
    MARKETPLACE(Routes.MARKETPLACE, R.string.marketplace_title, Icons.Outlined.Storefront, Icons.Outlined.Storefront),
    MESSAGES(Routes.DM_LIST, R.string.nav_messages, Icons.Outlined.Forum, Icons.Outlined.Forum),
    NOTIFICATIONS(Routes.NOTIFICATIONS, R.string.nav_notifications, Icons.Outlined.Notifications, Icons.Outlined.Notifications)
}

@Composable
fun WispBottomBar(
    currentRoute: String?,
    hasUnreadHome: Boolean,
    hasUnreadMessages: Boolean,
    hasUnreadNotifications: Boolean,
    isZapAnimating: Boolean = false,
    isReplyAnimating: Boolean = false,
    notifSoundEnabled: Boolean = true,
    hiddenTabs: Set<BottomTab> = emptySet(),
    onTabSelected: (BottomTab) -> Unit
) {
    val capsuleShape = RoundedCornerShape(50)
    NavigationBar(
        // A quiet floating capsule: the existing tab items and their
        // navigation logic stay untouched; only the surrounding surface
        // gains a restrained translucent treatment.
        containerColor = Color.Transparent,
        modifier = Modifier
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(elevation = 10.dp, shape = capsuleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.76f), shape = capsuleShape)
            .border(
                BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
                ),
                shape = capsuleShape
            )
            .height(64.dp),
        windowInsets = WindowInsets(0)
    ) {
        BottomTab.entries.forEach { tab ->
            if (tab in hiddenTabs) return@forEach
            val selected = currentRoute == tab.route
            val hasUnread = when (tab) {
                BottomTab.HOME -> hasUnreadHome
                BottomTab.WALLET -> false
                BottomTab.MARKETPLACE -> false
                BottomTab.MESSAGES -> hasUnreadMessages
                BottomTab.NOTIFICATIONS -> hasUnreadNotifications
            }

            NavigationBarItem(
                selected = selected,
                // Reuse the bar's capsule geometry for the selected destination surface.
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .clip(capsuleShape)
                    .background(
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        else Color.Transparent,
                        shape = capsuleShape
                    ),
                onClick = { HapticHelper.blip(); onTabSelected(tab) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    // The selected background is drawn by the item modifier using the bar's exact shape.
                    indicatorColor = Color.Transparent
                ),
                icon = {
                    val useBolt = com.darkwisp.app.ui.util.useBoltIcon()
                    Box(
                        modifier = Modifier.requiredSize(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val zapTint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        if (tab == BottomTab.NOTIFICATIONS && isZapAnimating && useBolt) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bolt),
                                contentDescription = stringResource(tab.labelResId),
                                modifier = Modifier.size(26.dp),
                                tint = zapTint
                            )
                        } else {
                            val iconResource = if (selected) tab.selectedIconRes else tab.unselectedIconRes
                            if (iconResource != null) {
                                Icon(
                                    painter = painterResource(iconResource),
                                    contentDescription = stringResource(tab.labelResId),
                                    modifier = Modifier.size(26.dp),
                                    tint = zapTint
                                )
                            } else {
                                val icon = if (tab == BottomTab.NOTIFICATIONS && isZapAnimating) {
                                    Icons.Outlined.CurrencyBitcoin
                                } else if (selected) {
                                    tab.selectedIcon
                                } else {
                                    tab.unselectedIcon
                                }
                                Icon(
                                    imageVector = icon!!,
                                    contentDescription = stringResource(tab.labelResId),
                                    modifier = Modifier.size(26.dp),
                                    tint = zapTint
                                )
                            }
                        }
                        if (hasUnread) {
                            // Unread state is a small orange punctuation mark in Postilla.
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = CircleShape
                                    )
                            )
                        }
                        if (tab == BottomTab.NOTIFICATIONS) {
                            val zeroFootprintModifier = Modifier
                                .size(120.dp)
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(
                                        constraints.copy(
                                            minWidth = 0,
                                            minHeight = 0
                                        )
                                    )
                                    layout(0, 0) {
                                        placeable.place(
                                            -placeable.width / 2,
                                            -placeable.height / 2
                                        )
                                    }
                                }
                            ZapBurstEffect(
                                isActive = isZapAnimating,
                                modifier = zeroFootprintModifier,
                                soundEnabled = notifSoundEnabled
                            )
                            IcqFlowerBurstEffect(
                                isActive = isReplyAnimating,
                                modifier = zeroFootprintModifier,
                                soundEnabled = notifSoundEnabled
                            )
                        }
                    }
                },
                label = null,
                alwaysShowLabel = false
            )
        }
    }
}
