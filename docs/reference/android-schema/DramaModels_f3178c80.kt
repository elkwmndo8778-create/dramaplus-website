package com.example.model

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes

enum class DramaCategory(val arabicTitle: String, val firestoreKey: String) {
    ALL("الكل", "all"),
    DRAMA("دراما", "drama"),
    ACTION("أكشن", "action"),
    ROMANCE("رومانسي", "romance"),
    COMEDY("كوميدي", "comedy"),
    THRILLER("إثارة", "thriller")
}

enum class HomeFeedTab(val arabicTitle: String, val testTag: String) {
    DISCOVER("اكتشف", "home_feed_tab_discover"),
    NEWEST("الأحدث", "home_feed_tab_newest"),
    MOST_VIEWED("الأكثر مشاهدة", "home_feed_tab_most_viewed")
}

enum class RecommendationsTopTab(val arabicTitle: String, val testTag: String) {
    RECOMMENDATIONS("توصيات", "rec_top_tab_recommendations"),
    MY_LIST("قائمتي", "rec_top_tab_my_list"),
    ALL_SERIES("كل المسلسلات", "rec_top_tab_all_series")
}

data class PaginatedRecommendationsResult(
    val items: List<ReelFeedItem>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val totalValidEpisodesCount: Int
)

enum class SortOption(val arabicLabel: String) {
    HIGHEST_RATED("الأعلى تقييماً"),
    NEWEST("الأحدث إنتاجاً"),
    MOST_EPISODES("الأكثر حلقات")
}

enum class BottomNavTab(val route: String, val arabicLabel: String, val testTag: String) {
    HOME("home", "الرئيسية", "nav_tab_home"),
    SEARCH("recommendations", "توصيات", "nav_tab_search"),
    REWARDS("rewards", "المكافآت", "nav_tab_rewards"),
    FAVORITES("my_list", "قائمتي", "nav_tab_favorites"),
    PROFILE("profile", "حسابي", "nav_tab_profile")
}

enum class PreloadStatus {
    IDLE,
    PRELOADING,
    READY,
    LOCAL_DEMO_READY,
    FALLBACK_LOCAL,
    STORAGE_ERROR
}

enum class EpisodeLockMetadataStatus {
    /** Explicitly free episode (`isLockedByDefault == false` and `unlockCostCoins == 0`). */
    EXPLICIT_UNLOCKED,

    /** Explicitly locked episode with a valid point cost (`isLockedByDefault == true` and `unlockCostCoins in 1..10_000`). */
    EXPLICIT_LOCKED,

    /**
     * Missing, malformed, or contradictory lock metadata (e.g., missing or non-boolean `isLockedByDefault`
     * on a Firestore episode document, non-integer `unlockCostCoins`, `isLockedByDefault == true` with
     * `unlockCostCoins !in 1..10_000`, or `isLockedByDefault == false` with `unlockCostCoins != 0`).
     * MUST FAIL CLOSED: Never treated as a free episode.
     */
    INVALID_OR_MISSING_LOCK_METADATA
}

