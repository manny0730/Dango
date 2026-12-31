package com.manny0730.dango.ui.components

import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.manny0730.dango.R
import com.manny0730.dango.core.security.AuthProvider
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

@Composable
fun ProviderPill(
    provider: AuthProvider,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val containerColor = providerContainerColor(provider)
    val contentColor = providerOnContainerColor(provider)
    val accentColor = providerAccentColor(provider)

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 3.dp else 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = if (compact) providerShortName(provider) else providerDisplayName(provider),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AccountAvatar(
    username: String,
    avatarUrl: String?,
    provider: AuthProvider,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val context = LocalContext.current
    val pixelSize = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(48) }
    val initial = remember(username) {
        username.trim().firstOrNull()?.uppercase() ?: "D"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(providerContainerColor(provider)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge,
            color = providerOnContainerColor(provider),
        )
        if (!avatarUrl.isNullOrBlank()) {
            val request = remember(avatarUrl, pixelSize) {
                ImageRequest.Builder(context)
                    .data(avatarUrl)
                    .size(Size(pixelSize, pixelSize))
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = stringResource(R.string.avatar_cd, username),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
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
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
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
                        .width(116.dp)
                        .height(44.dp),
                    shape = CircleShape,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
                shape = MaterialTheme.shapes.large,
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
                shape = MaterialTheme.shapes.large,
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
                shape = MaterialTheme.shapes.large,
            )
        }
    }
}

@Preview(name = "Provider Badges Light", showBackground = true)
@Preview(
    name = "Provider Badges Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ProviderComponentsPreview() {
    DangoTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderPill(provider = AuthProvider.MAL)
                    ProviderPill(provider = AuthProvider.ANILIST)
                    ProviderPill(provider = AuthProvider.MAL, compact = true)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountAvatar(
                        username = "Manny",
                        avatarUrl = null,
                        provider = AuthProvider.MAL,
                    )
                    AccountAvatar(
                        username = "Sakura",
                        avatarUrl = null,
                        provider = AuthProvider.ANILIST,
                    )
                }
                AuthErrorBanner(
                    error = AuthErrorUi.StateMismatch(AuthProvider.MAL),
                    onRetry = {},
                    onDismiss = {},
                )
            }
        }
    }
}
