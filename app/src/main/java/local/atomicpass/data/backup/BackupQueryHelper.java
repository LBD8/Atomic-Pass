package local.atomicpass.data.backup;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper de Java para consultas de respaldos, evitando problemas de resolución
 * de sobrecargas en Kotlin con ContentResolver.query.
 */
public final class BackupQueryHelper {

    private BackupQueryHelper() {}

    /**
     * Información de un archivo de respaldo.
     */
    public static final class BackupFileInfo {
        public final Uri uri;
        public final String name;
        public final long size;
        public final long lastModified;

        public BackupFileInfo(Uri uri, String name, long size, long lastModified) {
            this.uri = uri;
            this.name = name;
            this.size = size;
            this.lastModified = lastModified;
        }
    }

    public static List<BackupFileInfo> listBackups(Context context, Uri folderUri) {
        ContentResolver contentResolver = context.getContentResolver();
        String[] projection = new String[]{
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };

        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, DocumentsContract.getTreeDocumentId(folderUri));

        // Sin filtro de selección: se filtra por prefijo de nombre en código,
        // porque algunos proveedores no respetan el filtro de mime.
        @SuppressWarnings("deprecation")
        Cursor cursor = contentResolver.query(
            childrenUri,
            projection,
            null,
            null,
            null
        );

        if (cursor == null) {
            return new ArrayList<>();
        }

        try {
            List<BackupFileInfo> result = new ArrayList<>();
            while (cursor.moveToNext()) {
                String id = cursor.getString(cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID
                ));
                String name = cursor.getString(cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ));
                if (id == null || name == null || !name.startsWith("atomicpass_")) {
                    continue;
                }
                long size = cursor.getLong(cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_SIZE
                ));
                long lastModified = cursor.getLong(cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ));
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, id);
                result.add(new BackupFileInfo(docUri, name, size, lastModified));
            }
            // Orden por nombre descendente: el timestamp fijo dentro del nombre
            // hace que el orden lexicográfico sea cronológico (nuevo primero).
            result.sort((a, b) -> b.name.compareTo(a.name));
            return result;
        } finally {
            cursor.close();
        }
    }
}
