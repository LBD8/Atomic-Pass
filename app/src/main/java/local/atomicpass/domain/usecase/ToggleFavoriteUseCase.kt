package local.atomicpass.domain.usecase

import local.atomicpass.domain.repository.VaultRepository

class ToggleFavoriteUseCase(private val repository: VaultRepository) {
    suspend operator fun invoke(id: String, isFavorite: Boolean) =
        repository.toggleFavorite(id, isFavorite)
}
