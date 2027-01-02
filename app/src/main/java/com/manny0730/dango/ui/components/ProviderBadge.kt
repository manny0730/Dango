package com.manny0730.dango.ui.components

import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
import com.manny0730.dango.data.list.WatchlistMode
import com.manny0730.dango.ui.auth.AuthErrorUi
import com.manny0730.dango.ui.theme.DangoTheme

@Composable
fun providerDisplayName(provider: AuthProvider): String = when (provider) {
    AuthProvider.MAL -> stringResource(R.string.provider_mal_name)
    AuthProvider.ANILIST -> stringResource(R.string.provider_anilist_name)
}

@Composable
fun providerShortName(provider: AuthProvider): String = when (provider) {
    AuthProvider.MAL -> stringResource(R.string.provider_mal_short)
    AuthProvider.ANILIST -> stringResource(R.string.provider_anilist_short)
}

@Composable
fun providerContainerColor(provider: AuthProvider): Color = when (provider) {
    AuthProvider.MAL -> DangoTheme.extendedColors.malContainer
    AuthProvider.ANILIST -> DangoTheme.extendedColors.anilistContainer
}

@Composable
fun providerOnContainerColor(provider: AuthProvider): Color = when (provider) {
    AuthProvider.MAL -> DangoTheme.extendedColors.onMalContainer
    AuthProvider.ANILIST -> DangoTheme.extendedColors.onAnilistContainer
}

@Composable
fun providerAccentColor(provider: AuthProvider): Color = when (provider) {
    AuthProvider.MAL -> DangoTheme.extendedColors.malAccent
    AuthProvider.ANILIST -> DangoTheme.extendedColors.anilistAccent
}

/**
 * Renders the swappable mochi-blob provider mark (`ic_provider_mal` or `ic_provider_anilist`)
 * without tint overrides so exported Illustrator vector drawables swap in cleanly.
 */
@Composable
fun DangoProviderMark(
    provider: AuthProvider,
    modifier: Modifier = Modifier,
    width: Dp = 40.dp,
    height: Dp = 30.dp,
) {
    val drawableRes = when (provider) {
        AuthProvider.MAL -> R.drawable.ic_provider_mal
        AuthProvider.ANILIST -> R.drawable.ic_provider_anilist
    }
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        modifier = modifier.size(width = width, height = height),
    )
}

/**
 * Top-right Dango identity indicator: shows a single circle-eyed mochi Dango for Single Account
 * Mode (`MAL` or `AniList`) or twin mochi Dangos nestled side-by-side for Merged Mode (`Merged`).
 *
 * Single tap opens Profile & Settings; long press opens the compact Account Switcher shortcut.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DangoModeIndicator(
    mode: WatchlistMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val drawableRes = when (mode) {
        WatchlistMode.MAL_ONLY -> R.drawable.ic_dango_single_mal
        WatchlistMode.ANILIST_ONLY -> R.drawable.ic_dango_single_anilist
        WatchlistMode.MERGED -> R.drawable.ic_dango_merged
    }
    val label = when (mode) {
        WatchlistMode.MAL_ONLY -> stringResource(R.string.provider_mal_short)
        WatchlistMode.ANILIST_ONLY -> stringResource(R.string.provider_anilist_short)
        WatchlistMode.MERGED -> stringResource(R.string.mode_merged)
    }
    val iconWidth = if (mode == WatchlistMode.MERGED) 44.dp else 26.dp
    val openCd = stringResource(R.string.account_switcher_open_cd, label)
    val clickLabel = stringResource(R.string.account_switcher_open_action_label)
    val longClickLabel = stringResource(R.string.account_switcher_quick_switch_label)
    val indicatorShape = MaterialTheme.shapes.medium

    Surface(
        shape = indicatorShape,
        color = Color.Transparent,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(indicatorShape)
            .combinedClickable(
                onClickLabel = clickLabel,
                onLongClickLabel = if (onLongClick != null) longClickLabel else null,
                onClick = onClick,
                onLongClick = onLongClick?.let { callback ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        callback()
                    }
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = openCd
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Image(
                painter = painterResource(drawableRes),
                contentDescription = null,
                modifier = Modifier.size(width = iconWidth, height = 20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun AuthErrorBanner(
    error: AuthErrorUi,
    onRetry: (AuthProvider) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = authErrorMessage(error)
    val retryProvider = error.retryProvider

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_dismiss))
                }
                if (retryProvider != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { onRetry(retryProvider) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(text = stringResource(R.string.action_retry))
                    }
                }
            }
        }
    }
}

@Composable
fun authErrorMessage(error: AuthErrorUi): String = when (error) {
    is AuthErrorUi.Cancelled -> stringResource(R.string.error_auth_cancelled)
    is AuthErrorUi.SessionExpired -> stringResource(R.string.error_auth_session_expired)
    is AuthErrorUi.StateMismatch -> stringResource(R.string.error_auth_state_mismatch)
    is AuthErrorUi.MissingClientId -> stringResource(
        R.string.error_auth_missing_client_id,
        providerDisplayName(error.retryProvider),
    )

    is AuthErrorUi.NoBrowser -> stringResource(R.string.error_auth_no_browser)
    is AuthErrorUi.RateLimited -> stringResource(
        R.string.error_auth_rate_limited,
        error.retryAfterSeconds,
    )

    is AuthErrorUi.Generic -> {
        val name = error.retryProvider?.let { providerDisplayName(it) }
            ?: stringResource(R.string.app_name)
        stringResource(R.string.error_auth_generic, name)
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }

    val alpha = if (animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "dango_shimmer")
        val animated by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dango_shimmer_alpha",
        )
        animated
    } else {
        0.65f
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)),
    )
}

@Composable
fun SessionBootstrapSkeleton(modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .width(120.dp)
                        .height(28.dp),
                    shape = MaterialTheme.shapes.small,
                )
                ShimmerBox(
                    modifier = Modifier
                        .width(92.dp)
                        .height(36.dp),
                    shape = CircleShape,
                )
            }
            repeat(4) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    shape = MaterialTheme.shapes.medium,
                )
            }
        }
    }
}

@Preview(name = "Dango Indicators Light", showBackground = true)
@Preview(
    name = "Dango Indicators Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DangoIndicatorsPreview() {
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DangoModeIndicator(mode = WatchlistMode.MAL_ONLY, onClick = {})
                    DangoModeIndicator(mode = WatchlistMode.ANILIST_ONLY, onClick = {})
                    DangoModeIndicator(mode = WatchlistMode.MERGED, onClick = {})
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DangoProviderMark(provider = AuthProvider.MAL)
                    DangoProviderMark(provider = AuthProvider.ANILIST)
                }
            }
        }
    }
}
