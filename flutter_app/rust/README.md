# Motor Rust

Biblioteca nativa Android (`cdylib`) conectada desde Dart mediante FFI.

Actualmente analiza bloques Vorbis Comment de FLAC, cuenta comentarios y extrae campos incrustados como `LYRICS` / `UNSYNCEDLYRICS`, incluyendo variantes de idioma. El parser valida longitudes y límites antes de leer y no necesita cargar ni decodificar el flujo de audio. Kotlin usa esos comentarios para completar los metadatos locales cuando el extractor Android no devuelve todos los tags.

**Importante:** Rust todavía no decodifica audio. La reproducción está a cargo de Media3/ExoPlayer y de los decodificadores del dispositivo. ALAC y AIFF/AIF requieren una extensión de decodificación adicional antes de poder anunciarse como formatos reproducibles.
