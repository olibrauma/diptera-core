package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.MonoSmall
import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.linkedText
import com.olibrauma.dipteracore.ui.common.text

/**
 * The list of what is bundled. Shaped after Android's "Third-party licenses", with the full text shown on selection.
 * Above is what was copied in ([Licenses]); below is the list generated from dependencies at build time ([OssLicenses]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onSelected: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val libraries = remember { OssLicenses.load(context) }
    val librariesLabel = stringResource(R.string.licenses_section_libraries)
    SettingsPage(
        title = stringResource(R.string.legal_licenses),
        onBack = onBack,
    ) {
        rowList(Licenses.entries, key = { i, _ -> "own:$i" }) { i, entry, shapes ->
            ChevronRow(shapes = shapes, title = stringResource(entry.name), value = null, onClick = { onSelected("own:$i") })
        }

        // There are nearly 200 libraries, so rows are composed lazily. The key is the position (names repeat).
        rowList(
            libraries,
            key = { i, _ -> "oss:$i" },
            label = librariesLabel,
            labelKey = "libraries",
        ) { i, library, shapes ->
            ChevronRow(shapes = shapes, title = library.name, value = null, onClick = { onSelected("oss:$i") })
        }
    }
}

/**
 * The full text of one license. No frame; the whole screen scrolls.
 *
 * For what was copied in, the attribution ([Licenses.Entry.note]) goes before the full text. An
 * `<annotation link="metadata">` in the attribution becomes a link to the metadata service screen. **This is the only
 * entry to the metadata service screen** (the settings screen has no row). It is not a frequently used screen, so it
 * is kept as a hidden feature for those who find it.
 */
@Composable
fun LicenseDetailScreen(id: String, onMetadataRequested: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val index = id.substringAfter(':').toIntOrNull() ?: 0
    val own = if (id.startsWith("own:")) Licenses.entries.getOrNull(index) else null
    val library = if (id.startsWith("oss:")) OssLicenses.load(context).getOrNull(index) else null
    val title = own?.name?.let { stringResource(it) } ?: library?.name.orEmpty()
    val note = own?.note?.let { res ->
        linkedText(LocalResources.current.getText(res)) { link -> if (link == LINK_METADATA) onMetadataRequested() }
    }
    val text = remember(id) {
        own?.let { context.readRaw(it.licenseRes) }
            ?: library?.text(context)?.let { context.expandLicense(it) }.orEmpty()
    }

    SettingsPage(title = title, onBack = onBack) {
        stage(0) {
            block {
                // Make it selectable with a long press. License text has places to be copied to (your own distribution's notices).
                SelectionContainer {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(NoteGap),
                    ) {
                        note?.let { Text(it, style = MonoSmall, color = MaterialTheme.colorScheme.onSurface) }
                        Text(text, style = MonoSmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/** The gap between the attribution and the full text. Looks the same as the single blank line used before. */
private val NoteGap = 16.dp

/** The `link` value of the link to the metadata service screen inside the attribution. */
private const val LINK_METADATA = "metadata"

/** What was copied in (copied text and icons that do not appear as dependencies). */
private object Licenses {
    data class Entry(
        @param:StringRes val name: Int,
        @RawRes val licenseRes: Int,
        @param:StringRes val note: Int? = null,
    )

    val entries = listOf(
        Entry(
            name = R.string.license_material_symbols,
            licenseRes = R.raw.license_apache_2_0,
            note = R.string.licenses_icons_attribution,
        ),
        Entry(
            name = R.string.license_soracom_api,
            licenseRes = R.raw.license_mit_soracom,
            note = R.string.licenses_api_docs_attribution,
        ),
    )
}

/** In the generated list, Apache 2.0 is only a URL, so it is replaced with the bundled full text. */
private fun Context.expandLicense(text: String): String =
    if (text.trim().let { it.startsWith("http") && "apache.org/licenses/LICENSE-2.0" in it }) {
        readRaw(R.raw.license_apache_2_0)
    } else {
        text
    }

private fun Context.readRaw(@RawRes id: Int): String =
    resources.openRawResource(id).bufferedReader().use { it.readText() }
