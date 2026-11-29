# Música

Reproductor de música local para Android, desarrollado con Kotlin, Jetpack Compose y AndroidX Media3.

## Formatos admitidos

- FLAC
- ALAC en contenedor M4A (la decodificación depende del soporte del dispositivo)
- WAV
- OGG
- OPUS

MP3 está excluido: no se añade a la biblioteca ni a la cola de reproducción.

## Funciones implementadas

- Selección recursiva de carpetas con Storage Access Framework (SAF), sin MediaStore.
- Biblioteca local Room con álbumes, artistas, pistas y playlists persistentes.
- Metadatos y carátulas incrustadas mediante MediaMetadataRetriever.
- Color de acento de la interfaz extraído de la carátula actual, con fallback Material You del sistema.
- Letras incrustadas en comentarios Vorbis de FLAC.
- ReplayGain por pista desde `REPLAYGAIN_TRACK_GAIN` en FLAC.
- Ecualizador con diez controles, presets Plano/Rock/Pop/Jazz/Clásico/Bass Boost y persistencia local. La cantidad real de bandas aplicables depende del efecto de audio del dispositivo.
- Reproducción en segundo plano mediante Media3 `MediaSessionService`, notificación y controles del sistema.
- Pausa al desconectar audífonos o cambiar a una salida de audio ruidosa.
- Aleatorio, repetición, velocidad de reproducción y temporizador de sueño gestionado por el servicio.
- Sin permisos de Internet, anuncios, cuentas ni servicios remotos.
- Android 8.1 (API 27) o superior.

## Diagnóstico de salida de audio

- Diagnóstico de salida en tiempo real: dispositivos previstos por Android para audio multimedia (API 33+) o dispositivos conectados, frecuencias y formatos PCM declarados por el endpoint. Esta información describe capacidades, no confirma el formato de la pista que está saliendo.

En Android 13 o superior se consulta la ruta prevista para atributos de música y se actualiza al conectar o desconectar salidas. En versiones anteriores se muestran los dispositivos de salida conectados. Android no ofrece a esta implementación Media3 una confirmación universal del formato PCM que está llegando físicamente a los audífonos.

## Nota para Samsung Galaxy A34 5G

La ficha oficial de Samsung México especifica USB Tipo-C (USB 2.0), Bluetooth 5.3 y auriculares USB-C. La app está orientada a audífonos cableados USB-C y audífonos Bluetooth; no requiere un DAC externo. En Bluetooth, la calidad depende del códec y del modo de transmisión negociados con los audífonos, por lo que no debe considerarse bit-perfect.

Referencia del fabricante: https://www.samsung.com/mx/smartphones/galaxy-a/galaxy-a34-5g-awesome-graphite-256gb-sm-a346mzkfltm/

## Calidad de audio y bit-perfect

La app detecta la profundidad y frecuencia de origen cuando Android expone esos metadatos, incluidos archivos de 16 y 24 bits. Los modos Bit-perfect automático y Calidad original desactivan el ecualizador, ReplayGain y los cambios de velocidad. El modo Compatibilidad permite esos efectos.

**Importante:** Media3 sobre la ruta estándar de Android no garantiza por sí solo salida bit-perfect. El mezclador del sistema, el controlador y la conexión USB-C o Bluetooth pueden convertir, comprimir o remuestrear la señal. La app presenta Bit-perfect automático como un modo experimental que desactiva los efectos de la app, no como una certificación. La pantalla de diagnóstico informa capacidades declaradas del dispositivo y la ruta prevista por Android; no demuestra que la pista se esté transmitiendo a su frecuencia y profundidad originales. Para confirmar la salida 16/24-bit y la frecuencia original se necesita validar el hardware y la ruta de audio reales.

## Gapless

La cola mantiene la reproducción continua entre elementos y no solicita pausas al final de cada pista. La continuidad sin silencio debe comprobarse con archivos de prueba y dispositivos reales; depende del decodificador, los metadatos de delay/padding y la ruta de salida.

## Compilar

Requiere JDK 17 y Gradle 8.13.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

GitHub Actions compila la APK de depuración, ejecuta pruebas unitarias y publica el artefacto cuando ambas tareas terminan correctamente.

## Verificación pendiente en hardware

- Confirmar gapless real con pares de pistas sin silencio entre ellas.
- Comprobar reproducción con audífonos USB-C y Bluetooth en el Galaxy A34 5G; confirmar qué información de formato expone Android para cada ruta.
- Comprobar decodificación ALAC en los dispositivos objetivo.
- Verificar que el ecualizador del dispositivo aplique los diez controles con la respuesta esperada.
## UX y biblioteca (revisión de estabilidad)

- La navegación separa Inicio, Biblioteca y Sonido; cada pantalla puede desplazarse sin comprimir la pantalla de reproducción.
- Las listas de álbumes se agrupan por artista del álbum + título para evitar fusionar discos distintos que comparten nombre.
- El escáner SAF recorre carpetas en segundo plano de la interfaz, escribe por lotes y reconcilia archivos eliminados solo después de completar el recorrido.
- La reconciliación usa marcas de tiempo por escaneo para evitar consultas SQLite `IN` con miles de parámetros.
- La biblioteca conserva número de disco y pista para ordenar álbumes según sus etiquetas cuando están disponibles.
- La base Room migra de versión 2 a 3 sin borrar la biblioteca existente.
