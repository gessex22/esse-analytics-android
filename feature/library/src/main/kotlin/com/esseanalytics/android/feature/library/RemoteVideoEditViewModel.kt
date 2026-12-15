package com.esseanalytics.android.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.esseanalytics.android.core.database.FileRepository
import com.esseanalytics.android.core.database.PlatformTransitionRepository
import com.esseanalytics.android.core.database.entity.PlatformTransitionOutboxEntity.Companion.ACTION_DISCARD
import com.esseanalytics.android.core.database.entity.PlatformTransitionOutboxEntity.Companion.ACTION_MARK_PUBLISHED
import com.esseanalytics.android.core.database.entity.PlatformTransitionOutboxEntity.Companion.ACTION_UNLINK
import com.esseanalytics.android.core.datastore.TokenStore
import com.esseanalytics.android.core.model.Platform
import com.esseanalytics.android.core.network.CausalPlatformOutbox
import com.esseanalytics.android.core.network.di.PlatformOkHttp
import com.esseanalytics.android.core.network.dto.RemoteLibraryPlatformLinkDto
import com.esseanalytics.android.core.network.dto.RemoteLibraryVideoDto
import com.esseanalytics.android.feature.ingest.ImportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject

// Editor de un video de la COLA REMOTA (RemoteLibraryVideoDto). Ya no PATCHea
// Biblioteca remota directo: los badges/clear viajan como transición causal y
// el link como manual-platform-link, contra la identidad que trae el propio DTO
// (contentId + platformRev, hidratados al listar Nube). Un DTO legado sin esos
// campos NO se puede editar por el camino causal -- falla explícito y revierte
// la UI (no manda una transición sin identidad/revisión, nunca cae al fileName).
@HiltViewModel
class RemoteVideoEditViewModel @Inject constructor(
    private val platformTransitionRepository: PlatformTransitionRepository,
    private val causalPlatformOutbox: CausalPlatformOutbox,
    private val tokenStore: TokenStore,
    @PlatformOkHttp private val platformOkHttpClient: OkHttpClient,
    private val fileRepository: FileRepository,
    private val importUseCase: ImportUseCase,
    private val remoteApi: com.esseanalytics.android.core.network.api.RemoteLibraryApi,
    private val remoteGallerySaver: RemoteGallerySaver,
) : ViewModel(), VideoDetailEditor {
    private val _video = MutableStateFlow<RemoteLibraryVideoDto?>(null)
    val video: StateFlow<RemoteLibraryVideoDto?> = _video.asStateFlow()
    private val _isSaving = MutableStateFlow(false)
    override val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()
    private val _errorMessage = MutableStateFlow<String?>(null)
    override val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()
    private val saveCoordinator = VideoSaveCoordinator()
    internal val appSaveStatus: StateFlow<VideoSaveStatus> = saveCoordinator.appStatus
    internal val gallerySaveStatus: StateFlow<VideoSaveStatus> = saveCoordinator.galleryStatus
    private val _saveErrorMessage = MutableStateFlow<String?>(null)
    val saveErrorMessage: StateFlow<String?> = _saveErrorMessage.asStateFlow()

    fun setInitial(initial: RemoteLibraryVideoDto) {
        if (_video.value?._id != initial._id) {
            _video.value = initial
            saveCoordinator.reset()
            _saveErrorMessage.value = null
        }
    }

    fun refreshSavedState(remoteLibraryVideoId: String) {
        viewModelScope.launch {
            val existing = runCatching {
                fileRepository.findByRemoteLibraryVideoId(remoteLibraryVideoId)
            }.getOrNull()
            if (_video.value?._id == remoteLibraryVideoId && existing != null && importUseCase.isReadable(existing)) {
                saveCoordinator.markSaved(VideoSaveTarget.APP)
            }
        }
    }

    fun saveToApp(video: RemoteLibraryVideoDto) {
        if (!saveCoordinator.begin(VideoSaveTarget.APP)) return
        _saveErrorMessage.value = null
        viewModelScope.launch {
            val status = importUseCase.importFromRemoteLibrary(video).toVideoSaveStatus()
            if (_video.value?._id == video._id) {
                saveCoordinator.complete(VideoSaveTarget.APP, status)
                _saveErrorMessage.value = (status as? VideoSaveStatus.Failed)?.message
            }
        }
    }

    fun saveToGallery(video: RemoteLibraryVideoDto) {
        if (!saveCoordinator.begin(VideoSaveTarget.GALLERY)) return
        _saveErrorMessage.value = null
        viewModelScope.launch {
            val status = remoteGallerySaver.save(video).toVideoSaveStatus()
            if (_video.value?._id == video._id) {
                saveCoordinator.complete(VideoSaveTarget.GALLERY, status)
                _saveErrorMessage.value = (status as? VideoSaveStatus.Failed)?.message
            }
        }
    }

    fun existingLink(platform: Platform): String? =
        _video.value?.platformLinks?.firstOrNull { it.platform == platform.apiValue }?.platformUrl

    override fun togglePlatform(platform: Platform) {
        val current = _video.value ?: return
        val session = requireCausalIdentity(current) ?: return
        viewModelScope.launch {
            val action = when {
                platform.apiValue in current.platforms -> ACTION_DISCARD
                platform.apiValue in current.platformsDiscarded -> ACTION_UNLINK
                else -> ACTION_MARK_PUBLISHED
            }
            val (platforms, discarded) = PlatformLinkResolver.nextCycle(
                platform, current.platforms, current.platformsDiscarded,
            )
            _video.value = current.copy(platforms = platforms, platformsDiscarded = discarded)
            val enqueued = runCatching {
                platformTransitionRepository.enqueueKnownTransition(
                    userKey = session.userKey,
                    contentId = session.contentId,
                    remoteLibraryVideoId = current._id,
                    // Este editor trabaja sobre un video de la NUBE: no hay
                    // archivo local del cual sacar un clientFileId, y no hace
                    // falta -- la identidad (contentId) ya vino en el DTO.
                    clientFileId = null,
                    fileName = current.fileName,
                    platform = platform,
                    action = action,
                    baseVersion = current.platformRev?.get(platform.apiValue),
                )
            }
            enqueued.onFailure {
                _video.value = current
                _errorMessage.value = it.message ?: "No se pudo actualizar."
            }.onSuccess { triggerFlush() }
        }
    }

    override fun discardPending(platform: Platform) {
        val initial = _video.value ?: return
        val key = platform.apiValue
        val user = tokenStore.currentUser?.id ?: run {
            _errorMessage.value = "Iniciá sesión para descartar."
            return
        }
        if (_isSaving.value || key in initial.platforms || key in initial.platformsDiscarded) return
        _isSaving.value = true
        viewModelScope.launch {
            _errorMessage.value = null
            try {
                val current = if (initial.contentId.isNullOrBlank() || initial.platformRev?.get(key) == null) {
                    remoteApi.getVideo(initial._id).video
                } else initial
                if (_video.value != initial || tokenStore.currentUser?.id != user) return@launch
                check(current._id == initial._id && (initial.contentId.isNullOrBlank() || current.contentId == initial.contentId)) {
                    "El video cambió. Volvé a abrir el detalle."
                }
                _video.value = current
                if (key in current.platforms || key in current.platformsDiscarded) return@launch
                val session = requireCausalIdentity(current) ?: return@launch
                val revision = checkNotNull(current.platformRev?.get(key)) { "Falta la revisión. Actualizá Nube." }
                platformTransitionRepository.enqueueKnownTransition(
                    userKey = session.userKey, contentId = session.contentId, remoteLibraryVideoId = current._id,
                    clientFileId = null, fileName = current.fileName, platform = platform,
                    action = ACTION_DISCARD, baseVersion = revision,
                )
                if (_video.value == current) _video.value = current.copy(platformsDiscarded = current.platformsDiscarded + key)
                triggerFlush()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _errorMessage.value = error.message ?: "No se pudo descartar."
            } finally {
                _isSaving.value = false
            }
        }
    }

    override fun saveLink(platform: Platform, rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isNotEmpty() && !PlatformLinkResolver.isValid(platform, trimmed)) {
            _errorMessage.value = PlatformLinkResolver.validationMessage(platform)
            return
        }
        val current = _video.value ?: return
        val session = requireCausalIdentity(current) ?: return
        viewModelScope.launch {
            _isSaving.value = true
            _errorMessage.value = null

            val enqueued = if (trimmed.isEmpty()) {
                // Clear -> transición unlink; el badge vuelve a pendiente.
                _video.value = current.copy(
                    platforms = current.platforms.filter { it != platform.apiValue },
                    platformLinks = current.platformLinks.filter { it.platform != platform.apiValue },
                )
                runCatching {
                    platformTransitionRepository.enqueueKnownTransition(
                        userKey = session.userKey,
                        contentId = session.contentId,
                        remoteLibraryVideoId = current._id,
                        clientFileId = null,
                        fileName = current.fileName,
                        platform = platform,
                        action = ACTION_UNLINK,
                        baseVersion = current.platformRev?.get(platform.apiValue),
                    )
                }
            } else {
                val platformId = PlatformLinkResolver.resolvedPlatformId(platform, trimmed, platformOkHttpClient)
                val existing = current.platformLinks.firstOrNull { it.platform == platform.apiValue }
                val publishedAt = existing?.publishedAt ?: Instant.now().truncatedTo(ChronoUnit.MILLIS).toString()
                val link = RemoteLibraryPlatformLinkDto(
                    platform = platform.apiValue,
                    platformId = platformId,
                    platformUrl = trimmed,
                    publishedAt = publishedAt,
                )
                _video.value = current.copy(
                    platforms = (current.platforms + platform.apiValue).distinct(),
                    platformsDiscarded = current.platformsDiscarded.filter { it != platform.apiValue },
                    platformLinks = current.platformLinks.filter { it.platform != platform.apiValue } + link,
                )
                runCatching {
                    // enqueueKnownLink (y no enqueueManualLink): acá el
                    // contentId YA se conoce -- lo trajo el DTO y
                    // requireCausalIdentity lo exigió. enqueueManualLink lo
                    // buscaría en el cache local, y si ese lookup fallara la
                    // fila quedaría sin identidad Y sin clientFileId (no hay
                    // archivo local), o sea bloqueada para siempre.
                    platformTransitionRepository.enqueueKnownLink(
                        userKey = session.userKey,
                        contentId = session.contentId,
                        remoteLibraryVideoId = current._id,
                        clientFileId = null,
                        fileName = current.fileName,
                        platform = platform,
                        platformId = platformId,
                        platformUrl = trimmed,
                        title = null,
                        publishedAt = publishedAt,
                    )
                }
            }

            enqueued.onFailure {
                _video.value = current
                _errorMessage.value = it.message ?: "No se pudo guardar el link."
            }.onSuccess { triggerFlush() }
            _isSaving.value = false
        }
    }

    // Guard de identidad causal: exige sesión + contentId + platformRev en el
    // DTO. Si falta algo (DTO legado, sin login), pone el error y NO aplica
    // ningún cambio optimista -- la UI queda como estaba (revert). Devuelve la
    // sesión lista para usar, o null si no se puede editar por el camino causal.
    private fun requireCausalIdentity(video: RemoteLibraryVideoDto): CausalSession? {
        val userKey = tokenStore.currentUser?.id
        val contentId = video.contentId
        if (userKey == null || contentId.isNullOrBlank() || video.platformRev == null) {
            _errorMessage.value =
                "Este video no tiene identidad causal para editar. Volvé a sincronizar la Nube."
            return null
        }
        return CausalSession(userKey, contentId)
    }

    private fun triggerFlush() {
        viewModelScope.launch { runCatching { causalPlatformOutbox.flush() } }
    }

    private data class CausalSession(val userKey: String, val contentId: String)
}
