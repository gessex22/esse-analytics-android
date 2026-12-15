package com.esseanalytics.android.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class DashboardSummaryDto(
    val generatedAt: String,
    val timeZone: String,
    val followers: DashboardFollowersDto,
    val week: DashboardWeekDto,
    val pending: DashboardPendingDto?,
    val latest: List<DashboardLatestDto>,
    val recentStats: DashboardRecentStatsDto? = null,
    val metricsUpdatedAt: String? = null,
    val refreshErrors: List<String> = emptyList(),
    val refreshThrottled: Boolean = false,
)

@Serializable
data class DashboardRecentStatsDto(
    val views: Long?, val videos: Int, val publications: Int, val measuredPublications: Int, val spanDays: Int,
    val partialViews: Long? = null,
)

@Serializable
data class DashboardFollowersDto(val total: Long?, val partial: Boolean, val platforms: List<DashboardFollowerDto>)

@Serializable
data class DashboardFollowerDto(
    val platform: String, val count: Long?, val weeklyGain: Long?, val status: String, val updatedAt: String? = null,
)

@Serializable
data class DashboardWeekDto(
    val start: String, val publications: Int?, val views: Long?, val viewsDeltaPercent: Double?, val viewsEstimated: Boolean = true,
    val viewsStatus: String? = null,
    val viewsPlatforms: List<String>? = null,
    val partialViews: Long? = null,
    val viewsCoverage: DashboardViewsCoverageDto? = null,
)

@Serializable
data class DashboardViewsCoverageDto(val included: Int, val platforms: List<DashboardViewsPlatformCoverageDto>)

@Serializable
data class DashboardViewsPlatformCoverageDto(
    val platform: String, val included: Int, val capturedAt: String? = null,
    val baselineAt: String? = null, val excluded: List<DashboardViewsExcludedDto> = emptyList(),
)

@Serializable
data class DashboardViewsExcludedDto(val title: String, val reason: String)

@Serializable
data class DashboardPendingDto(
    val total: Int, val toPublish: Int, val drafts: Int, val failed: Int,
    val source: String? = null, val items: List<DashboardPendingItemDto> = emptyList(),
    val actions: List<DashboardPendingActionDto> = emptyList(),
)

@Serializable
data class DashboardPendingItemDto(val platform: String, val fileId: String, val title: String, val dueDate: String, val overdue: Boolean)

@Serializable
data class DashboardLatestDto(val platform: String, val video: DashboardVideoDto?)

@Serializable
data class DashboardVideoDto(
    val platform: String, val platformId: String, val platformUrl: String, val title: String,
    val thumbnail: String, val views: Long, val publishedAt: String?,
    val fileId: String? = null, val fileName: String? = null,
    val metricsAvailable: Boolean? = null,
    val likes: Long? = null,
    val comments: Long? = null,
    val contentId: String? = null,
)

@Serializable
data class DashboardPendingActionDto(
    val id: String,
    val fileId: String? = null,
    val fileName: String = "",
    val contentId: String? = null,
    val title: String,
    val cause: String,
    val missingPlatforms: List<String> = emptyList(),
    val failedPlatforms: List<String> = emptyList(),
)
