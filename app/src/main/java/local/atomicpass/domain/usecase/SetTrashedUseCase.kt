package local.atomicpass.domain.usecase

import local.atomicpass.domain.repository.VaultRepository

class SetTrashedUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(id: String, isTrashed: Boolean) {
        repository.setTrashed(id, isTrashed)
    }
}
