package local.atomicpass.ui.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.model.VaultItemSearchResult
import local.atomicpass.domain.usecase.DeleteFolderUseCase
import local.atomicpass.domain.usecase.DeleteVaultItemUseCase
import local.atomicpass.domain.usecase.GetFoldersUseCase
import local.atomicpass.domain.usecase.GetTrashedItemsUseCase
import local.atomicpass.domain.usecase.GetVaultItemsUseCase
import local.atomicpass.domain.usecase.SaveFolderUseCase
import local.atomicpass.domain.usecase.SaveVaultItemUseCase
import local.atomicpass.domain.usecase.SearchVaultItemsUseCase
import local.atomicpass.domain.usecase.SetTrashedUseCase
import local.atomicpass.domain.usecase.ToggleFavoriteUseCase
import local.atomicpass.security.VaultManager

data class VaultUiState(
    val items: List<VaultItem> = emptyList(),
    val trashedItems: List<VaultItem> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val error: String? = null,
    val isLoading: Boolean = false,
    val searchResult: VaultItemSearchResult? = null
)

class VaultViewModel(
    private val getItems: GetVaultItemsUseCase,
    private val searchItems: SearchVaultItemsUseCase,
    private val saveItem: SaveVaultItemUseCase,
    private val deleteItem: DeleteVaultItemUseCase,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val getTrashed: GetTrashedItemsUseCase,
    private val setTrashed: SetTrashedUseCase,
    private val getFolders: GetFoldersUseCase,
    private val saveFolder: SaveFolderUseCase,
    private val deleteFolderUseCase: DeleteFolderUseCase,
    val vaultManager: VaultManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    fun loadItems() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val items = getItems()
                _uiState.update { it.copy(items = items, isLoading = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Error al cargar") }
            }
        }
    }

    fun loadTrashed() {
        viewModelScope.launch {
            try {
                val trashed = getTrashed()
                _uiState.update { it.copy(trashedItems = trashed) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al cargar") }
            }
        }
    }

    fun loadFolders() {
        viewModelScope.launch {
            try {
                val folders = getFolders()
                _uiState.update { it.copy(folders = folders) }
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al cargar") }
            }
        }
    }

    fun addFolder(name: String) {
        viewModelScope.launch {
            try {
                saveFolder(name.trim())
                loadFolders()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al crear carpeta") }
            }
        }
    }

    fun deleteFolder(id: String) {
        viewModelScope.launch {
            try {
                deleteFolderUseCase(id)
                loadFolders()
                loadItems()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al eliminar carpeta") }
            }
        }
    }

    fun search(query: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(searchQuery = query, isSearching = true) }
            try {
                val result = searchItems(query)
                _uiState.update { it.copy(searchResult = result, isSearching = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSearching = false, error = e.message ?: "Error al buscar") }
            }
        }
    }

    fun save(item: VaultItem) {
        viewModelScope.launch {
            try {
                saveItem(item)
                loadItems()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al guardar") }
            }
        }
    }

    fun delete(id: String, permanently: Boolean = false) {
        viewModelScope.launch {
            try {
                deleteItem(id, permanently)
                loadItems()
                loadTrashed()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al eliminar") }
            }
        }
    }

    fun restore(id: String) {
        viewModelScope.launch {
            try {
                setTrashed(id, false)
                loadItems()
                loadTrashed()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al restaurar") }
            }
        }
    }

    fun toggleFavorite(id: String, isFavorite: Boolean) {
        viewModelScope.launch {
            try {
                toggleFavorite(id, isFavorite)
                loadItems()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = e.message ?: "Error al actualizar favorito") }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
