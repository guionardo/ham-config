package org.hamconfig.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import org.hamconfig.R
import org.hamconfig.ui.theme.HamConfigTheme

private const val repositoryUrl = "https://github.com/guionardo/ham-config"

@Composable
internal fun AboutTabContent(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val version = remember(context) { installedVersion(context) }
    AboutContent(
        scrollState = scrollState,
        version = version ?: stringResource(R.string.about_version_unknown),
        modifier = modifier,
        onOpenLink = { url ->
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        },
    )
}

@Suppress("DEPRECATION")
private fun installedVersion(context: Context): String? = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
} catch (_: PackageManager.NameNotFoundException) {
    null
}

@Composable
private fun AboutContent(
    scrollState: ScrollState,
    version: String,
    modifier: Modifier = Modifier,
    onOpenLink: (String) -> Boolean,
) {
    var linkError by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(UiSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(UiSpacing.section),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.item),
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.about_version, version), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.about_app_description))
                Text(stringResource(R.string.about_supported_models), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.about_model_list))
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.item),
            ) {
                Text(stringResource(R.string.section_author), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.author_name), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.about_operator, stringResource(R.string.author_callsign)))
                Text(stringResource(R.string.author_location))
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(UiSpacing.item),
            ) {
                Text(stringResource(R.string.about_license), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.about_external_links))
                OutlinedButton(onClick = { linkError = !onOpenLink(repositoryUrl) }) {
                    Text(stringResource(R.string.about_repository))
                }
                OutlinedButton(onClick = { linkError = !onOpenLink("$repositoryUrl/issues") }) {
                    Text(stringResource(R.string.about_issues))
                }
                OutlinedButton(onClick = { linkError = !onOpenLink("$repositoryUrl/blob/main/LICENSE") }) {
                    Text(stringResource(R.string.about_view_license))
                }
                if (linkError) {
                    Text(
                        stringResource(R.string.about_link_error),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Preview(name = "About phone", widthDp = 360, heightDp = 800, showBackground = true)
@Preview(name = "About tablet dark", widthDp = 1000, heightDp = 720, uiMode = 32, showBackground = true)
@Composable
private fun AboutPreview() {
    HamConfigTheme {
        AboutContent(rememberScrollState(), "0.0.0-preview", onOpenLink = { true })
    }
}
