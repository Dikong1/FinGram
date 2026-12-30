package app.fingram.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.fingram.R
import app.fingram.auto.AutoSettings
import app.fingram.auto.KnownApp
import app.fingram.auto.PaymentListener
import app.fingram.core.Category
import app.fingram.core.EntryType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEntriesScreen(
    settings: AutoSettings,
    categories: List<Category>,
    onChange: (AutoSettings) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(PaymentListener.hasAccess(context)) }
    LifecycleResumeEffect(Unit) {
        hasAccess = PaymentListener.hasAccess(context)
        onPauseOrDispose {}
    }
    var addingApp by rememberSaveable { mutableStateOf(false) }
    var pickingDefault by rememberSaveable { mutableStateOf<EntryType?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.auto_entries)) },
                navigationIcon = {
                    IconButton(onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Toggle(stringResource(R.string.auto_enable), stringResource(R.string.auto_enable_hint), settings.enabled) {
                onChange(settings.copy(enabled = it))
            }
            if (settings.enabled) {
                if (hasAccess) {
                    Text(
                        stringResource(R.string.access_on),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(16.dp, 4.dp),
                    )
                } else {
                    AccessCard(context)
                }
                Heading(R.string.apps_to_read)
                val known = KnownApp.entries.map { it.packageName }
                (known + (settings.packages - known.toSet()).sorted()).forEach { packageName ->
                    val installed = remember(packageName) { isInstalled(context, packageName) }
                    Toggle(
                        appLabel(context, packageName),
                        if (installed) null else stringResource(R.string.not_installed),
                        packageName in settings.packages,
                    ) { on ->
                        onChange(
                            settings.copy(
                                packages = if (on) settings.packages + packageName else settings.packages - packageName,
                            ),
                        )
                    }
                }
                ListItem(
                    headlineContent = { Text(stringResource(R.string.add_app)) },
                    supportingContent = { Text(stringResource(R.string.add_app_hint)) },
                    leadingContent = { Icon(Icons.Default.Add, null) },
                    modifier = Modifier.clickable { addingApp = true },
                )
                Heading(R.string.default_categories)
                Text(
                    stringResource(R.string.default_categories_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                EntryType.entries.forEach { type ->
                    val category = categories.find { it.id == settings.defaults[type] }
                    ListItem(
                        headlineContent = {
                            Text(stringResource(if (type == EntryType.EXPENSE) R.string.expense else R.string.income))
                        },
                        trailingContent = {
                            Text(
                                category?.let { "${it.emoji} ${it.name}" } ?: stringResource(R.string.pick_category),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        modifier = Modifier.clickable { pickingDefault = type },
                    )
                }
            }
        }
    }

    pickingDefault?.let { type ->
        CategoryPicker(
            categories.filter { it.type == type },
            settings.defaults[type],
            onPick = {
                onChange(
                    if (type == EntryType.EXPENSE) settings.copy(defaultExpense = it) else settings.copy(defaultIncome = it),
                )
                pickingDefault = null
            },
            onDismiss = { pickingDefault = null },
        )
    }
    if (addingApp) {
        AppDialog(
            settings.packages,
            onPick = {
                onChange(settings.copy(packages = settings.packages + it))
                addingApp = false
            },
            onDismiss = { addingApp = false },
        )
    }
}

/** How to switch on notification access, which Android guards more for apps not from a store. */
@Composable
private fun AccessCard(context: Context) {
    Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.access_needed), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.access_step))
            Button({ openAccessSettings(context) }) { Text(stringResource(R.string.open_access)) }
            if (Build.VERSION.SDK_INT >= 33) {
                Text(stringResource(R.string.restricted_step))
                OutlinedButton({
                    open(
                        context,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text(stringResource(R.string.open_app_info)) }
            }
        }
    }
}

@Composable
private fun Heading(title: Int) = Text(
    stringResource(title),
    style = MaterialTheme.typography.titleMedium,
    modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp),
)

@Composable
private fun Toggle(title: String, hint: String?, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(16.dp, 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Switch(on, onCheckedChange = null)
}

@Composable
private fun AppDialog(chosen: Set<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) { launchableApps(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_app)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(apps.filter { it.first !in chosen }, key = { it.first }) { (packageName, label) ->
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(packageName) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun appLabel(context: Context, packageName: String): String = try {
    context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
} catch (e: PackageManager.NameNotFoundException) {
    KnownApp.entries.find { it.packageName == packageName }?.label ?: packageName
}

private fun isInstalled(context: Context, packageName: String): Boolean = try {
    context.packageManager.getApplicationInfo(packageName, 0)
    true
} catch (e: PackageManager.NameNotFoundException) {
    false
}

private fun launchableApps(context: Context): List<Pair<String, String>> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return context.packageManager.queryIntentActivities(intent, 0)
        .map { it.activityInfo.packageName }
        .distinct()
        .filter { it != context.packageName }
        .map { it to appLabel(context, it) }
        .sortedBy { it.second.lowercase() }
}

private fun openAccessSettings(context: Context) {
    val opened = Build.VERSION.SDK_INT >= 30 && open(
        context,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            PaymentListener.component(context).flattenToString(),
        ),
    )
    if (!opened) open(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}

/** Some phones leave out some of the settings screens. */
private fun open(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}