data class Episode(
    val id: String,
    val seriesId: String,
    val episodeNumber: Int,
    val title: String,
    val synopsis: String,
    val durationLabel: String,
    val durationSeconds: Int,
    @param:RawRes val localVideoResId: Int = 0,
    val videoUrl: String? = null,
    val viewsLabel: String,
    val likesBaseCount: Int = UNAVAILABLE_LIKE_COUNT,
    val sharesBaseCount: Int = 310,
    val remoteVideoUrl: String? = videoUrl,
    val subtitles: List<SubtitleCue> = emptyList(),
    val isLockedByDefault: Boolean = false,
    val unlockCostCoins: Int = 0,
    val hasValidLockMetadata: Boolean = true
) {
    /**
     * Direct HTTP/HTTPS stream URL (e.g. Cloudinary direct MP4 URL) used by Media3 ExoPlayer.
     */
    val effectiveVideoUrl: String?
        get() = videoUrl?.takeIf { it.isNotBlank() } ?: remoteVideoUrl?.takeIf { it.isNotBlank() }

    /**
     * True only when this episode has an actual direct remote video stream URL (`videoUrl`).
     * Distinguishes real streamed episodes from local demo fallback episodes.
     */
    val hasRealRemoteStream: Boolean
        get() = !effectiveVideoUrl.isNullOrBlank()

    /**
     * Returns the verified public like count from `/episode_stats/{episodeId}` when available (`>= 0`),
     * or `null` when no verified count is available (`likesBaseCount < 0` or legacy synthetic `1240`/`1200`).
     * Explicitly distinguishes between a verified `0`, a verified `> 0`, and unavailable (`null`).
     */
    val verifiedLikesCountOrNull: Int?
        get() = likesBaseCount.takeIf { it >= 0 && it != 1240 && it != 1200 }

    /**
     * Evaluates the tri-state episode lock metadata status (`EXPLICIT_UNLOCKED`, `EXPLICIT_LOCKED`,
     * or `INVALID_OR_MISSING_LOCK_METADATA`). Any missing, malformed, or contradictory lock state
     * resolves to `INVALID_OR_MISSING_LOCK_METADATA` (Fail-Closed).
     */
    val lockMetadataStatus: EpisodeLockMetadataStatus
        get() = when {
            !hasValidLockMetadata -> EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
            !isLockedByDefault && unlockCostCoins == 0 -> EpisodeLockMetadataStatus.EXPLICIT_UNLOCKED
            isLockedByDefault && unlockCostCoins in MIN_EPISODE_UNLOCK_COST_POINTS..MAX_EPISODE_UNLOCK_COST_POINTS ->
                EpisodeLockMetadataStatus.EXPLICIT_LOCKED
            else -> EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA
        }

    val isExplicitlyFreeEpisode: Boolean
        get() = lockMetadataStatus == EpisodeLockMetadataStatus.EXPLICIT_UNLOCKED

    val isExplicitlyLockedEpisode: Boolean
        get() = lockMetadataStatus == EpisodeLockMetadataStatus.EXPLICIT_LOCKED

    val isLockMetadataMissingOrInvalid: Boolean
        get() = lockMetadataStatus == EpisodeLockMetadataStatus.INVALID_OR_MISSING_LOCK_METADATA

    /**
     * Fail-Closed check: returns `true` unless the episode is explicitly verified free (`EXPLICIT_UNLOCKED`).
     */
    val requiresUnlockOrFailsClosed: Boolean
        get() = lockMetadataStatus != EpisodeLockMetadataStatus.EXPLICIT_UNLOCKED

    companion object {
        const val UNAVAILABLE_LIKE_COUNT: Int = -1
        const val MIN_EPISODE_UNLOCK_COST_POINTS: Int = 1
        const val MAX_EPISODE_UNLOCK_COST_POINTS: Int = 10_000
    }
}

data class SubtitleCue(
    val startSec: Int,
    val endSec: Int,
    val text: String
)

data class ReelComment(
    val id: String,
    val seriesId: String = "",
    val episodeId: String,
    val userId: String = "",
    val authorName: String,
    val authorBadge: String,
    val text: String,
    val timeAgoLabel: String,
    val createdAtEpochMs: Long = 0L
) {
    /**
     * Verifies that this comment holds all mandatory non-blank identity, path, and timestamp fields
     * required before writing to or trusting from `/series/{seriesId}/episodes/{episodeId}/comments/{commentId}`.
     */
    fun hasValidCloudIdentity(): Boolean =
        id.trim().isNotEmpty() &&
            seriesId.trim().isNotEmpty() &&
            episodeId.trim().isNotEmpty() &&
            userId.trim().isNotEmpty() &&
            userId.trim() != "local_device" &&
            authorName.trim().length in 1..80 &&
            text.trim().length in 1..500 &&
            timeAgoLabel.trim().length in 1..40 &&
            createdAtEpochMs >= 0L
}

