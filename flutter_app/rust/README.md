# Motor Rust

Biblioteca nativa Android (`cdylib`) conectada desde Dart mediante FFI.

La versión **0.5.0** analiza los campos Vorbis Comment usados por la biblioteca local y extrae letras incrustadas:

- Extrae título, artista, álbum, artista del álbum, fecha/año, género, pista/disco, compositor, letrista, letras, comentario, sello, copyright, BPM, catálogo, código de barras e ISRC.
- La integración Flutter solicita los metadatos FLAC a través del acceso SAF de Android y entrega el bloque a Rust durante el escaneo, en lotes de hasta tres archivos.
- Los valores válidos de Rust actualizan el catálogo local; los valores de Android se conservan como alternativa cuando Rust no está disponible o el bloque está dañado.
- Los metadatos se vuelven a analizar con Rust cuando el archivo FLAC se detecta como nuevo o modificado, no en cada apertura de la biblioteca.
- Busca las letras preferidas en una sola pasada por el bloque de comentarios.
- Valida los límites y longitudes de los bloques antes de leerlos.
- La caché LRU compara los bytes exactos de los metadatos, no solo un hash, para evitar que una colisión entregue letras de otra pista.
- La caché está limitada a 64 entradas y 512 KiB en total, contando tanto las claves de metadatos como las letras. Solo almacena entradas individuales cuando cada parte ocupa como máximo 64 KiB.
- La interfaz FFI informa primero del tamaño requerido y copia únicamente cuando el búfer proporcionado tiene capacidad suficiente.

Rust se ocupa exclusivamente del análisis de metadatos FLAC y de las letras embebidas. **No decodifica ni reproduce audio**: la reproducción continúa a cargo de Media3/ExoPlayer y de los decodificadores disponibles en Android.

**Importante:** detectar un archivo no garantiza que el dispositivo pueda reproducirlo. ALAC y AIFF/AIF requieren una extensión de decodificación adicional antes de anunciarse como formatos reproducibles.
