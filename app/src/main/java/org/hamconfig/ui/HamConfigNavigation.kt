package org.hamconfig.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.ui.theme.HamConfigTheme

internal enum class AppTab(val labelRes: Int, val iconRes: Int? = null) {
    RADIO(R.string.tab_radio, R.drawable.ic_nav_radio),
    EDITOR(R.string.tab_editor, R.drawable.ic_nav_channels),
    SETTINGS(R.string.tab_settings, R.drawable.ic_nav_settings),
    BACKUPS(R.string.tab_backups, R.drawable.ic_nav_backups),
    DIAGNOSTICS(R.string.tab_diagnostics),
    ABOUT(R.string.tab_about),
}

internal val primaryTabs = AppTab.entries.filter { it.iconRes != null }
internal val secondaryTabs = AppTab.entries.filter { it.iconRes == null }
internal fun useNavigationRail(widthDp: Float): Boolean = widthDp >= 840f

internal object UiSpacing {
    val screen = 16.dp
    val section = 16.dp
    val item = 8.dp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HamConfigScaffold(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    globalStatus: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    var lastPrimary by rememberSaveable { mutableStateOf(AppTab.RADIO) }
    if (selectedTab in primaryTabs) {
        SideEffect { lastPrimary = selectedTab }
    }
    val secondary = selectedTab in secondaryTabs
    BackHandler(enabled = secondary) { onSelectTab(lastPrimary) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = useNavigationRail(maxWidth.value)
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                stringResource(R.string.app_name),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(selectedTab.labelRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = { SecondaryMenu(onSelectTab) },
                )
            },
            bottomBar = {
                if (!wide) {
                    NavigationBar {
                        primaryTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { onSelectTab(tab) },
                                icon = { TabIcon(tab) },
                                label = { TabLabel(tab) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (wide) {
                    NavigationRail(Modifier.fillMaxHeight()) {
                        primaryTabs.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { onSelectTab(tab) },
                                icon = { TabIcon(tab) },
                                label = { TabLabel(tab) },
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    globalStatus()
                    content(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: AppTab) {
    Icon(painterResource(requireNotNull(tab.iconRes)), contentDescription = null)
}

@Composable
private fun TabLabel(tab: AppTab) {
    Text(stringResource(tab.labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SecondaryMenu(onSelectTab: (AppTab) -> Unit) {
    val operator = operatorViewModel()
    operator.form?.let { OperatorDialog(it, operator) }
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                painterResource(R.drawable.ic_nav_more),
                contentDescription = stringResource(R.string.navigation_more),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.operator_title)) },
                onClick = {
                    expanded = false
                    operator.open()
                },
            )
            secondaryTabs.forEach { tab ->
                DropdownMenuItem(
                    text = { Text(stringResource(tab.labelRes)) },
                    onClick = {
                        expanded = false
                        onSelectTab(tab)
                    },
                )
            }
        }
    }
}

@Preview(name = "Phone light", widthDp = 360, heightDp = 780, showBackground = true)
@Preview(name = "Phone dark", widthDp = 360, heightDp = 780, uiMode = 32, showBackground = true)
@Preview(name = "Tablet light", widthDp = 1000, heightDp = 720, showBackground = true)
@Preview(name = "Tablet dark", widthDp = 1000, heightDp = 720, uiMode = 32, showBackground = true)
@Composable
private fun NavigationPreview() {
    HamConfigTheme {
        var tab by remember { mutableStateOf(AppTab.RADIO) }
        HamConfigScaffold(tab, { tab = it }, globalStatus = {}) { modifier ->
            Column(
                modifier.padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.item),
            ) {
                Text(stringResource(tab.labelRes), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.editor_empty_title))
            }
        }
    }
}
