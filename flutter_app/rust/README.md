# Motor Rust

Biblioteca nativa Android (`cdylib`) conectada desde Dart mediante FFI.

La versión **0.5.0** refuerza el análisis de bloques Vorbis Comment de FLAC y la extracción de letras incrustadas:

- Cuenta comentarios y extrae campos como `LYRICS`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS` y variantes con idioma.
- Busca las letras preferidas en una sola pasada por el bloque de comentarios.
- Valida los límites y longitudes de los bloques antes de leerlos.
- La caché LRU compara los bytes exactos de los metadatos, no solo un hash, para evitar que una colisión entregue letras de otra pista.
- La caché está limitada a 64 entradas y 512 KiB en total, contando tanto las claves de metadatos como las letras. Solo almacena entradas individuales cuando cada parte ocupa como máximo 64 KiB.
- La interfaz FFI informa primero del tamaño requerido y copia únicamente cuando el búfer proporcionado tiene capacidad suficiente.

Rust se ocupa exclusivamente del análisis de metadatos FLAC y de las letras embebidas. **No decodifica ni reproduce audio**: la reproducción continúa a cargo de Media3/ExoPlayer y de los decodificadores disponibles en Android.

**Importante:** detectar un archivo no garantiza que el dispositivo pueda reproducirlo. ALAC y AIFF/AIF requieren una extensión de decodificación adicional antes de anunciarse como formatos reproducibles.
