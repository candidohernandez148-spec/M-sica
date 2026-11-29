# Música

Reproductor Android independiente con soporte para FLAC mediante AndroidX Media3, reproducción en segundo plano y letras sincronizadas LRC.

## Funciones iniciales
- Selección de canciones mediante el selector del sistema, sin permiso general de almacenamiento.
- Reproducción Media3 y sesión multimedia para controles del sistema.
- Cola de reproducción en memoria y controles anterior, reproducir/pausar y siguiente.
- Carga manual de archivos LRC, resaltado de la línea activa, desplazamiento automático y ajuste de sincronización.
- Android 8.0 (API 26) o superior.

## Compilar
Requiere JDK 17 y Gradle 8.13.
Ejecutar: gradle :app:assembleDebug y gradle :app:testDebugUnitTest.
La APK de depuración se genera en app/build/outputs/apk/debug/app-debug.apk. GitHub Actions compila, ejecuta pruebas y publica la APK como artefacto.

La primera versión carga letras desde archivos LRC elegidos por el usuario. La búsqueda automática en servicios externos queda para una fase posterior, evitando APIs no autorizadas o inestables.
