// AGP 9 trae Kotlin integrado; declarar el plugin de Compose con la versión de Kotlin
// alinea el Kotlin Gradle Plugin a esa versión (ver "migrate-to-built-in-kotlin").
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
