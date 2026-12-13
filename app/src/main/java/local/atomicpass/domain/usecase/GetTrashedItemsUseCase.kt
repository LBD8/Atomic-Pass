package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.repository.VaultRepository

class GetTrashedItemsUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(): List<VaultItem> = repository.getTrashedItems()
}
