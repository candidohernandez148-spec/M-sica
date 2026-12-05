# Motor Rust

Biblioteca nativa Android (`cdylib`) conectada desde Dart mediante FFI.

La versión **0.5.0** normaliza los campos Vorbis Comment que Android extrae de los contenedores locales y extrae letras incrustadas:

- Extrae título, artista, álbum, artista del álbum, fecha/año, género, pista/disco, compositor, letrista, letras, comentario, sello, copyright, BPM, catálogo, código de barras e ISRC.
- La integración Flutter solicita bloques de comentarios sintéticos a través de SAF y entrega a Rust los metadatos de FLAC, Ogg Vorbis, Opus y WAV durante el escaneo, en lotes de hasta tres archivos. Android construye esos bloques a partir de los comentarios embebidos sin leer el flujo de audio completo.
- Dart ejecuta cada lote en un isolate de trabajo y carga la biblioteca FFI dentro de ese isolate; no comparte punteros nativos con el isolate de interfaz. Se procesa un lote acotado por isolate para evitar crear uno por cada pista.
- Los valores válidos de Rust actualizan el catálogo local; los valores de Android se conservan como alternativa cuando Rust no está disponible o el bloque está dañado.
- Los metadatos de esos contenedores se vuelven a analizar con Rust cuando el archivo se detecta como nuevo o modificado; el resultado se persiste en las cachés SAF y SQLite.
- Busca las letras preferidas en una sola pasada por el bloque de comentarios.
- Valida los límites y longitudes de los bloques antes de leerlos.
- La caché LRU compara los bytes exactos de los metadatos, no solo un hash, para evitar que una colisión entregue letras de otra pista.
- La caché está limitada a 64 entradas y 512 KiB en total, contando tanto las claves de metadatos como las letras. Solo almacena entradas individuales cuando cada parte ocupa como máximo 64 KiB.
- La interfaz FFI informa primero del tamaño requerido y copia únicamente cuando el búfer proporcionado tiene capacidad suficiente. Dart asigna y libera los búferes con `calloc`; Rust no devuelve cadenas asignadas por su propio allocator, por lo que no hace falta cruzar allocators ni exponer `musica_free_string`.

Rust se ocupa exclusivamente del análisis/normalización de comentarios embebidos y letras. MP3 y AAC con ID3, AIFF/AIF con chunks ID3/texto y formatos MP4 (M4A/ALAC) usan sus lectores específicos de Android más MediaMetadataRetriever como respaldo. Los WAV admiten INFO y Ogg/Opus admiten Vorbis Comment/OpusTags. **No decodifica ni reproduce audio**: la reproducción continúa a cargo de Media3/ExoPlayer y de los decodificadores disponibles en Android.

**Importante:** detectar un archivo no garantiza que el dispositivo pueda reproducirlo. ALAC y AIFF/AIF requieren una extensión de decodificación adicional antes de anunciarse como formatos reproducibles.
