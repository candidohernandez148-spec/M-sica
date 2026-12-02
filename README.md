# Música

Reproductor de música local para Android. La reconstrucción toma como referencia principal la experiencia, organización visual y flujos de biblioteca/reproducción de [Mornye](https://github.com/mornyeapp/Mornye), con implementación nativa en Kotlin y Jetpack Compose.

## Alcance del producto

- Biblioteca local unificada: el usuario selecciona una única carpeta. Con permiso de audio, MediaStore indexa exclusivamente esa carpeta; si se deniega, SAF lee la misma carpeta seleccionada.
- La aplicación restaura la biblioteca guardada al abrirse; el escaneo incremental en segundo plano añade archivos nuevos sin volver a pedir la carpeta.
- Las letras se leen únicamente desde los metadatos incrustados en el audio; no se buscan archivos `.lrc`, `.mlrc` ni `.txt` externos.
- Formatos compatibles: FLAC y MP3.
- Sin descargas de música, streaming, catálogo remoto, cuentas ni anuncios. La conexión se reserva para comprobar y obtener actualizaciones de la aplicación.
- Interfaz y flujos basados en la biblioteca, pantalla Now Playing, mini-player y cola de Mornye, adaptados a Android.
- No requiere DAC externo; las salidas objetivo son audífonos cableados y Bluetooth.

## Estado de la reconstrucción

La reconstrucción modular actual incorpora:

- Tema oscuro nativo y primitivas visuales inspiradas en Mornye.
- Escaneo automático de audio mediante MediaStore y escaneo SAF de una carpeta como alternativa.
- Filtro explícito de formatos permitidos: FLAC y MP3.
- Servicio de reproducción Media3 con MediaSession independiente de la interfaz.
- Biblioteca local inicial, mini-player, pantalla de reproducción y vista de cola.

La migración todavía está en desarrollo. No se considera terminada hasta completar las pantallas y flujos equivalentes, ejecutar CI y probar reproducción en un dispositivo Android real.

## Arquitectura objetivo

- Kotlin + Jetpack Compose para toda la interfaz.
- Media3/ExoPlayer como motor nativo de reproducción Android.
- MediaSessionService para reproducción en segundo plano y controles del sistema.
- MediaStore con permiso de audio, limitado a la carpeta seleccionada, y Storage Access Framework como alternativa.
- Persistencia local de biblioteca y preferencias, sin backend remoto.

## Transiciones de reproducción

La cola se reproduce como una sola playlist de Media3: el servicio no detiene ni vuelve a preparar el reproductor al cambiar de canción. Se solicita audio offload solo cuando el dispositivo y el formato admiten transiciones sin cortes y también el cambio de velocidad; si no cumplen esas condiciones, Media3 conserva la ruta normal de decodificación. Esto evita priorizar el ahorro de batería sobre la continuidad o la velocidad seleccionada.

La continuidad real depende además del códec, los metadatos de encoder delay/padding, la versión de Android y la salida de audio. Por eso esta configuración es una habilitación compatible y condicionada, no una garantía de reproducción sin silencios en todos los archivos o dispositivos. Debe validarse auditivamente en hardware real.

## Audio y limitaciones de Android

La aplicación no debe prometer bit-perfect solo por leer la profundidad de bits del archivo. La ruta estándar de Android, el mezclador, el controlador y Bluetooth pueden remuestrear o comprimir el audio. La validación de salida 16/24-bit y frecuencia original requiere pruebas con el hardware y los audífonos concretos.

## Compilar

Requiere JDK 17 y Gradle según la configuración del proyecto.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

## Publicación de versiones Release

Cada vez que un cambio se integra en `main`, GitHub Actions ejecuta las pruebas, genera el APK de depuración y compila el APK Release. Si todas las etapas terminan correctamente, publica automáticamente una nueva versión en [GitHub Releases](https://github.com/candidohernandez148-spec/M-sica/releases).

Cada publicación incluye:

- APK Release firmado y adjunto a la versión.
- Número de versión y nombre de lanzamiento.
- Notas de cambios generadas a partir de los pull requests y commits desde la versión anterior.
- Compatibilidad mínima: Android 8.1 (API 27).
- Formatos de biblioteca: FLAC y MP3.
- Instrucciones para instalar o actualizar.

El APK de depuración permanece como artefacto de CI y no se publica como versión para usuarios. La publicación Release se detiene si no están disponibles los secretos de firma o si no se puede verificar criptográficamente el APK.

### Firma de la aplicación

GitHub Actions utiliza estos secretos del repositorio para firmar el APK Release:

- `KEYSTORE_BASE64`: almacén de claves JKS codificado en Base64.
- `KEYSTORE_PASSWORD`: contraseña del almacén.
- `KEY_ALIAS`: alias de la clave (opcional si se utiliza el valor predeterminado configurado en Gradle).
- `KEY_PASSWORD`: contraseña de la clave (opcional si coincide con la contraseña del almacén).

La clave privada no se guarda en el repositorio ni se incluye en los artefactos. Es indispensable conservar una copia segura del JKS y sus contraseñas. Todas las versiones deben utilizar el mismo certificado para permitir la actualización directa de la aplicación instalada.

La versión se calcula automáticamente con el número de commits de la rama y usa el formato `1.1.N`; el `versionCode` correspondiente también aumenta con cada commit.

## Referencia y licencia

Mornye se distribuye bajo LGPL-3.0. Esta reconstrucción usa el repositorio como referencia de diseño y comportamiento; los componentes Kotlin se implementan/adaptan para Android y no se incorpora código Dart directamente. Si se porta código fuente cubierto por LGPL, se conservarán avisos, licencia y las obligaciones de distribución de fuente correspondientes.

La interfaz consume el estado de la biblioteca mediante `MusicLibraryViewModel` y flujos reactivos. La selección de carpeta conserva el permiso SAF y MediaStore filtra por el volumen y la ruta seleccionados. Ambos caminos comparten una fuente lógica persistente y reemplazan el catálogo anterior únicamente después de completar un escaneo válido.