data class ReelFeedItem(
    val series: ShortSeries,
    val episode: Episode,
    val totalEpisodesInSeries: Int
) {
    val reelKey: String get() = "${series.id}_${episode.id}"
}

enum class HomeSeeAllSectionType(val arabicTitle: String, val testTag: String) {
    CONTINUE_WATCHING("متابعة المشاهدة", "see_all_continue_watching"),
    MOST_VIEWED("الأكثر مشاهدة", "see_all_most_viewed"),
    DRAMA_PLUS_PICKS("مختارات Drama Plus", "see_all_drama_plus_picks"),
    YOU_MAY_LIKE("قد يعجبك", "see_all_you_may_like")
}

data class SeriesRightsConfig(
    val seriesId: String,
    val rightsHolder: String,
    val licenseType: String,
    val contractReferenceNumber: String,
    val contractSummaryAndTerms: String,
    val authorizedRegions: String,
    val licenseValidFromEpochMs: Long,
    val licenseExpiresAtEpochMs: Long? = null,
    val contractDocumentSha256: String? = null,
    val licensorContactEmail: String? = null,
    val internalNotes: String? = null
)

data class ShortSeries(
    val id: String,
    val title: String,
    val tagline: String,
    val description: String,
    val category: DramaCategory,
    val secondaryCategory: DramaCategory? = null,
    val rating: Double,
    val releaseYear: Int = 0,
    @param:DrawableRes val coverResId: Int = 0,
    val coverImageUrl: String = "",
    val cast: List<String> = emptyList(),
    val director: String = "",
    val ageRating: String = "+13",
    val viewsCountLabel: String = "جديد",
    val viewsCount: Long = 0L,
    val publishedAtEpochMs: Long = 0L,
    val publicationStatus: String = "draft",
    val publicCatalogEligible: Boolean = false,
    val rightsExpireAtEpochMs: Long = 9_999_999_999_999L,
    val rightsHolder: String = "",
    val licenseType: String = "",
    val publishedEpisodesCount: Int = 0,
    val publishedToAudienceEpisodesCount: Int = 0,
    val isFeatured: Boolean = false,
    val isExclusive: Boolean = false,
    val firestoreDocumentPath: String = "",
    val episodes: List<Episode> = emptyList()
) {
    val episodeCount: Int get() = episodes.size

    val formattedViewsLabel: String
        get() = when {
            viewsCount >= 1_000_000L -> String.format(java.util.Locale.US, "%.1f مليون مشاهدة", viewsCount / 1_000_000.0)
            viewsCount >= 1_000L -> String.format(java.util.Locale.US, "%.1f ألف مشاهدة", viewsCount / 1_000.0)
            viewsCount > 0L -> "$viewsCount مشاهدة"
            viewsCountLabel.isNotBlank() -> viewsCountLabel
            else -> "جديد"
        }
}

data class WatchProgress(
    val userId: String = "local_device",
    val seriesId: String,
    val episodeId: String,
    val episodeNumber: Int,
    val episodeTitle: String,
    val progressFraction: Float,
    val lastPositionMs: Int,
    val timestampMillis: Long
)

enum class AuthSessionState {
    LOADING,
    AUTHENTICATED,
    UNAUTHENTICATED
}

data class UserProfileState(
    val uid: String = "",
    val displayName: String = "غير مسجل الدخول",
    val email: String = "سجّل الدخول عبر Google لربط حسابك في Firebase",
    val membershipBadge: String = "وضع التصفح بدون حساب",
    val isGuestMode: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val highDefinitionOverWifi: Boolean = true,
    val arabicSubtitlesEnabled: Boolean = true,
    val firebaseReadyMode: Boolean = true
)

enum class AdminRole(val firestoreValue: String, val arabicLabel: String) {
    NONE("none", "مستخدم عادي"),
    USER("user", "مستخدم"),
    MODERATOR("moderator", "مشرف محتوى"),
    ADMIN("admin", "مدير النظام"),
    OWNER("owner", "المالك الرئيسي");

