package com.esseanalytics.android.core.network.api

import com.esseanalytics.android.core.network.dto.CalendarConfigDto
import com.esseanalytics.android.core.network.dto.CatalogDisplayNameRequestDto
import com.esseanalytics.android.core.network.dto.CatalogDisplayNameResponseDto
import com.esseanalytics.android.core.network.dto.ConfirmLinkRequest
import com.esseanalytics.android.core.network.dto.CrossMatchCandidatesResponseDto
import com.esseanalytics.android.core.network.dto.GroupStatsItemDto
import com.esseanalytics.android.core.network.dto.GroupStatsResponse
import com.esseanalytics.android.core.network.dto.ManualPlatformLinkRequest
import com.esseanalytics.android.core.network.dto.PlatformCausalResponse
import com.esseanalytics.android.core.network.dto.PlatformRecentPageDto
import com.esseanalytics.android.core.network.dto.PlatformTransitionRequest
import com.esseanalytics.android.core.network.dto.RecordPublishRequest
import com.esseanalytics.android.core.network.dto.UploadJobReportRequest
import com.esseanalytics.android.core.network.dto.UploadJobReportResponse
import com.esseanalytics.android.core.network.dto.ResolveIdentityRequest
import com.esseanalytics.android.core.network.dto.ResolveIdentityResponse
import com.esseanalytics.android.core.network.dto.ResolveCrossMatchSlotRequest
import com.esseanalytics.android.core.network.dto.SkipNextRequest
import com.esseanalytics.android.core.network.dto.UpdateFilePlatformsRequest
import com.esseanalytics.android.core.network.dto.SyncReviewResponseDto
import com.esseanalytics.android.core.network.dto.SyncStatsDto
import com.esseanalytics.android.core.network.dto.TriggerSyncResponse
import com.esseanalytics.android.core.network.dto.UploadHistoryResponse
import retrofit2.Response
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Multipart
import retrofit2.http.Part

// Cubre lo que necesita el MVP (Calendario básico + Estadísticas + Sync de
// Fase 2). Mismos endpoints que ya consume frontend/src/components/SyncPanel.tsx.
interface SyncApi {
    @GET("api/sync/weekly-stats")
    @retrofit2.http.Headers("Cache-Control: no-cache")
    suspend fun getWeeklyStats(
        @Query("timeZone") timeZone: String,
        @Query("limit") limit: Int = 12,
    ): com.esseanalytics.android.core.network.dto.WeeklyStatsResponseDto

    @GET("api/sync/video-detail")
    @retrofit2.http.Headers("Cache-Control: no-cache")
    suspend fun getVideoDetail(
        @Query("platform") platform: String? = null,
        @Query("platformId") platformId: String? = null,
        @Query("fileId") fileId: String? = null,
        @Query("fileName") fileName: String? = null,
    ): GroupStatsItemDto

    @GET("api/sync/dashboard-summary")
    @retrofit2.http.Headers("Cache-Control: no-cache")
    suspend fun getDashboardSummary(
        @Query("cached") cached: Int?,
        @Query("refresh") refresh: Int?,
        @Query("timeZone") timeZone: String,
    ): com.esseanalytics.android.core.network.dto.DashboardSummaryDto

    @PATCH("api/sync/catalog-name")
    suspend fun updateCatalogDisplayName(@Body body: CatalogDisplayNameRequestDto): Response<CatalogDisplayNameResponseDto>
    @Multipart
    @POST("api/backup/files/{contentId}/thumbnail")
    suspend fun uploadCatalogThumbnail(
        @Path("contentId") contentId: String,
        @Part thumbnail: MultipartBody.Part,
    ): Response<ResponseBody>
    @POST("api/upload-jobs")
    suspend fun reportUploadJob(@Body body: UploadJobReportRequest): Response<UploadJobReportResponse>

    @GET("api/sync/calendar-config")
    suspend fun getCalendarConfig(): List<CalendarConfigDto>

    @PATCH("api/sync/calendar-config/{platform}")
    suspend fun updateCalendarConfig(@Path("platform") platform: String, @Body body: Map<String, String>)

    // Descarta el "próximo" de esta plataforma puntual -- mismo endpoint que
    // ya consume CalendarView.swift (iOS)/PublishingQueue.tsx (Electron).
    // Rediseño de Calendario Android (paridad con iOS, 2026-09-01): antes
    // Android no tenía esta acción en absoluto (solo lectura, Fase 1 del
    // plan original).
    @POST("api/sync/calendar-config/{platform}/skip-next")
    suspend fun skipNextCalendarVideo(@Path("platform") platform: String, @Body body: SkipNextRequest)

