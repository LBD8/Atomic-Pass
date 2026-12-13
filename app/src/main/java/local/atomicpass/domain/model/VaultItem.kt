package local.atomicpass.domain.model

import java.util.UUID

/**
 * Elemento de la bóveda: inicio de sesión, nota, tarjeta, etc.
 *
 * Todos los campos secretos (contraseña, semilla TOTP, notas, URLs, campos
 * personalizados) se almacenan cifrados a nivel de campo con AES-GCM. Este
 * modelo solo contiene los metadatos no secretos que pueden consultarse en
 * Room para búsquedas instantáneas.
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
    val encryptedPayload: ByteArray = ByteArray(0),
    val payloadVersion: Int = 1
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
