package com.nautymac.lumelight.home

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nautymac.picostereo.PicoStereo
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.windows.LocalSnackbarHostState
import com.pico.spatial.ui.design.windows.TabBar
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Registers the app's windows with PICO OS: this one, and the stereo screen's. */
object PicoHomeWindow {
    @JvmStatic
    fun install(app: android.app.Application) = install(app, null)

    /** The same, with the activity whose window the stereo picture is to be shown in (PicoHost). */
    @JvmStatic
    fun install(app: android.app.Application, host: Class<out androidx.activity.ComponentActivity>?) =
        PicoStereo.install(app, host, ::homeWindow)
}

private fun homeWindow(scope: SpatialAppScope) =
    with(scope) {
        // Size and looks are in the manifest, with the activity.
        DefaultWindowContainer { HomeWindow() }
    }

private tailrec fun Context.homeActivity(): HomeActivity? =
    when (this) {
        is HomeActivity -> this
        is ContextWrapper -> baseContext.homeActivity()
        else -> null
    }

/** What PICO's guide leaves around a page's body under its title bar. */
private val BODY = PaddingValues(start = 32.dp, end = 32.dp, bottom = 32.dp)
private val CARD = RoundedCornerShape(24.dp)

@Composable
private fun HomeWindow() {
    val context = LocalContext.current
    val home = remember(context) { context.homeActivity() }?.home ?: return
    PicoTheme {
        Messages(home)
        Tabs(home)
        Box(Modifier.fillMaxSize()) {
            when {
                home.tab == HomeTab.SETTINGS -> SettingsPage(home)
                home.place != null -> AppsPage(home)
                else -> PcsPage(home)
            }
        }
        home.dialog?.let { HomeDialogWindow(it) { if (home.dialog === it) home.dialog = null } }
    }
}

@Composable
private fun Messages(home: HomeUi) {
    val host = LocalSnackbarHostState.current
    LaunchedEffect(home.messageCount) {
        val text = home.message ?: return@LaunchedEffect
        home.message = null
        host.show(message = text)
    }
}

