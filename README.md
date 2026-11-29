# Música

Reproductor de música local para Android, desarrollado con Kotlin, Jetpack Compose y AndroidX Media3.

## Base actual

**Formatos admitidos:** FLAC, ALAC/M4A, WAV, OGG y OPUS. MP3 no forma parte del reproductor.

- Reproducción local mediante URI del Storage Access Framework.
- Sesión multimedia Media3 para notificación y controles del sistema.
- Audio en segundo plano mediante `MediaSessionService`.
- Pausa al desconectar audífonos o cambiar a una salida de audio ruidosa.
- Lectura de metadatos y carátula incrustada con `MediaMetadataRetriever`.
- Lectura de letras incrustadas en comentarios Vorbis de archivos FLAC.
- Preferencia de calidad persistida con DataStore: Bit-perfect automático, Calidad original y Compatibilidad.
- Android 8.1 (API 27) o superior.
- Sin permisos de Internet, anuncios, cuentas ni servicios remotos.

## Calidad de audio y bit-perfect

La aplicación identifica la profundidad de bits y la frecuencia de muestreo cuando Android expone esos metadatos, incluidos archivos de 16-bit y 24-bit. El modo **Bit-perfect automático** evita habilitar procesamiento de señal dentro de la política de la aplicación y solicita conservar la señal original.

**Importante:** Media3 sobre la ruta de audio estándar de Android no puede garantizar por sí solo una salida bit-perfect. El mezclador del sistema, el controlador, el DAC y la conexión pueden convertir la señal. La interfaz lo indica como una preferencia solicitada, no como una certificación de salida. Para confirmar bit-perfect se requiere una ruta compatible y validación del hardware externo.

Los modos de calidad son:
- **Bit-perfect automático:** preferencia de señal sin efectos; no garantiza que Android no remuestree.
- **Calidad original:** prioriza conservar el formato de origen.
- **Compatibilidad:** permite procesamiento adicional en futuras funciones de audio.

## Formatos

La compatibilidad efectiva depende de los decodificadores disponibles en la versión de Android y en Media3. FLAC, MP3, WAV, OGG y OPUS dependen de la compatibilidad del dispositivo; ALAC requiere comprobar/añadir un decodificador específico cuando el dispositivo no lo proporcione.

## Compilar

Requiere JDK 17 y Gradle 8.13.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

GitHub Actions compila la APK de depuración, ejecuta las pruebas unitarias y publica el artefacto cuando ambas tareas terminan correctamente.

## Próximas áreas de implementación

- Escaneo recursivo de carpetas SAF y biblioteca persistente Room.
- Organización por álbum, artista y pista.
- Controles completos de Now Playing, repetición y aleatorio.
- Ecualizador de 10 bandas y presets; ReplayGain para FLAC; temporizador de sueño y velocidad.
- Verificación de gapless y rutas de salida de alta resolución en hardware real.