    val hasAdminDashboardAccess: Boolean
        get() = this == OWNER || this == ADMIN

    val canModerateComments: Boolean
        get() = this == OWNER || this == ADMIN || this == MODERATOR

    companion object {
        fun fromFirestoreValue(value: String?): AdminRole =
            entries.find { it.firestoreValue.equals(value?.trim(), ignoreCase = true) } ?: NONE
    }
}

enum class AdminDashboardSection(val arabicTitle: String, val testTag: String) {
    OVERVIEW("الإحصائيات", "admin_tab_overview"),
    SERIES("المسلسلات", "admin_tab_series"),
    EPISODES("الحلقات وCloudinary", "admin_tab_episodes"),
    USERS("المستخدمون", "admin_tab_users"),
    SUBSCRIPTIONS("الاشتراكات وPremium", "admin_tab_subscriptions"),
    SETTINGS_ADS("الإعدادات والإعلانات", "admin_tab_settings_ads")
}

data class AdminEpisodesSectionState(
    val selectedSeriesId: String = "",
    val editingEpisodeId: String? = null,
    val episodeNumberText: String = "1",
    val episodeTitle: String = "",
    val episodeSynopsis: String = "",
    val durationLabel: String = "03:30",
    val cloudinaryVideoUrl: String = ""
)

data class ManagedUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val role: AdminRole = AdminRole.USER,
    val isPremium: Boolean = false,
    val isSuspended: Boolean = false,
    val lastActiveLabel: String = "اليوم"
)

data class SubscriptionPlanConfig(
    val monthlyPriceUsd: Double = 4.99,
    val annualPriceUsd: Double = 39.99,
    val freeTrialDays: Int = 7,
    val premiumAdFreeEnabled: Boolean = true,
    val premiumUltraHdEnabled: Boolean = true,
    val premiumEarlyAccessEnabled: Boolean = true,
    val premiumOfflineDownloadEnabled: Boolean = true,
    val vipBadgeLabel: String = "Drama+ VIP"
)

data class AppAdsAndSettingsConfig(
    val adsEnabled: Boolean = true,
    val bannerAdsEnabled: Boolean = true,
    val preRollVideoAdsEnabled: Boolean = true,
    val interstitialFrequencyEpisodes: Int = 3,
    val adNetworkProviderLabel: String = "DramaPlus AdServer",
    val maintenanceMode: Boolean = false,
    val forceUpdateRequired: Boolean = false,
    val minSupportedVersion: String = "1.0.0",
    val announcementBanner: String = "مرحباً بكم في Drama Plus — شاهد أحدث المسلسلات القصيرة بجودة سينمائية"
)

data class AdminAnalyticsSummary(
    val totalSeriesCount: Int = 0,
    val totalEpisodesCount: Int = 0,
    val cloudinaryLinkedEpisodesCount: Int = 0,
    val totalViewsEstimateLabel: String = "0 مشاهدة",
    val totalFavoritesCount: Int = 0,
    val totalLikesCount: Int = 0,
    val totalCommentsCount: Int = 0,
    val totalSharesCount: Int = 0,
    val activePremiumUsersCount: Int = 0,
    val totalManagedUsersCount: Int = 0
)