@Composable
private fun Tabs(home: HomeUi) {
    TabBar(focusable = false) {
        for ((tab, label, icon) in
            listOf(
                Triple(HomeTab.PCS, R.string.home_tab_pcs, R.drawable.home_pc),
                Triple(HomeTab.SETTINGS, R.string.home_tab_settings, R.drawable.home_settings),
            )) {
            item(
                selected = home.tab == tab,
                onClick = { home.tab = tab },
                modifier = Modifier.widthIn(min = 84.dp),
                mainContent = {
                    Icon(painterResource(icon), stringResource(label), modifier = Modifier.size(24.dp))
                },
                supportContent = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun PageTitle(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit) {
    TitleBar(
        modifier = Modifier.fillMaxWidth(),
        titleAlignment = TitleAlignment.Center,
        title = {
            Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        },
        leadingActions =
            if (onBack == null) null
            else ({ SmallIcon(R.drawable.home_back, stringResource(R.string.home_back), onBack) }),
        trailingActions = { actions() },
    )
}

@Composable
private fun SmallIcon(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, size = IconButtonDefaults.Small) {
        Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(20.dp))
    }
}

/** A sentence in the middle of a page that has nothing on it yet. */
@Composable
private fun Nothing(text: String) {
    Box(Modifier.fillMaxSize().padding(BODY), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = PicoTheme.typography.bodyLargeMultiline,
            color = PicoTheme.colorScheme.labelSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PcsPage(home: HomeUi) {
    Column(Modifier.fillMaxSize()) {
        PageTitle(stringResource(R.string.home_tab_pcs), null) {
            Button(
                onClick = { home.host?.onAddPc() },
                size = ButtonDefaults.Regular,
                leadingIcon = { Icon(painterResource(R.drawable.home_add), null, modifier = Modifier.size(20.dp)) },
            ) {
                Text(stringResource(R.string.home_add_pc))
            }
        }
        if (home.pcs.isEmpty()) {
            Nothing(stringResource(R.string.home_searching))
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(340.dp),
            contentPadding = BODY,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(home.pcs, key = { it.id }) { PcCard(home, it) }
        }
    }
}

@Composable
private fun PcCard(home: HomeUi, pc: HomePc) {
    Column(
        Modifier.fillMaxWidth()
            .clip(CARD)
            .background(PicoTheme.colorScheme.fillTertiary)
            .spatialHoverEffect()
            .clickable { home.host?.onPc(pc.id) }
            .padding(start = 28.dp, top = 20.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.home_pc),
                contentDescription = null,
                tint = PicoTheme.colorScheme.labelPrimary,
                modifier = Modifier.size(48.dp).alpha(if (pc.ready) 1f else .4f),
            )
            Box(Modifier.weight(1f))
            SmallIcon(R.drawable.home_more, stringResource(R.string.home_more)) { home.host?.onPcMore(pc.id) }
        }
        Column {
            Text(
                pc.name,
                style = PicoTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                pc.status,
                style = PicoTheme.typography.bodyMedium,
                color = PicoTheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AppsPage(home: HomeUi) {
    Column(Modifier.fillMaxSize()) {
        PageTitle(home.place.orEmpty(), { home.host?.onBack() }) {
            SmallIcon(R.drawable.home_settings, stringResource(R.string.home_pc_settings)) {
                home.host?.onPcSettings()
            }
        }
        val apps = home.apps
        if (apps == null) {
            Nothing(stringResource(R.string.home_loading))
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(220.dp),
            contentPadding = BODY,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(apps, key = { it.id }) { AppCard(home, it) }
        }
    }
}

@Composable
private fun AppCard(home: HomeUi, app: HomeApp) {
    Column(
        Modifier.fillMaxWidth()
            .clip(CARD)
            .background(PicoTheme.colorScheme.fillTertiary)
            .spatialHoverEffect()
            .clickable { home.host?.onApp(app.id) }
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
            Cover(home, app)
            if (app.running) {
                Text(
                    stringResource(R.string.home_running),
                    style = PicoTheme.typography.labelMedium,
                    color = Color.White,
                    modifier =
                        Modifier.align(Alignment.BottomStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = .6f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                app.name,
                style = PicoTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            SmallIcon(R.drawable.home_more, stringResource(R.string.home_more)) { home.host?.onAppMore(app.id) }
        }
    }
}

@Composable
private fun Cover(home: HomeUi, app: HomeApp) {
    val key = home.place + "/" + app.id
    val picture by
        produceState<Bitmap?>(home.pictures.get(key), key) {
            value = home.pictures.get(key)
            if (value != null) return@produceState
            val host = home.host ?: return@produceState
            value = withContext(Dispatchers.IO) { host.picture(app.source) }?.also { home.pictures.put(key, it) }
        }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .28f)), contentAlignment = Alignment.Center) {
        val shown = picture
        if (shown != null) {
            Image(
                remember(shown) { shown.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painterResource(R.drawable.home_play),
                contentDescription = null,
                tint = PicoTheme.colorScheme.labelTertiary,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@Composable
private fun SettingsPage(home: HomeUi) {
    Column(Modifier.fillMaxSize()) {
        val title = home.settingsTitle
        PageTitle(
            title ?: stringResource(R.string.home_tab_settings),
            if (title == null) null else ({ home.host?.onSettingsBack() }),
        ) {}
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = BODY,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(home.settings) { setting ->
                when (setting.kind) {
                    HomeSetting.Kind.HEADER ->
                        Text(
                            setting.label,
                            style = PicoTheme.typography.titleSmall,
                            color = PicoTheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                        )
                    HomeSetting.Kind.NOTE ->
                        Text(
                            setting.label,
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                    else ->
                        ListItem(
                            modifier =
                                Modifier.fillMaxWidth().clickable { home.host?.onSetting(setting.key) },
                            headlineContent = { Text(setting.label) },
                            supportingContent =
                                if (setting.value.isEmpty()) null
                                else
                                    ({
                                        Text(
                                            setting.value,
                                            maxLines = if (setting.kind == HomeSetting.Kind.ROW) 1 else 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }),
                            trailingContent = {
                                when (setting.kind) {
                                    // The whole line is the target; the switch only shows the state.
                                    HomeSetting.Kind.TOGGLE ->
                                        Switch(
                                            checked = setting.on,
                                            onCheckedChange = { home.host?.onSetting(setting.key) },
                                        )
                                    HomeSetting.Kind.OPTION ->
                                        if (setting.on) {
                                            Icon(
                                                painterResource(
                                                    com.nautymac.picostereo.R.drawable.picostereo_check
                                                ),
                                                contentDescription = null,
                                                tint = PicoTheme.colorScheme.labelPrimary,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    else ->
                                        Icon(
                                            painterResource(R.drawable.home_right),
                                            contentDescription = null,
                                            tint = PicoTheme.colorScheme.labelTertiary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                }
                            },
                        )
                }
            }
        }
    }
}
