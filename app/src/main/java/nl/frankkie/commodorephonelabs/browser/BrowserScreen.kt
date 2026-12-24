package nl.frankkie.commodorephonelabs.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import nl.frankkie.commodorephonelabs.R

@Composable
fun BrowserScreen(
    controller: BrowserController,
    onToggleImmersive: (Boolean) -> Unit
) {
    val activeTab = controller.activeTab
    val activeBanner = controller.downloadManager.activeBanner
    var isEditingUrl by remember { mutableStateOf(false) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showDownloadsDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var editingFavorite by remember { mutableStateOf<Favorite?>(null) }
    var showAddFavoriteDialog by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(activeBanner?.id) {
        if (activeBanner != null) {
            delay(5_000L)
            if (controller.downloadManager.activeBanner?.id == activeBanner.id) {
                controller.downloadManager.dismissBanner()
            }
        }
    }

    BackHandler(enabled = isEditingUrl || showTabSwitcher || showDownloadsDialog || !activeTab.isHome) {
        when {
            showDownloadsDialog -> showDownloadsDialog = false
            showTabSwitcher -> showTabSwitcher = false
            isEditingUrl -> {
                isEditingUrl = false
                focusManager.clearFocus()
                keyboardController?.hide()
            }
            else -> controller.goBack()
        }
    }

    val containerModifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .let { mod ->
            if (controller.isImmersive) mod else mod
                .statusBarsPadding()
                .navigationBarsPadding()
        }
        .imePadding()

    Box(modifier = containerModifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            val barVisible = controller.isBarVisible || activeTab.isHome || isEditingUrl

            AnimatedVisibility(
                visible = barVisible,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                CompactAddressBar(
                    tab = activeTab,
                    tabCount = controller.tabs.size,
                    isEditingUrl = isEditingUrl,
                    showOverflowMenu = showOverflowMenu,
                    isFavorite = controller.isCurrentPageFavorite(),
                    isImmersive = controller.isImmersive,
                    onStartEditUrl = { isEditingUrl = true },
                    onCancelEditUrl = {
                        isEditingUrl = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onSubmitUrl = { input ->
                        isEditingUrl = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        controller.openUrl(input)
                    },
                    onHomeClick = {
                        isEditingUrl = false
                        controller.goHome()
                    },
                    onTabsClick = {
                        isEditingUrl = false
                        showTabSwitcher = true
                    },
                    onMenuExpandedChange = { showOverflowMenu = it },
                    onBack = { controller.goBack() },
                    onForward = { controller.goForward() },
                    onReloadOrStop = { controller.reloadOrStop() },
                    onToggleFavorite = { controller.toggleCurrentPageFavorite() },
                    onDownloadsClick = { showDownloadsDialog = true },
                    onHideBar = { controller.isBarVisible = false },
                    onToggleImmersive = {
                        val next = !controller.isImmersive
                        controller.isImmersive = next
                        onToggleImmersive(next)
                    }
                )
            }

            if (activeTab.isLoading && !activeTab.isHome) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeTab.isHome) {
                    HomePage(
                        favorites = controller.favorites,
                        onOpenUrl = { url -> controller.openUrl(url) },
                        onAddFavoriteClick = { showAddFavoriteDialog = true },
                        onEditFavoriteClick = { fav -> editingFavorite = fav }
                    )
                } else {
                    WebViewHost(
                        controller = controller,
                        tabId = activeTab.id,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Tiny floating button to bring back the address bar when hidden
                if (!barVisible && !activeTab.isHome) {
                    Surface(
                        onClick = { controller.isBarVisible = true },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = BrowserIcons.ExpandBar,
                                contentDescription = stringResource(R.string.browser_show_address_bar),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (activeBanner != null) {
                    DownloadBannerBar(
                        banner = activeBanner,
                        onOpen = {
                            val id = activeBanner.downloadId
                            controller.downloadManager.dismissBanner()
                            if (id != null) {
                                controller.downloadManager.openDownloadById(id)
                            }
                        },
                        onDismiss = { controller.downloadManager.dismissBanner() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showDownloadsDialog) {
        DownloadsDialog(
            downloads = controller.downloadManager.downloads,
            onOpenDownload = { item ->
                showDownloadsDialog = false
                controller.downloadManager.openDownloadedFile(item)
            },
            onOpenSystemDownloads = {
                showDownloadsDialog = false
                controller.downloadManager.openSystemDownloadsFolder()
            },
            onDismiss = { showDownloadsDialog = false }
        )
    }

    controller.pendingImageDownloadUrl?.let { imageUrl ->
        AlertDialog(
            onDismissRequest = { controller.dismissImageDownloadPrompt() },
            title = {
                Text(
                    text = stringResource(R.string.browser_download_image_title),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = DownloadUtils.resolveFileName(imageUrl),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = { controller.downloadImage(imageUrl) }) {
                    Text(stringResource(R.string.browser_download_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissImageDownloadPrompt() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showTabSwitcher) {
        TabSwitcherDialog(
            tabs = controller.tabs,
            activeIndex = controller.activeTabIndex,
            onSelectTab = { index ->
                controller.selectTab(index)
                showTabSwitcher = false
            },
            onCloseTab = { index ->
                controller.closeTab(index)
            },
            onNewTab = {
                controller.newTab()
                showTabSwitcher = false
            },
            onDismiss = { showTabSwitcher = false }
        )
    }

    if (showAddFavoriteDialog) {
        FavoriteEditorDialog(
            initialFavorite = null,
            onSave = { title, url ->
                controller.addFavorite(title, url)
                showAddFavoriteDialog = false
            },
            onDelete = null,
            onDismiss = { showAddFavoriteDialog = false }
        )
    }

    editingFavorite?.let { fav ->
        FavoriteEditorDialog(
            initialFavorite = fav,
            onSave = { title, url ->
                controller.updateFavorite(fav.id, title, url)
                editingFavorite = null
            },
            onDelete = {
                controller.removeFavorite(fav.id)
                editingFavorite = null
            },
            onDismiss = { editingFavorite = null }
        )
    }
}

@Composable
private fun CompactAddressBar(
    tab: BrowserTabState,
    tabCount: Int,
    isEditingUrl: Boolean,
    showOverflowMenu: Boolean,
    isFavorite: Boolean,
    isImmersive: Boolean,
    onStartEditUrl: () -> Unit,
    onCancelEditUrl: () -> Unit,
    onSubmitUrl: (String) -> Unit,
    onHomeClick: () -> Unit,
    onTabsClick: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownloadsClick: () -> Unit,
    onHideBar: () -> Unit,
    onToggleImmersive: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            if (isEditingUrl) {
                UrlEditRow(
                    initialUrl = if (tab.isHome) "" else tab.url,
                    onSubmit = onSubmitUrl,
                    onCancel = onCancelEditUrl
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    val homeLabel = stringResource(R.string.browser_home_page)
                    CompactIconButton(
                        onClick = onHomeClick,
                        contentDescription = homeLabel
                    ) {
                        Icon(
                            imageVector = BrowserIcons.Home,
                            contentDescription = homeLabel,
                            tint = if (tab.isHome) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Compact clickable URL pill
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .clickable(onClick = onStartEditUrl)
                            .padding(horizontal = 8.dp)
                    ) {
                        val displayText = if (tab.isHome || tab.url.isBlank()) {
                            stringResource(R.string.browser_url_placeholder_compact)
                        } else {
                            UrlUtils.compactDisplayUrl(tab.url)
                        }
                        Text(
                            text = displayText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (tab.isHome || tab.url.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }

                    // Compact tab count badge
                    CompactIconButton(
                        onClick = onTabsClick,
                        contentDescription = stringResource(R.string.browser_tabs)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(18.dp)
                                .border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = RoundedCornerShape(4.dp)
                                )
                        ) {
                            Text(
                                text = if (tabCount > 99) "99" else tabCount.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Overflow menu button
                    Box {
                        val menuLabel = stringResource(R.string.browser_menu)
                        CompactIconButton(
                            onClick = { onMenuExpandedChange(true) },
                            contentDescription = menuLabel
                        ) {
                            Icon(
                                imageVector = BrowserIcons.MoreVert,
                                contentDescription = menuLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { onMenuExpandedChange(false) }
                        ) {
                            if (!tab.isHome) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_nav_back), fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(
                                            BrowserIcons.ArrowBack,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        onMenuExpandedChange(false)
                                        onBack()
                                    }
                                )
                            }
                            if (tab.canGoForward || (tab.isHome && tab.url.isNotBlank())) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_nav_forward), fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(
                                            BrowserIcons.ArrowForward,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        onMenuExpandedChange(false)
                                        onForward()
                                    }
                                )
                            }
                            if (!tab.isHome) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (tab.isLoading) R.string.browser_stop else R.string.browser_reload
                                            ),
                                            fontSize = 13.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (tab.isLoading) BrowserIcons.Close else BrowserIcons.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        onMenuExpandedChange(false)
                                        onReloadOrStop()
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (isFavorite) {
                                                    R.string.browser_remove_favorite
                                                } else {
                                                    R.string.browser_add_to_favorites
                                                }
                                            ),
                                            fontSize = 13.sp
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (isFavorite) BrowserIcons.StarFilled else BrowserIcons.StarOutline,
                                            contentDescription = null,
                                            tint = if (isFavorite) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        onMenuExpandedChange(false)
                                        onToggleFavorite()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_hide_bar), fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(
                                            BrowserIcons.CollapseBar,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        onMenuExpandedChange(false)
                                        onHideBar()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browser_downloads), fontSize = 13.sp) },
                                leadingIcon = {
                                    Icon(
                                        BrowserIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    onMenuExpandedChange(false)
                                    onDownloadsClick()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (isImmersive) {
                                                R.string.browser_show_status_bar
                                            } else {
                                                R.string.browser_fullscreen
                                            }
                                        ),
                                        fontSize = 13.sp
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        BrowserIcons.Fullscreen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    onMenuExpandedChange(false)
                                    onToggleImmersive()
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun UrlEditRow(
    initialUrl: String,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var fieldValue by remember(initialUrl) {
        mutableStateOf(
            TextFieldValue(
                text = initialUrl,
                selection = TextRange(0, initialUrl.length)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp)
        ) {
            BasicTextField(
                value = fieldValue,
                onValueChange = { fieldValue = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(
                    onGo = { onSubmit(fieldValue.text) },
                    onDone = { onSubmit(fieldValue.text) }
                ),
                decorationBox = { innerTextField ->
                    if (fieldValue.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.browser_url_placeholder_edit),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    innerTextField()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        }

        if (fieldValue.text.isNotEmpty()) {
            val clearLabel = stringResource(R.string.action_clear)
            CompactIconButton(
                onClick = { fieldValue = TextFieldValue("") },
                contentDescription = clearLabel
            ) {
                Icon(
                    imageVector = BrowserIcons.Close,
                    contentDescription = clearLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            val cancelLabel = stringResource(R.string.action_cancel)
            CompactIconButton(
                onClick = onCancel,
                contentDescription = cancelLabel
            ) {
                Icon(
                    imageVector = BrowserIcons.Close,
                    contentDescription = cancelLabel,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomePage(
    favorites: List<Favorite>,
    onOpenUrl: (String) -> Unit,
    onAddFavoriteClick: () -> Unit,
    onEditFavoriteClick: (Favorite) -> Unit
) {
    var quickInput by remember { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick URL / search bar directly on the Home page
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                .padding(horizontal = 12.dp)
        ) {
            BasicTextField(
                value = quickInput,
                onValueChange = { quickInput = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (quickInput.isNotBlank()) {
                            keyboardController?.hide()
                            onOpenUrl(quickInput)
                            quickInput = ""
                        }
                    }
                ),
                decorationBox = { innerTextField ->
                    if (quickInput.isEmpty()) {
                        Text(
                            text = stringResource(R.string.browser_url_placeholder_home),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    innerTextField()
                },
                modifier = Modifier.weight(1f)
            )
            if (quickInput.isNotEmpty()) {
                Icon(
                    imageVector = BrowserIcons.ArrowForward,
                    contentDescription = stringResource(R.string.action_open),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable {
                            keyboardController?.hide()
                            onOpenUrl(quickInput)
                            quickInput = ""
                        }
                )
            }
        }

        // Favorites header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.browser_favorites),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                onClick = onAddFavoriteClick,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = BrowserIcons.Add,
                        contentDescription = stringResource(R.string.browser_add_favorite),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = stringResource(R.string.browser_add),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (favorites.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.browser_no_favorites),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(favorites, key = { it.id }) { fav ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = { onOpenUrl(fav.url) },
                                onLongClick = { onEditFavoriteClick(fav) }
                            )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Text(
                                    text = fav.title.firstOrNull()?.uppercase() ?: "?",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = fav.title,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = UrlUtils.shortLabelFromUrl(fav.url),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Text(
                text = stringResource(R.string.browser_favorites_tip),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alpha(0.75f)
            )
        }
    }
}

@Composable
private fun WebViewHost(
    controller: BrowserController,
    tabId: String,
    modifier: Modifier = Modifier
) {
    val webView = remember(tabId) { controller.getOrCreateWebView(tabId) }

    AndroidView(
        factory = { context ->
            FrameLayout(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        update = { container ->
            val currentChild = if (container.childCount > 0) container.getChildAt(0) else null
            if (currentChild !== webView) {
                container.removeAllViews()
                (webView.parent as? ViewGroup)?.removeView(webView)
                container.addView(
                    webView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        },
        modifier = modifier
    )
}

@Composable
private fun TabSwitcherDialog(
    tabs: List<BrowserTabState>,
    activeIndex: Int,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .heightIn(max = 360.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.browser_tabs_count, tabs.size),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = onNewTab,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = BrowserIcons.Add,
                                    contentDescription = stringResource(R.string.browser_new_tab),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = stringResource(R.string.browser_new),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        val closeLabel = stringResource(R.string.action_close)
                        CompactIconButton(
                            onClick = onDismiss,
                            contentDescription = closeLabel
                        ) {
                            Icon(
                                imageVector = BrowserIcons.Close,
                                contentDescription = closeLabel,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                HorizontalDivider(thickness = 0.5.dp)
                Spacer(Modifier.height(6.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(tabs, key = { _, tab -> tab.id }) { index, tab ->
                        val isActive = index == activeIndex
                        Surface(
                            onClick = { onSelectTab(index) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (tab.isHome) {
                                            stringResource(R.string.browser_home_page)
                                        } else {
                                            tab.title.ifBlank {
                                                UrlUtils.shortLabelFromUrl(tab.url)
                                            }
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!tab.isHome && tab.url.isNotBlank()) {
                                        Text(
                                            text = UrlUtils.compactDisplayUrl(tab.url),
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                val closeTabLabel = stringResource(R.string.browser_close_tab)
                                CompactIconButton(
                                    onClick = { onCloseTab(index) },
                                    contentDescription = closeTabLabel
                                ) {
                                    Icon(
                                        imageVector = BrowserIcons.Close,
                                        contentDescription = closeTabLabel,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteEditorDialog(
    initialFavorite: Favorite?,
    onSave: (title: String, url: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var title by remember(initialFavorite) { mutableStateOf(initialFavorite?.title.orEmpty()) }
    var url by remember(initialFavorite) { mutableStateOf(initialFavorite?.url.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (initialFavorite == null) {
                        R.string.browser_add_favorite
                    } else {
                        R.string.browser_edit_favorite
                    }
                ),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.browser_favorite_name_label), fontSize = 12.sp) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.browser_favorite_url_label), fontSize = 12.sp) },
                    placeholder = { Text(stringResource(R.string.browser_favorite_url_placeholder), fontSize = 12.sp) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (url.isNotBlank()) {
                        onSave(title, url)
                    }
                },
                enabled = url.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
private fun DownloadBannerBar(
    banner: DownloadBanner,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (banner.isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.inverseSurface
    }
    val contentColor = if (banner.isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.inverseOnSurface
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Icon(
                imageVector = BrowserIcons.Download,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = banner.message,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            if (banner.canOpen && banner.downloadId != null) {
                Text(
                    text = stringResource(R.string.action_open),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (banner.isError) contentColor else MaterialTheme.colorScheme.inversePrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpen)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            val closeLabel = stringResource(R.string.action_close)
            CompactIconButton(
                onClick = onDismiss,
                contentDescription = closeLabel
            ) {
                Icon(
                    imageVector = BrowserIcons.Close,
                    contentDescription = closeLabel,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadsDialog(
    downloads: List<BrowserDownloadItem>,
    onOpenDownload: (BrowserDownloadItem) -> Unit,
    onOpenSystemDownloads: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .heightIn(max = 360.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.browser_downloads_count, downloads.size),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = onOpenSystemDownloads,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.browser_folder),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        val closeLabel = stringResource(R.string.action_close)
                        CompactIconButton(
                            onClick = onDismiss,
                            contentDescription = closeLabel
                        ) {
                            Icon(
                                imageVector = BrowserIcons.Close,
                                contentDescription = closeLabel,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                HorizontalDivider(thickness = 0.5.dp)
                Spacer(Modifier.height(6.dp))

                if (downloads.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.browser_no_downloads),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onOpenSystemDownloads) {
                            Text(stringResource(R.string.browser_open_downloads_folder), fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(downloads, key = { it.id }) { item ->
                            val sizeLabel = DownloadUtils.formatFileSize(item.totalBytes)
                            val statusText = when (item.status) {
                                DownloadStatus.IN_PROGRESS ->
                                    stringResource(R.string.browser_download_in_progress)

                                DownloadStatus.COMPLETED -> if (sizeLabel.isNotEmpty()) {
                                    stringResource(
                                        R.string.browser_download_completed_with_size,
                                        sizeLabel
                                    )
                                } else {
                                    stringResource(R.string.browser_download_completed)
                                }

                                DownloadStatus.FAILED -> item.errorMessage
                                    ?: stringResource(R.string.browser_download_failed_short)
                            }

                            Surface(
                                onClick = {
                                    if (item.status == DownloadStatus.COMPLETED) {
                                        onOpenDownload(item)
                                    }
                                },
                                enabled = item.status == DownloadStatus.COMPLETED,
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    if (item.status == DownloadStatus.IN_PROGRESS) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = BrowserIcons.Download,
                                            contentDescription = null,
                                            tint = if (item.status == DownloadStatus.FAILED) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.fileName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = statusText,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (item.status == DownloadStatus.FAILED) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    content: @Composable () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = contentDescription, onClick = onClick)
    ) {
        content()
    }
}
