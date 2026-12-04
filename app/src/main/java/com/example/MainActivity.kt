package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.PortalTab
import com.example.ui.PortalViewModel
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ShareSocialScreen
import com.example.ui.screens.WebPortalScreen
import com.example.ui.screens.rememberConfiguredWebView
import com.example.ui.theme.YounisMobileTheme
import com.example.util.SocialChannel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YounisMobileTheme {
                YounisMobileRoot()
            }
        }
    }
}

@Composable
fun YounisMobileRoot(
    viewModel: PortalViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val webView = rememberConfiguredWebView(
        context = context,
        desktopMode = uiState.desktopMode,
        onPageStarted = viewModel::onPageStarted,
        onPageFinished = viewModel::onPageFinished,
        onProgressChanged = viewModel::onProgressChanged,
        onPageError = viewModel::onPageError,
        onExternalUrl = viewModel::openExternalUrl,
        onDownloadRequested = viewModel::startPortalDownload
    )

    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView.onResume()
                Lifecycle.Event.ON_PAUSE -> webView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView.destroy()
        }
    }

    // Handle back navigation inside WebView history or return to Portal tab
    BackHandler(enabled = uiState.currentTab != PortalTab.PORTAL || uiState.canGoBack) {
        if (uiState.currentTab != PortalTab.PORTAL) {
            viewModel.selectTab(PortalTab.PORTAL)
        } else if (webView.canGoBack()) {
            webView.goBack()
            viewModel.updateNavigationState(webView.canGoBack(), webView.canGoForward())
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isWideScreen) {
                    PortalBottomNavBar(
                        currentTab = uiState.currentTab,
                        activeDownloads = uiState.activeDownloadCount,
                        onSelectTab = viewModel::selectTab
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    PortalNavigationRail(
                        currentTab = uiState.currentTab,
                        activeDownloads = uiState.activeDownloadCount,
                        onSelectTab = viewModel::selectTab
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // Keep WebPortalScreen mounted so WebView preserves page & scroll state
                    WebPortalScreen(
                        uiState = uiState,
                        webView = webView,
                        isVisible = uiState.currentTab == PortalTab.PORTAL,
                        onToggleDesktopMode = viewModel::toggleDesktopMode,
                        onShareCurrentPage = viewModel::shareCurrentPageQuick,
                        onOpenInBrowser = viewModel::openExternalUrl
                    )

                    if (uiState.currentTab == PortalTab.DOWNLOADS) {
                        DownloadsScreen(
                            downloads = uiState.downloads,
                            onRefresh = viewModel::refreshDownloads,
                            onOpenDownload = viewModel::openDownload,
                            onShareDownload = viewModel::shareDownload,
                            onRemoveDownload = viewModel::removeDownload,
                            onBrowsePortal = { viewModel.selectTab(PortalTab.PORTAL) },
                            onShareApk = viewModel::shareApkForEasyInstall
                        )
                    } else if (uiState.currentTab == PortalTab.SHARE) {
                        ShareSocialScreen(
                            uiState = uiState,
                            onCopyLink = viewModel::copyPortalLink,
                            onShareLink = { viewModel.shareViaSocial(SocialChannel.SYSTEM_SHEET) },
                            onShareApk = viewModel::shareApkForEasyInstall,
                            onPinShortcut = viewModel::pinHomeScreenShortcut,
                            onShareViaSocial = viewModel::shareViaSocial,
                            onUpdateShareMessage = viewModel::updateCustomShareMessage,
                            onToggleIncludeCurrentUrl = viewModel::setIncludeCurrentUrl
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalBottomNavBar(
    currentTab: PortalTab,
    activeDownloads: Int,
    onSelectTab: (PortalTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        NavigationBarItem(
            selected = currentTab == PortalTab.PORTAL,
            onClick = { onSelectTab(PortalTab.PORTAL) },
            icon = {
                Icon(
                    imageVector = if (currentTab == PortalTab.PORTAL) Icons.Filled.Language else Icons.Outlined.Language,
                    contentDescription = stringResource(R.string.nav_portal)
                )
            },
            label = { Text(stringResource(R.string.nav_portal)) },
            modifier = Modifier.testTag("nav_tab_portal")
        )

        NavigationBarItem(
            selected = currentTab == PortalTab.DOWNLOADS,
            onClick = { onSelectTab(PortalTab.DOWNLOADS) },
            icon = {
                BadgedBox(
                    badge = {
                        if (activeDownloads > 0) {
                            Badge { Text(activeDownloads.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (currentTab == PortalTab.DOWNLOADS) Icons.Filled.Download else Icons.Outlined.Download,
                        contentDescription = stringResource(R.string.nav_downloads)
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_downloads)) },
            modifier = Modifier.testTag("nav_tab_downloads")
        )

        NavigationBarItem(
            selected = currentTab == PortalTab.SHARE,
            onClick = { onSelectTab(PortalTab.SHARE) },
            icon = {
                Icon(
                    imageVector = if (currentTab == PortalTab.SHARE) Icons.Filled.Share else Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.nav_share)
                )
            },
            label = { Text(stringResource(R.string.nav_share)) },
            modifier = Modifier.testTag("nav_tab_share")
        )
    }
}

@Composable
private fun PortalNavigationRail(
    currentTab: PortalTab,
    activeDownloads: Int,
    onSelectTab: (PortalTab) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Spacer(modifier = Modifier.weight(0.15f))
        NavigationRailItem(
            selected = currentTab == PortalTab.PORTAL,
            onClick = { onSelectTab(PortalTab.PORTAL) },
            icon = {
                Icon(
                    imageVector = if (currentTab == PortalTab.PORTAL) Icons.Filled.Language else Icons.Outlined.Language,
                    contentDescription = stringResource(R.string.nav_portal)
                )
            },
            label = { Text(stringResource(R.string.nav_portal)) },
            modifier = Modifier.testTag("rail_tab_portal")
        )
        NavigationRailItem(
            selected = currentTab == PortalTab.DOWNLOADS,
            onClick = { onSelectTab(PortalTab.DOWNLOADS) },
            icon = {
                BadgedBox(
                    badge = {
                        if (activeDownloads > 0) {
                            Badge { Text(activeDownloads.toString()) }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (currentTab == PortalTab.DOWNLOADS) Icons.Filled.Download else Icons.Outlined.Download,
                        contentDescription = stringResource(R.string.nav_downloads)
                    )
                }
            },
            label = { Text(stringResource(R.string.nav_downloads)) },
            modifier = Modifier.testTag("rail_tab_downloads")
        )
        NavigationRailItem(
            selected = currentTab == PortalTab.SHARE,
            onClick = { onSelectTab(PortalTab.SHARE) },
            icon = {
                Icon(
                    imageVector = if (currentTab == PortalTab.SHARE) Icons.Filled.Share else Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.nav_share)
                )
            },
            label = { Text(stringResource(R.string.nav_share)) },
            modifier = Modifier.testTag("rail_tab_share")
        )
        Spacer(modifier = Modifier.weight(1f))
    }
}
