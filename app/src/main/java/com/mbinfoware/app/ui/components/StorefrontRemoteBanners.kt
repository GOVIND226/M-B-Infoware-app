package com.mbinfoware.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.ui.remoteconfig.MaintenanceBannerUiModel
import com.mbinfoware.app.ui.remoteconfig.PromoBannerUiModel
import com.mbinfoware.app.ui.theme.WarmAmber
import com.mbinfoware.app.ui.theme.WarmAmberInk
import com.mbinfoware.app.ui.theme.WarmAmberSoft

/**
 * Storefront promotional / scheduled campaign banner card powered by the hardened Stage 2
 * [RemoteBannerImage] component (HTTPS-only, no redirects, DNS/IP SSRF protection, 5 MiB cap,
 * offline disk/memory cache support, and seamless branded fallback).
 */
@Composable
fun StorefrontPromoBannerCard(
    banner: PromoBannerUiModel,
    isOffline: Boolean,
    onNavigate: (AppPage, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!banner.isVisible) return

    val navTarget = banner.navigationTarget
    val gradientFallbackColors = listOf(
        banner.backgroundColor,
        banner.backgroundColor.copy(alpha = 0.88f)
    )
    val cardModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp)
        .testTag("home_promo_banner_card")

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = banner.backgroundColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = if (navTarget != null) {
            cardModifier
                .clip(RoundedCornerShape(22.dp))
                .clickable { onNavigate(navTarget.page, navTarget.category) }
        } else {
            cardModifier
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 152.dp)
        ) {
            // Hardened Coil remote image layer with branded gradient fallback
            if (banner.imageUrl.isNotEmpty()) {
                RemoteBannerImage(
                    imageUrl = banner.imageUrl,
                    contentDescription = banner.title,
                    isOffline = isOffline,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                    fallbackContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(gradientFallbackColors))
                        )
                    }
                )
                // Contrast-preserving scrim so validated remote text always remains legible over photos
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    banner.backgroundColor.copy(alpha = 0.88f),
                                    banner.backgroundColor.copy(alpha = 0.62f)
                                )
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Brush.linearGradient(gradientFallbackColors))
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (banner.eyebrow.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = banner.textColor.copy(alpha = 0.16f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Campaign,
                                contentDescription = null,
                                tint = banner.textColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = banner.eyebrow,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = banner.textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_promo_banner_eyebrow")
                            )
                        }
                    }
                }

                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 28.sp
                    ),
                    color = banner.textColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_promo_banner_title")
                )

                if (banner.subtitle.isNotBlank()) {
                    Text(
                        text = banner.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = banner.textColor.copy(alpha = 0.92f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_promo_banner_subtitle")
                    )
                }

                if (banner.hasClickableCta && navTarget != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { onNavigate(navTarget.page, navTarget.category) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = banner.textColor,
                            contentColor = banner.backgroundColor
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("home_promo_banner_cta")
                    ) {
                        Text(
                            text = banner.ctaLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean, non-blocking storefront maintenance notice strip controlled by
 * `featureFlags.maintenanceBannerEnabled` and `featureFlags.maintenanceBannerText`.
 */
@Composable
fun StorefrontMaintenanceBanner(
    banner: MaintenanceBannerUiModel,
    modifier: Modifier = Modifier
) {
    if (!banner.isVisible) return

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WarmAmberSoft,
        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("storefront_maintenance_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = "Store notice",
                tint = WarmAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = WarmAmberInk,
                modifier = Modifier
                    .weight(1f)
                    .testTag("storefront_maintenance_banner_text")
            )
        }
    }
}
