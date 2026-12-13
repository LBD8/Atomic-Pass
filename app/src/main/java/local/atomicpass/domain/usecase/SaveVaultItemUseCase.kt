package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.repository.VaultRepository

class SaveVaultItemUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(item: VaultItem): String = repository.saveItem(item)
}