enum class RewardClaimType(
    val firestoreValue: String,
    val pointsAwarded: Int,
    val requiredEvidenceCount: Int,
    val arabicTitle: String
) {
    DAILY_CHECKIN("DAILY_CHECKIN", 50, 0, "مكافأة الحضور اليومي"),
    MISSION_WATCH_3("MISSION_WATCH_3", 90, 3, "مهمة مشاهدة 3 حلقات"),
    MISSION_FAV_2("MISSION_FAV_2", 30, 2, "مهمة إضافة مسلسلين للمفضلة"),
    MISSION_LIKE_2("MISSION_LIKE_2", 20, 2, "مهمة الإعجاب بحلقتين");

    val wireValue: String
        get() = firestoreValue

    fun buildDeterministicClaimId(uid: String, utcDayIndex: Long): String {
        val cleanUid = uid.trim()
        return when (this) {
            DAILY_CHECKIN -> "daily_${cleanUid}_$utcDayIndex"
            MISSION_WATCH_3 -> "mission_${cleanUid}_watch_3"
            MISSION_FAV_2 -> "mission_${cleanUid}_fav_2"
            MISSION_LIKE_2 -> "mission_${cleanUid}_like_2"
        }
    }

    fun expectedClaimId(uid: String, utcDayIndex: Long): String =
        buildDeterministicClaimId(uid, utcDayIndex)

    companion object {
        fun fromFirestoreValue(value: String?): RewardClaimType? =
            entries.find { it.firestoreValue == value?.trim() }

        fun fromWireValue(value: String?): RewardClaimType? =
            fromFirestoreValue(value)
    }
}

data class RewardWalletState(
    val uid: String = "",
    val freePointsBalance: Int = 0,
    val lifetimeEarnedFreePoints: Int = 0,
    val lifetimeSpentFreePoints: Int = 0,
    val purchasedCoinsBalance: Int = 0,
    val lastDailyClaimDayIndex: Long = -1L,
    val dailyStreakCount: Int = 0,
    val claimedWatch3Mission: Boolean = false,
    val claimedFav2Mission: Boolean = false,
    val claimedLike2Mission: Boolean = false,
    val lastClaimId: String = "",
    val lastClaimPointsDelta: Int = 0,
    val updatedAtEpochMs: Long = 0L,
    val existsInCloud: Boolean = false
) {
    val documentExists: Boolean
        get() = existsInCloud

    fun isDailyClaimedForUtcDay(utcDayIndex: Long): Boolean =
        existsInCloud && lastDailyClaimDayIndex >= utcDayIndex && utcDayIndex >= 0L

    fun isMissionClaimed(claimType: RewardClaimType, currentUtcDayIndex: Long): Boolean =
        when (claimType) {
            RewardClaimType.DAILY_CHECKIN -> isDailyClaimedForUtcDay(currentUtcDayIndex)
            RewardClaimType.MISSION_WATCH_3 -> existsInCloud && claimedWatch3Mission
            RewardClaimType.MISSION_FAV_2 -> existsInCloud && claimedFav2Mission
            RewardClaimType.MISSION_LIKE_2 -> existsInCloud && claimedLike2Mission
        }
}

data class RewardClaimRecord(
    val claimId: String,
    val uid: String,
    val claimType: RewardClaimType,
    val pointsAwarded: Int,
    val dayIndex: Long,
    val evidenceIds: List<String>,
    val walletBalanceAfter: Int,
    val claimedAtEpochMs: Long
)

data class RewardClaimTransitionOutcome(
    val wallet: RewardWalletState,
    val claim: RewardClaimRecord
)

enum class DailyCheckInCallableStatus(val wireValue: String) {
    CLAIMED("CLAIMED"),
    ALREADY_CLAIMED("ALREADY_CLAIMED");

    companion object {
        fun fromWireValue(value: String?): DailyCheckInCallableStatus? =
            entries.find { it.wireValue.equals(value?.trim(), ignoreCase = true) }
    }
}

data class DailyCheckInCallableOutcome(
    val status: DailyCheckInCallableStatus,
    val alreadyClaimed: Boolean,
    val uid: String,
    val claimId: String,
    val ledgerEntryId: String,
    val dayIndex: Long,
    val pointsAwarded: Int,
    val freePointsBalance: Int,
    val lifetimeEarnedFreePoints: Int,
    val lifetimeSpentFreePoints: Int,
    val purchasedCoinsBalance: Int,
    val dailyStreakCount: Int,
    val lastDailyClaimDayIndex: Long,
    val serverTimestampIso: String,
    val serverEpochMs: Long,
    val syncedWallet: RewardWalletState
)