    @GET("api/sync/group-stats")
    suspend fun getGroupStats(
        @Query("limit") limit: Int = 5,
        @Query("platform") platform: String? = null,
        @Query("mode") mode: String? = null,
    ): GroupStatsResponse

    // Stats en vivo de UN archivo puntual (por fileId de Mongo o por fileName),
    // sin exigir que esté cross-posteado a las 3 plataformas -- fallback del
    // Dashboard cuando el último publicado (history) no aparece en el top-N
    // "completo" de group-stats (mismo fix aplicado en iOS, DashboardView.swift).
    @GET("api/sync/file-stats")
    suspend fun getFileStats(
        @Query("fileId") fileId: String? = null,
        @Query("fileName") fileName: String? = null,
    ): GroupStatsItemDto

    @GET("api/sync/history")
    suspend fun getHistory(
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0,
        @Query("platform") platform: String? = null,
        @Query("includeStats") includeStats: Boolean? = null,
    ): UploadHistoryResponse

    @GET("api/sync/stats")
    suspend fun getSyncStats(): SyncStatsDto

    @GET("api/sync/review")
    suspend fun getReview(@Query("page") page: Int, @Query("limit") limit: Int = 15): SyncReviewResponseDto

    @POST("api/sync/review/{id}/link")
    suspend fun confirmLink(@Path("id") id: String, @Body body: ConfirmLinkRequest)

    @POST("api/sync/review/{id}/orphan")
    suspend fun markOrphan(@Path("id") id: String)

    @POST("api/sync/youtube")
    suspend fun triggerYoutubeSync(): TriggerSyncResponse

    // Página de videos EN VIVO de una plataforma, para el emparejado manual
    // entre redes. Pasar el nextCursor de la respuesta anterior para seguir.
    @GET("api/sync/platform-recent/{platform}")
    suspend fun getPlatformRecent(
        @Path("platform") platform: String,
        @Query("limit") limit: Int = 20,
        @Query("cursor") cursor: String? = null,
    ): PlatformRecentPageDto

    // Archivos locales que ya tienen las 3 badges de plataforma -- punto de
    // partida para completar los links que falten.
    @GET("api/sync/cross-match/candidates")
    suspend fun getCrossMatchCandidates(
        @Query("page") page: Int,
        @Query("limit") limit: Int = 20,
    ): CrossMatchCandidatesResponseDto

    // Confirma que un video puntual de una plataforma es ESTE archivo local.
    @POST("api/sync/cross-match/resolve")
    suspend fun resolveCrossMatchSlot(@Body body: ResolveCrossMatchSlotRequest)

    // Registro central puntual de una publicación -- ver RecordPublishRequest.
    @POST("api/sync/record-publish")
    suspend fun recordPublish(@Body body: RecordPublishRequest)

    // Sincroniza el estado COMPLETO publicado/descartado de un archivo hacia
    // la central -- ver UpdateFilePlatformsRequest. LEGADO: sigue existiendo
    // solo para drenar el outbox viejo (PlatformUpdateOutbox); ningún caller
    // nuevo debe encolar snapshots -- ver CausalPlatformOutbox.
    @POST("api/sync/file-platforms")
    suspend fun updateFilePlatforms(@Body body: UpdateFilePlatformsRequest)

    // Infraestructura causal (mirror de central/iOS). Response<> crudo, no el
    // body pelado: hace falta el status HTTP para distinguir 200 (aplicado) de
    // 202 (in_progress) -- ambos son 2xx, un `suspend fun (): T` no los
    // diferencia -- y para leer el errorBody de 409 (revisión autoritativa)
    // sin que Retrofit tire HttpException. La clasificación completa
    // (200/202/409/422/401/429/5xx/red) vive en CausalPlatformOutbox.classify.
    @POST("api/sync/platform-transition")
    suspend fun platformTransition(@Body body: PlatformTransitionRequest): Response<PlatformCausalResponse>

    @POST("api/sync/manual-platform-link")
    suspend fun manualPlatformLink(@Body body: ManualPlatformLinkRequest): Response<PlatformCausalResponse>

    // Bootstrap de identidad para archivos locales (sin RemoteLibraryVideoDto).
    // Body pelado: solo importa el 200 con contentId; un 404/red se traga con
    // runCatching (ver PlatformIdentityStore) y la fila queda excluida hasta el
    // próximo intento.
    @POST("api/sync/resolve-identity")
    suspend fun resolveIdentity(@Body body: ResolveIdentityRequest): ResolveIdentityResponse
}
