package com.esseanalytics.android.feature.upload

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.esseanalytics.android.core.database.FileRepository
import com.esseanalytics.android.core.database.PlatformTransitionRepository
import com.esseanalytics.android.core.database.PublishOperationStore
import com.esseanalytics.android.core.database.PublishOperationStoreException
import com.esseanalytics.android.core.datastore.PendingBatchStore
import com.esseanalytics.android.core.datastore.PendingPublishBatch
import com.esseanalytics.android.core.datastore.SettingsStore
import com.esseanalytics.android.core.datastore.TokenStore
import com.esseanalytics.android.core.media.AndroidFrameThumbnailGenerator
import com.esseanalytics.android.core.media.MediaSource
import com.esseanalytics.android.core.model.Platform
import com.esseanalytics.android.core.model.VideoFile
import com.esseanalytics.android.core.model.WorkflowMode
import com.esseanalytics.android.core.network.LanLibraryRepository
import com.esseanalytics.android.core.network.CausalPlatformOutbox
import com.esseanalytics.android.core.network.api.RemoteLibraryApi
import com.esseanalytics.android.core.network.api.PlatformAuthApi
import com.esseanalytics.android.core.network.dto.TiktokCreatorInfoDto
import com.esseanalytics.android.core.network.SyncRepository
import com.esseanalytics.android.core.network.api.BackupApi
import com.esseanalytics.android.core.network.util.CanonicalPlatformState
import com.esseanalytics.android.core.network.util.matchCanonicalPlatformState
import com.esseanalytics.android.core.network.util.withCanonicalPlatformState
import com.esseanalytics.android.core.network.di.CentralRetrofit
import com.esseanalytics.android.core.network.dto.LocalPcVideoDto
import com.esseanalytics.android.core.network.dto.RemoteLibraryVideoDto
import com.esseanalytics.android.core.network.util.localPcThumbnailUrl
import com.esseanalytics.android.core.network.util.remoteLibraryThumbnailUrl
import com.esseanalytics.android.feature.ingest.ImportResult
import com.esseanalytics.android.feature.ingest.ImportUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltViewModel
class UploadViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileRepository: FileRepository,
    private val platformTransitionRepository: PlatformTransitionRepository,
    private val causalPlatformOutbox: CausalPlatformOutbox,
    private val settingsStore: SettingsStore,
    private val pendingBatchStore: PendingBatchStore,
    private val thumbnailGenerator: AndroidFrameThumbnailGenerator,
    private val remoteLibraryApi: RemoteLibraryApi,
    private val importUseCase: ImportUseCase,
    private val syncRepository: SyncRepository,
    private val tokenStore: TokenStore,
    private val backupApi: BackupApi,
    private val lanLibraryRepository: LanLibraryRepository,
    @CentralRetrofit private val retrofit: Retrofit,
    private val publishOperationStore: PublishOperationStore,
    private val platformAuthApi: PlatformAuthApi,
) : ViewModel() {

    private val _tiktokCreator = MutableStateFlow<TiktokCreatorInfoDto?>(null)
    val tiktokCreator = _tiktokCreator.asStateFlow()
    private val _tiktokCreatorLoading = MutableStateFlow(false)
    val tiktokCreatorLoading = _tiktokCreatorLoading.asStateFlow()
    private val _tiktokCreatorError = MutableStateFlow<String?>(null)
    val tiktokCreatorError = _tiktokCreatorError.asStateFlow()

    fun loadTiktokCreator() {
        if (_tiktokCreatorLoading.value) return
        _tiktokCreatorLoading.value = true
        _tiktokCreator.value = null
        _tiktokCreatorError.value = null
        viewModelScope.launch {
            try { _tiktokCreator.value = platformAuthApi.tiktokCreatorInfo() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { _tiktokCreatorError.value = "No se pudieron cargar las opciones de TikTok. Revisa la conexión de la cuenta y vuelve a intentar." }
            finally { _tiktokCreatorLoading.value = false }
        }
    }

    data class GalleryImportSelection(val requestId: Long, val file: VideoFile)

    private val workManager = WorkManager.getInstance(context)

    fun thumbnailUrl(video: RemoteLibraryVideoDto): String? =
        remoteLibraryThumbnailUrl(retrofit.baseUrl(), video._id, video.thumbnailStoredFileName, tokenStore.token)

    val canSeeLanLibrary: StateFlow<Boolean> = lanLibraryRepository.canSeeLanLibrary
    val lanVideos: StateFlow<List<LocalPcVideoDto>> = lanLibraryRepository.videos
    // Corresponde EXACTAMENTE a lanVideos (los dos se actualizan juntos en
    // LanLibraryRepository.refresh()) -- evita el caso borde de leer un
    // baseUrl más nuevo que la lista de videos que efectivamente trajo.
    val lanBaseUrl: StateFlow<String?> = lanLibraryRepository.activeBaseUrl
    val lanLoadError: StateFlow<String?> = lanLibraryRepository.loadError

    fun lanThumbnailUrl(video: LocalPcVideoDto, baseUrl: String): String? =
        localPcThumbnailUrl(baseUrl, video._id, tokenStore.token)

    // Mismo ref-counting que LibraryViewModel -- ver LanLibraryRepository.
    fun startLanDiscovery() = lanLibraryRepository.start()

    fun stopLanDiscovery() = lanLibraryRepository.stop()

    fun refreshLanLibrary() = lanLibraryRepository.refresh()

    // Solo archivos que todavía tienen alguna plataforma pendiente -- no
    // tiene sentido ofrecer "subir" uno que ya está resuelto en las 3.
    private val _canonicalPlatformStates = MutableStateFlow<Map<Long, CanonicalPlatformState>>(emptyMap())
    internal val canonicalPlatformStates = _canonicalPlatformStates.asStateFlow()
    private var canonicalStatusOwner: String? = null
    private val _refreshingPlatformStates = MutableStateFlow(false)
    val refreshingPlatformStates = _refreshingPlatformStates.asStateFlow()
    private val _platformStateRefreshError = MutableStateFlow<String?>(null)
    val platformStateRefreshError = _platformStateRefreshError.asStateFlow()

    val files: StateFlow<List<VideoFile>> = combine(fileRepository.observeAll(), _canonicalPlatformStates) { list, canonical ->
        list.map { file -> file.withCanonicalPlatformState(canonical[file.id]) }
            .filter { !it.isFullyResolved }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Además de los locales, el picker de Subir deja elegir un video de Nube
    // como fuente (mismo criterio que VideoPickerView en iOS) -- se baja y de
    // ahí en más se trata como cualquier archivo local. Filtrado a lo que
    // todavía tiene alguna plataforma pendiente, igual que `files` arriba.
    private val _remoteVideos = MutableStateFlow<List<RemoteLibraryVideoDto>>(emptyList())
    val remoteVideos: StateFlow<List<RemoteLibraryVideoDto>> = _remoteVideos.asStateFlow()

    private val _remoteVideosLoading = MutableStateFlow(false)
    val remoteVideosLoading: StateFlow<Boolean> = _remoteVideosLoading.asStateFlow()

    private val _remoteVideosError = MutableStateFlow<String?>(null)
    val remoteVideosError: StateFlow<String?> = _remoteVideosError.asStateFlow()

    private val _importingRemoteId = MutableStateFlow<String?>(null)
    val importingRemoteId: StateFlow<String?> = _importingRemoteId.asStateFlow()

    private val _isGalleryImporting = MutableStateFlow(false)
    val isGalleryImporting: StateFlow<Boolean> = _isGalleryImporting.asStateFlow()

    private val _isVideoImporting = MutableStateFlow(false)
    val isVideoImporting: StateFlow<Boolean> = _isVideoImporting.asStateFlow()

    private val _galleryImportError = MutableStateFlow<String?>(null)
    val galleryImportError: StateFlow<String?> = _galleryImportError.asStateFlow()

    private val _galleryImportSelection = MutableStateFlow<GalleryImportSelection?>(null)
    val galleryImportSelection: StateFlow<GalleryImportSelection?> = _galleryImportSelection.asStateFlow()
    private var nextGalleryRequestId = 0L

    private var videoImportInProgress = false

    // Antes un fallo acá (ej. video sin bytes porque el storage dinámico ya
    // los liberó, ver remote-library-retention.service.ts) volvía onResult(null)
    // sin ningún rastro visible -- el spinner se apagaba y listo, sin decirle
    // al usuario qué pasó ni que podía reintentar con otro video.
    private val _remoteImportError = MutableStateFlow<String?>(null)
    val remoteImportError: StateFlow<String?> = _remoteImportError.asStateFlow()

    fun clearRemoteImportError() {
        _remoteImportError.value = null
    }

    fun clearGalleryImportError() {
        _galleryImportError.value = null
    }

    // Título (file_name) del "próximo" video a publicar por plataforma según
    // el calendario de la central -- mismo dato que ya usa CalendarViewModel,
    // acá para marcar en la lista cuál de los pendientes toca subir. Matchea
    // por VideoFile.fileName (sin id en común entre Room local y FileModel).
    private val _nextUploads = MutableStateFlow<Map<Platform, String>>(emptyMap())
    val nextUploads: StateFlow<Map<Platform, String>> = _nextUploads.asStateFlow()

    // Lote de publicación en curso o recién terminado (Fase 2 del plan de
    // estabilidad/UX) -- agregado a partir de los WorkInfo individuales de
    // cada plataforma (observeWork), no un estado propio inventado: WorkManager
    // sigue siendo la única fuente de verdad de qué pasó con cada subida.
    private val _activeBatch = MutableStateFlow<PublishBatchState?>(null)
    val activeBatch: StateFlow<PublishBatchState?> = _activeBatch.asStateFlow()
    private var batchObserverJob: Job? = null

    // Si había un lote en curso cuando el proceso murió, esto trae el fileId
    // para que UploadScreen lo auto-seleccione en vez de arrancar en la lista
    // -- sin esto la tarjeta persistente/el resumen de esta fase nunca se
    // llegaban a mostrar tras reabrir la app a la fuerza.
    private val _pendingBatchFileId = MutableStateFlow<Long?>(null)
    val pendingBatchFileId: StateFlow<Long?> = _pendingBatchFileId.asStateFlow()

    // --- Recuperación de publicación ambigua (fila `blocked` del journal) ---
    // Diseño: docs/ambiguous-publish-recovery-design-2026-09-22.md. Nunca se
    // reintenta automáticamente una operación blocked: solo la confirmación
    // humana «Revisé la plataforma y el video no se publicó» habilita un
    // intento nuevo. El userKey actual se resuelve acá (desde TokenStore,
    // como hace UploadWorker para la subida durable) y se observan las filas
    // `blocked` del journal en vivo.
    private val blockedJournalRows = tokenStore.currentUser?.id
        ?.let { userKey -> publishOperationStore.observeBlocked(userKey) }
        ?: flowOf(emptyList())

    // Plataformas cuya fila del journal está `blocked` para el archivo del
    // lote activo. El journal identifica por clientFileId — NUNCA por
    // fileName (ver PublishOperationEntity): se resuelve el VideoFile del
    // lote y se matchea por sourceId + apiValue de plataforma. Alimenta el
    // botón de confirmación por plataforma y el filtro del retry normal.
    val blockedPlatformsForActiveFile: StateFlow<Set<Platform>> =
        combine(activeBatch, blockedJournalRows) { batch, rows ->
            if (batch == null) return@combine emptySet()
            val clientFileId = fileRepository.findById(batch.fileId)?.clientFileId
                ?: return@combine emptySet()
            rows.filter { it.sourceId == clientFileId }
                .mapNotNull { Platform.fromApiValue(it.platform) }
                .toSet()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    // Fallo de la última confirmación (sesión sin usuario, archivo borrado,
    // transición rechazada por el store): se muestra en el resumen del lote.
    // La fila del journal queda como estaba — cancelar no toca Room.
    private val _blockedConfirmationError = MutableStateFlow<String?>(null)
    val blockedConfirmationError: StateFlow<String?> = _blockedConfirmationError.asStateFlow()

    fun clearBlockedConfirmationError() {
        _blockedConfirmationError.value = null
    }

    init {
        viewModelScope.launch {
            val pending = pendingBatchStore.currentValue() ?: return@launch
            val file = fileRepository.findById(pending.fileId)
            if (file == null) {
                // El archivo ya no existe (se borró desde otro lado) -- no
                // hay nada que reconstruir.
                pendingBatchStore.clear()
                return@launch
            }
            _pendingBatchFileId.value = pending.fileId
            val platforms = pending.platforms.mapNotNull { Platform.fromApiValue(it) }
            if (platforms.isNotEmpty()) startBatchObserver(pending.operationId, file, platforms)
        }
    }

    fun refreshNextUploads() {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { syncRepository.getCalendarConfig() } }
                .onSuccess { configs ->
                    _nextUploads.value = configs.mapNotNull { cfg ->
                        val platform = Platform.fromApiValue(cfg.platform)
                        val title = cfg.nextVideo?.title
                        if (platform != null && !title.isNullOrBlank()) platform to title else null
                    }.toMap()
                }
        }
    }

    /** Actualiza los estados compartidos de la PC al volver al selector. */
    fun refreshPlatformStates() {
        val user = tokenStore.currentUser
        if (user == null) {
            canonicalStatusOwner = null
            _canonicalPlatformStates.value = emptyMap()
            return
        }
        if (canonicalStatusOwner != user.id) {
            canonicalStatusOwner = user.id
            _canonicalPlatformStates.value = emptyMap()
        }
        if (!user.isPremium || _refreshingPlatformStates.value) return
        _refreshingPlatformStates.value = true
        viewModelScope.launch {
            _platformStateRefreshError.value = null
            try {
                val catalog = withContext(Dispatchers.IO) {
                    backupApi.listFiles(includeResolved = true).files
                }
                if (tokenStore.currentUser?.id != user.id) return@launch
                val localFiles = fileRepository.observeAll().first()
                _canonicalPlatformStates.value = localFiles.mapNotNull { file ->
                    matchCanonicalPlatformState(file, catalog, localFiles)?.let { file.id to it }
                }.toMap()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (tokenStore.currentUser?.id == user.id) {
                    _platformStateRefreshError.value = "No se pudieron actualizar los estados desde la PC."
                }
            } finally {
                _refreshingPlatformStates.value = false
            }
        }
    }

    fun refreshRemoteVideos() {
        viewModelScope.launch {
            _remoteVideosLoading.value = true
            _remoteVideosError.value = null
            runCatching { withContext(Dispatchers.IO) { remoteLibraryApi.listVideos().videos } }
                .onSuccess { videos ->
                    _remoteVideos.value = videos.filter { video ->
                        !Platform.publishable.all { it.apiValue in video.platforms || it.apiValue in video.platformsDiscarded }
                    }
                }
                .onFailure { error ->
                    _remoteVideosError.value = error.message ?: "No se pudo leer la biblioteca de la nube."
                }
            _remoteVideosLoading.value = false
        }
    }

    private val _cloudSelection = MutableStateFlow<RemoteLibraryVideoDto?>(null)
    val cloudSelection = _cloudSelection.asStateFlow()
    private val _cloudFile = MutableStateFlow<VideoFile?>(null)
    val cloudFile = _cloudFile.asStateFlow()

    fun leaveCloudForm() {
        _cloudSelection.value = null
        _cloudFile.value = null
        _remoteImportError.value = null
    }

    fun importFromRemote(video: RemoteLibraryVideoDto) {
        if (videoImportInProgress || _galleryImportSelection.value != null) return
        videoImportInProgress = true
        _isVideoImporting.value = true
        _remoteImportError.value = null
        _cloudFile.value = null
        _cloudSelection.value = video
        viewModelScope.launch {
            _importingRemoteId.value = video._id
            try {
                val result = try {
                    importUseCase.importFromRemoteLibrary(video)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _remoteImportError.value = error.message ?: "No se pudo bajar el video de la nube."
                    null
                }
                if (result is ImportResult.Error) _remoteImportError.value = result.message
                if (_cloudSelection.value?._id == video._id) {
                    _cloudFile.value = (result as? ImportResult.Success)?.file
                } else _remoteImportError.value = null
            } finally {
                _importingRemoteId.value = null
                videoImportInProgress = false
                _isVideoImporting.value = false
            }
        }
    }

    fun importFromGallery(uri: Uri) {
        if (videoImportInProgress || _galleryImportSelection.value != null) return
        videoImportInProgress = true
        _isVideoImporting.value = true
        _galleryImportError.value = null
        _isGalleryImporting.value = true
        val requestId = ++nextGalleryRequestId
        _galleryImportSelection.value = null
        viewModelScope.launch {
            try {
                when (val result = importUseCase.import(uri, canPersist = true, allowOriginalDeletion = false)) {
                    is ImportResult.Success -> _galleryImportSelection.value = GalleryImportSelection(requestId, result.file)
                    is ImportResult.Duplicate -> _galleryImportSelection.value = GalleryImportSelection(requestId, result.existing)
                    is ImportResult.Error -> _galleryImportError.value = result.message
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _galleryImportError.value = error.message ?: "No se pudo importar el video seleccionado."
            } finally {
                _isGalleryImporting.value = false
                videoImportInProgress = false
                _isVideoImporting.value = false
            }
        }
    }

    fun acknowledgeGalleryImport(requestId: Long) {
        if (_galleryImportSelection.value?.requestId == requestId) _galleryImportSelection.value = null
    }

    suspend fun fileFromLibrary(id: Long): VideoFile? =
        fileRepository.findById(id)?.takeUnless { it.status == com.esseanalytics.android.core.model.FileStatus.ELIMINADO_DISCO }

    suspend fun readable(file: VideoFile): Boolean = importUseCase.isReadable(file)

    fun publish(
        file: VideoFile,
        platforms: Set<Platform>,
        title: String,
        description: String,
        thumbnailOffsetMs: Long? = null,
        crossPostFacebook: Boolean = false,
        options: PlatformPublicationOptions = PlatformPublicationOptions(),
    ): Boolean {
        if (file.id <= 0 || file.filePath.isBlank() || platforms.isEmpty() || _activeBatch.value?.isActive == true) return false
        options.validationError(platforms, _tiktokCreator.value, file.duracionSegundos)?.let {
            _blockedConfirmationError.value = it
            return false
        }
        viewModelScope.launch {
            val resolveSimpleSelection = settingsStore.workflowMode.first() == WorkflowMode.SIMPLE
            if (resolveSimpleSelection) {
                val userKey = tokenStore.currentUser?.id
                if (userKey != null) {
                    platformTransitionRepository.resolvePublicationSelectionAndEnqueue(file.id, platforms, userKey)
                } else {
                    // Sesión ausente: conserva el comportamiento local existente.
                    fileRepository.resolvePublicationSelection(file.id, platforms)
                }
            }
            val networkType = if (settingsStore.wifiOnlyUploads.first()) NetworkType.UNMETERED else NetworkType.CONNECTED
            val operationId = UUID.randomUUID().toString()
            val platformList = platforms.toList()

            platformList.forEach { platform ->
                val metadata = options.metadataFor(platform, title, description, thumbnailOffsetMs, crossPostFacebook, _tiktokCreator.value)
                val request = OneTimeWorkRequestBuilder<UploadWorker>()
                    .setInputData(UploadWorker.buildInputData(file.id, platform, metadata, operationId, file.fileName))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()

                workManager.enqueueUniqueWork(
                    uniqueWorkName(file.id, platform),
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
            }

            pendingBatchStore.save(
                PendingPublishBatch(
                    operationId = operationId,
                    fileId = file.id,
                    fileDisplayName = file.fileName,
                    platforms = platformList.map { it.apiValue },
                ),
            )
            startBatchObserver(operationId, file, platformList)
            if (resolveSimpleSelection && tokenStore.currentUser?.id != null) {
                // No bloquea la publicación. El outbox es durable y se volverá
                // a drenar desde los próximos flushes si la red no está lista.
                viewModelScope.launch { runCatching { causalPlatformOutbox.flush() } }
            }
        }
        return true
    }

    // No hay forma de abortar de verdad un upload ya en curso en WorkManager
    // sin dejarlo en un estado ambiguo del lado del servidor -- lo que sí se
    // puede es cancelar las que todavía están ENQUEUED/BLOCKED (no
    // arrancaron de verdad). La que está RUNNING sigue hasta que termine;
    // su resultado real se respeta cuando llegue.
    fun cancelBatch() {
        val batch = _activeBatch.value ?: return
        batch.platforms
            .filter { it.stage == PlatformPublishStage.PENDING }
            .forEach { workManager.cancelUniqueWork(uniqueWorkName(batch.fileId, it.platform)) }
    }

    fun dismissBatch() {
        batchObserverJob?.cancel()
        batchObserverJob = null
        _activeBatch.value = null
        _pendingBatchFileId.value = null
        _blockedConfirmationError.value = null
        viewModelScope.launch { pendingBatchStore.clear() }
    }

    // Confirma, tras revisar la plataforma a mano, que el video NO se
    // publicó: registra la confirmación en el journal (transición explícita
    // blocked -> pending limpio con operationId nuevo, ver
    // PublishOperationStore.confirmNotPublished y el diseño
    // docs/ambiguous-publish-recovery-design-2026-09-22.md) y habilita UN
    // intento nuevo por el flujo normal de publish() — el getOrCreate del
    // camino durable nunca pisa la fila, así que la limpieza la garantiza la
    // transición del store. Si el video SÍ aparece en la plataforma, esto NO
    // es el camino: corresponde vincularlo desde Sincronización, no
    // re-subirlo.
    fun confirmNotPublished(platform: Platform) {
        val batch = _activeBatch.value ?: return
        viewModelScope.launch {
            val userKey = tokenStore.currentUser?.id
            if (userKey.isNullOrBlank()) {
                _blockedConfirmationError.value = "No hay una sesión activa para registrar la confirmación."
                return@launch
            }
            val file = fileRepository.findById(batch.fileId)
            if (file == null || file.clientFileId.isBlank()) {
                _blockedConfirmationError.value =
                    "No se encontró el archivo del lote en la biblioteca local, o no tiene identidad estable."
                return@launch
            }
            try {
                publishOperationStore.confirmNotPublished(
                    userKey = userKey,
                    sourceId = file.clientFileId,
                    platform = platform.apiValue,
                    newOperationId = UUID.randomUUID().toString(),
                )
                _blockedConfirmationError.value = null
            } catch (e: PublishOperationStoreException) {
                // Fallo ruidoso del store traducido a error visible: la fila
                // queda como estaba (nada que deshacer) y el usuario puede
                // volver a intentar la confirmación.
                _blockedConfirmationError.value = e.message
            }
        }
    }

    fun retryFailedInBatch(
        file: VideoFile,
        title: String,
        description: String,
        thumbnailOffsetMs: Long? = null,
        crossPostFacebook: Boolean = false,
        options: PlatformPublicationOptions = PlatformPublicationOptions(),
    ) {
        val batch = _activeBatch.value ?: return
        val blocked = blockedPlatformsForActiveFile.value
        val retriable = batch.platforms
            .filter {
                (it.stage == PlatformPublishStage.FAILED || it.stage == PlatformPublishStage.CANCELLED) &&
                    // Una fila `blocked` NUNCA se reintenta con el botón
                    // normal — queda solo accesible vía la confirmación humana
                    // «Revisé la plataforma y el video no se publicó» (diseño
                    // docs/ambiguous-publish-recovery-design-2026-09-22.md):
                    // reintentar a ciegas un desenlace ambiguo podría duplicar
                    // el video.
                    it.platform !in blocked
            }
            .map { it.platform }
            .toSet()
        if (retriable.isEmpty()) return
        publish(file, retriable, title, description, thumbnailOffsetMs, crossPostFacebook, options)
    }

    private fun startBatchObserver(operationId: String, file: VideoFile, platforms: List<Platform>) {
        batchObserverJob?.cancel()
        batchObserverJob = viewModelScope.launch {
            combine(platforms.map { platform -> observeWork(file.id, platform).map { platform to it } }) { pairs -> pairs.toList() }
                .collect { pairs ->
                    val states = pairs.map { (platform, info) ->
                        PlatformPublishState(
                            platform = platform,
                            stage = info.toPlatformStage(),
                            progress = info?.takeIf { it.state == WorkInfo.State.RUNNING }
                                ?.progress?.getFloat(UploadWorker.KEY_PROGRESS, 0f),
                            finalUrl = info?.takeIf { it.state == WorkInfo.State.SUCCEEDED }
                                ?.outputData?.getString(UploadWorker.KEY_RESULT_URL),
                            error = info?.takeIf { it.state == WorkInfo.State.FAILED }
                                ?.outputData?.getString(UploadWorker.KEY_ERROR),
                        )
                    }
                    val stage = deriveBatchStage(states)
                    _activeBatch.value = PublishBatchState(operationId, file.id, file.fileName, stage, states)
                    if (stage != BatchStage.PREPARING && stage != BatchStage.UPLOADING) {
                        // Lote resuelto (total, parcial o fallido) -- ya no
                        // hace falta reconstruirlo si el proceso muere ahora.
                        pendingBatchStore.clear()
                    }
                }
        }
    }

    fun observeWork(fileId: Long, platform: Platform): Flow<WorkInfo?> =
        workManager.getWorkInfosForUniqueWorkFlow(uniqueWorkName(fileId, platform)).map { it.firstOrNull() }

    // Vista previa en vivo del scrubber de portada -- no confundir con
    // AndroidFrameThumbnailGenerator.generate() (miniatura de biblioteca, ya
    // recortada a un tamaño fijo): acá se quiere el frame tal cual, tamaño
    // real, para que el usuario vea exactamente lo que va a elegir.
    suspend fun captureThumbnailPreview(filePath: String, atMs: Long): Bitmap? =
        thumbnailGenerator.captureFrame(MediaSource.fromStoredPath(filePath), atMs)

    private fun uniqueWorkName(fileId: Long, platform: Platform) = "upload_${fileId}_${platform.apiValue}"
}
