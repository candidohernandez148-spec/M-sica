# Música

Reproductor de música local para Android. La reconstrucción toma como referencia principal la experiencia, organización visual y flujos de biblioteca/reproducción de [Mornye](https://github.com/mornyeapp/Mornye), con implementación nativa en Kotlin y Jetpack Compose.

## Alcance del producto

- Biblioteca exclusivamente local, mediante carpetas concedidas por el usuario con Storage Access Framework.
- Formatos objetivo: FLAC, ALAC/M4A, WAV, OGG y OPUS.
- MP3 excluido.
- Sin descargas, streaming, catálogo remoto, cuentas, anuncios ni permisos de Internet.
- Interfaz y flujos basados en la biblioteca, pantalla Now Playing, mini-player y cola de Mornye, adaptados a Android.
- No requiere DAC externo; las salidas objetivo son audífonos cableados y Bluetooth.

## Estado de la reconstrucción

La rama `rebuild/mornye-native` inicia el reemplazo del reproductor anterior. En esta primera base se incorporan:

- Tema oscuro nativo y primitivas visuales inspiradas en Mornye.
- Escaneo recursivo SAF de carpetas elegidas por el usuario.
- Filtro explícito de formatos permitidos; MP3 no se agrega a la biblioteca.
- Servicio de reproducción Media3 con MediaSession independiente de la interfaz.
- Biblioteca local inicial, mini-player, pantalla de reproducción y vista de cola.

La migración todavía está en desarrollo. No se considera terminada hasta completar las pantallas y flujos equivalentes, ejecutar CI y probar reproducción en un dispositivo Android real.

## Arquitectura objetivo

- Kotlin + Jetpack Compose para toda la interfaz.
- Media3/ExoPlayer como motor nativo de reproducción Android.
- MediaSessionService para reproducción en segundo plano y controles del sistema.
- Storage Access Framework para acceso explícito a carpetas locales.
- Persistencia local de biblioteca y preferencias, sin backend remoto.

## Transiciones de reproducción

La cola se reproduce como una sola playlist de Media3: el servicio no detiene ni vuelve a preparar el reproductor al cambiar de canción. Se solicita audio offload solo cuando el dispositivo y el formato admiten transiciones sin cortes y también el cambio de velocidad; si no cumplen esas condiciones, Media3 conserva la ruta normal de decodificación. Esto evita priorizar el ahorro de batería sobre la continuidad o la velocidad seleccionada.

La continuidad real depende además del códec, los metadatos de encoder delay/padding, la versión de Android y la salida de audio. Por eso esta configuración es una habilitación compatible y condicionada, no una garantía de reproducción sin silencios en todos los archivos o dispositivos. Debe validarse auditivamente en hardware real, incluyendo cambios entre FLAC, ALAC/M4A, WAV, OGG y OPUS.

## Audio y limitaciones de Android

La aplicación no debe prometer bit-perfect solo por leer la profundidad de bits del archivo. La ruta estándar de Android, el mezclador, el controlador y Bluetooth pueden remuestrear o comprimir el audio. La validación de salida 16/24-bit y frecuencia original requiere pruebas con el hardware y los audífonos concretos.

## Compilar

Requiere JDK 17 y Gradle según la configuración del proyecto.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

## Referencia y licencia

Mornye se distribuye bajo LGPL-3.0. Esta reconstrucción usa el repositorio como referencia de diseño y comportamiento; los componentes Kotlin se implementan/adaptan para Android y no se incorpora código Dart directamente. Si se porta código fuente cubierto por LGPL, se conservarán avisos, licencia y las obligaciones de distribución de fuente correspondientes.


## Versiones e instalación de actualizaciones

Las compilaciones de GitHub Actions calculan automáticamente la versión con el número de commits que contiene la rama. Cada nuevo commit integrado en `main` incrementa `versionCode` y genera un `versionName` con formato `1.1.N`. Android podrá instalar el APK nuevo encima de la versión anterior siempre que conserve el mismo identificador de aplicación (`com.musicaplayer`) y la misma clave de firma.

### Configurar la firma una sola vez en GitHub

La clave privada no se guarda en el repositorio. Crea un keystore de distribución una sola vez y conserva una copia segura fuera de GitHub:

```bash
keytool -genkeypair -v -keystore musica-release.jks -alias musica -keyalg RSA -keysize 4096 -validity 10000
```

En Windows PowerShell, convierte el keystore a Base64 y copia el resultado:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("musica-release.jks")) | Set-Clipboard
```

En GitHub abre **Settings → Secrets and variables → Actions → New repository secret** y crea estos cuatro secretos:

- `ANDROID_KEYSTORE_BASE64`: contenido Base64 del archivo `musica-release.jks`.
- `ANDROID_KEYSTORE_PASSWORD`: contraseña del keystore.
- `ANDROID_KEY_ALIAS`: `musica` (o el alias elegido al crear la clave).
- `ANDROID_KEY_PASSWORD`: contraseña de la clave.

No compartas estos valores ni los escribas en archivos del repositorio. Guarda una copia de seguridad del keystore y sus contraseñas: si se pierde la clave, las versiones firmadas con otra clave no podrán instalarse como actualización sobre las anteriores.

Los Pull Requests compilan y publican un APK de depuración para validar cambios. Al integrar cambios en `main`, GitHub Actions compila el APK de distribución firmado y lo publica como artefacto descargable de esa ejecución. La firma se realiza en el runner de GitHub; el keystore se elimina al terminar el trabajo.
