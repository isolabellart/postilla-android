package com.darkwisp.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.darkwisp.app.R
import com.darkwisp.app.repo.DeepLApiClient
import com.darkwisp.app.repo.DeepLKeyStore
import com.darkwisp.app.repo.InterfacePreferences
import com.darkwisp.app.repo.LocaleRepository
import com.darkwisp.app.repo.MozillaModelInfo
import com.darkwisp.app.repo.TranslationRepository
import com.darkwisp.app.repo.InterfacePreferences.TranslationEngine
import kotlinx.coroutines.launch

private const val DEEPL_API_SIGNUP_URL =
    "https://www.deepl.com/en/signup?cta=checkout&is_api=true&productId=api-developer"

@Composable
fun TranslationSettingsSection(
    interfacePrefs: InterfacePreferences,
    translationRepository: TranslationRepository
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val deepLKeyStore = remember(context) {
        runCatching { DeepLKeyStore(context.applicationContext) }.getOrNull()
    }
    val deepLClient = remember { DeepLApiClient() }

    var targetLanguage by remember { mutableStateOf(interfacePrefs.getTranslationTargetLanguage()) }
    var sourceLanguage by remember { mutableStateOf(interfacePrefs.getTranslationSourceLanguage()) }
    var targetMenuExpanded by remember { mutableStateOf(false) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    var translationEngine by remember { mutableStateOf(interfacePrefs.getTranslationEngine()) }
    var serviceMenuExpanded by remember { mutableStateOf(false) }
    var deepLKey by remember(deepLKeyStore) { mutableStateOf(deepLKeyStore?.getApiKey().orEmpty()) }
    var showDeepLKey by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var modelInfo by remember { mutableStateOf<MozillaModelInfo?>(null) }
    var modelError by remember { mutableStateOf<String?>(null) }

    fun selectEngine(engine: TranslationEngine) {
        translationEngine = engine
        interfacePrefs.setTranslationEngine(engine)
        serviceMenuExpanded = false
        feedback = null
    }

    LaunchedEffect(translationEngine, sourceLanguage, targetLanguage) {
        if (translationEngine == TranslationEngine.MOZILLA) {
            modelInfo = null
            modelError = null
            runCatching { translationRepository.getMozillaModelInfo() }
                .onSuccess { modelInfo = it }
                .onFailure { modelError = it.message ?: context.getString(R.string.translation_mozilla_model_error) }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.translation_settings_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.translation_settings_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(stringResource(R.string.translation_service), style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(
                    onClick = { serviceMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (translationEngine == TranslationEngine.DEEPL) "DeepL" else stringResource(R.string.translation_engine_mozilla),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = serviceMenuExpanded,
                    onDismissRequest = { serviceMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.translation_engine_mozilla)) },
                        onClick = { selectEngine(TranslationEngine.MOZILLA) },
                        trailingIcon = {
                            if (translationEngine == TranslationEngine.MOZILLA) Text("✓", color = MaterialTheme.colorScheme.primary)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("DeepL") },
                        onClick = { selectEngine(TranslationEngine.DEEPL) },
                        trailingIcon = {
                            if (translationEngine == TranslationEngine.DEEPL) Text("✓", color = MaterialTheme.colorScheme.primary)
                        }
                    )
                }
            }

            Text(stringResource(R.string.translation_target_language), style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(onClick = { targetMenuExpanded = true }) {
                    Text(LocaleRepository.getLanguageDisplayName(targetLanguage))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = targetMenuExpanded,
                    onDismissRequest = { targetMenuExpanded = false }
                ) {
                    LocaleRepository.supportedLanguages.forEach { language ->
                        DropdownMenuItem(
                            text = { Text(language.displayName) },
                            onClick = {
                                targetLanguage = language.code
                                interfacePrefs.setTranslationTargetLanguage(language.code)
                                targetMenuExpanded = false
                            }
                        )
                    }
                }
            }

            if (translationEngine == TranslationEngine.MOZILLA) {
                Text(stringResource(R.string.translation_mozilla_privacy), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.translation_source_language), style = MaterialTheme.typography.titleSmall)
                Box {
                    OutlinedButton(onClick = { sourceMenuExpanded = true }) {
                        Text(LocaleRepository.getLanguageDisplayName(sourceLanguage))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = sourceMenuExpanded,
                        onDismissRequest = { sourceMenuExpanded = false }
                    ) {
                        LocaleRepository.supportedLanguages.filter { it.code != "system" }.forEach { language ->
                            DropdownMenuItem(
                                text = { Text(language.displayName) },
                                onClick = {
                                    sourceLanguage = language.code
                                    interfacePrefs.setTranslationSourceLanguage(language.code)
                                    sourceMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.translation_mozilla_source_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                modelInfo?.let { info ->
                    val size = formatTranslationBytes(if (info.installed) info.installedBytes else info.totalBytes)
                    Text(
                        text = if (info.installed) {
                            stringResource(R.string.translation_mozilla_model_installed, size)
                        } else {
                            stringResource(R.string.translation_mozilla_model_missing, size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                modelError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            isBusy = true
                            feedback = context.getString(R.string.translation_mozilla_model_downloading)
                            feedbackIsError = false
                            scope.launch {
                                try {
                                    modelInfo = translationRepository.prepareMozillaModels()
                                    feedback = context.getString(R.string.translation_mozilla_model_ready)
                                    feedbackIsError = false
                                } catch (e: Exception) {
                                    feedback = e.message ?: context.getString(R.string.translation_mozilla_model_error)
                                    feedbackIsError = true
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy && modelInfo?.supported == true && modelInfo?.installed != true
                    ) { Text(stringResource(R.string.translation_mozilla_model_download)) }

                    OutlinedButton(
                        onClick = {
                            isBusy = true
                            scope.launch {
                                try {
                                    val freed = translationRepository.deleteMozillaModels()
                                    modelInfo = translationRepository.getMozillaModelInfo()
                                    feedback = context.getString(R.string.translation_mozilla_model_deleted, formatTranslationBytes(freed))
                                    feedbackIsError = false
                                } catch (e: Exception) {
                                    feedback = e.message ?: context.getString(R.string.translation_mozilla_model_error)
                                    feedbackIsError = true
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy && modelInfo?.installed == true
                    ) { Text(stringResource(R.string.translation_mozilla_model_delete)) }
                }
            } else {
                Text(
                    stringResource(R.string.translation_deepl_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = deepLKey,
                    onValueChange = { deepLKey = it; feedback = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.translation_deepl_api_key)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (showDeepLKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showDeepLKey = !showDeepLKey }) {
                            Icon(
                                if (showDeepLKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(
                                    if (showDeepLKey) R.string.translation_hide_key else R.string.translation_show_key
                                )
                            )
                        }
                    }
                )
                TextButton(onClick = { runCatching { uriHandler.openUri(DEEPL_API_SIGNUP_URL) } }) {
                    Text(stringResource(R.string.translation_where_get_deepl_key))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            runCatching {
                                deepLKeyStore?.saveApiKey(deepLKey)
                                    ?: error(context.getString(R.string.translation_storage_error))
                            }.onSuccess {
                                feedback = context.getString(R.string.translation_deepl_key_saved)
                                feedbackIsError = false
                            }.onFailure {
                                feedback = it.message ?: context.getString(R.string.translation_save_error)
                                feedbackIsError = true
                            }
                        },
                        enabled = !isBusy && deepLKey.isNotBlank()
                    ) { Text(stringResource(R.string.translation_save_settings)) }

                    OutlinedButton(
                        onClick = {
                            isBusy = true
                            feedback = context.getString(R.string.translation_testing)
                            feedbackIsError = false
                            scope.launch {
                                try {
                                    val usage = deepLClient.getUsage(deepLKey.trim())
                                    deepLKeyStore?.saveApiKey(deepLKey.trim())
                                        ?: error(context.getString(R.string.translation_storage_error))
                                    feedback = context.getString(
                                        R.string.translation_deepl_usage,
                                        usage.characterCount.toString(),
                                        usage.characterLimit.toString()
                                    )
                                    feedbackIsError = false
                                } catch (e: Exception) {
                                    feedback = e.message ?: context.getString(R.string.translation_test_error)
                                    feedbackIsError = true
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy && deepLKey.isNotBlank()
                    ) { Text(stringResource(if (isBusy) R.string.translation_testing else R.string.translation_test_server)) }
                }
                TextButton(
                    onClick = {
                        deepLKeyStore?.clearApiKey()
                        deepLKey = ""
                        feedback = context.getString(R.string.translation_deepl_key_removed)
                        feedbackIsError = false
                    },
                    enabled = deepLKeyStore?.getApiKey() != null && !isBusy
                ) { Text(stringResource(R.string.translation_deepl_remove_key)) }
            }

            feedback?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (feedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

private fun formatTranslationBytes(bytes: Long): String =
    if (bytes >= 1024L * 1024L) "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else "%.0f KB".format(bytes / 1024.0)
