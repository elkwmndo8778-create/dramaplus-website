package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.R
import com.example.model.AdminAnalyticsSummary
import com.example.model.AdminDashboardSection
import com.example.model.AdminEpisodesSectionState
import com.example.model.AdminRole
import com.example.model.AppAdsAndSettingsConfig
import com.example.model.DramaCategory
import com.example.model.Episode
import com.example.model.ManagedUser
import com.example.model.PaginatedRecommendationsResult
import com.example.model.ReelComment
import com.example.model.ReelFeedItem
import com.example.model.ShortSeries
import com.example.model.SubscriptionPlanConfig
import com.example.model.SubtitleCue
import com.example.model.UserProfileState
import com.example.model.WatchProgress

/**
 * Clean Repository abstraction for Drama Plus:
 * - Persists WatchProgress, Favorites, Likes, Comments, and Share counts across app restarts via SharedPreferences.
 * - Supports full Admin CRUD for Series, Episodes (with direct Cloudinary MP4 links), Users, Subscriptions, and Settings.
 */
interface DramaRepository {
    val videoUrlRepository: EpisodeVideoUrlRepository
    fun getAllSeries(): List<ShortSeries>
    fun getSeriesById(seriesId: String): ShortSeries?
    fun getVerticalReelsFeed(startSeriesId: String? = null, startEpisodeId: String? = null): List<ReelFeedItem>
    fun getPaginatedRecommendationsReelsFeed(
        cursor: String? = null,
        pageSize: Int = 6,
        onlyFavoriteSeries: Boolean = false,
        excludedEpisodeIds: Set<String> = emptySet(),
        lastDisplayedSeriesId: String? = null
    ): PaginatedRecommendationsResult
    fun syncFeedFromFirestoreAndStorage(): List<ShortSeries>
    fun mergeCloudCatalog(
        cloudSeries: List<ShortSeries>,
        isSuccess: Boolean = true,
        estimatedServerNowMs: Long = System.currentTimeMillis()
    ): List<ShortSeries> = getAllSeries()
    fun getAdminSeries(): List<ShortSeries> = emptyList()
    fun getAdminSeriesById(seriesId: String): ShortSeries? = getAdminSeries().find { it.id == seriesId }
    fun replaceAdminCatalog(adminSeries: List<ShortSeries>): List<ShortSeries> = emptyList()
    fun clearAdminCatalog() {}
    fun upsertAdminSeries(series: ShortSeries): List<ShortSeries> = emptyList()
    fun deleteAdminSeries(seriesId: String): List<ShortSeries> = emptyList()
    fun upsertAdminEpisode(seriesId: String, episode: Episode): List<ShortSeries> = emptyList()
    fun deleteAdminEpisode(seriesId: String, episodeId: String): List<ShortSeries> = emptyList()
    fun mergeCloudWatchHistory(userId: String, remoteHistory: List<WatchProgress>): List<WatchProgress> = getWatchHistory(userId)
    fun mergeCloudLikedEpisodes(userId: String, remoteLikes: Set<String>): Set<String> = getLikedEpisodeIds(userId)
    fun registerEpisodeVideoUrl(episodeId: String, videoUrl: String): List<ShortSeries>
    fun upsertSeries(series: ShortSeries): List<ShortSeries>
    fun unpublishSeriesFromPublicCatalog(seriesId: String): List<ShortSeries> = getAllSeries()
    fun deleteSeries(seriesId: String): List<ShortSeries>
    fun upsertEpisode(seriesId: String, episode: Episode): List<ShortSeries>
    fun deleteEpisode(seriesId: String, episodeId: String): List<ShortSeries>
    fun getManagedUsers(): List<ManagedUser>
    fun upsertManagedUser(user: ManagedUser): List<ManagedUser>
    fun getSubscriptionPlanConfig(): SubscriptionPlanConfig
    fun updateSubscriptionPlanConfig(config: SubscriptionPlanConfig): SubscriptionPlanConfig
    fun getAppAdsAndSettingsConfig(): AppAdsAndSettingsConfig
    fun updateAppAdsAndSettingsConfig(config: AppAdsAndSettingsConfig): AppAdsAndSettingsConfig
    fun updatePublicAppStatusFields(
        maintenanceMode: Boolean,
        forceUpdateRequired: Boolean,
        minSupportedVersion: String,
        announcementBanner: String
    ): AppAdsAndSettingsConfig = updateAppAdsAndSettingsConfig(
        getAppAdsAndSettingsConfig().copy(
            maintenanceMode = maintenanceMode,
            forceUpdateRequired = forceUpdateRequired,
            minSupportedVersion = minSupportedVersion,
            announcementBanner = announcementBanner
        )
    )
    fun clearAdminSettingsConfig() {
        updateSubscriptionPlanConfig(SubscriptionPlanConfig())
        val current = getAppAdsAndSettingsConfig()
        val defaults = AppAdsAndSettingsConfig()
        updateAppAdsAndSettingsConfig(
            defaults.copy(
                maintenanceMode = current.maintenanceMode,
                forceUpdateRequired = current.forceUpdateRequired,
                minSupportedVersion = current.minSupportedVersion,
                announcementBanner = current.announcementBanner
            )
        )
    }
    fun getAdminAnalyticsSummary(): AdminAnalyticsSummary
    fun getFavoriteIds(): Set<String>
    fun toggleFavorite(seriesId: String): Set<String>
    fun setSeriesFavoritedState(seriesId: String, isFavorited: Boolean): Set<String> = getFavoriteIds()
    fun mergeCloudFavorites(remoteFavorites: Set<String>): Set<String> = getFavoriteIds()
    fun getLikedEpisodeIds(userId: String): Set<String>
    fun toggleEpisodeLike(userId: String, episodeId: String): Set<String>
    fun setEpisodeLikedState(userId: String, episodeId: String, isLiked: Boolean): Set<String> = getLikedEpisodeIds(userId)
    fun getVerifiedEpisodeLikeCount(episodeId: String): Int? = null
    fun updateVerifiedEpisodeLikeCount(episodeId: String, count: Int?) {}
    fun applyVerifiedEpisodeStatsMap(statsMap: Map<String, Int>) {}
    fun getCommentsForEpisode(episodeId: String): List<ReelComment>
    fun getVerifiedCommentsForEpisode(seriesId: String, episodeId: String): List<ReelComment> = emptyList()
    fun replaceVerifiedCommentsForEpisode(
        seriesId: String,
        episodeId: String,
        cloudComments: List<ReelComment>
    ): List<ReelComment> = emptyList()
    fun appendVerifiedComment(comment: ReelComment): List<ReelComment> = emptyList()
    fun removeVerifiedComment(seriesId: String, episodeId: String, commentId: String): List<ReelComment> = emptyList()
    fun clearAllVerifiedCommentsCache() {}
    fun addComment(episodeId: String, authorName: String, text: String): List<ReelComment>
    fun getEpisodeShareCount(episodeId: String, baseCount: Int): Int
    fun incrementEpisodeShareCount(episodeId: String, baseCount: Int): Int
    fun getWatchHistory(userId: String = "local_device"): List<WatchProgress>
    fun getWatchProgressForEpisode(userId: String, episodeId: String): WatchProgress?
    fun getLatestWatchProgressForSeries(userId: String, seriesId: String): WatchProgress? =
        getWatchHistory(userId).filter { it.seriesId == seriesId }.maxByOrNull { it.timestampMillis }
    fun saveWatchProgress(progress: WatchProgress): List<WatchProgress>
    fun flushWatchProgressImmediately(progress: WatchProgress): List<WatchProgress> = saveWatchProgress(progress)
    fun recordQualifiedEpisodeView(
        userId: String,
        seriesId: String,
        episodeId: String,
        watchedPositionMs: Int,
        durationMs: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean = false
    fun getReadNotificationIds(userId: String = "local_device"): Set<String> = emptySet()
    fun markNotificationsRead(userId: String = "local_device", notificationIds: Set<String>): Set<String> = emptySet()
    fun getRecentSearches(): List<String>
    fun addRecentSearch(query: String): List<String>
    fun clearRecentSearches(): List<String>
    fun getUserProfile(): UserProfileState
    fun updateUserProfile(profile: UserProfileState): UserProfileState
    fun getLastAdminSection(): AdminDashboardSection = AdminDashboardSection.OVERVIEW
    fun saveLastAdminSection(section: AdminDashboardSection) {}
    fun getLastAdminSelectedSeriesId(): String = ""
    fun saveLastAdminSelectedSeriesId(seriesId: String) {}
    fun getAdminEpisodesSectionState(): AdminEpisodesSectionState = AdminEpisodesSectionState()
    fun saveAdminEpisodesSectionState(state: AdminEpisodesSectionState): AdminEpisodesSectionState = state
}

class DemoFirebaseReadyRepository(
    context: Context? = null,
    override val videoUrlRepository: EpisodeVideoUrlRepository = CloudinaryEpisodeVideoUrlRepository(context)
) : DramaRepository {

    private val prefs: SharedPreferences? = try {
        context?.getSharedPreferences("drama_plus_prefs", Context.MODE_PRIVATE)
    } catch (_: Exception) {
        null
    }

    private val inMemoryFavorites = mutableSetOf<String>()
    private val inMemoryLikedEpisodesByUser = mutableMapOf<String, MutableSet<String>>()
    private val inMemoryVerifiedEpisodeLikeCounts = mutableMapOf<String, Int>()
    private val inMemoryReadNotificationsByUser = mutableMapOf<String, MutableSet<String>>()
    private val inMemoryShareCounts = mutableMapOf<String, Int>()
    private val inMemorySeriesViewsCounts = mutableMapOf<String, Long>()
    private val inMemoryLastViewTimestampByUserEpisode = mutableMapOf<String, Long>()
    private val inMemoryRecentSearches = mutableListOf<String>()
    private val inMemoryWatchHistory = mutableListOf<WatchProgress>()
    private var inMemoryProfile = UserProfileState()
    private var inMemoryAdminSection: AdminDashboardSection = AdminDashboardSection.OVERVIEW
    private var inMemoryAdminSelectedSeriesId: String = ""
    private var inMemoryAdminEpisodesState: AdminEpisodesSectionState = AdminEpisodesSectionState()

    private val inMemoryCommentsBySeriesAndEpisode = mutableMapOf<String, MutableList<ReelComment>>()
    private val commentsStorageLock = Any()

    private val defaultSubtitles = emptyList<SubtitleCue>()

    private val catalog: List<ShortSeries> = emptyList()

    private val mutableCatalog: MutableList<ShortSeries> = catalog.toMutableList()
    private val mutableAdminCatalog: MutableList<ShortSeries> = mutableListOf()

    private val managedUsers = mutableListOf<ManagedUser>()

    private var subscriptionPlanConfig = SubscriptionPlanConfig()
    private var appAdsAndSettingsConfig = AppAdsAndSettingsConfig()

    private val allEpisodesById: Map<String, Pair<ShortSeries, Episode>>
        get() = mutableCatalog.flatMap { series -> series.episodes.map { ep -> ep.id to (series to ep) } }.toMap()

    init {
        restorePersistedWatchHistory()
    }

    private fun normalizeStorageUserId(userId: String): String =
        userId.trim().ifBlank { "local_device" }

    private fun restorePersistedWatchHistory() {
        val sp = prefs ?: return
        val allKeys = sp.all.keys.filter { it.startsWith("${KEY_WATCH_HISTORY_LIST}_") }
        val usersToRestore = (allKeys.map { it.removePrefix("${KEY_WATCH_HISTORY_LIST}_") } +
            listOf("local_device")).distinct()
        for (uid in usersToRestore) {
            val serialized = sp.getString("${KEY_WATCH_HISTORY_LIST}_$uid", null)
            if (!serialized.isNullOrBlank()) {
                val parsed = serialized.split(";;").mapNotNull { entry ->
                    val parts = entry.split("|")
                    if (parts.size >= 7) {
                        try {
                            WatchProgress(
                                userId = parts[0],
                                seriesId = parts[1],
                                episodeId = parts[2],
                                episodeNumber = parts[3].toInt(),
                                episodeTitle = parts[4],
                                progressFraction = parts[5].toFloat(),
                                lastPositionMs = parts[6].toInt(),
                                timestampMillis = parts.getOrNull(7)?.toLongOrNull() ?: System.currentTimeMillis()
                            )
                        } catch (_: Throwable) {
                            null
                        }
                    } else {
                        null
                    }
                }
                if (parsed.isNotEmpty()) {
                    inMemoryWatchHistory.removeAll { it.userId == uid }
                    inMemoryWatchHistory.addAll(parsed)
                }
            }
        }
    }

    private fun persistUserWatchHistory(userId: String, commitImmediately: Boolean = false) {
        val sp = prefs ?: return
        val userEntries = inMemoryWatchHistory.filter { it.userId == userId }
        val serialized = userEntries.joinToString(";;") { item ->
            listOf(
                item.userId,
                item.seriesId,
                item.episodeId,
                item.episodeNumber.toString(),
                item.episodeTitle.replace("|", " ").replace(";;", " "),
                item.progressFraction.toString(),
                item.lastPositionMs.toString(),
                item.timestampMillis.toString()
            ).joinToString("|")
        }
        val editor = sp.edit()
            .putString("${KEY_WATCH_HISTORY_LIST}_$userId", serialized)
        if (commitImmediately) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    private fun resolveSeriesViewsCount(series: ShortSeries): Long {
        val persisted = prefs?.getLong("${KEY_SERIES_VIEWS}_${series.id}", -1L) ?: -1L
        val memory = inMemorySeriesViewsCounts[series.id] ?: -1L
        return maxOf(series.viewsCount, persisted, memory, 0L)
    }

    /**
     * Resolves the verified public like count for an episode (`>= 0`) or `null` when no verified
     * `/episode_stats/{episodeId}` document exists. Never converts `null` (unavailable) into `0`
     * and never falls back to synthetic placeholder defaults (`1240` or `1200`).
     */
    private fun resolveVerifiedEpisodeLikesCountOrNull(episode: Episode): Int? = synchronized(likesStorageLock) {
        inMemoryVerifiedEpisodeLikeCounts[episode.id.trim()]?.takeIf { it >= 0 }
    }

    private fun sanitizeSeriesEpisodesLikes(series: ShortSeries): ShortSeries {
        val updatedEps = series.episodes.map { ep ->
            val verifiedLikes = resolveVerifiedEpisodeLikesCountOrNull(ep)
            val encodedLikesBaseCount = verifiedLikes ?: Episode.UNAVAILABLE_LIKE_COUNT
            if (encodedLikesBaseCount != ep.likesBaseCount) {
                ep.copy(likesBaseCount = encodedLikesBaseCount)
            } else {
                ep
            }
        }
        return if (updatedEps != series.episodes) {
            series.copy(episodes = updatedEps)
        } else {
            series
        }
    }

    override fun getAllSeries(): List<ShortSeries> =
        videoUrlRepository.applyVideoUrlsToCatalog(
            mutableCatalog.map { series ->
                val withVerifiedLikes = sanitizeSeriesEpisodesLikes(series)
                val effectiveViews = resolveSeriesViewsCount(withVerifiedLikes)
                if (effectiveViews != withVerifiedLikes.viewsCount) {
                    withVerifiedLikes.copy(viewsCount = effectiveViews)
                } else {
                    withVerifiedLikes
                }
            }
        )

    override fun getSeriesById(seriesId: String): ShortSeries? =
        getAllSeries().find { it.id == seriesId }

    override fun getAdminSeries(): List<ShortSeries> =
        videoUrlRepository.applyVideoUrlsToCatalog(
            mutableAdminCatalog.map { series ->
                val withVerifiedLikes = sanitizeSeriesEpisodesLikes(series)
                val effectiveViews = resolveSeriesViewsCount(withVerifiedLikes)
                if (effectiveViews != withVerifiedLikes.viewsCount) {
                    withVerifiedLikes.copy(viewsCount = effectiveViews)
                } else {
                    withVerifiedLikes
                }
            }
        )

    override fun getAdminSeriesById(seriesId: String): ShortSeries? =
        getAdminSeries().find { it.id == seriesId }

    override fun replaceAdminCatalog(adminSeries: List<ShortSeries>): List<ShortSeries> {
        mutableAdminCatalog.clear()
        val seenIds = HashSet<String>()
        for (series in adminSeries) {
            val sId = series.id.trim()
            if (sId.isEmpty() || !seenIds.add(sId)) continue
            series.episodes.forEach { ep ->
                val cleanUrl = ep.effectiveVideoUrl?.trim()?.takeIf {
                    it.startsWith("https://") || it.startsWith("http://")
                }
                if (cleanUrl != null) {
                    videoUrlRepository.registerEpisodeVideoUrl(ep.id, cleanUrl)
                }
            }
            mutableAdminCatalog.add(series)
        }
        return getAdminSeries()
    }

    override fun clearAdminCatalog() {
        mutableAdminCatalog.clear()
    }

    override fun upsertAdminSeries(series: ShortSeries): List<ShortSeries> {
        val index = mutableAdminCatalog.indexOfFirst { it.id == series.id }
        if (index >= 0) {
            mutableAdminCatalog[index] = series
        } else {
            mutableAdminCatalog.add(0, series)
        }
        return getAdminSeries()
    }

    private val Episode.isPublished: Boolean
        get() = hasRealRemoteStream

    private fun cleanupLocalEpisodeArtifacts(seriesId: String, episodeId: String) {
        val cleanSeriesId = seriesId.trim()
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return

        videoUrlRepository.removeEpisodeVideoUrl(cleanEpId)

        synchronized(commentsStorageLock) {
            if (cleanSeriesId.isNotEmpty()) {
                inMemoryCommentsBySeriesAndEpisode.remove(buildScopedCommentKey(cleanSeriesId, cleanEpId))
            }
            val matchingCommentKeys = inMemoryCommentsBySeriesAndEpisode.keys
                .filter { it.endsWith("::$cleanEpId") }
                .toList()
            matchingCommentKeys.forEach { inMemoryCommentsBySeriesAndEpisode.remove(it) }

            val sp = prefs
            if (sp != null) {
                val editor = sp.edit()
                if (cleanSeriesId.isNotEmpty()) {
                    editor.remove(buildVerifiedCommentsPrefsKey(cleanSeriesId, cleanEpId))
                }
                editor.remove("${KEY_COMMENTS}_$cleanEpId")
                val extraCommentPrefKeys = sp.all.keys.filter { key ->
                    key.startsWith("${KEY_VERIFIED_COMMENTS_JSON_V2}_") && key.endsWith("::$cleanEpId")
                }
                extraCommentPrefKeys.forEach { editor.remove(it) }
                editor.apply()
            }
        }

        synchronized(likesStorageLock) {
            inMemoryVerifiedEpisodeLikeCounts.remove(cleanEpId)
            val sp = prefs
            val editor = sp?.edit()
            var likesModified = false

            for ((uid, likedSet) in inMemoryLikedEpisodesByUser) {
                if (likedSet.remove(cleanEpId)) {
                    editor?.putStringSet("${KEY_LIKED_EPISODES}_$uid", likedSet.toSet())
                    likesModified = true
                }
            }

            if (sp != null && editor != null) {
                val likePrefKeys = sp.all.keys.filter { it.startsWith("${KEY_LIKED_EPISODES}_") }
                for (prefKey in likePrefKeys) {
                    val storedSet = sp.getStringSet(prefKey, null) ?: continue
                    if (cleanEpId in storedSet) {
                        val updatedSet = storedSet.filterNot { it == cleanEpId }.toSet()
                        editor.putStringSet(prefKey, updatedSet)
                        val uid = prefKey.removePrefix("${KEY_LIKED_EPISODES}_")
                        inMemoryLikedEpisodesByUser[uid]?.remove(cleanEpId)
                        likesModified = true
                    }
                }
                if (likesModified) {
                    editor.apply()
                }
            }
        }

        inMemoryShareCounts.remove(cleanEpId)
        prefs?.edit()?.remove("${KEY_SHARES_DELTA}_$cleanEpId")?.apply()
    }

    private fun cleanupLocalSeriesArtifacts(seriesId: String) {
        val cleanSeriesId = seriesId.trim()
        if (cleanSeriesId.isEmpty()) return

        val episodeIdsToClean = LinkedHashSet<String>()
        mutableCatalog
            .filter { it.id == cleanSeriesId }
            .flatMapTo(episodeIdsToClean) { s -> s.episodes.map { it.id.trim() } }
        mutableAdminCatalog
            .filter { it.id == cleanSeriesId }
            .flatMapTo(episodeIdsToClean) { s -> s.episodes.map { it.id.trim() } }

        synchronized(commentsStorageLock) {
            val prefix = "$cleanSeriesId::"
            inMemoryCommentsBySeriesAndEpisode.keys
                .filter { it.startsWith(prefix) }
                .mapTo(episodeIdsToClean) { it.removePrefix(prefix).trim() }
            val prefsPrefix = "${KEY_VERIFIED_COMMENTS_JSON_V2}_$cleanSeriesId::"
            prefs?.all?.keys
                ?.filter { it.startsWith(prefsPrefix) }
                ?.mapTo(episodeIdsToClean) { it.removePrefix(prefsPrefix).trim() }
        }

        for (epId in episodeIdsToClean) {
            if (epId.isNotEmpty()) {
                cleanupLocalEpisodeArtifacts(cleanSeriesId, epId)
            }
        }

        synchronized(commentsStorageLock) {
            val prefix = "$cleanSeriesId::"
            val remainingMemKeys = inMemoryCommentsBySeriesAndEpisode.keys
                .filter { it.startsWith(prefix) }
                .toList()
            remainingMemKeys.forEach { inMemoryCommentsBySeriesAndEpisode.remove(it) }

            val sp = prefs
            if (sp != null) {
                val prefsPrefix = "${KEY_VERIFIED_COMMENTS_JSON_V2}_$cleanSeriesId::"
                val remainingPrefKeys = sp.all.keys.filter { it.startsWith(prefsPrefix) }
                if (remainingPrefKeys.isNotEmpty()) {
                    val editor = sp.edit()
                    remainingPrefKeys.forEach { editor.remove(it) }
                    editor.apply()
                }
            }
        }

        val currentFavorites = getFavoriteIds().toMutableSet()
        val wasInFavorites = currentFavorites.remove(cleanSeriesId)
        inMemoryFavorites.remove(cleanSeriesId)
        if (wasInFavorites) {
            inMemoryFavorites.clear()
            inMemoryFavorites.addAll(currentFavorites)
            prefs?.edit()?.putStringSet(KEY_FAVORITES, currentFavorites.toSet())?.apply()
        }

        inMemorySeriesViewsCounts.remove(cleanSeriesId)
        prefs?.edit()?.remove("${KEY_SERIES_VIEWS}_$cleanSeriesId")?.apply()
    }

    override fun deleteAdminSeries(seriesId: String): List<ShortSeries> {
        cleanupLocalSeriesArtifacts(seriesId)
        mutableAdminCatalog.removeAll { it.id == seriesId }
        return getAdminSeries()
    }

    override fun upsertAdminEpisode(seriesId: String, episode: Episode): List<ShortSeries> {
        val seriesIndex = mutableAdminCatalog.indexOfFirst { it.id == seriesId }
        if (seriesIndex < 0) return getAdminSeries()
        val currentSeries = mutableAdminCatalog[seriesIndex]
        val cleanUrl = episode.effectiveVideoUrl?.trim().orEmpty()
        if (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            videoUrlRepository.registerEpisodeVideoUrl(episode.id, cleanUrl)
        } else {
            videoUrlRepository.removeEpisodeVideoUrl(episode.id)
        }
        val updatedEpisodes = currentSeries.episodes.toMutableList()
        val existingIdx = updatedEpisodes.indexOfFirst {
            it.id == episode.id || it.episodeNumber == episode.episodeNumber
        }
        if (existingIdx >= 0) {
            updatedEpisodes[existingIdx] = episode
        } else {
            updatedEpisodes.add(episode)
        }
        val sortedEpisodes = updatedEpisodes
            .distinctBy { it.episodeNumber }
            .sortedBy { it.episodeNumber }
        mutableAdminCatalog[seriesIndex] = currentSeries.copy(
            episodes = sortedEpisodes,
            publishedEpisodesCount = sortedEpisodes.count { it.isPublished }
        )
        return getAdminSeries()
    }

    override fun deleteAdminEpisode(seriesId: String, episodeId: String): List<ShortSeries> {
        cleanupLocalEpisodeArtifacts(seriesId, episodeId)
        val seriesIndex = mutableAdminCatalog.indexOfFirst { it.id == seriesId }
        if (seriesIndex < 0) return getAdminSeries()
        val currentSeries = mutableAdminCatalog[seriesIndex]
        val remaining = currentSeries.episodes.filterNot { it.id == episodeId }
        mutableAdminCatalog[seriesIndex] = currentSeries.copy(
            episodes = remaining,
            publishedEpisodesCount = remaining.count { it.isPublished }
        )
        return getAdminSeries()
    }

    override fun getVerticalReelsFeed(
        startSeriesId: String?,
        startEpisodeId: String?
    ): List<ReelFeedItem> {
        val currentCatalog = getAllSeries()
        val orderedSeries = if (startSeriesId != null) {
            val primary = currentCatalog.filter { it.id == startSeriesId }
            val others = currentCatalog.filterNot { it.id == startSeriesId }
            primary + others
        } else {
            currentCatalog
        }

        return orderedSeries.flatMap { series ->
            series.episodes.map { ep ->
                ReelFeedItem(
                    series = series,
                    episode = ep,
                    totalEpisodesInSeries = series.episodes.size
                )
            }
        }
    }

    override fun getPaginatedRecommendationsReelsFeed(
        cursor: String?,
        pageSize: Int,
        onlyFavoriteSeries: Boolean,
        excludedEpisodeIds: Set<String>,
        lastDisplayedSeriesId: String?
    ): PaginatedRecommendationsResult {
        val currentCatalog = getAllSeries()
        val favSet = if (onlyFavoriteSeries) getFavoriteIds() else emptySet()
        val candidateSeries = if (onlyFavoriteSeries) {
            currentCatalog.filter { it.id in favSet }
        } else {
            currentCatalog
        }

        // 1. Order series across categories in round-robin so initial tie-breaking has diverse categories
        val categoryBuckets = LinkedHashMap<DramaCategory, ArrayDeque<ShortSeries>>()
        for (series in candidateSeries) {
            val validEps = series.episodes.filter { it.hasRealRemoteStream }
            if (validEps.isNotEmpty()) {
                categoryBuckets.getOrPut(series.category) { ArrayDeque() }.addLast(series)
            }
        }
        val diverseSeriesOrder = mutableListOf<ShortSeries>()
        while (categoryBuckets.values.any { it.isNotEmpty() }) {
            for (queue in categoryBuckets.values) {
                if (queue.isNotEmpty()) {
                    diverseSeriesOrder.add(queue.removeFirst())
                }
            }
        }

        // 2. Build deterministic Max-Remaining Fair Round-Robin stream across series:
        //    - Filters strictly to full episodes with valid remote videoUrl (hasRealRemoteStream == true)
        //    - Guarantees consecutive episodes come from DIFFERENT series whenever any other series has a valid episode
        //    - Prioritizes series with more remaining valid episodes first (so unequal episode counts like 2 vs 1
        //      interleave as [SeriesA_Ep1, SeriesB_Ep1, SeriesA_Ep2] instead of [SeriesB_Ep1, SeriesA_Ep1, SeriesA_Ep2])
        //    - Uses fair round-robin turn tracking among series with equal remaining episodes
        //    - Falls back to the same series ONLY when no other series has remaining valid episodes (e.g. single-series catalog)
        data class SeriesEpisodeQueue(
            val series: ShortSeries,
            val initialOrderIndex: Int,
            val episodesQueue: ArrayDeque<Episode>,
            var lastPickedStep: Int = -1
        )

        val seenEpisodeIdsGlobal = HashSet<String>()
        val seriesQueues = diverseSeriesOrder.mapIndexedNotNull { idx, series ->
            val uniqueValidEpisodes = series.episodes
                .filter { it.hasRealRemoteStream }
                .filter { seenEpisodeIdsGlobal.add(it.id) }
                .sortedBy { it.episodeNumber }
            if (uniqueValidEpisodes.isEmpty()) {
                null
            } else {
                SeriesEpisodeQueue(
                    series = series,
                    initialOrderIndex = idx,
                    episodesQueue = ArrayDeque(uniqueValidEpisodes)
                )
            }
        }

        val allInterleaved = mutableListOf<ReelFeedItem>()
        var stepCounter = 0

        while (seriesQueues.any { it.episodesQueue.isNotEmpty() }) {
            val prevSeriesId = allInterleaved.lastOrNull()?.series?.id
            val prevCategory = allInterleaved.lastOrNull()?.series?.category

            val nonEmptyQueues = seriesQueues.filter { it.episodesQueue.isNotEmpty() }
            val differentSeriesCandidates = if (prevSeriesId != null) {
                nonEmptyQueues.filter { it.series.id != prevSeriesId }
            } else {
                nonEmptyQueues
            }

            val candidatePool = differentSeriesCandidates.ifEmpty { nonEmptyQueues }

            val chosenQueue = candidatePool.minWith(
                Comparator { a, b ->
                    // 1. Series with more remaining valid episodes must be scheduled earlier to prevent end-bunching
                    val remCmp = b.episodesQueue.size.compareTo(a.episodesQueue.size)
                    if (remCmp != 0) return@Comparator remCmp

                    // 2. Fair Round-Robin rotation among series with equal remaining episodes
                    val turnCmp = a.lastPickedStep.compareTo(b.lastPickedStep)
                    if (turnCmp != 0) return@Comparator turnCmp

                    // 3. Prefer switching category when possible
                    if (prevCategory != null) {
                        val aDiffCat = if (a.series.category != prevCategory) 0 else 1
                        val bDiffCat = if (b.series.category != prevCategory) 0 else 1
                        val catCmp = aDiffCat.compareTo(bDiffCat)
                        if (catCmp != 0) return@Comparator catCmp
                    }

                    // 4. Deterministic initial order tie-breaker
                    a.initialOrderIndex.compareTo(b.initialOrderIndex)
                }
            )

            val nextEpisode = chosenQueue.episodesQueue.removeFirst()
            chosenQueue.lastPickedStep = stepCounter++
            allInterleaved.add(
                ReelFeedItem(
                    series = chosenQueue.series,
                    episode = nextEpisode,
                    totalEpisodesInSeries = chosenQueue.series.episodes.size
                )
            )
        }

        val totalValidCount = allInterleaved.size
        if (allInterleaved.isEmpty()) {
            return PaginatedRecommendationsResult(
                items = emptyList(),
                nextCursor = null,
                hasMore = false,
                totalValidEpisodesCount = 0
            )
        }

        // 3. Apply lossless cursor & excludedEpisodeIds pagination without dropping skipped candidates between batches
        val seenEpisodeIds = LinkedHashSet<String>(excludedEpisodeIds)
        if (!cursor.isNullOrBlank()) {
            if (cursor.startsWith(CURSOR_SEEN_PREFIX)) {
                cursor.removePrefix(CURSOR_SEEN_PREFIX)
                    .split("|")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { seenEpisodeIds.add(it) }
            } else {
                val idx = allInterleaved.indexOfFirst { it.reelKey == cursor || it.episode.id == cursor }
                if (idx >= 0) {
                    for (i in 0..idx) {
                        seenEpisodeIds.add(allInterleaved[i].episode.id)
                    }
                }
            }
        }

        val remainingCandidates = allInterleaved
            .filterNot { it.episode.id in seenEpisodeIds }
            .toMutableList()

        val targetCount = pageSize.coerceAtLeast(1)
        val pageItems = mutableListOf<ReelFeedItem>()
        var previousSeriesId = lastDisplayedSeriesId

        while (pageItems.size < targetCount && remainingCandidates.isNotEmpty()) {
            // Prefer picking the next candidate whose seriesId differs from previousSeriesId when available
            val diffSeriesIdx = if (previousSeriesId != null) {
                remainingCandidates.indexOfFirst { it.series.id != previousSeriesId }
            } else {
                0
            }
            val chosenIdx = if (diffSeriesIdx >= 0) diffSeriesIdx else 0
            val chosen = remainingCandidates.removeAt(chosenIdx)
            pageItems.add(chosen)
            seenEpisodeIds.add(chosen.episode.id)
            previousSeriesId = chosen.series.id
        }

        val hasMore = remainingCandidates.isNotEmpty()
        val nextCursor = if (hasMore) {
            "$CURSOR_SEEN_PREFIX${seenEpisodeIds.joinToString("|")}"
        } else {
            null
        }

        return PaginatedRecommendationsResult(
            items = pageItems,
            nextCursor = nextCursor,
            hasMore = hasMore,
            totalValidEpisodesCount = totalValidCount
        )
    }

    override fun syncFeedFromFirestoreAndStorage(): List<ShortSeries> =
        getAllSeries()

    override fun mergeCloudCatalog(
        cloudSeries: List<ShortSeries>,
        isSuccess: Boolean,
        estimatedServerNowMs: Long
    ): List<ShortSeries> {
        if (!isSuccess) {
            // Network/sync failure: do NOT treat failure as an empty catalog,
            // but strictly purge any expired or non-eligible series from local cache.
            mutableCatalog.removeAll { series ->
                !series.publicCatalogEligible || series.rightsExpireAtEpochMs <= estimatedServerNowMs
            }
            return getAllSeries()
        }

        // Successful sync: enforce strict server Q1/Q3 authority.
        // Only series that are publicCatalogEligible and have valid future rights may enter the public catalog.
        val eligibleCloudSeries = cloudSeries.filter { series ->
            series.id.trim().isNotEmpty() &&
                series.publicCatalogEligible &&
                series.rightsExpireAtEpochMs > estimatedServerNowMs
        }

        if (eligibleCloudSeries.isEmpty()) {
            mutableCatalog.clear()
            return emptyList()
        }

        val mergedById = LinkedHashMap<String, ShortSeries>()

        for (incomingSeries in eligibleCloudSeries) {
            val sId = incomingSeries.id.trim()
            if (sId.isEmpty()) continue
            val existingSeries = mutableCatalog.find { it.id == sId } ?: mergedById[sId]

            // Build episodes strictly from incomingSeries.episodes (never retain old episodes from existingSeries).
            val episodesByNumber = LinkedHashMap<Int, Episode>()
            incomingSeries.episodes.forEach { ep ->
                val prior = existingSeries?.episodes?.find {
                    it.id == ep.id || it.episodeNumber == ep.episodeNumber
                }
                val cleanUrl = ep.effectiveVideoUrl?.trim()?.takeIf {
                    it.startsWith("https://") || it.startsWith("http://")
                }
                if (cleanUrl != null) {
                    videoUrlRepository.registerEpisodeVideoUrl(ep.id, cleanUrl)
                }
                val resolvedUrl = cleanUrl ?: prior?.effectiveVideoUrl?.takeIf {
                    it.startsWith("https://") || it.startsWith("http://")
                }
                if (resolvedUrl != null) {
                    videoUrlRepository.registerEpisodeVideoUrl(ep.id, resolvedUrl)
                }
                val resolvedSubtitles = ep.subtitles.ifEmpty {
                    prior?.subtitles?.ifEmpty { defaultSubtitles } ?: defaultSubtitles
                }
                episodesByNumber[ep.episodeNumber] = ep.copy(
                    videoUrl = resolvedUrl,
                    remoteVideoUrl = resolvedUrl,
                    subtitles = resolvedSubtitles
                )
            }

            val deduplicatedEpisodes = episodesByNumber.values
                .distinctBy { it.id }
                .sortedBy { it.episodeNumber }

            val resolvedViewsCount = maxOf(
                incomingSeries.viewsCount,
                existingSeries?.viewsCount ?: 0L,
                resolveSeriesViewsCount(incomingSeries)
            )
            if (resolvedViewsCount > 0L) {
                inMemorySeriesViewsCounts[sId] = resolvedViewsCount
                prefs?.edit()?.putLong("${KEY_SERIES_VIEWS}_$sId", resolvedViewsCount)?.apply()
            }

            mergedById[sId] = incomingSeries.copy(
                episodes = deduplicatedEpisodes,
                viewsCount = resolvedViewsCount
            )
        }

        // Replace public catalog strictly with server-approved series (never re-insert local-only series).
        mutableCatalog.clear()
        mutableCatalog.addAll(mergedById.values)
        return getAllSeries()
    }

    override fun registerEpisodeVideoUrl(episodeId: String, videoUrl: String): List<ShortSeries> {
        videoUrlRepository.registerEpisodeVideoUrl(episodeId, videoUrl)
        return getAllSeries()
    }

    override fun upsertSeries(series: ShortSeries): List<ShortSeries> {
        val index = mutableCatalog.indexOfFirst { it.id == series.id }
        if (index >= 0) {
            mutableCatalog[index] = series
        } else {
            mutableCatalog.add(0, series)
        }
        upsertAdminSeries(series)
        return getAllSeries()
    }

    override fun unpublishSeriesFromPublicCatalog(seriesId: String): List<ShortSeries> {
        val cleanSeriesId = seriesId.trim()
        mutableCatalog.removeAll { it.id == cleanSeriesId }
        val adminIdx = mutableAdminCatalog.indexOfFirst { it.id == cleanSeriesId }
        if (adminIdx >= 0) {
            val currentAdmin = mutableAdminCatalog[adminIdx]
            mutableAdminCatalog[adminIdx] = currentAdmin.copy(
                publicationStatus = "draft",
                publicCatalogEligible = false,
                rightsExpireAtEpochMs = 0L,
                publishedToAudienceEpisodesCount = 0
            )
        }
        return getAllSeries()
    }

    override fun deleteSeries(seriesId: String): List<ShortSeries> {
        cleanupLocalSeriesArtifacts(seriesId)
        mutableCatalog.removeAll { it.id == seriesId }
        mutableAdminCatalog.removeAll { it.id == seriesId }
        return getAllSeries()
    }

    override fun upsertEpisode(seriesId: String, episode: Episode): List<ShortSeries> {
        upsertAdminEpisode(seriesId, episode)
        val seriesIndex = mutableCatalog.indexOfFirst { it.id == seriesId }
        if (seriesIndex < 0) return getAllSeries()
        val currentSeries = mutableCatalog[seriesIndex]
        val cleanUrl = episode.effectiveVideoUrl?.trim().orEmpty()
        if (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            videoUrlRepository.registerEpisodeVideoUrl(episode.id, cleanUrl)
        } else {
            videoUrlRepository.removeEpisodeVideoUrl(episode.id)
        }
        val updatedEpisodes = currentSeries.episodes.toMutableList()
        val existingIdx = updatedEpisodes.indexOfFirst {
            it.id == episode.id || it.episodeNumber == episode.episodeNumber
        }
        if (existingIdx >= 0) {
            updatedEpisodes[existingIdx] = episode
        } else {
            updatedEpisodes.add(episode)
        }
        val sortedEpisodes = updatedEpisodes
            .distinctBy { it.episodeNumber }
            .sortedBy { it.episodeNumber }
        mutableCatalog[seriesIndex] = currentSeries.copy(
            episodes = sortedEpisodes,
            publishedEpisodesCount = sortedEpisodes.count { it.isPublished }
        )
        return getAllSeries()
    }

    override fun deleteEpisode(seriesId: String, episodeId: String): List<ShortSeries> {
        deleteAdminEpisode(seriesId, episodeId)
        cleanupLocalEpisodeArtifacts(seriesId, episodeId)
        val seriesIndex = mutableCatalog.indexOfFirst { it.id == seriesId }
        if (seriesIndex < 0) return getAllSeries()
        val currentSeries = mutableCatalog[seriesIndex]
        val remaining = currentSeries.episodes.filterNot { it.id == episodeId }
        mutableCatalog[seriesIndex] = currentSeries.copy(
            episodes = remaining,
            publishedEpisodesCount = remaining.count { it.isPublished }
        )
        return getAllSeries()
    }

    override fun getManagedUsers(): List<ManagedUser> = managedUsers.toList()

    override fun upsertManagedUser(user: ManagedUser): List<ManagedUser> {
        val index = managedUsers.indexOfFirst { it.uid == user.uid }
        if (index >= 0) {
            managedUsers[index] = user
        } else {
            managedUsers.add(0, user)
        }
        return managedUsers.toList()
    }

    override fun getSubscriptionPlanConfig(): SubscriptionPlanConfig = subscriptionPlanConfig

    override fun updateSubscriptionPlanConfig(config: SubscriptionPlanConfig): SubscriptionPlanConfig {
        subscriptionPlanConfig = config
        return subscriptionPlanConfig
    }

    override fun getAppAdsAndSettingsConfig(): AppAdsAndSettingsConfig = appAdsAndSettingsConfig

    override fun updateAppAdsAndSettingsConfig(config: AppAdsAndSettingsConfig): AppAdsAndSettingsConfig {
        appAdsAndSettingsConfig = config
        return appAdsAndSettingsConfig
    }

    override fun getAdminAnalyticsSummary(): AdminAnalyticsSummary {
        val allAdminOrPublicSeries = getAdminSeries().ifEmpty { getAllSeries() }
        val allEpisodes = allAdminOrPublicSeries.flatMap { it.episodes }
        val cloudinaryCount = allEpisodes.count { it.hasRealRemoteStream }
        val totalBaseLikes = allEpisodes.sumOf { resolveVerifiedEpisodeLikesCountOrNull(it) ?: 0 }
        val totalBaseShares = allEpisodes.sumOf { getEpisodeShareCount(it.id, it.sharesBaseCount) }
        val totalComments = allEpisodes.sumOf { getCommentsForEpisode(it.id).size }
        val totalRealViews = allAdminOrPublicSeries.sumOf { it.viewsCount }
        val viewsLabel = when {
            totalRealViews > 0L -> "$totalRealViews مشاهدة"
            allEpisodes.isEmpty() -> "0 مشاهدة"
            else -> "${allEpisodes.size} حلقة منشورة"
        }
        return AdminAnalyticsSummary(
            totalSeriesCount = allAdminOrPublicSeries.size,
            totalEpisodesCount = allEpisodes.size,
            cloudinaryLinkedEpisodesCount = cloudinaryCount,
            totalViewsEstimateLabel = viewsLabel,
            totalFavoritesCount = getFavoriteIds().size,
            totalLikesCount = totalBaseLikes,
            totalCommentsCount = totalComments,
            totalSharesCount = totalBaseShares,
            activePremiumUsersCount = managedUsers.count { it.isPremium && !it.isSuspended },
            totalManagedUsersCount = managedUsers.size
        )
    }

    override fun getFavoriteIds(): Set<String> {
        val stored = prefs?.getStringSet(KEY_FAVORITES, null)
        return stored?.toSet() ?: inMemoryFavorites.toSet()
    }

    override fun toggleFavorite(seriesId: String): Set<String> {
        val current = getFavoriteIds().toMutableSet()
        if (!current.add(seriesId)) {
            current.remove(seriesId)
        }
        inMemoryFavorites.clear()
        inMemoryFavorites.addAll(current)
        prefs?.edit()?.putStringSet(KEY_FAVORITES, current)?.apply()
        return current
    }

    override fun setSeriesFavoritedState(seriesId: String, isFavorited: Boolean): Set<String> {
        val cleanSeriesId = seriesId.trim()
        val current = getFavoriteIds().toMutableSet()
        if (cleanSeriesId.isNotEmpty()) {
            if (isFavorited) {
                current.add(cleanSeriesId)
            } else {
                current.remove(cleanSeriesId)
            }
        }
        inMemoryFavorites.clear()
        inMemoryFavorites.addAll(current)
        prefs?.edit()?.putStringSet(KEY_FAVORITES, current.toSet())?.apply()
        return current.toSet()
    }

    override fun mergeCloudFavorites(remoteFavorites: Set<String>): Set<String> {
        val cleanSet = remoteFavorites
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        inMemoryFavorites.clear()
        inMemoryFavorites.addAll(cleanSet)
        prefs?.edit()?.putStringSet(KEY_FAVORITES, cleanSet)?.apply()
        return cleanSet
    }

    private val likesStorageLock = Any()

    override fun getLikedEpisodeIds(userId: String): Set<String> = synchronized(likesStorageLock) {
        val normUid = normalizeStorageUserId(userId)
        val inMem = inMemoryLikedEpisodesByUser[normUid]
        if (inMem != null) return@synchronized inMem.toSet()
        val key = "${KEY_LIKED_EPISODES}_$normUid"
        val stored = prefs?.getStringSet(key, null)?.toSet()
        val initialized = (stored ?: emptySet()).toMutableSet()
        inMemoryLikedEpisodesByUser[normUid] = initialized
        initialized.toSet()
    }

    override fun toggleEpisodeLike(userId: String, episodeId: String): Set<String> = synchronized(likesStorageLock) {
        val normUid = normalizeStorageUserId(userId)
        val cleanEpId = episodeId.trim()
        val current = getLikedEpisodeIds(normUid).toMutableSet()
        if (!current.add(cleanEpId)) {
            current.remove(cleanEpId)
        }
        inMemoryLikedEpisodesByUser[normUid] = current
        prefs?.edit()?.putStringSet("${KEY_LIKED_EPISODES}_$normUid", current.toSet())?.apply()
        current.toSet()
    }

    override fun setEpisodeLikedState(userId: String, episodeId: String, isLiked: Boolean): Set<String> =
        synchronized(likesStorageLock) {
            val normUid = normalizeStorageUserId(userId)
            val cleanEpId = episodeId.trim()
            val current = getLikedEpisodeIds(normUid).toMutableSet()
            if (isLiked) {
                current.add(cleanEpId)
            } else {
                current.remove(cleanEpId)
            }
            inMemoryLikedEpisodesByUser[normUid] = current
            prefs?.edit()?.putStringSet("${KEY_LIKED_EPISODES}_$normUid", current.toSet())?.apply()
            current.toSet()
        }

    override fun getVerifiedEpisodeLikeCount(episodeId: String): Int? = synchronized(likesStorageLock) {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return@synchronized null
        inMemoryVerifiedEpisodeLikeCounts[cleanEpId]
    }

    override fun updateVerifiedEpisodeLikeCount(episodeId: String, count: Int?) = synchronized(likesStorageLock) {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return@synchronized
        val validCount = count?.takeIf { it >= 0 }
        if (validCount == null) {
            inMemoryVerifiedEpisodeLikeCounts.remove(cleanEpId)
        } else {
            inMemoryVerifiedEpisodeLikeCounts[cleanEpId] = validCount
        }
        updateEpisodeLikesBaseCountInCatalogs(cleanEpId, validCount)
    }

    override fun applyVerifiedEpisodeStatsMap(statsMap: Map<String, Int>) = synchronized(likesStorageLock) {
        inMemoryVerifiedEpisodeLikeCounts.clear()
        for ((epId, count) in statsMap) {
            val cleanEpId = epId.trim()
            if (cleanEpId.isNotEmpty() && count >= 0) {
                inMemoryVerifiedEpisodeLikeCounts[cleanEpId] = count
            }
        }
        for (i in mutableCatalog.indices) {
            mutableCatalog[i] = sanitizeSeriesEpisodesLikes(mutableCatalog[i])
        }
        for (i in mutableAdminCatalog.indices) {
            mutableAdminCatalog[i] = sanitizeSeriesEpisodesLikes(mutableAdminCatalog[i])
        }
    }

    private fun updateEpisodeLikesBaseCountInCatalogs(episodeId: String, verifiedCount: Int?) {
        val encodedCount = verifiedCount?.takeIf { it >= 0 } ?: Episode.UNAVAILABLE_LIKE_COUNT
        for (i in mutableCatalog.indices) {
            val s = mutableCatalog[i]
            if (s.episodes.any { it.id == episodeId }) {
                mutableCatalog[i] = s.copy(
                    episodes = s.episodes.map { ep ->
                        if (ep.id == episodeId) ep.copy(likesBaseCount = encodedCount) else ep
                    }
                )
            }
        }
        for (i in mutableAdminCatalog.indices) {
            val s = mutableAdminCatalog[i]
            if (s.episodes.any { it.id == episodeId }) {
                mutableAdminCatalog[i] = s.copy(
                    episodes = s.episodes.map { ep ->
                        if (ep.id == episodeId) ep.copy(likesBaseCount = encodedCount) else ep
                    }
                )
            }
        }
    }

    /**
     * Authoritatively synchronizes the user's liked episode IDs with the cloud set from `/users/{uid}/likes/{episodeId}`:
     * reflects both cloud additions and cloud removals (so an episode unliked in the cloud is removed locally).
     */
    override fun mergeCloudLikedEpisodes(userId: String, remoteLikes: Set<String>): Set<String> =
        synchronized(likesStorageLock) {
            val normUid = normalizeStorageUserId(userId)
            val authoritativeSet = remoteLikes
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            inMemoryLikedEpisodesByUser[normUid] = authoritativeSet
            prefs?.edit()?.putStringSet("${KEY_LIKED_EPISODES}_$normUid", authoritativeSet.toSet())?.apply()
            authoritativeSet.toSet()
        }

    private fun buildScopedCommentKey(seriesId: String, episodeId: String): String =
        "${seriesId.trim()}::${episodeId.trim()}"

    private fun buildVerifiedCommentsPrefsKey(seriesId: String, episodeId: String): String =
        "${KEY_VERIFIED_COMMENTS_JSON_V2}_${seriesId.trim()}::${episodeId.trim()}"

    private fun resolveSeriesIdForEpisodeInRepository(episodeId: String): String? {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return null
        mutableCatalog.firstOrNull { s -> s.episodes.any { it.id == cleanEpId } }?.id?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        mutableAdminCatalog.firstOrNull { s -> s.episodes.any { it.id == cleanEpId } }?.id?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        synchronized(commentsStorageLock) {
            for ((scopedKey, list) in inMemoryCommentsBySeriesAndEpisode) {
                if (scopedKey.endsWith("::$cleanEpId") && list.isNotEmpty()) {
                    val sId = scopedKey.substringBefore("::").trim()
                    if (sId.isNotEmpty()) return sId
                }
            }
        }
        return null
    }

    private fun serializeVerifiedCommentsToJson(comments: List<ReelComment>): String {
        val array = org.json.JSONArray()
        for (c in comments) {
            if (!c.hasValidCloudIdentity()) continue
            val obj = org.json.JSONObject().apply {
                put("id", c.id.trim())
                put("seriesId", c.seriesId.trim())
                put("episodeId", c.episodeId.trim())
                put("userId", c.userId.trim())
                put("authorName", c.authorName.trim())
                put("authorBadge", c.authorBadge.trim().ifEmpty { "عضو موثق" })
                put("text", c.text.trim())
                put("timeAgoLabel", c.timeAgoLabel.trim().ifEmpty { "الآن" })
                put("createdAtEpochMs", c.createdAtEpochMs)
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun deserializeVerifiedCommentsFromJson(
        rawJson: String?,
        expectedSeriesId: String,
        expectedEpisodeId: String
    ): List<ReelComment> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val cleanSeriesId = expectedSeriesId.trim()
        val cleanEpisodeId = expectedEpisodeId.trim()
        return try {
            val array = org.json.JSONArray(rawJson)
            val result = ArrayList<ReelComment>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val sId = obj.optString("seriesId", "").trim()
                val epId = obj.optString("episodeId", "").trim()
                val uid = obj.optString("userId", "").trim()
                val authorName = obj.optString("authorName", "").trim()
                val authorBadge = obj.optString("authorBadge", "عضو موثق").trim().ifEmpty { "عضو موثق" }
                val text = obj.optString("text", "").trim()
                val timeAgoLabel = obj.optString("timeAgoLabel", "الآن").trim().ifEmpty { "الآن" }
                val createdAt = obj.optLong("createdAtEpochMs", -1L)
                if (sId != cleanSeriesId || epId != cleanEpisodeId) continue
                val candidate = ReelComment(
                    id = id,
                    seriesId = sId,
                    episodeId = epId,
                    userId = uid,
                    authorName = authorName,
                    authorBadge = authorBadge,
                    text = text,
                    timeAgoLabel = timeAgoLabel,
                    createdAtEpochMs = createdAt
                )
                if (candidate.hasValidCloudIdentity()) {
                    result.add(candidate)
                }
            }
            result.sortedWith(
                compareByDescending<ReelComment> { it.createdAtEpochMs }
                    .thenByDescending { it.id }
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Purges any legacy pipe-delimited (`key_comments_$episodeId`) entry gently without crashing
     * and never treats legacy unverified strings (which lacked `seriesId`, `userId`, and `createdAtEpochMs`)
     * as verified Firestore comments.
     */
    private fun purgeLegacyUnverifiedCommentsIfPresent(episodeId: String) {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return
        val legacyKey = "${KEY_COMMENTS}_$cleanEpId"
        val sp = prefs ?: return
        if (sp.contains(legacyKey)) {
            runCatching { sp.edit().remove(legacyKey).apply() }
        }
    }

    override fun getVerifiedCommentsForEpisode(seriesId: String, episodeId: String): List<ReelComment> =
        synchronized(commentsStorageLock) {
            val cleanSeriesId = seriesId.trim()
            val cleanEpisodeId = episodeId.trim()
            if (cleanSeriesId.isEmpty() || cleanEpisodeId.isEmpty()) return@synchronized emptyList()

            purgeLegacyUnverifiedCommentsIfPresent(cleanEpisodeId)

            val scopedKey = buildScopedCommentKey(cleanSeriesId, cleanEpisodeId)
            inMemoryCommentsBySeriesAndEpisode[scopedKey]?.let { cached ->
                return@synchronized cached.toList()
            }

            val prefsKey = buildVerifiedCommentsPrefsKey(cleanSeriesId, cleanEpisodeId)
            val storedJson = prefs?.getString(prefsKey, null)
            if (storedJson != null) {
                val restored = deserializeVerifiedCommentsFromJson(
                    rawJson = storedJson,
                    expectedSeriesId = cleanSeriesId,
                    expectedEpisodeId = cleanEpisodeId
                )
                inMemoryCommentsBySeriesAndEpisode[scopedKey] = restored.toMutableList()
                return@synchronized restored
            }
            emptyList()
        }

    override fun replaceVerifiedCommentsForEpisode(
        seriesId: String,
        episodeId: String,
        cloudComments: List<ReelComment>
    ): List<ReelComment> = synchronized(commentsStorageLock) {
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanEpisodeId.isEmpty()) return@synchronized emptyList()

        purgeLegacyUnverifiedCommentsIfPresent(cleanEpisodeId)

        val sanitized = cloudComments
            .filter { c ->
                c.seriesId.trim() == cleanSeriesId &&
                    c.episodeId.trim() == cleanEpisodeId &&
                    c.hasValidCloudIdentity()
            }
            .distinctBy { it.id.trim() }
            .sortedWith(
                compareByDescending<ReelComment> { it.createdAtEpochMs }
                    .thenByDescending { it.id }
            )

        val scopedKey = buildScopedCommentKey(cleanSeriesId, cleanEpisodeId)
        inMemoryCommentsBySeriesAndEpisode[scopedKey] = sanitized.toMutableList()
        val prefsKey = buildVerifiedCommentsPrefsKey(cleanSeriesId, cleanEpisodeId)
        prefs?.edit()?.putString(prefsKey, serializeVerifiedCommentsToJson(sanitized))?.apply()
        sanitized
    }

    override fun appendVerifiedComment(comment: ReelComment): List<ReelComment> =
        synchronized(commentsStorageLock) {
            val cleanSeriesId = comment.seriesId.trim()
            val cleanEpisodeId = comment.episodeId.trim()
            if (!comment.hasValidCloudIdentity() || cleanSeriesId.isEmpty() || cleanEpisodeId.isEmpty()) {
                return@synchronized if (cleanSeriesId.isNotEmpty() && cleanEpisodeId.isNotEmpty()) {
                    getVerifiedCommentsForEpisode(cleanSeriesId, cleanEpisodeId)
                } else {
                    emptyList()
                }
            }
            val existing = getVerifiedCommentsForEpisode(cleanSeriesId, cleanEpisodeId)
            val merged = (listOf(comment) + existing.filterNot { it.id.trim() == comment.id.trim() })
                .sortedWith(
                    compareByDescending<ReelComment> { it.createdAtEpochMs }
                        .thenByDescending { it.id }
                )
            replaceVerifiedCommentsForEpisode(cleanSeriesId, cleanEpisodeId, merged)
        }

    override fun removeVerifiedComment(
        seriesId: String,
        episodeId: String,
        commentId: String
    ): List<ReelComment> = synchronized(commentsStorageLock) {
        val cleanSeriesId = seriesId.trim()
        val cleanEpisodeId = episodeId.trim()
        val cleanCommentId = commentId.trim()
        if (cleanSeriesId.isEmpty() || cleanEpisodeId.isEmpty()) return@synchronized emptyList()
        val existing = getVerifiedCommentsForEpisode(cleanSeriesId, cleanEpisodeId)
        if (cleanCommentId.isEmpty()) return@synchronized existing
        val remaining = existing.filterNot { it.id.trim() == cleanCommentId }
        replaceVerifiedCommentsForEpisode(cleanSeriesId, cleanEpisodeId, remaining)
    }

    override fun clearAllVerifiedCommentsCache() = synchronized(commentsStorageLock) {
        inMemoryCommentsBySeriesAndEpisode.clear()
        val sp = prefs ?: return@synchronized
        val keysToRemove = sp.all.keys.filter {
            it.startsWith("${KEY_VERIFIED_COMMENTS_JSON_V2}_") || it.startsWith("${KEY_COMMENTS}_")
        }
        if (keysToRemove.isNotEmpty()) {
            val editor = sp.edit()
            keysToRemove.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    override fun getCommentsForEpisode(episodeId: String): List<ReelComment> {
        val cleanEpId = episodeId.trim()
        if (cleanEpId.isEmpty()) return emptyList()
        purgeLegacyUnverifiedCommentsIfPresent(cleanEpId)
        val resolvedSeriesId = resolveSeriesIdForEpisodeInRepository(cleanEpId) ?: return emptyList()
        return getVerifiedCommentsForEpisode(resolvedSeriesId, cleanEpId)
    }

    /**
     * Deprecated legacy entry point: never persists unverified local comments without a valid
     * `seriesId`, `userId`, and Firestore confirmation. Use [appendVerifiedComment] after cloud verification.
     */
    override fun addComment(episodeId: String, authorName: String, text: String): List<ReelComment> {
        return getCommentsForEpisode(episodeId)
    }

    override fun getEpisodeShareCount(episodeId: String, baseCount: Int): Int {
        val persistedDelta = prefs?.getInt("${KEY_SHARES_DELTA}_$episodeId", -1) ?: -1
        val delta = if (persistedDelta >= 0) persistedDelta else (inMemoryShareCounts[episodeId] ?: 0)
        return baseCount + delta
    }

    override fun incrementEpisodeShareCount(episodeId: String, baseCount: Int): Int {
        val currentTotal = getEpisodeShareCount(episodeId, baseCount)
        val nextDelta = (currentTotal - baseCount) + 1
        inMemoryShareCounts[episodeId] = nextDelta
        prefs?.edit()?.putInt("${KEY_SHARES_DELTA}_$episodeId", nextDelta)?.apply()
        return baseCount + nextDelta
    }

    override fun getWatchHistory(userId: String): List<WatchProgress> {
        val normUid = normalizeStorageUserId(userId)
        restorePersistedWatchHistory()
        // STRICT MULTI-USER ISOLATION: Never fall back to returning other users' watch history!
        return inMemoryWatchHistory
            .filter { it.userId == normUid }
            .sortedByDescending { it.timestampMillis }
    }

    override fun getWatchProgressForEpisode(userId: String, episodeId: String): WatchProgress? {
        val normUid = normalizeStorageUserId(userId)
        restorePersistedWatchHistory()
        val memoryMatch = inMemoryWatchHistory.find { it.userId == normUid && it.episodeId == episodeId }
        val sp = prefs
        if (sp != null && sp.contains("progress_${normUid}_$episodeId")) {
            val savedPosMs = sp.getInt("progress_${normUid}_$episodeId", 0)
            val savedFraction = sp.getFloat("fraction_${normUid}_$episodeId", memoryMatch?.progressFraction ?: 0.1f)
            val savedTimestamp = sp.getLong("timestamp_${normUid}_$episodeId", memoryMatch?.timestampMillis ?: System.currentTimeMillis())
            val pair = allEpisodesById[episodeId]
            return WatchProgress(
                userId = normUid,
                seriesId = pair?.first?.id ?: memoryMatch?.seriesId ?: "",
                episodeId = episodeId,
                episodeNumber = pair?.second?.episodeNumber ?: memoryMatch?.episodeNumber ?: 1,
                episodeTitle = pair?.second?.title ?: memoryMatch?.episodeTitle ?: "",
                progressFraction = savedFraction,
                lastPositionMs = savedPosMs,
                timestampMillis = savedTimestamp
            )
        }
        return memoryMatch
    }

    override fun getLatestWatchProgressForSeries(userId: String, seriesId: String): WatchProgress? {
        val normUid = normalizeStorageUserId(userId)
        return getWatchHistory(normUid)
            .filter { it.seriesId == seriesId }
            .maxByOrNull { it.timestampMillis }
    }

    override fun saveWatchProgress(progress: WatchProgress): List<WatchProgress> {
        return saveWatchProgressInternal(progress, commitImmediately = false)
    }

    override fun flushWatchProgressImmediately(progress: WatchProgress): List<WatchProgress> {
        return saveWatchProgressInternal(progress, commitImmediately = true)
    }

    private fun saveWatchProgressInternal(
        progress: WatchProgress,
        commitImmediately: Boolean
    ): List<WatchProgress> {
        val normUid = normalizeStorageUserId(progress.userId)
        val normalizedProgress = progress.copy(userId = normUid)
        inMemoryWatchHistory.removeAll {
            it.userId == normUid &&
                (it.episodeId == normalizedProgress.episodeId || it.seriesId == normalizedProgress.seriesId)
        }
        inMemoryWatchHistory.add(0, normalizedProgress)
        val editor = prefs?.edit()
            ?.putInt("progress_${normUid}_${normalizedProgress.episodeId}", normalizedProgress.lastPositionMs)
            ?.putFloat("fraction_${normUid}_${normalizedProgress.episodeId}", normalizedProgress.progressFraction)
            ?.putLong("timestamp_${normUid}_${normalizedProgress.episodeId}", normalizedProgress.timestampMillis)
        if (commitImmediately) {
            editor?.commit()
        } else {
            editor?.apply()
        }
        persistUserWatchHistory(normUid, commitImmediately)
        return inMemoryWatchHistory
            .filter { it.userId == normUid }
            .sortedByDescending { it.timestampMillis }
    }

    override fun mergeCloudWatchHistory(
        userId: String,
        remoteHistory: List<WatchProgress>
    ): List<WatchProgress> {
        val normUid = normalizeStorageUserId(userId)
        if (remoteHistory.isEmpty()) return getWatchHistory(normUid)
        restorePersistedWatchHistory()
        for (remoteItem in remoteHistory) {
            // Strictly reject any record belonging to a different user identity
            if (remoteItem.userId.isNotBlank() && normalizeStorageUserId(remoteItem.userId) != normUid) {
                continue
            }
            val normalized = remoteItem.copy(userId = normUid)
            val existing = inMemoryWatchHistory.find {
                it.userId == normUid &&
                    (it.episodeId == normalized.episodeId || it.seriesId == normalized.seriesId)
            }
            if (existing == null || normalized.timestampMillis >= existing.timestampMillis) {
                inMemoryWatchHistory.removeAll {
                    it.userId == normUid &&
                        (it.episodeId == normalized.episodeId || it.seriesId == normalized.seriesId)
                }
                inMemoryWatchHistory.add(normalized)
                prefs?.edit()
                    ?.putInt("progress_${normUid}_${normalized.episodeId}", normalized.lastPositionMs)
                    ?.putFloat("fraction_${normUid}_${normalized.episodeId}", normalized.progressFraction)
                    ?.putLong("timestamp_${normUid}_${normalized.episodeId}", normalized.timestampMillis)
                    ?.apply()
            }
        }
        val sortedForUser = inMemoryWatchHistory
            .filter { it.userId == normUid }
            .distinctBy { it.seriesId }
            .sortedByDescending { it.timestampMillis }
        inMemoryWatchHistory.removeAll { it.userId == normUid }
        inMemoryWatchHistory.addAll(0, sortedForUser)
        persistUserWatchHistory(normUid)
        return getWatchHistory(normUid)
    }

    override fun recordQualifiedEpisodeView(
        userId: String,
        seriesId: String,
        episodeId: String,
        watchedPositionMs: Int,
        durationMs: Int,
        nowEpochMs: Long
    ): Boolean {
        val cleanSeriesId = seriesId.trim()
        val cleanEpId = episodeId.trim()
        if (cleanSeriesId.isEmpty() || cleanEpId.isEmpty()) return false
        val isQualifiedDuration = watchedPositionMs >= MIN_QUALIFIED_VIEW_MS ||
            (durationMs > 0 && (watchedPositionMs.toFloat() / durationMs.toFloat()) >= MIN_QUALIFIED_VIEW_FRACTION)
        if (!isQualifiedDuration) return false

        val normUid = normalizeStorageUserId(userId)
        val dedupKey = "${normUid}_$cleanEpId"
        val lastMemoryTs = inMemoryLastViewTimestampByUserEpisode[dedupKey]
        val lastStoredTs = prefs?.getLong("${KEY_VIEW_DEDUP}_$dedupKey", -1L)?.takeIf { it >= 0L }
        val lastViewTs = lastMemoryTs ?: lastStoredTs
        if (lastViewTs != null && (nowEpochMs - lastViewTs) < VIEW_DEDUP_WINDOW_MS) {
            return false
        }

        inMemoryLastViewTimestampByUserEpisode[dedupKey] = nowEpochMs
        prefs?.edit()?.putLong("${KEY_VIEW_DEDUP}_$dedupKey", nowEpochMs)?.apply()

        val seriesIdx = mutableCatalog.indexOfFirst { it.id == cleanSeriesId }
        val baseCount = if (seriesIdx >= 0) {
            resolveSeriesViewsCount(mutableCatalog[seriesIdx])
        } else {
            maxOf(
                inMemorySeriesViewsCounts[cleanSeriesId] ?: 0L,
                prefs?.getLong("${KEY_SERIES_VIEWS}_$cleanSeriesId", 0L) ?: 0L
            )
        }
        val nextCount = baseCount + 1L
        inMemorySeriesViewsCounts[cleanSeriesId] = nextCount
        prefs?.edit()?.putLong("${KEY_SERIES_VIEWS}_$cleanSeriesId", nextCount)?.apply()
        if (seriesIdx >= 0) {
            val current = mutableCatalog[seriesIdx]
            mutableCatalog[seriesIdx] = current.copy(viewsCount = nextCount)
        }
        return true
    }

    override fun getReadNotificationIds(userId: String): Set<String> {
        val normUid = normalizeStorageUserId(userId)
        val stored = prefs?.getStringSet("${KEY_READ_NOTIFICATIONS}_$normUid", null)
        if (stored != null) {
            inMemoryReadNotificationsByUser[normUid] = stored.toMutableSet()
            return stored.toSet()
        }
        return inMemoryReadNotificationsByUser[normUid]?.toSet() ?: emptySet()
    }

    override fun markNotificationsRead(userId: String, notificationIds: Set<String>): Set<String> {
        val normUid = normalizeStorageUserId(userId)
        val current = getReadNotificationIds(normUid).toMutableSet()
        current.addAll(notificationIds.filter { it.isNotBlank() })
        inMemoryReadNotificationsByUser[normUid] = current
        prefs?.edit()?.putStringSet("${KEY_READ_NOTIFICATIONS}_$normUid", current)?.apply()
        return current.toSet()
    }

    override fun getRecentSearches(): List<String> {
        val raw = prefs?.getString(KEY_RECENT_SEARCHES, null)
        if (raw != null) {
            return raw.split("|").filter { it.isNotBlank() }
        }
        return inMemoryRecentSearches.toList()
    }

    override fun addRecentSearch(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return getRecentSearches()
        val updated = (listOf(trimmed) + getRecentSearches().filterNot { it == trimmed }).take(6)
        inMemoryRecentSearches.clear()
        inMemoryRecentSearches.addAll(updated)
        prefs?.edit()?.putString(KEY_RECENT_SEARCHES, updated.joinToString("|"))?.apply()
        return updated
    }

    override fun clearRecentSearches(): List<String> {
        inMemoryRecentSearches.clear()
        prefs?.edit()?.putString(KEY_RECENT_SEARCHES, "")?.apply()
        return emptyList()
    }

    override fun getUserProfile(): UserProfileState = inMemoryProfile

    override fun updateUserProfile(profile: UserProfileState): UserProfileState {
        inMemoryProfile = profile
        return inMemoryProfile
    }

    override fun getLastAdminSection(): AdminDashboardSection {
        val raw = prefs?.getString(KEY_ADMIN_LAST_SECTION, null)
        if (!raw.isNullOrBlank()) {
            val matched = AdminDashboardSection.entries.find { it.name == raw }
            if (matched != null) {
                inMemoryAdminSection = matched
                return matched
            }
        }
        return inMemoryAdminSection
    }

    override fun saveLastAdminSection(section: AdminDashboardSection) {
        inMemoryAdminSection = section
        prefs?.edit()?.putString(KEY_ADMIN_LAST_SECTION, section.name)?.apply()
    }

    override fun getLastAdminSelectedSeriesId(): String {
        val saved = prefs?.getString(KEY_ADMIN_SELECTED_SERIES_ID, null)?.trim()
        if (!saved.isNullOrBlank()) {
            val all = getAllSeries()
            val validId = if (all.any { it.id == saved }) {
                saved
            } else {
                all.firstOrNull()?.id ?: saved
            }
            inMemoryAdminSelectedSeriesId = validId
            return validId
        }
        val all = getAllSeries()
        if (all.none { it.id == inMemoryAdminSelectedSeriesId }) {
            inMemoryAdminSelectedSeriesId = all.firstOrNull()?.id.orEmpty()
        }
        return inMemoryAdminSelectedSeriesId
    }

    override fun saveLastAdminSelectedSeriesId(seriesId: String) {
        val cleanId = seriesId.trim()
        inMemoryAdminSelectedSeriesId = cleanId
        prefs?.edit()?.putString(KEY_ADMIN_SELECTED_SERIES_ID, cleanId)?.apply()
    }

    override fun getAdminEpisodesSectionState(): AdminEpisodesSectionState {
        val sp = prefs
        val selectedSeries = getLastAdminSelectedSeriesId()
        if (sp != null && sp.contains(KEY_ADMIN_EP_SELECTED_SERIES)) {
            val savedSeriesId = sp.getString(KEY_ADMIN_EP_SELECTED_SERIES, selectedSeries)
                ?.takeIf { it.isNotBlank() } ?: selectedSeries
            val series = getSeriesById(savedSeriesId) ?: getAllSeries().firstOrNull()
            val validSeriesId = series?.id ?: savedSeriesId
            val defaultNextEpNum = ((series?.episodes?.size ?: 0) + 1).toString()
            val editingId = sp.getString(KEY_ADMIN_EP_EDITING_ID, null)?.takeIf { it.isNotBlank() }
            val restored = AdminEpisodesSectionState(
                selectedSeriesId = validSeriesId,
                editingEpisodeId = editingId,
                episodeNumberText = sp.getString(KEY_ADMIN_EP_NUMBER_TEXT, defaultNextEpNum) ?: defaultNextEpNum,
                episodeTitle = sp.getString(KEY_ADMIN_EP_TITLE, "") ?: "",
                episodeSynopsis = sp.getString(KEY_ADMIN_EP_SYNOPSIS, "") ?: "",
                durationLabel = sp.getString(KEY_ADMIN_EP_DURATION, "03:30") ?: "03:30",
                cloudinaryVideoUrl = sp.getString(KEY_ADMIN_EP_VIDEO_URL, "") ?: ""
            )
            inMemoryAdminEpisodesState = restored
            inMemoryAdminSelectedSeriesId = validSeriesId
            return restored
        }
        if (inMemoryAdminEpisodesState.selectedSeriesId != selectedSeries) {
            val series = getSeriesById(selectedSeries)
            inMemoryAdminEpisodesState = inMemoryAdminEpisodesState.copy(
                selectedSeriesId = selectedSeries,
                episodeNumberText = ((series?.episodes?.size ?: 0) + 1).toString()
            )
        }
        return inMemoryAdminEpisodesState
    }

    override fun saveAdminEpisodesSectionState(state: AdminEpisodesSectionState): AdminEpisodesSectionState {
        val cleanSeriesId = state.selectedSeriesId.trim()
        val normalized = state.copy(selectedSeriesId = cleanSeriesId)
        inMemoryAdminEpisodesState = normalized
        inMemoryAdminSelectedSeriesId = cleanSeriesId
        prefs?.edit()
            ?.putString(KEY_ADMIN_SELECTED_SERIES_ID, cleanSeriesId)
            ?.putString(KEY_ADMIN_EP_SELECTED_SERIES, cleanSeriesId)
            ?.putString(KEY_ADMIN_EP_EDITING_ID, normalized.editingEpisodeId.orEmpty())
            ?.putString(KEY_ADMIN_EP_NUMBER_TEXT, normalized.episodeNumberText)
            ?.putString(KEY_ADMIN_EP_TITLE, normalized.episodeTitle)
            ?.putString(KEY_ADMIN_EP_SYNOPSIS, normalized.episodeSynopsis)
            ?.putString(KEY_ADMIN_EP_DURATION, normalized.durationLabel)
            ?.putString(KEY_ADMIN_EP_VIDEO_URL, normalized.cloudinaryVideoUrl)
            ?.apply()
        return normalized
    }

    companion object {
        private const val KEY_FAVORITES = "key_favorites"
        private const val KEY_LIKED_EPISODES = "key_liked_episodes"
        private const val KEY_RECENT_SEARCHES = "key_recent_searches"
        private const val KEY_WATCH_HISTORY_LIST = "key_watch_history_list"
        private const val KEY_COMMENTS = "key_comments"
        private const val KEY_VERIFIED_COMMENTS_JSON_V2 = "key_verified_comments_json_v2"
        private const val KEY_SHARES_DELTA = "key_shares_delta"
        private const val KEY_ADMIN_LAST_SECTION = "key_admin_last_section"
        private const val KEY_ADMIN_SELECTED_SERIES_ID = "key_admin_selected_series_id"
        private const val KEY_ADMIN_EP_SELECTED_SERIES = "key_admin_ep_selected_series"
        private const val KEY_ADMIN_EP_EDITING_ID = "key_admin_ep_editing_id"
        private const val KEY_ADMIN_EP_NUMBER_TEXT = "key_admin_ep_number_text"
        private const val KEY_ADMIN_EP_TITLE = "key_admin_ep_title"
        private const val KEY_ADMIN_EP_SYNOPSIS = "key_admin_ep_synopsis"
        private const val KEY_ADMIN_EP_DURATION = "key_admin_ep_duration"
        private const val KEY_ADMIN_EP_VIDEO_URL = "key_admin_ep_video_url"
        private const val KEY_SERIES_VIEWS = "key_series_views"
        private const val KEY_VIEW_DEDUP = "key_view_dedup"
        private const val KEY_READ_NOTIFICATIONS = "key_read_notifications"
        private const val CURSOR_SEEN_PREFIX = "seen:"
        const val MIN_QUALIFIED_VIEW_MS = 3_000
        const val MIN_QUALIFIED_VIEW_FRACTION = 0.15f
        const val VIEW_DEDUP_WINDOW_MS = 30 * 60 * 1_000L
    }
}
