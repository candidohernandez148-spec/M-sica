# Música

**Música** es un reproductor de audio local para Android. La aplicación Android está desarrollada con Kotlin y Jetpack Compose, y utiliza Media3/ExoPlayer para reproducir la biblioteca del dispositivo. Su enfoque actual es administrar y reproducir archivos de música locales, con una interfaz nativa y una arquitectura modular por funcionalidades.

La reproducción de la biblioteca local no necesita una cuenta ni conexión a Internet. La conexión se utiliza para consultar actualizaciones y abrir los enlaces externos de ayuda del proyecto.

## Funciones presentes en el código de `main`

### Biblioteca local
- Selección de una carpeta de música mediante Storage Access Framework (SAF), incluida una carpeta de una tarjeta SD cuando Android y el proveedor de documentos permiten el acceso.
- Conservación del permiso de lectura de la carpeta seleccionada.
- Exploración recursiva de la carpeta y filtrado de los archivos dentro del ámbito seleccionado.
- Consulta de MediaStore limitada a la carpeta seleccionada cuando se puede resolver su ruta y volumen.
- Índice local con Room, detección de pistas repetidas, exclusión de carpetas y conservación del catálogo anterior si un escaneo devuelve cero pistas.
- Actualización de la biblioteca y enriquecimiento de metadatos en segundo plano.

La política de escaneo de la rama actual acepta únicamente estos formatos:

| Formato | Escaneo de biblioteca | Metadatos incrustados |
|---|---:|---:|
| FLAC (.flac) | Sí | Sí |
| MP3 (.mp3) | Sí | Sí |
| ALAC, M4A, WAV, OGG, OPUS, AAC, AIFF y WMA | No | No |

El filtro se aplica tanto al escaneo SAF como a la consulta de MediaStore y a la lectura de pistas. FLAC utiliza etiquetas Vorbis Comments y bloques de portada; MP3 utiliza etiquetas ID3. Se leen los campos disponibles y las letras incrustadas que el lector reconoce. No se buscan archivos .lrc externos. Otros formatos no se deben considerar compatibles mientras no se incorporen expresamente a la política y se verifiquen mediante pruebas.

### Información y organización musical
- Lectura local de etiquetas: título, artista, álbum, artista del álbum, género, año, número de pista/disco, compositor y otros campos disponibles.
- Lectura de portadas incrustadas y almacenamiento de metadatos de la biblioteca.
- Visualización de letras incrustadas en los metadatos del audio. No se buscan archivos de letras externos.
- Navegación por canciones, álbumes, artistas, géneros, compositores y carpetas.
- Búsqueda, favoritos, listas de reproducción, listas inteligentes, valoraciones e historial de reproducción.
- Herramientas para revisar duplicados y consultar o editar determinados metadatos.

### Reproducción y audio
- Motor Media3/ExoPlayer y servicio MediaSession para reproducción en segundo plano.
- Notificación y controles multimedia del sistema, incluida la pantalla de bloqueo según la versión de Android.
- Cola de reproducción con restauración de pista, posición, orden aleatorio y modo de repetición.
- Controles de reproducción, velocidad y temporizador de apagado.
- Ecualizador de 10 bandas con ajustes preestablecidos.
- Modos de calidad de audio y diagnóstico de la salida de audio.
- Solicitud de audio offload cuando el dispositivo y la ruta de reproducción cumplen las condiciones compatibles.

La opción denominada bit-perfect es experimental: la aplicación no puede garantizar una salida bit-perfect en todos los teléfonos, códecs, controladores o dispositivos Bluetooth. Android y la ruta de audio del dispositivo pueden remuestrear o procesar la señal. La reproducción sin pausas también depende del archivo, sus metadatos y el soporte del dispositivo.

### Interfaz, ajustes y mantenimiento
- Interfaz nativa con Jetpack Compose, componentes reutilizables, navegación inferior y superficies translúcidas.
- Pantallas de inicio, biblioteca, búsqueda, carpetas, listas, reproductor y ajustes.
- Ajustes de apariencia y audio.
- Comprobación de actualizaciones desde GitHub Releases y flujo de instalación del APK descargado.
- Registro de diagnósticos de cierres para ayudar a investigar errores.

