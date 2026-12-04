# música

música es un reproductor Android centrado en una biblioteca de audio local, con una experiencia visual inspirada en los patrones de navegación y reproducción de Spotify y adaptada íntegramente a archivos del usuario. La nueva arquitectura integra tres tecnologías:

- **Flutter / Dart:** interfaz, navegación, Inicio, Buscar, Biblioteca, Ajustes y mini reproductor.
- **Kotlin / Android:** acceso a carpetas mediante Storage Access Framework (SAF), lectura local de pistas y reproducción Media3/ExoPlayer mediante un servicio Android.
- **Rust:** motor nativo para analizar metadatos FLAC y ejecutar procesamiento de biblioteca mediante FFI.

## Estado de la migración

La rama de migración incorpora una nueva aplicación Flutter, el puente Flutter-Kotlin, la selección persistente de carpeta, el escaneo recursivo de archivos de audio y un servicio de reproducción Media3. El motor Rust analiza bloques Vorbis Comments de FLAC y extrae letras incrustadas sin leer el flujo de audio. La biblioteca local conserva una caché incremental por URI, tamaño y fecha de modificación; los favoritos y las listas personalizadas se guardan en el dispositivo. La cola local de reproducción está acotada para reducir el consumo de memoria y las carátulas incrustadas se redimensionan y almacenan en caché. La migración funcional de todas las capacidades avanzadas de la aplicación anterior sigue en curso y debe verificarse antes de considerarlas terminadas.

## Experiencia de usuario

La interfaz se organiza alrededor de Inicio, Buscar, Biblioteca y Ajustes, con acceso persistente al minirreproductor y una vista de reproducción ampliada. El lenguaje visual usa una base oscura, tarjetas compactas, carátulas, colecciones horizontales, accesos rápidos y controles de reproducción consistentes. La identidad, el nombre y los recursos gráficos pertenecen a Música; no se utilizan logotipos ni activos de Spotify.

## Principios y alcance

- Biblioteca local limitada exclusivamente a la carpeta elegida por el usuario, incluida tarjeta SD cuando Android permite el acceso SAF; no se mezcla con otras ubicaciones.
- Reproducción sin conexión; no se cargan archivos de audio a servidores.
- Formatos detectados actualmente por el escáner: FLAC, MP3, ALAC (normalmente en contenedor M4A), WAV, OGG, OPUS, M4A, AAC y AIFF/AIF. La reproducción efectiva depende del decodificador disponible en el dispositivo.
- Sin cuentas, anuncios, streaming, descargas de música, listas M3U/M3U8 ni letras LRC externas.
- Las letras se muestran únicamente cuando están incrustadas en los comentarios FLAC compatibles (`LYRICS` o `UNSYNCEDLYRICS`); no se consultan fuentes externas ni archivos LRC.
- Internet se reservará para funciones complementarias opcionales, nunca como requisito para reproducir música local.

## Arquitectura

- Flutter presenta las pantallas y conserva el estado de navegación.
- Kotlin mantiene permisos SAF, URI persistentes, lectura de metadatos Android y el servicio MediaSession.
- Rust se compila como biblioteca nativa Android (cdylib) y se conecta mediante Dart FFI.
- La comunicación Flutter-Kotlin utiliza MethodChannel.

## Requisitos y compilación

Se requiere Flutter estable, JDK 17, Android SDK/NDK y Rust con targets Android. Desde el directorio flutter_app:

```bash
flutter pub get
flutter analyze
flutter test
cargo test --manifest-path rust/Cargo.toml
cargo install cargo-ndk
cd rust && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../android/app/src/main/jniLibs build --release
flutter build apk --debug
```

GitHub Actions ejecuta las pruebas Rust, análisis y pruebas Flutter, compila la biblioteca Rust para Android y construye el APK de depuración. El APK de esta migración todavía requiere pruebas en dispositivo físico, especialmente selección de carpeta SD, reproducción de FLAC, notificación, controles de bloqueo y consumo de memoria.

## Repositorio

- Código: https://github.com/candidohernandez148-spec/M-sica
- Compilaciones: https://github.com/candidohernandez148-spec/M-sica/actions
- Versiones: https://github.com/candidohernandez148-spec/M-sica/releases
