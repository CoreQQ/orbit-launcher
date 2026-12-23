package dev.orbit.launcher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import dev.orbit.launcher.MainViewModel
import dev.orbit.launcher.Screen
import dev.orbit.launcher.data.AppInfo
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SIDE = 48.dp

@Composable
fun HomeScreen(vm: MainViewModel) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val favs by vm.favorites.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val columns by vm.columns.collectAsStateWithLifecycle()
    val moving by vm.moving.collectAsStateWithLifecycle()
    val effects by vm.effects.collectAsStateWithLifecycle()
    val homeTick by vm.homeTick.collectAsStateWithLifecycle()

    val visible = remember(apps, hidden) { apps.filter { it.pkg !in hidden } }
    val favApps = remember(visible, favs) {
        val byPkg = visible.associateBy { it.pkg }
        favs.mapNotNull { byPkg[it] }
    }
    val rows = remember(visible, columns) { visible.chunked(columns) }

    var menuFor by remember { mutableStateOf<AppInfo?>(null) }
    // Читает только Hero, поэтому смена фокуса не перерисовывает весь экран
    val focusedApp = remember { mutableStateOf<AppInfo?>(null) }
    val firstFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val favRowState = rememberLazyListState()

    val onFocused: (AppInfo) -> Unit = remember(vm) {
        { app ->
            focusedApp.value = app
            vm.onAppFocused(app)
        }
    }

    // Начальный фокус — на первое избранное или первое приложение
    LaunchedEffect(visible.isNotEmpty()) {
        if (visible.isNotEmpty()) {
            withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
        }
    }

    // Home на главном экране — в начало
    val startTick = remember { homeTick }
    LaunchedEffect(homeTick) {
        if (homeTick == startTick) return@LaunchedEffect
        menuFor = null
        listState.scrollToItem(0)
        favRowState.scrollToItem(0)
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }

    // В режиме перестановки держим двигаемую карточку в зоне видимости
    LaunchedEffect(favApps, moving) {
        val pkg = moving ?: return@LaunchedEffect
        val idx = favApps.indexOfFirst { it.pkg == pkg }
        if (idx < 0) return@LaunchedEffect
        val shown = favRowState.layoutInfo.visibleItemsInfo.map { it.index }
        if (shown.isEmpty() || idx <= shown.first() || idx >= shown.last()) {
            favRowState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    BackHandler(enabled = moving != null) { vm.stopMoving() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                vm = vm,
                onAirPlay = vm::openAirPlay,
                onInstall = { vm.go(Screen.Install) },
                onSettings = { vm.go(Screen.Settings) },
            )
            Hero(focusedApp, moving = moving != null)

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 56.dp),
            ) {
                item(key = "favorites") {
                    Box(Modifier.fadeAbove(listState, 0)) {
                        if (favApps.isEmpty()) {
                            Text(
                                text = "Здесь будет избранное. Удерживайте OK на приложении и выберите «В избранное».",
                                color = OrbitColors.TextDim,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = SIDE, vertical = 20.dp),
                            )
                        } else {
                            LazyRow(
                                state = favRowState,
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                contentPadding = PaddingValues(horizontal = SIDE, vertical = 16.dp),
                            ) {
                                itemsIndexed(favApps, key = { _, a -> a.pkg }) { i, app ->
                                    val isMoving = moving == app.pkg
                                    AppCard(
                                        app = app,
                                        icons = vm.icons,
                                        effects = effects,
                                        modifier = Modifier
                                            .width(200.dp)
                                            .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier),
                                        highlighted = isMoving,
                                        onPreviewKey = if (!isMoving) null else { ev -> moveKey(ev, vm, app.pkg) },
                                        onFocused = { onFocused(app) },
                                        onLongClick = { if (moving == null) menuFor = app },
                                        onClick = { if (moving != null) vm.stopMoving() else vm.launch(app) },
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "apps_title") {
                    SectionTitle(
                        text = "Все приложения",
                        modifier = Modifier
                            .fadeAbove(listState, 1)
                            .padding(start = SIDE, top = 6.dp, bottom = 4.dp),
                    )
                }

                itemsIndexed(rows, key = { i, _ -> i }, contentType = { _, _ -> "row" }) { ri, row ->
                    Row(
                        modifier = Modifier
                            .fadeAbove(listState, ri + 2)
                            .fillMaxWidth()
                            .padding(horizontal = SIDE, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        row.forEachIndexed { ci, app ->
                            key(app.pkg) {
                                AppCard(
                                    app = app,
                                    icons = vm.icons,
                                    effects = effects,
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (favApps.isEmpty() && ri == 0 && ci == 0) {
                                                Modifier.focusRequester(firstFocus)
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    onFocused = { onFocused(app) },
                                    onLongClick = { if (moving == null) menuFor = app },
                                    onClick = { if (moving == null) vm.launch(app) },
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        InstallStatus(vm, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp))
    }

    menuFor?.let { app ->
        AppMenuDialog(
            app = app,
            isFavorite = app.pkg in favs,
            onDismiss = { menuFor = null },
            onOpen = { menuFor = null; vm.launch(app) },
            onToggleFavorite = { menuFor = null; vm.toggleFavorite(app.pkg) },
            onMove = { menuFor = null; vm.startMoving(app.pkg) },
            onHide = { menuFor = null; vm.setHidden(app.pkg, true) },
            onDetails = { menuFor = null; vm.openDetails(app) },
            onUninstall = { menuFor = null; vm.uninstall(app) },
        )
    }
}

private fun moveKey(ev: KeyEvent, vm: MainViewModel, pkg: String): Boolean {
    if (ev.type != KeyEventType.KeyDown) return false
    return when (ev.key) {
        Key.DirectionLeft -> { vm.moveFavorite(pkg, -1); true }
        Key.DirectionRight -> { vm.moveFavorite(pkg, +1); true }
        Key.DirectionUp, Key.DirectionDown -> true
        else -> false
    }
}

/** Ряд, уходящий вверх под имя приложения, плавно гаснет, а не режется по линейке */
private fun Modifier.fadeAbove(state: LazyListState, index: Int): Modifier = graphicsLayer {
    val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    alpha = if (item == null || item.offset >= 0) {
        1f
    } else {
        (1f + item.offset / (item.size * 0.3f)).coerceIn(0f, 1f)
    }
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Отдельно от экрана: проценты загрузки не перерисовывают сетку */
@Composable
fun InstallStatus(vm: MainViewModel, modifier: Modifier) {
    val install by vm.install.collectAsStateWithLifecycle()
    InstallStatusBar(state = install, onDismiss = vm::dismissInstall, modifier = modifier)
}

@Composable
private fun Hero(app: State<AppInfo?>, moving: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(92.dp)
            .padding(start = SIDE, end = 320.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            text = app.value?.label ?: "Orbit",
            fontSize = 38.sp,
            fontWeight = FontWeight.Light,
            color = OrbitColors.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (moving) "◀ ▶ двигают карточку, OK — готово" else "OK — открыть, удерживать — меню",
            fontSize = 14.sp,
            color = OrbitColors.TextDim,
        )
    }
}

@Composable
private fun TopBar(vm: MainViewModel, onAirPlay: () -> Unit, onInstall: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val update by vm.update.collectAsStateWithLifecycle()
    // Экран может быть открыт часами: проверяем и без возврата на него
    LaunchedEffect(Unit) {
        while (true) {
            delay(15 * 60_000L)
            vm.checkUpdate()
        }
    }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000L - value % 60_000L + 50)
        }
    }
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val timeFmt = remember(is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()) }
    val dateFmt = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SIDE, end = SIDE, top = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = timeFmt.format(Date(now)),
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium,
            color = OrbitColors.Text,
        )
        HSpacer(14)
        Text(
            text = dateFmt.format(Date(now)),
            fontSize = 15.sp,
            color = OrbitColors.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        HSpacer(12)
        if (update != null) {
            OrbitButton(text = "Обновить", icon = Icons.Filled.Refresh, selected = true, onClick = vm::installUpdate)
            HSpacer(12)
        }
        OrbitButton(text = "AirPlay", icon = Icons.Filled.Share, onClick = onAirPlay)
        HSpacer(12)
        OrbitButton(text = "Установить", icon = Icons.Filled.Add, onClick = onInstall)
        HSpacer(12)
        OrbitButton(text = "Настройки", icon = Icons.Filled.Settings, onClick = onSettings)
    }
}
