# Música

Reproductor de música para Android con arquitectura Feature-First y base multi-fuente estilo Symfonium. La reconstrucción toma como referencia principal la experiencia, organización visual y flujos de biblioteca/reproducción de [Mornye](https://github.com/mornyeapp/Mornye), con implementación nativa en Kotlin y Jetpack Compose.

## Alcance del producto

- Biblioteca local unificada con MediaStore/SAF para el dispositivo.
- Arquitectura multi-fuente por contrato `MediaProvider` para:
  - LocalProvider
  - PlexProvider, JellyfinProvider, SubsonicProvider
  - SmbProvider, WebDavProvider
  - CloudProvider (Google Drive, OneDrive, Dropbox)
- Reproducción con Media3/ExoPlayer + MediaSessionService para controles del sistema y sesión en segundo plano.
- Persistencia local con Room para catálogo y preferencias de reproducción.
- UI Compose organizada por features (`home`, `library`, `player`, `playlists`, `search`, `settings`, `cast`, `audiobooks`, `wear`).

## Estado de la reconstrucción

La base actual incorpora:

- Tema oscuro nativo y primitivas visuales inspiradas en Mornye.
- Escaneo local con MediaStore/SAF y persistencia con Room.
- Servicio de reproducción Media3 con MediaSession.
- Capa de servicios (`audio_handler`, `media_provider_manager`, `cache_manager`, `eq_engine`) con DI por Hilt.
- Features base para biblioteca, reproducción, listas, búsqueda, cast, audiolibros y wear.

## Ecualización avanzada (pipeline DSP 64-bit)

El motor en `lib/eq_engine.dart` incorpora un flujo DSP en `Float64` con:

- GEQ clásico (5/10/15/31 bandas) y modo experto (hasta 256 bandas).
- PEQ con 10 bandas por defecto y hasta 64 en modo experto, con bandas por canal (`L/R`).
- Preamp, compresor (ratio/threshold/knee), limitador, crossfeed (binaural/transaural), virtualizer, bass boost y mono.
- Perfiles por dispositivo/salida (auriculares, altavoces, USB, Bluetooth) con cambio automático por output activo.
- AutoEQ: sincronización y caché del catálogo (`index.json`) y paquete de perfiles (`archive.tar.gz`) con import de `GraphicEQ.txt` y archivos APO.
- Control de speed/pitch para escenarios de audiolibros (speed directo y pitch por semitonos/factor).

La integración completa de autenticación/sincronización remota por proveedor continúa en desarrollo.

## Arquitectura objetivo

- Kotlin + Jetpack Compose para toda la interfaz.
- Media3/ExoPlayer como motor nativo de reproducción Android.
- MediaSessionService para reproducción en segundo plano y controles del sistema.
- MediaStore con permiso de audio y Storage Access Framework para la fuente local.
- Contrato `MediaProvider` para local, servidores self-hosted, NAS y nubes personales.
- Hilt para inyección de dependencias en servicios y estado.
- Persistencia local de biblioteca y preferencias con Room.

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
