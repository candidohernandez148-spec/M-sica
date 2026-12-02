# Arquitectura de Música

Música usa una aplicación coordinadora, módulos de dominio y módulos de interfaz independientes.

## Módulos

- `:app`: entrada Android, permisos, ciclo de vida, navegación global, conexión Media3 y coordinación de estados.
- `:core:audio`: motor Media3, servicio en segundo plano, cola, controles y preferencias de audio.
- `:core:library`: acceso local, SAF, MediaStore limitado a la carpeta elegida, persistencia, metadatos y letras incrustadas.
- `:feature:design`: sistema visual compartido, superficies Liquid Glass, colores, animaciones y gestos.
- `:feature:home`: pantalla Inicio y mezclas locales.
- `:feature:library`: carátulas y filas de canciones reutilizables.
- `:feature:search`: campo de búsqueda y resultados de canciones.
- `:feature:folders`: exploración de carpetas y canciones de cada carpeta.
- `:feature:player`: reproductor ampliado y panel de letras.
- `:feature:playlists`: listas locales creadas dentro de la aplicación.
- `:feature:settings`: ajustes de audio, información y comprobación de actualizaciones.

## Reglas

- La biblioteca solo lee la carpeta elegida y conserva el permiso SAF.
- El escaneo incremental no debe borrar la biblioteca ni usar migraciones destructivas.
- No combinar fuentes de escaneo que creen entradas duplicadas.
- Metadatos, carátulas y letras se leen localmente; no buscar archivos externos `.lrc`.
- No añadir descargas de música ni importación/exportación M3U.
- Internet se limita a comprobar y obtener actualizaciones de la aplicación.

## Validación

El workflow Android debe ejecutar pruebas unitarias y compilar APK debug y release. Los permisos SD, audio cableado/Bluetooth, notificación y pantalla bloqueada requieren validación en dispositivo real.