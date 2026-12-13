package local.atomicpass.domain.usecase

import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.repository.VaultRepository

class SaveFolderUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(name: String): String {
        val order = repository.getAllFolders().size
        return repository.saveFolder(Folder(name = name, sortOrder = order))
    }
}
