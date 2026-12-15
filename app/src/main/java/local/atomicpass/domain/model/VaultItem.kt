package local.atomicpass.domain.model

import local.atomicpass.crypto.VaultPayload
import java.util.UUID

/**
 * Elemento de la bóveda: inicio de sesión, nota, tarjeta, etc.
 *
 * El contenido secreto vive en [payload] (contraseña, semilla TOTP, y en el
 * futuro notas y campos personalizados). En disco se guarda cifrado a nivel
 * de campo con AES-GCM, además del cifrado global de SQLCipher.
 */
data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val domain: String? = null,
    val username: String? = null,
    val folderId: String? = null,
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val payload: VaultPayload = VaultPayload()
)

/**
 * Carpeta de organización de la bóveda.
 */
data class Folder(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Resultado de búsqueda de elementos de la bóveda.
 */
data class VaultItemSearchResult(
    val items: List<VaultItem>,
    val totalCount: Int
)
