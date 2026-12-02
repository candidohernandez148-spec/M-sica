# Arquitectura de Música

Música usa una arquitectura Feature-First para Android con Jetpack Compose, Media3/ExoPlayer y MediaSession.

## Módulos

- `:app`: entrada Android, permisos, ciclo de vida, navegación global y wiring de Hilt.
- `:core:audio`: preferencias y diagnósticos de audio, estado persistido de reproducción y orden de la cola.
- `:core:library`: catálogo local con Room, escaneo MediaStore/SAF y abstracciones multi-fuente.
- `:feature:design`: sistema visual compartido (temas, superficies, navegación y motion).
- `:feature:components`: componentes Compose reutilizables de biblioteca; depende de `:core:library` y `:feature:design`.
- `:feature:home`: pantalla de inicio y recomendaciones.
- `:feature:library`: exploración de canciones, álbumes, artistas, géneros y favoritos.
- `:feature:player`: mini-player, now playing y cola.
- `:feature:playlists`: listas de reproducción locales.
- `:feature:search`: búsqueda de biblioteca.
- `:feature:settings`: ajustes de audio y aplicación.
- `:feature:folders`: navegación por carpetas.
- `:feature:cast`: base para reproducción remota y sesiones de casting.
- `:feature:audiobooks`: base para flujos de audiolibros.
- `:feature:wear`: base para controles Wear.

## Capa de servicios (`app/src/main/java/com/musicaplayer/services`)

- `audio_handler/MusicaAudioHandler`: operaciones de reproducción sobre `Player`.
- `media_provider_manager/MediaProviderManager`: orquesta proveedores, refresco y catálogo por fuente.
- `cache_manager/MediaCacheManager`: caché en memoria por proveedor.
- `eq_engine/EqEngine`: normalización de presets y bandas del ecualizador.
- `di/MultiSourceServicesModule`: registro de dependencias con Hilt.

## Biblioteca local (Dart)

- `lib/library_models.dart`: `Song`, `Album`, `Artist`, `Genre`, `Composer`, `Audiobook`.
- `lib/media_library_service.dart`: escaneo incremental (interno + SD), metadatos y portadas vía canal `musica/media_library`, agrupación, modo carpetas (`browse`), actualización manual (`updateLibrary`) y automática (canal `musica/media_library/changes`), y audiolibros con velocidad, tono y punto de reanudación.

- `lib/smart_filter_engine.dart`: reglas combinables (AND/OR anidadas) por artista, álbum, género, estilo, compositor, año, rating, "me gusta", reproducciones y fecha de escucha; smart playlists (JSON en `playlists.smartRulesJson`), mezclas personales, Instant Mix, Smart Queue, Smart Flow y estadísticas de escucha. Pruebas: `dart run test/smart_filter_engine_test.dart`.
- Room (v13, `LibraryCollectionsRepository`): playlists con descripción/portada/orden, `track_ratings` (1-5) y `play_events` (historial).

## Abstracción multi-fuente

`MediaProvider` define una interfaz común para todas las fuentes. Implementaciones incluidas:

- `LocalProvider` (MediaStore/SAF en dispositivo)
- `PlexProvider`, `JellyfinProvider`, `SubsonicProvider` (REST)
- `SmbProvider`, `WebDavProvider` (NAS)
- `CloudProvider` para Google Drive, OneDrive y Dropbox

Cada proveedor retorna `ProviderScanResult` con `ProviderTrack` normalizado para mantener una cola unificada en Media3.

## Reglas

- Room mantiene persistencia local del catálogo y metadatos de reproducción.
- Los permisos de audio se solicitan en runtime antes de escanear MediaStore.
- Las features consumen UI compartida de `:feature:components` para evitar dependencias cruzadas.
- El contrato `MediaProvider` desacopla fuentes remotas/locales de la UI y del reproductor.
- La sesión de reproducción siempre se controla mediante MediaSession.

## Validación

El workflow Android ejecuta pruebas unitarias y compila APK debug/release. Validar en dispositivo real permisos, controles de notificación, audio cableado/Bluetooth y sesión en segundo plano.
