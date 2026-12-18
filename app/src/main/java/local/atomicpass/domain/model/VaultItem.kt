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
    /** Fase 8: el usuario autoriza subdominios de [domain] en autocompletado. */
    val allowSubdomains: Boolean = false,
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

/**
 * Metadatos ligeros de un elemento para el autocompletado (fase 8).
 * No contiene secretos: solo lo necesario para decidir la coincidencia y
 * mostrar la tarjeta de sugerencia.
 */
data class AutofillItemMetadata(
    val itemId: String,
    val title: String,
    val username: String?,
    val domain: String?,
    val allowSubdomains: Boolean
)
