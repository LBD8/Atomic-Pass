package local.atomicpass.domain.usecase

import local.atomicpass.domain.repository.VaultRepository

class DeleteFolderUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(id: String) {
        repository.deleteFolder(id)
    }
}
