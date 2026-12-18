# ProGuard / R8 rules para Atomic Pass (fase 10)
# ------------------------------------------------

# Mantener anotaciones de Room / SQLCipher
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Database class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.TypeConverter { *; }

# SQLCipher
-keep class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**

# Bouncy Castle (Argon2id, HKDF)
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# ZXing (QR)
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Apache Commons CSV
-keep class org.apache.commons.csv.** { *; }
-dontwarn edu.umd.cs.findbugs.annotations.SuppressFBWarnings

# Protobuf (solo runtime, migración Google Authenticator)
-keep class com.google.protobuf.** { *; }

# Kotlin Serialization
-keep class kotlinx.serialization.** { *; }
-keep @kotlinx.serialization.Serializable class * { *; }

# Hilt / Dagger (si se usa en el futuro)
# -keep class dagger.** { *; }
# -keep class javax.inject.** { *; }

# Compose / Material 3
-keep class androidx.compose.** { *; }
-keep class androidx.material3.** { *; }

# Biometric / Autofill
-keep class androidx.biometric.** { *; }
-keep class android.service.autofill.** { *; }
-keep class android.view.autofill.** { *; }

# DataStore
-keep class androidx.datastore.** { *; }

# Cámara (CameraX)
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Evitar ofuscación de modelos de datos serializados
-keepclassmembers class local.atomicpass.domain.model.** {
    <fields>;
}

# Mantener nombres de recursos para navegación Compose
-keep class local.atomicpass.ui.navigation.** { *; }

# Eliminar logs en release (Logger wrapper ya filtra, pero por seguridad)
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
    public static *** i(...);
}

# Optimizaciones
-allowaccessmodification
-dontskipnonpubliclibraryclasses
-dontskipnonpubliclibraryclassmembers