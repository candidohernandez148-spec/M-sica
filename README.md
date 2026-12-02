# Música

Reproductor de música local para Android. La reconstrucción toma como referencia principal la experiencia, organización visual y flujos de biblioteca/reproducción de [Mornye](https://github.com/mornyeapp/Mornye), con implementación nativa en Kotlin y Jetpack Compose.

## Alcance del producto

- Biblioteca local unificada: el usuario selecciona una única carpeta. Con permiso de audio, MediaStore indexa exclusivamente esa carpeta; si se deniega, SAF lee la misma carpeta seleccionada.
- La aplicación restaura la biblioteca guardada al abrirse; el escaneo incremental en segundo plano añade archivos nuevos sin volver a pedir la carpeta.
- Las letras se leen únicamente desde los metadatos incrustados en el audio; no se buscan archivos `.lrc`, `.mlrc` ni `.txt` externos.
- Formatos compatibles: FLAC y MP3.
- Las letras se leen únicamente desde los metadatos incrustados de cada archivo; no se utilizan archivos `.lrc` externos.
- Sin descargas de música, streaming, catálogo remoto, cuentas ni anuncios. La conexión se reserva para comprobar y obtener actualizaciones de la aplicación.
- Interfaz y flujos basados en la biblioteca, pantalla Now Playing, mini-player y cola de Mornye, adaptados a Android.
- No requiere DAC externo; las salidas objetivo son audífonos cableados y Bluetooth.

## Estado de la reconstrucción

La rama `rebuild/mornye-native` inicia el reemplazo del reproductor anterior. En esta primera base se incorporan:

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

GitHub Actions calcula automáticamente la versión a partir del número de commits de la rama. Cada commit nuevo integrado en `main` incrementa `versionCode` y genera un `versionName` con formato `1.1.N`.

### Compilación y firma manual en Android

GitHub Actions compila y publica dos artefactos:
- `Musica-debug-apk`: APK de depuración para validar cambios; no debe usarse como actualización de distribución.
- `Musica-release-unsigned-N`: APK Release sin firmar, listo para firmarse manualmente en un dispositivo Android con una aplicación compatible.

Para cada actualización:
1. Descarga el artefacto `Musica-release-unsigned-N` de la ejecución de GitHub Actions correspondiente a `main`.
2. En el Samsung, abre la aplicación de firma de APK y selecciona el archivo `app-release-unsigned.apk`.
3. Selecciona siempre el mismo almacén de claves `.jks` y el mismo alias usado para la versión anterior.
4. Firma y guarda el APK resultante. Instala ese APK firmado.

La firma manual debe usar siempre el mismo certificado. Android solo permitirá instalar la actualización encima de la versión existente si coinciden el identificador de aplicación (`com.musicaplayer`) y el certificado de firma. Conserva copias de seguridad del archivo `.jks`, el alias y sus contraseñas. Si se pierde la clave, no se podrá actualizar la instalación firmada con ella.

No se requieren secretos de firma en GitHub. La clave privada permanece en el dispositivo del usuario y no se sube al repositorio ni a los artefactos.


La interfaz consume el estado de la biblioteca mediante `MusicLibraryViewModel` y flujos reactivos; la selección de carpetas y el acceso persistente se gestionan con SAF.

El acceso principal usa READ_MEDIA_AUDIO (Android 13+) o READ_EXTERNAL_STORAGE (Android 8.1–12), pero MediaStore filtra los resultados por el volumen y la ruta de la única carpeta seleccionada. Si se deniega, SAF recorre esa misma carpeta. Ambos caminos escriben bajo una única fuente lógica persistente para que cambiar de método o de carpeta no mantenga dos bibliotecas independientes.

La capa de biblioteca conserva su estado de interfaz en un `ViewModel` asociado al ciclo de vida de la actividad.

MediaStore es el escáner principal cuando el permiso está concedido. SAF funciona como alternativa cuando no se concede el permiso de audio.
