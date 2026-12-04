# Motor Rust

Biblioteca nativa Android (`cdylib`) conectada desde Dart mediante FFI.

Actualmente analiza bloques Vorbis Comment de FLAC, cuenta comentarios y extrae campos incrustados como `LYRICS` / `UNSYNCEDLYRICS`, incluyendo variantes de idioma. La versión 0.2.0 incorporó extracción de letras en una sola pasada. La versión 0.3.0 añadió una caché LRU nativa de letras limitada a 64 entradas y 512 KiB, con entradas individuales de hasta 64 KiB. Las llamadas FFI consultan primero el tamaño requerido y solo reservan el búfer exacto, evitando reservas grandes innecesarias. La versión 0.5.0 mantiene el motor nativo de letras y acompaña las mejoras de cola de reproducción, coordinación de carátulas y rendimiento implementadas en Flutter. El parser valida longitudes y límites antes de leer y no necesita cargar ni decodificar el flujo de audio. Kotlin usa esos comentarios para completar los metadatos locales cuando el extractor Android no devuelve todos los tags.

**Importante:** Rust todavía no decodifica audio. La reproducción está a cargo de Media3/ExoPlayer y de los decodificadores del dispositivo. ALAC y AIFF/AIF requieren una extensión de decodificación adicional antes de poder anunciarse como formatos reproducibles.
