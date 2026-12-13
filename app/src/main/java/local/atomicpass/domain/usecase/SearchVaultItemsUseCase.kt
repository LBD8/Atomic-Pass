package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.VaultItemSearchResult
import local.atomicpass.domain.repository.VaultRepository

class SearchVaultItemsUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(
        query: String,
        folderId: String? = null
    ): VaultItemSearchResult = repository.searchItems(query, folderId)
}