/**
 * Phase 2I-2 — Parsed response from the authoritative `claimMissionReward` Cloud Function (`functions/src/index.ts`).
 *
 * Matches the exact fields of `ClaimMissionRewardResponse` returned by the server without
 * inventing or requiring fields absent from the Cloud Function contract.
 */
data class MissionRewardCallableOutcome(
    val status: DailyCheckInCallableStatus,
    val alreadyClaimed: Boolean,
    val uid: String,
    val missionType: RewardClaimType,
    val claimId: String,
    val ledgerEntryId: String,
    val progressId: String,
    val dayIndex: Long,
    val pointsAwarded: Int,
    val verifiedEvidenceIds: List<String>,
    val freePointsBalance: Int,
    val lifetimeEarnedFreePoints: Int,
    val lifetimeSpentFreePoints: Int,
    val purchasedCoinsBalance: Int,
    val dailyStreakCount: Int,
    val lastDailyClaimDayIndex: Long,
    val claimedWatch3Mission: Boolean,
    val claimedFav2Mission: Boolean,
    val claimedLike2Mission: Boolean,
    val serverEpochMs: Long,
    val syncedWallet: RewardWalletState
)

/**
 * Phase 2L-2A — Allowed status values returned by the authoritative `unlockEpisode` Cloud Function.
 * Only exact uppercase wire values (`UNLOCKED`, `ALREADY_UNLOCKED`) are accepted.
 */
enum class EpisodeUnlockCallableStatus(val wireValue: String) {
    UNLOCKED("UNLOCKED"),
    ALREADY_UNLOCKED("ALREADY_UNLOCKED");

    companion object {
        fun fromWireValue(value: String?): EpisodeUnlockCallableStatus? =
            entries.find { it.wireValue == value }
    }
}

/**
 * Phase 2L-2A — Parsed and validated response from the authoritative `unlockEpisode` Cloud Function
 * (`functions/src/index.ts`, `UnlockEpisodeResponse`).
 */
data class EpisodeUnlockCallableOutcome(
    val status: EpisodeUnlockCallableStatus,
    val alreadyUnlocked: Boolean,
    val uid: String,
    val seriesId: String,
    val episodeId: String,
    val redemptionId: String,
    val ledgerEntryId: String,
    val pointsDeducted: Int,
    val freePointsBalance: Int,
    val lifetimeEarnedFreePoints: Int,
    val lifetimeSpentFreePoints: Int,
    val purchasedCoinsBalance: Int,
    val lastClaimId: String,
    val lastClaimPointsDelta: Int,
    val serverEpochMs: Long,
    val syncedWallet: RewardWalletState?
)

/**
 * Phase 2L-2A — Server-verified episode unlock receipt from `/reward_redemptions/{redemptionId}`.
 */
data class VerifiedEpisodeUnlockReceipt(
    val redemptionId: String,
    val uid: String,
    val redemptionType: String,
    val targetId: String,
    val seriesId: String,
    val episodeId: String,
    val pointsCost: Int,
    val ledgerEntryId: String,
    val createdAtEpochMs: Long,
    val createdAt: String
) {
    val compositeEpisodeKey: String
        get() = "$seriesId:$episodeId"
}

/**
 * Phase 2L-2A — Read-only Fail-Closed feature availability snapshot of `/reward_config/global`.
 * Episode unlock is available ONLY when [documentExists] is true, [rewardsSystemEnabled] is true,
 * and [redemptionEnabled] is true.
 */
data class RewardFeatureConfigState(
    val documentExists: Boolean = false,
    val rewardsSystemEnabled: Boolean = false,
    val redemptionEnabled: Boolean = false,
    val dailyCheckInBasePoints: Int = 50,
    val maxFreePointsBalance: Int = 1_000_000,
    val updatedAtEpochMs: Long = 0L
) {
    val isEpisodeUnlockAvailable: Boolean
        get() = documentExists && rewardsSystemEnabled && redemptionEnabled
}

/**
 * Phase 2L-2B-1 — Fail-closed playback authorization decision for an episode within the current user session.
 */
