package dev.drs.connect

import android.Manifest
import androidx.compose.ui.res.stringResource
import dev.drs.connect.R
import androidx.annotation.StringRes
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import dev.drs.connect.service.DrsconnectService
import dev.drs.connect.store.Prefs
import dev.drs.connect.store.TokenStore
import dev.drs.connect.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DrsconnectTheme { Root() } }
    }
}

private enum class Tab(@StringRes val label: Int) { NODES(R.string.tab_nodes), TOUCHPAD(R.string.tab_touchpad), SYSTEM(R.string.tab_system) }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Root() {
    val ctx = LocalContext.current
    var paired by remember { mutableStateOf(TokenStore(ctx).load() != null) }
    var tab by remember { mutableStateOf(Tab.NODES) }
    var refresh by remember { mutableIntStateOf(0) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Permiso de avisos just-in-time: se pide justo tras emparejar con éxito.
    val onPaired = {
        paired = true
        if (Build.VERSION.SDK_INT >= 33 && !postNotificationsGranted(ctx)) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                refresh++
                if (paired && Prefs(ctx).enabled) DrsconnectService.start(ctx)
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography

    // Con el teclado abierto la barra flotante se oculta: el panel de teclas queda justo encima del teclado.
    val imeUp = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(colors.bg).systemBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize().padding(top = 16.dp, bottom = if (imeUp) 8.dp else 84.dp)) {
            when (tab) {
                Tab.NODES -> NodesScreen(paired, { paired = it }, onPaired)
                Tab.TOUCHPAD -> TouchpadScreen()
                Tab.SYSTEM -> SystemScreen(refresh)
            }
        }
        // barra flotante con 3 destinos; vidrio + hairline, selección por inversión (70 ms)
        if (!imeUp) Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .clip(DrsconnectShapes.Pill)
                .background(colors.panelGlass)
                .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Pill)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Tab.entries.forEach { t ->
                val sel = t == tab
                val itemBg by animateColorAsState(
                    targetValue = if (sel) colors.fg else Color.Transparent,
                    animationSpec = DrsconnectMotion.stateSpec(),
                    label = "navItemBg",
                )
                val itemFg by animateColorAsState(
                    targetValue = if (sel) colors.onFg else colors.fg,
                    animationSpec = DrsconnectMotion.stateSpec(),
                    label = "navItemFg",
                )
                CompositionLocalProvider(LocalContentColor provides itemFg) {
                    Box(
                        Modifier
                            .clip(DrsconnectShapes.Pill)
                            .background(itemBg)
                            .clickable(role = Role.Tab) { tab = t }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(t.label), color = itemFg, style = type.label)
                    }
                }
            }
        }
    }
}