## Funciones que no deben darse por terminadas

El repositorio contiene módulos y contratos para Cast, audiolibros, Wear OS y proveedores remotos, pero su presencia en la estructura no significa que la integración esté completa. Los proveedores Plex, Jellyfin, Subsonic, SMB, WebDAV y servicios de nube que aparecen en el código son implementaciones de marcador de posición: todavía no realizan autenticación ni sincronización funcional.

La versión actual no ofrece descarga de música, importación/exportación de listas M3U/M3U8 ni búsqueda de letras en archivos externos. Las letras se obtienen de los metadatos incrustados en las pistas.

## Arquitectura y tecnologías

La aplicación Android se organiza en módulos Gradle:

- `app`: actividad principal, composición de pantallas, servicio de reproducción, actualizaciones y diagnóstico.
- `core:audio`: preferencias y políticas de audio, lectura de etiquetas y persistencia de la sesión de reproducción.
- `core:library`: exploración de la biblioteca, base de datos Room, colecciones y proveedores de medios.
- `feature:design`: sistema visual, navegación y preferencias de interfaz.
- `feature:components`: componentes compartidos, portadas y filas de pistas.
- `feature:home`, `feature:library`, `feature:player`, `feature:playlists`, `feature:search`, `feature:folders` y `feature:settings`: pantallas y flujos de cada funcionalidad.
- `feature:cast`, `feature:audiobooks` y `feature:wear`: módulos adicionales cuya integración debe considerarse en desarrollo.

Tecnologías principales:
- Kotlin 2.2.20 y Java 17.
- Android Gradle Plugin 8.13.2.
- Jetpack Compose y Material 3.
- AndroidX Media3 / ExoPlayer 1.8.0 y MediaSession.
- Room 2.7.2 y DataStore.
- Hilt 2.57.1 y WorkManager.
- Haze para efectos visuales translúcidos.

## Requisitos y compilación

- Android 8.1 o superior (API 27+).
- JDK 17.
- Android SDK 36 para compilar el proyecto.
- Gradle Wrapper incluido en el repositorio.

En Linux o macOS:

```bash
./gradlew testDebugUnitTest
./gradlew :app:assembleDebug
```

En Windows:

```bat
gradlew.bat testDebugUnitTest
gradlew.bat :app:assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`.

## Versiones y GitHub Actions

El flujo `.github/workflows/android.yml` ejecuta las pruebas unitarias y compila el APK de depuración en los eventos configurados para `main`, solicitudes de integración y ejecución manual. En ejecuciones de publicación sobre `main`, también compila el APK Release, verifica su firma y publica el archivo en [GitHub Releases](https://github.com/candidohernandez148-spec/M-sica/releases).

Para firmar y publicar una versión Release, el repositorio necesita los secretos:
- `KEYSTORE_BASE64`: almacén de claves JKS codificado en Base64.
- `KEYSTORE_PASSWORD`: contraseña del almacén.
- `KEY_ALIAS`: alias de la clave; el flujo usa el valor predeterminado configurado si no se define.
- `KEY_PASSWORD`: contraseña de la clave; puede coincidir con la del almacén.

El flujo calcula el nombre y código de versión a partir del número de commits. La firma debe mantenerse entre versiones para que Android permita actualizar una instalación existente sin desinstalarla.

## Repositorio y colaboración

- Código fuente: [GitHub](https://github.com/candidohernandez148-spec/M-sica)
- Versiones: [GitHub Releases](https://github.com/candidohernandez148-spec/M-sica/releases)
- Compilaciones y pruebas: [GitHub Actions](https://github.com/candidohernandez148-spec/M-sica/actions)

Para reportar un problema o proponer una mejora, utiliza la sección Issues del repositorio e incluye, cuando sea posible, el modelo del dispositivo, versión de Android, versión de Música y los pasos para reproducir el problema.
