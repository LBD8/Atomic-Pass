package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.repository.VaultRepository

class GetVaultItemsUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(folderId: String? = null): List<VaultItem> =
        repository.getAllItems(folderId)
}
