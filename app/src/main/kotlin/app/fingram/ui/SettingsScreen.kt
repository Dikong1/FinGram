package app.fingram.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fingram.R
import app.fingram.core.Category
import app.fingram.core.Currency
import app.fingram.core.EntryType
import app.fingram.data.AppLanguage
import app.fingram.data.ThemeMode
import app.fingram.data.ThemeSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    categories: List<Category>,
    currency: Currency,
    viewModel: MainViewModel,
    onAutoEntries: () -> Unit,
    onClose: () -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(EntryType.EXPENSE) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }

    val snackbar = remember { SnackbarHostState() }
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()

    notice?.let { id ->
        val text = stringResource(id)
        LaunchedEffect(id) {
            snackbar.showSnackbar(text)
            viewModel.noticeShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().testTag("settings"), contentPadding = padding) {
            item {
                Column(Modifier.padding(16.dp, 8.dp)) {
                    Text(stringResource(R.string.currency), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.currency_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Segmented(
                        Currency.entries.map { it to "${it.symbol} ${it.name}" },
                        currency,
                        viewModel::setCurrency,
                        Modifier.padding(top = 8.dp),
                    )
                }
            }
            item { ThemeSection(theme, viewModel::setTheme) }
            item {
                Column(Modifier.padding(16.dp, 8.dp)) {
                    Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
                    Segmented(
                        listOf(
                            AppLanguage.SYSTEM to stringResource(R.string.theme_system),
                            AppLanguage.ENGLISH to stringResource(R.string.language_english),
                            AppLanguage.RUSSIAN to stringResource(R.string.language_russian),
                        ),
                        language,
                        viewModel::setLanguage,
                        Modifier.padding(top = 8.dp),
                    )
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.auto_entries)) },
                    supportingContent = { Text(stringResource(R.string.auto_entries_hint)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable(onClick = onAutoEntries),
                )
            }
            item { BackupSection(viewModel) }
            item {
                Column(Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp)) {
                    Text(stringResource(R.string.categories), style = MaterialTheme.typography.titleMedium)
                    TypeSwitch(type, { type = it }, Modifier.padding(top = 8.dp))
                }
            }
            items(categories.filter { it.type == type }, key = { it.id }) { category ->
                ListItem(
                    headlineContent = { Text(category.name) },
                    leadingContent = { Text(category.emoji, style = MaterialTheme.typography.titleLarge) },
                    modifier = Modifier.clickable { editingId = category.id },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.new_category)) },
                    leadingContent = { Icon(Icons.Default.Add, null) },
                    modifier = Modifier.clickable { adding = true },
                )
            }
        }
    }

    if (adding) {
        CategoryDialog(
            category = null,
            onSave = { name, emoji ->
                viewModel.addCategory(name, emoji, type)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
    categories.find { it.id == editingId }?.let { category ->
        CategoryDialog(
            category = category,
            onSave = { name, emoji ->
                viewModel.saveCategory(category.copy(name = name, emoji = emoji))
                editingId = null
            },
            onRemove = {
                viewModel.removeCategory(category)
                editingId = null
            },
            onDismiss = { editingId = null },
        )
    }
}

@Composable
private fun ThemeSection(theme: ThemeSettings, onChange: (ThemeSettings) -> Unit) {
    Column(Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp)) {
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
        Segmented(
            listOf(
                ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                ThemeMode.LIGHT to stringResource(R.string.theme_light),
                ThemeMode.DARK to stringResource(R.string.theme_dark),
            ),
            theme.mode,
            { onChange(theme.copy(mode = it)) },
            Modifier.padding(top = 8.dp),
        )
        Row(
            Modifier
                .toggleable(theme.amoled, role = Role.Switch) { onChange(theme.copy(amoled = it)) }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.amoled), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.amoled_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(theme.amoled, onCheckedChange = null)
        }
    }
}
