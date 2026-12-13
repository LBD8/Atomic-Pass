package local.atomicpass.domain.usecase

import local.atomicpass.domain.repository.VaultRepository

class DeleteVaultItemUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(id: String, permanently: Boolean = false) {
        if (permanently) {
            repository.deletePermanently(id)
        } else {
            repository.setTrashed(id, true)
        }
    }
}