enum class EpisodePlaybackAccessDecision(val isAllowed: Boolean) {
    ALLOWED_EXPLICIT_FREE(true),
    ALLOWED_VERIFIED_RECEIPT(true),
    DENIED_INVALID_OR_MISSING_METADATA(false),
    DENIED_UNAUTHENTICATED_OR_GUEST(false),
    DENIED_REWARD_CONFIG_UNAVAILABLE_OR_DISABLED(false),
    DENIED_MISSING_OR_UNVERIFIED_RECEIPT(false)
}

/**
 * Primary-Owner-only sanitized diagnostic record for in-memory reward claim / sync stages.
 * Contains zero PII, UIDs, emails, tokens, or API keys.
 */
data class RewardStageDiagnosticEntry(
    val stage: String,
    val attempt: Int,
    val claimType: String,
    val code: String,
    val detail: String,
    val rawSanitizedLine: String
) {
    fun toFormattedClipboardBlock(index: Int): String = buildString {
        append("#").append(index + 1)
        append(" | stage=").append(stage)
        append(" | attempt=").append(attempt)
        append(" | claimType=").append(claimType)
        append(" | code=").append(code)
        append(" | detail=").append(detail)
    }

    companion object {
        private val STAGE_DIAG_REGEX = Regex(
            "^\\[REWARD_STAGE_DIAG]\\s+stage=([^\\s]+)\\s+attempt=(\\d+)\\s+claimType=([^\\s]+)\\s+code=([^\\s]+)\\s+detail=(.*)$"
        )
        private val SAFE_DIAG_REGEX = Regex(
            "^\\[REWARD_DIAG_SAFE]\\[([^]]+)]\\s+(.*)$"
        )

        fun parseFromSanitizedLine(line: String): RewardStageDiagnosticEntry? {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return null

            val stageMatch = STAGE_DIAG_REGEX.find(trimmed)
            if (stageMatch != null) {
                val stage = stageMatch.groupValues[1].ifBlank { "UNKNOWN_STAGE" }
                val attempt = stageMatch.groupValues[2].toIntOrNull() ?: 1
                val claimType = stageMatch.groupValues[3].ifBlank { "UNKNOWN" }
                val code = stageMatch.groupValues[4].ifBlank { "UNKNOWN_CODE" }
                val detail = stageMatch.groupValues[5].ifBlank { "EMPTY_ERROR" }
                return RewardStageDiagnosticEntry(
                    stage = stage,
                    attempt = attempt,
                    claimType = claimType,
                    code = code,
                    detail = detail,
                    rawSanitizedLine = trimmed
                )
            }

            val safeMatch = SAFE_DIAG_REGEX.find(trimmed)
            if (safeMatch != null) {
                val operation = safeMatch.groupValues[1].ifBlank { "REWARD_OP" }
                val detail = safeMatch.groupValues[2].ifBlank { "EMPTY_ERROR" }
                val inferredClaimType = when {
                    operation.contains("DAILY", ignoreCase = true) -> RewardClaimType.DAILY_CHECKIN.wireValue
                    operation.contains("WATCH_3", ignoreCase = true) -> RewardClaimType.MISSION_WATCH_3.wireValue
                    operation.contains("FAV_2", ignoreCase = true) -> RewardClaimType.MISSION_FAV_2.wireValue
                    operation.contains("LIKE_2", ignoreCase = true) -> RewardClaimType.MISSION_LIKE_2.wireValue
                    operation.contains("WALLET", ignoreCase = true) -> "WALLET_SYNC"
                    else -> "REWARD_OP"
                }
                val inferredCode = detail.substringBefore(":").trim()
                    .takeIf { it.matches(Regex("^[A-Z0-9_]{3,40}$")) }
                    ?: "DIAG_EVENT"
                return RewardStageDiagnosticEntry(
                    stage = operation,
                    attempt = 1,
                    claimType = inferredClaimType,
                    code = inferredCode,
                    detail = detail,
                    rawSanitizedLine = trimmed
                )
            }

            return null
        }
    }
}

