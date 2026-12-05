# música

música es un reproductor Android centrado en una biblioteca de audio local, con una experiencia visual inspirada en los patrones de navegación y reproducción de Spotify y adaptada íntegramente a archivos del usuario. La nueva arquitectura integra tres tecnologías:

- **Flutter / Dart:** interfaz, navegación, Inicio, Buscar, Biblioteca, Ajustes y mini reproductor.
- **Kotlin / Android:** acceso a carpetas mediante Storage Access Framework (SAF), lectura local de pistas y reproducción Media3/ExoPlayer mediante un servicio Android.
- **Rust:** biblioteca nativa mediante FFI para analizar comentarios Vorbis de FLAC y extraer letras incrustadas; no decodifica audio.

## Estado de la migración

La rama de migración incorpora una nueva aplicación Flutter, el puente Flutter-Kotlin, la selección persistente de carpeta, el escaneo recursivo de archivos de audio y un servicio de reproducción Media3. El motor Rust analiza bloques Vorbis Comments de FLAC y extrae letras incrustadas sin leer el flujo de audio. Kotlin combina los tags FLAC con los metadatos de Android y ahora incluye un parser ID3v2 acotado para MP3 (v2.2, v2.3 y v2.4), con lectura de USLT y SYLT para letras incrustadas no sincronizadas y sincronizadas. También conserva ISRC, letras incrustadas sincronizadas/no sincronizadas, compositor, letrista, editorial, sello, copyright, comentarios, número y total de pista/disco, BPM, catálogo, código de barras y el mapa de etiquetas originales. Estos datos se persisten en SQLite junto con la biblioteca. La biblioteca local conserva una caché incremental por URI, tamaño y fecha de modificación; los favoritos y las listas personalizadas se guardan en el dispositivo. La cola local admite la biblioteca o lista completa (sin un límite artificial de 100 canciones) y carga las carátulas de forma diferida para evitar decodificar toda la colección a la vez; las carátulas incrustadas se redimensionan y almacenan en caché. La migración de la experiencia local se está completando en esta rama; el estado final de cada formato y función depende de las pruebas de CI y de dispositivo descritas más abajo.

## Experiencia de usuario

La interfaz se organiza alrededor de Inicio, Buscar, Biblioteca y Ajustes, con acceso persistente al minirreproductor y una vista de reproducción ampliada. El lenguaje visual usa una base oscura, tarjetas compactas, carátulas, colecciones horizontales, accesos rápidos y controles de reproducción consistentes. La identidad, el nombre y los recursos gráficos pertenecen a Música; no se utilizan logotipos ni activos de Spotify.

## Principios y alcance

- Biblioteca local limitada exclusivamente a la carpeta elegida por el usuario, incluida tarjeta SD cuando Android permite el acceso SAF; no se mezcla con otras ubicaciones.
- Reproducción sin conexión; no se cargan archivos de audio a servidores y la aplicación no solicita permiso de Internet.
- Formatos detectados por el escáner: FLAC, MP3, WAV, OGG, OPUS, M4A, AAC y AIFF/AIF; M4A puede contener AAC o ALAC. Media3 utiliza los extractores y decodificadores disponibles en Android para FLAC, MP3, WAV, OGG/Vorbis, OPUS/Ogg, AAC y M4A con AAC. Se integra el decodificador FFmpeg de Media3 para ALAC dentro de M4A. Un extractor propio reproduce AIFF/AIF con PCM entero sin comprimir y AIFC PCM `NONE`, `twos` o `sowt`; 24/32 bits requiere Android 12 o posterior y no incluye códecs AIFC comprimidos. La detección no garantiza reproducción para archivos dañados o variantes no compatibles.
- Sin cuentas, anuncios, streaming, descargas de música, listas M3U/M3U8 ni letras LRC externas.
- En FLAC, las letras se leen desde comentarios Vorbis incrustados (`SYNCEDLYRICS`, `SYNCED LYRICS`, `LYRICS`, `UNSYNCEDLYRICS`). En MP3, el parser ID3v2 lee `USLT` y `SYLT`; las letras sincronizadas se convierten a marcas de tiempo LRC internas y se resaltan durante la reproducción. No se consultan fuentes externas ni se escanean archivos LRC separados. La compatibilidad se debe confirmar con muestras reales en CI y dispositivo.

## Arquitectura

- Flutter presenta las pantallas y conserva el estado de navegación y del minirreproductor.
- Dart → Kotlin utiliza **MethodChannel** para órdenes/consultas; Kotlin → Dart utiliza **EventChannel** para estados y cambios de reproducción emitidos por Media3.
- Kotlin mantiene permisos SAF, URI persistentes, lectura acotada de bloques de metadatos, caché local y el servicio MediaSession/Media3.
- Dart → Rust utiliza **dart:ffi** desde isolates de trabajo; Kotlin y Rust no se llaman directamente. Dart coordina la lectura SAF, el análisis nativo y la actualización de cachés.
- El servicio Android es el único propietario de ExoPlayer; la interfaz Flutter no crea un segundo reproductor. Rust solo analiza metadatos y letras incrustadas.

## Requisitos y compilación

Se requiere Flutter estable, JDK 17, Android SDK/NDK, CMake, Rust con targets Android y FFmpeg 6.0. Para compilar el decodificador Media3 FFmpeg, clona Media3 1.11.1 en `flutter_app/media3`, clona FFmpeg `release/6.0` en `media3/libraries/decoder_ffmpeg/src/main/jni/ffmpeg` y ejecuta el script `build_ffmpeg.sh` con tu NDK y los decodificadores `alac aac mp3 flac opus vorbis`. GitHub Actions automatiza estos pasos.

```bash
cd flutter_app
flutter pub get
flutter analyze
flutter test
cargo test --manifest-path rust/Cargo.toml
cargo install cargo-ndk
cd rust && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../android/app/src/main/jniLibs build --release
flutter build apk --debug
```

GitHub Actions ejecuta pruebas Rust, análisis y pruebas Flutter, pruebas JVM del parser ID3, compila FFmpeg y Rust para Android y construye APK Debug y Release firmado en eventos autorizados. El APK de esta migración todavía requiere pruebas en dispositivo físico, especialmente selección de carpeta SD, reproducción de FLAC, notificación, controles de bloqueo y consumo de memoria.

## Pruebas independientes de biblioteca

Desde `flutter_app`, cada lista y tipo de colección se puede validar sin ejecutar las demás suites:

```bash
flutter test test/library_all_tracks_test.dart
flutter test test/library_favorites_test.dart
flutter test test/library_recents_test.dart
flutter test test/playlist_screen_test.dart
flutter test test/home_albums_test.dart
flutter test test/home_artists_test.dart
flutter test test/artist_collection_detail_test.dart
flutter test test/genre_collection_detail_test.dart
```

Las pruebas de navegación general y accesos directos permanecen separadas. GitHub Actions ejecuta cada archivo como un paso independiente y conserva los diagnósticos de cada suite, para identificar qué lista falla sin mezclar sus resultados. Después se puede ejecutar `flutter test` para validar la suite completa.

## Repositorio

- Código: https://github.com/candidohernandez148-spec/M-sica
- Compilaciones: https://github.com/candidohernandez148-spec/M-sica/actions
- Versiones: https://github.com/candidohernandez148-spec/M-sica/releases
