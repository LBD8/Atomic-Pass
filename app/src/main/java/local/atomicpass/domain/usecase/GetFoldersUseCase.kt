package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.repository.VaultRepository

class GetFoldersUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(): List<Folder> = repository.getAllFolders()
}
