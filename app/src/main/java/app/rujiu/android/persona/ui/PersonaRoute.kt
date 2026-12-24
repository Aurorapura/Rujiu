@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.persona.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rujiu.android.AppContainer

/**
 * Personas tab entry. Backward compatible with MainShell's named arguments
 * `(container, onOpen, onImport)`; optional [onImportRecords] lets the host route the
 * top-bar "+" menu straight to import without changing existing callers.
 */
@Composable
fun PersonasRoute(
    container: AppContainer,
    onOpen: (String) -> Unit,
    onImport: () -> Unit = {},
    onImportRecords: (() -> Unit)? = null,
) {
    val vm: PersonaListViewModel =
        viewModel(
            key = "persona_list",
            factory =
                viewModelFactory {
                    initializer { PersonaListViewModel(container.personaRepository) }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    PersonaListScreen(
        state = state,
        onOpen = onOpen,
        onRetry = vm::retry,
        onImportRecords = onImportRecords ?: onImport,
    )
}

/**
 * Person detail + in-package sub-pages. Keeps MainShell's `(container, personaId, onBack, onStartChat)`
 * signature; all sub-page navigation and BackHandler handling live inside [PersonaDetailScreen].
 */
@Composable
fun PersonaDetailRoute(
    container: AppContainer,
    personaId: String,
    onBack: () -> Unit,
    onStartChat: () -> Unit = {},
) {
    val vm: PersonaDetailViewModel =
        viewModel(
            key = "persona_detail_$personaId",
            factory =
                viewModelFactory {
                    initializer {
                        PersonaDetailViewModel(
                            personaId = personaId,
                            repo = container.personaRepository,
                            analyst = container.personaAnalyst,
                            settings = container.settingsRepository,
                            cascadeDeleter = container.cascadeDeleter,
                            memoryRepo = container.memoryRepository,
                        )
                    }
                },
        )
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }
    PersonaDetailScreen(
        state = state,
        onBack = onBack,
        onStartChat = onStartChat,
        onNameChange = vm::onNameChange,
        onRelationChange = vm::onRelationChange,
        onProfileChange = vm::updateProfile,
        onListDraftChange = vm::onListDraftChange,
        onPromptChange = vm::onPromptChange,
        onSaveDossier = vm::saveDossier,
        onSavePrompt = vm::savePrompt,
        onDiscardDossier = vm::discardDossierDrafts,
        onDiscardPrompt = vm::discardPromptDraft,
        onRebuildPromptDraft = vm::applyRebuiltPromptDraft,
        onRevertPromptToSaved = vm::revertPromptToSaved,
        onGenerate = vm::requestRegenerate,
        onCancelGenerate = vm::cancelAnalysis,
        onRequestRegenerate = vm::requestRegenerate,
        onDismissRegenerateConfirm = vm::dismissRegenerateConfirm,
        onConfirmRegenerate = vm::confirmRegenerate,
        onRequestDelete = vm::requestDelete,
        onDismissDelete = vm::dismissDelete,
        onConfirmDelete = vm::confirmDelete,
        onClearNotice = vm::clearNotice,
        onClearActionError = vm::clearActionError,
        onRetryLoad = vm::load,
        onToggleMemory = vm::toggleMemory,
        onRequestDeleteMemory = vm::requestDeleteMemory,
        onDismissDeleteMemory = vm::dismissDeleteMemory,
        onConfirmDeleteMemory = vm::confirmDeleteMemory,
        onNewMemoryTextChange = vm::onNewMemoryTextChange,
        onRequestAddMemory = vm::requestAddMemory,
        onDismissAddMemory = vm::dismissAddMemory,
        onConfirmAddMemory = vm::confirmAddMemory,
    )
}
