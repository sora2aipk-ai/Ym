package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.PortalPreferences
import com.example.util.DownloadHelper
import com.example.util.DownloadItem
import com.example.util.DownloadStatus
import com.example.util.ShareAndInstallHelper
import com.example.util.SocialChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PortalTab {
    PORTAL,
    DOWNLOADS,
    SHARE
}

data class PortalUiState(
    val currentTab: PortalTab = PortalTab.PORTAL,
    val currentUrl: String = ShareAndInstallHelper.PORTAL_HOME_URL,
    val pageTitle: String = "Younis Mobile",
    val loadProgress: Int = 0,
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val errorMessage: String = "",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val desktopMode: Boolean = false,
    val customShareMessage: String = "",
    val includeCurrentUrlInShare: Boolean = true,
    val downloads: List<DownloadItem> = emptyList(),
    val isPreparingApk: Boolean = false
) {
    val activeDownloadCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.PENDING ||
                it.status == DownloadStatus.RUNNING ||
                it.status == DownloadStatus.PAUSED
        }
}

class PortalViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = PortalPreferences(application)

    private val _uiState = MutableStateFlow(
        PortalUiState(
            customShareMessage = application.getString(R.string.default_share_message)
        )
    )
    val uiState: StateFlow<PortalUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var trackedIds: Set<Long> = emptySet()

    init {
        viewModelScope.launch {
            preferences.preferencesFlow.collect { prefs ->
                trackedIds = prefs.trackedDownloadIds
                _uiState.update { state ->
                    state.copy(
                        desktopMode = prefs.desktopMode,
                        customShareMessage = prefs.customShareMessage.ifBlank {
                            getApplication<Application>().getString(R.string.default_share_message)
                        },
                        includeCurrentUrlInShare = prefs.includeCurrentUrlInShare
                    )
                }
                refreshDownloads()
            }
        }

        // Poll DownloadManager while active downloads are running
        viewModelScope.launch {
            while (true) {
                delay(1500)
                if (_uiState.value.activeDownloadCount > 0 || _uiState.value.currentTab == PortalTab.DOWNLOADS) {
                    refreshDownloads()
                }
            }
        }
    }

    fun selectTab(tab: PortalTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == PortalTab.DOWNLOADS) {
            refreshDownloads()
        }
    }

    fun onPageStarted(url: String) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                isLoading = true,
                hasError = false,
                errorMessage = ""
            )
        }
    }

    fun onPageFinished(url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                pageTitle = title?.takeIf { t -> t.isNotBlank() } ?: "Younis Mobile",
                isLoading = false,
                loadProgress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    fun onProgressChanged(progress: Int, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                loadProgress = progress,
                isLoading = progress in 1..99,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    fun onPageError(description: String) {
        _uiState.update {
            it.copy(
                isLoading = false,
                hasError = true,
                errorMessage = description
            )
        }
    }

    fun updateNavigationState(canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { it.copy(canGoBack = canGoBack, canGoForward = canGoForward) }
    }

    fun toggleDesktopMode() {
        val next = !_uiState.value.desktopMode
        viewModelScope.launch {
            preferences.setDesktopMode(next)
        }
    }

    fun updateCustomShareMessage(message: String) {
        _uiState.update { it.copy(customShareMessage = message) }
        viewModelScope.launch {
            preferences.setCustomShareMessage(message)
        }
    }

    fun setIncludeCurrentUrl(include: Boolean) {
        viewModelScope.launch {
            preferences.setIncludeCurrentUrl(include)
        }
    }

    fun startPortalDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        val app = getApplication<Application>()
        val result = DownloadHelper.enqueueDownload(app, url, userAgent, contentDisposition, mimeType)
        result.onSuccess { enqueued ->
            viewModelScope.launch {
                preferences.addTrackedDownloadId(enqueued.downloadId)
                refreshDownloads()
            }
            _snackbarMessages.tryEmit(app.getString(R.string.toast_download_started, enqueued.fileName))
        }.onFailure {
            _snackbarMessages.tryEmit(app.getString(R.string.toast_download_failed))
        }
    }

    fun refreshDownloads() {
        val ids = trackedIds
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                DownloadHelper.queryDownloads(getApplication(), ids)
            }
            _uiState.update { it.copy(downloads = items) }
        }
    }

    fun openDownload(item: DownloadItem) {
        val opened = DownloadHelper.openDownloadedFile(getApplication(), item)
        if (!opened) {
            _snackbarMessages.tryEmit("No app found to open ${item.title}")
        }
    }

    fun shareDownload(item: DownloadItem) {
        val shared = DownloadHelper.shareDownloadedFile(getApplication(), item)
        if (!shared) {
            _snackbarMessages.tryEmit("Unable to share ${item.title}")
        }
    }

    fun removeDownload(item: DownloadItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DownloadHelper.removeDownload(getApplication(), item.id)
            }
            preferences.removeTrackedDownloadId(item.id)
            refreshDownloads()
        }
    }

    fun shareViaSocial(channel: SocialChannel) {
        val app = getApplication<Application>()
        val state = _uiState.value
        val targetUrl = if (state.includeCurrentUrlInShare) {
            state.currentUrl
        } else {
            ShareAndInstallHelper.PORTAL_HOME_URL
        }
        val notice = ShareAndInstallHelper.shareText(
            context = app,
            message = state.customShareMessage,
            url = targetUrl,
            channel = channel
        )
        if (notice != null) {
            _snackbarMessages.tryEmit(notice)
        }
    }

    fun shareCurrentPageQuick() {
        val app = getApplication<Application>()
        val state = _uiState.value
        ShareAndInstallHelper.shareText(
            context = app,
            message = state.pageTitle,
            url = state.currentUrl,
            channel = SocialChannel.SYSTEM_SHEET
        )
    }

    fun copyPortalLink() {
        val app = getApplication<Application>()
        val state = _uiState.value
        val targetUrl = if (state.includeCurrentUrlInShare) {
            state.currentUrl
        } else {
            ShareAndInstallHelper.PORTAL_HOME_URL
        }
        ShareAndInstallHelper.copyToClipboard(app, app.getString(R.string.app_name), targetUrl)
        _snackbarMessages.tryEmit(app.getString(R.string.toast_link_copied))
    }

    fun shareApkForEasyInstall() {
        if (_uiState.value.isPreparingApk) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingApk = true) }
            val result = ShareAndInstallHelper.shareAppApk(app)
            _uiState.update { it.copy(isPreparingApk = false) }
            if (result.isFailure) {
                _snackbarMessages.tryEmit(app.getString(R.string.toast_apk_share_error))
            }
        }
    }

    fun pinHomeScreenShortcut() {
        val app = getApplication<Application>()
        val supported = ShareAndInstallHelper.requestPinHomeShortcut(app)
        val msg = if (supported) {
            app.getString(R.string.toast_shortcut_pinned)
        } else {
            app.getString(R.string.toast_shortcut_unsupported)
        }
        _snackbarMessages.tryEmit(msg)
    }

    fun openExternalUrl(url: String) {
        val opened = ShareAndInstallHelper.openExternalUri(getApplication(), url)
        if (!opened) {
            _snackbarMessages.tryEmit("Unable to open external link")
        }
    }
}
