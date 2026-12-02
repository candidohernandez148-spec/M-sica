# Música

**Música** es un reproductor de audio para Android centrado en la biblioteca local del usuario. Está desarrollado de forma nativa con Kotlin y Jetpack Compose, con una arquitectura modular que separa el reproductor, la biblioteca y las pantallas de la aplicación.

## Características

- Biblioteca local a partir de una carpeta elegida por el usuario mediante el selector de carpetas de Android (Storage Access Framework).
- Lectura recursiva de la carpeta autorizada y persistencia del permiso para conservar el acceso entre aperturas.
- Catálogo local con Room, evitando duplicados y conservando la biblioteca indexada cuando un escaneo no devuelve resultados.
- Reproducción con AndroidX Media3 / ExoPlayer y controles de sesión multimedia para la reproducción en segundo plano.
- Lectura de etiquetas, información técnica, portada y letras cuando están incrustadas en los archivos de audio.
- Organización de la colección por canciones, álbumes, artistas, carpetas, favoritos y listas de reproducción.
- Interfaz adaptable desarrollada con Jetpack Compose.

La aplicación está pensada para escuchar archivos del propio dispositivo. No requiere una cuenta ni un servicio de streaming; la conexión se utiliza para las funciones de comprobación y obtención de actualizaciones.

## Plataforma y tecnologías

| Elemento | Tecnología |
|---|---|
| Lenguaje | Kotlin |
| Interfaz | Jetpack Compose y Material 3 |
| Motor de audio | AndroidX Media3 / ExoPlayer |
| Reproducción en segundo plano | MediaSession / servicio multimedia |
| Biblioteca local | Room |
| Acceso a carpetas | Storage Access Framework (SAF) |
| Inyección de dependencias | Hilt |
| Versión mínima | Android 8.1 (API 27) |
| SDK de compilación | Android API 36 |
| Java | JDK 17 |

## Estructura del proyecto

El proyecto utiliza una arquitectura modular organizada por responsabilidades:

- `app`: punto de entrada, navegación y composición de la aplicación.
- `core/audio`: políticas y utilidades relacionadas con formatos y metadatos de audio.
- `core/library`: catálogo local, escaneo de carpetas y persistencia de la biblioteca.
- `feature/design`: tema, colores y componentes visuales compartidos.
- `feature/components`: componentes reutilizables de interfaz.
- `feature/home`, `feature/library`, `feature/folders`, `feature/player`, `feature/playlists`, `feature/search` y `feature/settings`: pantallas y flujos de la aplicación.
- `feature/cast`, `feature/audiobooks` y `feature/wear`: módulos adicionales del proyecto cuya disponibilidad funcional depende de su integración actual.

## Biblioteca y privacidad

- Música solo accede a la carpeta que el usuario selecciona y autoriza.
- El permiso de acceso a esa carpeta se conserva mediante SAF cuando Android y el proveedor de almacenamiento lo permiten.
- La información de la biblioteca y las preferencias se almacenan localmente.
- No se necesita una cuenta para reproducir la colección local.

## Compilar desde el código fuente

Requisitos: Android SDK, JDK 17 y el Gradle Wrapper incluido en el repositorio.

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

El APK de depuración se genera en:

`app/build/outputs/apk/debug/app-debug.apk`

## Versiones Release

El workflow de GitHub Actions ejecuta las pruebas y compila la aplicación. Cuando los cambios llegan a `main`, también puede generar el APK Release firmado y publicarlo en [GitHub Releases](https://github.com/candidohernandez148-spec/M-sica/releases), siempre que la compilación y la verificación de firma terminen correctamente.

La publicación automatizada utiliza estos secretos del repositorio:

- `KEYSTORE_BASE64`: almacén de claves codificado en Base64.
- `KEYSTORE_PASSWORD`: contraseña del almacén.
- `KEY_ALIAS`: alias de la clave.
- `KEY_PASSWORD`: contraseña de la clave.

La clave privada no debe guardarse en el repositorio. Conserva una copia segura del almacén y sus contraseñas: las actualizaciones instaladas sobre una versión anterior deben estar firmadas con el mismo certificado.

## Estado del proyecto

El desarrollo continúa. Las funciones y compatibilidad deben considerarse sujetas a validación en dispositivos Android reales. En particular, la continuidad gapless, la ruta de audio y la reproducción sin interrupciones pueden variar según el dispositivo, la versión de Android, el códec y la salida de audio; no se garantiza reproducción bit-perfect en todos los equipos.

## Licencia

Consulta los avisos y licencias de las dependencias de terceros que se distribuyen con sus respectivos proyectos. Este repositorio no declara afiliación ni dependencia con otros reproductores.
