package org.nemuri.app.ui.enhance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.nemuri.app.ui.settings.SettingsScaffold

/**
 * Unified AI Engines, Cloud Keys & Vision Tools screen backed directly by [EnhanceHubViewModel]
 * and [textAndVisionAiTabContent] so Settings and Enhance Hub never drift.
 */
@Composable
fun AiSettingsScreen(
	onBack: () -> Unit,
	viewModel: EnhanceHubViewModel = viewModel(),
) {
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()
	var showRecapDialog by rememberSaveable { mutableStateOf(false) }
	var showCloudEndpointsDialog by rememberSaveable { mutableStateOf(false) }

	SettingsScaffold(
		title = "AI Engines & API Keys",
		subtitle = "Gemini Nano, Local LLM, Cloud Keys & OCR Lens",
		onBack = onBack,
	) { innerPadding ->
		LazyColumn(
			modifier = Modifier.fillMaxSize(),
			contentPadding = PaddingValues(
				start = 16.dp,
				end = 16.dp,
				top = 12.dp,
				bottom = 24.dp + innerPadding.calculateBottomPadding(),
			),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			textAndVisionAiTabContent(
				uiState = uiState,
				viewModel = viewModel,
				onOpenRecapDialog = { showRecapDialog = true },
				onOpenCloudEndpointsDialog = { showCloudEndpointsDialog = true },
			)
		}
	}

	if (showRecapDialog) {
		WhereWasIConfigDialog(
			uiState = uiState,
			onSelectDepth = viewModel::setAiRecapDepth,
			onSelectPrefetchMode = viewModel::setWhereWasIPrefetchMode,
			onToggleShowCard = viewModel::setAiShowRecapCard,
			onToggleIncludeExcerpt = viewModel::setAiIncludeNovelExcerpt,
			onDismiss = { showRecapDialog = false },
		)
	}

	if (showCloudEndpointsDialog) {
		CloudAiEndpointsDialog(
			uiState = uiState,
			onSaveGemini = viewModel::saveGeminiConfig,
			onClearGeminiKey = viewModel::clearGeminiApiKey,
			onSaveRemote = viewModel::saveRemoteConfig,
			onClearOpenAiKey = viewModel::clearOpenAiApiKey,
			onDismiss = { showCloudEndpointsDialog = false },
		)
	}
}
