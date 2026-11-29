package com.mbinfoware.app.data.remoteconfig

/**
 * Deterministic scheduled campaign evaluator and final [ResolvedStorefrontConfig] resolver.
 *
 * Evaluation rules:
 * 1. Only campaigns passing [RemoteConfigValidator.validateCampaign] are eligible.
 * 2. In live mode (`includeDraftCampaigns = false`), only [CampaignStatus.PUBLISHED] campaigns are eligible.
 * 3. Active window is strictly half-open `[startAtEpochMs, endAtEpochMs)`:
 *    active iff `now >= startAtEpochMs && now < endAtEpochMs`.
 * 4. If the evaluated clock is unusable (`clockEvaluation.clockUsableForCampaigns == false`),
 *    no scheduled campaign is activated to prevent expired or invalid promotions from showing.
 * 5. Overlapping active campaigns are deterministically ranked by:
 *    - `priority` descending (higher priority wins)
 *    - `startAtEpochMs` descending (more recently started campaign wins)
 *    - `endAtEpochMs` ascending (shorter/sooner-ending campaign wins)
 *    - `id` ascending (deterministic tie-breaker)
 */
object CampaignScheduleEvaluator {

    private val CAMPAIGN_PRIORITY_COMPARATOR = Comparator<StorefrontCampaign> { a, b ->
        val byPriority = b.priority.compareTo(a.priority)
        if (byPriority != 0) return@Comparator byPriority

        val byStart = b.startAtEpochMs.compareTo(a.startAtEpochMs)
        if (byStart != 0) return@Comparator byStart

        val byEnd = a.endAtEpochMs.compareTo(b.endAtEpochMs)
        if (byEnd != 0) return@Comparator byEnd

        a.id.compareTo(b.id)
    }

    /**
     * Returns all valid, active campaigns at [effectiveNowEpochMs], ordered from highest to lowest precedence.
     */
    fun findActiveCampaigns(
        campaigns: List<StorefrontCampaign>,
        effectiveNowEpochMs: Long,
        includeDraftCampaigns: Boolean = false
    ): List<StorefrontCampaign> {
        if (effectiveNowEpochMs !in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS) {
            return emptyList()
        }

        return campaigns
            .asSequence()
            .filter { campaign ->
                val statusAllowed = when (campaign.status) {
                    CampaignStatus.PUBLISHED -> true
                    CampaignStatus.DRAFT -> includeDraftCampaigns
                    CampaignStatus.ARCHIVED -> false
                }
                if (!statusAllowed) return@filter false
                if (!RemoteConfigValidator.validateCampaign(campaign).valid) return@filter false
                effectiveNowEpochMs >= campaign.startAtEpochMs && effectiveNowEpochMs < campaign.endAtEpochMs
            }
            .sortedWith(CAMPAIGN_PRIORITY_COMPARATOR)
            .toList()
    }

    /**
     * Selects the single highest-precedence active campaign, or `null` if none apply
     * or if the clock evaluation is not usable for campaign scheduling.
     */
    fun selectWinningCampaign(
        campaigns: List<StorefrontCampaign>,
        clockEvaluation: ClockEvaluation,
        requireStrictTrustedClock: Boolean = false,
        includeDraftCampaigns: Boolean = false
    ): StorefrontCampaign? {
        if (!clockEvaluation.clockUsableForCampaigns) return null
        if (requireStrictTrustedClock &&
            clockEvaluation.trustLevel != ClockTrustLevel.SYNCED_FRESH &&
            clockEvaluation.trustLevel != ClockTrustLevel.STALE_NEEDS_RESYNC
        ) {
            return null
        }
        return findActiveCampaigns(
            campaigns = campaigns,
            effectiveNowEpochMs = clockEvaluation.effectiveNowEpochMs,
            includeDraftCampaigns = includeDraftCampaigns
        ).firstOrNull()
    }

    /**
     * Computes the earliest future timestamp at which campaign activation state could change
     * (either an upcoming campaign starting or a currently active campaign ending), or `null` if none.
     */
    fun nextTransitionEpochMs(
        campaigns: List<StorefrontCampaign>,
        effectiveNowEpochMs: Long,
        includeDraftCampaigns: Boolean = false
    ): Long? {
        if (effectiveNowEpochMs !in RemoteConfigConstants.MIN_CAMPAIGN_EPOCH_MS..RemoteConfigConstants.MAX_CAMPAIGN_EPOCH_MS) {
            return null
        }

        var earliest: Long? = null
        fun consider(ts: Long) {
            if (ts > effectiveNowEpochMs && (earliest == null || ts < earliest!!)) {
                earliest = ts
            }
        }

        for (campaign in campaigns) {
            val statusAllowed = campaign.status == CampaignStatus.PUBLISHED ||
                (includeDraftCampaigns && campaign.status == CampaignStatus.DRAFT)
            if (!statusAllowed) continue
            if (!RemoteConfigValidator.validateCampaign(campaign).valid) continue

            if (effectiveNowEpochMs < campaign.startAtEpochMs) {
                consider(campaign.startAtEpochMs)
            } else if (effectiveNowEpochMs < campaign.endAtEpochMs) {
                consider(campaign.endAtEpochMs)
            }
        }
        return earliest
    }

    /**
     * Merges the validated published configuration with any active scheduled campaign
     * into a ready-to-render [ResolvedStorefrontConfig].
     */
    fun resolveStorefrontConfig(
        published: PublishedStorefrontConfig,
        source: ConfigSource,
        campaigns: List<StorefrontCampaign>,
        clockEvaluation: ClockEvaluation,
        requireStrictTrustedClock: Boolean = false,
        includeDraftCampaigns: Boolean = false
    ): ResolvedStorefrontConfig {
        val core = published.core
        val activeCampaign = selectWinningCampaign(
            campaigns = campaigns,
            clockEvaluation = clockEvaluation,
            requireStrictTrustedClock = requireStrictTrustedClock,
            includeDraftCampaigns = includeDraftCampaigns
        )

        val effectiveTheme = if (activeCampaign != null &&
            activeCampaign.applyThemeOverride &&
            activeCampaign.themeOverride != null
        ) {
            activeCampaign.themeOverride
        } else {
            core.theme
        }

        val rawEffectiveBanner = if (activeCampaign != null && activeCampaign.bannerEnabled) {
            activeCampaign.toPromoBannerConfig()
        } else {
            core.promoBanner
        }

        // Global promoBannerEnabled feature flag acts as an operational kill-switch
        val effectivePromoBanner = if (core.featureFlags.promoBannerEnabled) {
            rawEffectiveBanner
        } else {
            rawEffectiveBanner.copy(enabled = false)
        }

        return ResolvedStorefrontConfig(
            publishedVersion = published.version,
            source = source,
            effectiveTheme = effectiveTheme,
            hero = core.hero,
            effectivePromoBanner = effectivePromoBanner,
            featureFlags = core.featureFlags,
            homepageSections = core.homepageSections,
            activeCampaign = activeCampaign,
            effectiveNowEpochMs = clockEvaluation.effectiveNowEpochMs,
            clockTrustLevel = clockEvaluation.trustLevel
        )
    }
}
