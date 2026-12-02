# Arquitectura de Música

Música usa una aplicación coordinadora, módulos de dominio y módulos de interfaz independientes.

## Módulos

- `:app`: entrada Android, permisos, ciclo de vida, navegación global, conexión Media3 y coordinación de estados.
- `:core:audio`: motor Media3, servicio en segundo plano, cola, controles y preferencias de audio.
- `:core:library`: acceso local, SAF, MediaStore limitado a la carpeta elegida, persistencia, metadatos, letras incrustadas e historial local de escucha.
- `:feature:design`: sistema visual compartido, superficies Liquid Glass, colores, animaciones, navegación inferior y gestos.
- `:feature:components`: componentes Compose reutilizables de biblioteca, como filas de pistas y carátulas; depende de core y diseño, no de otras features.
- `:feature:home`: pantalla Inicio, recomendaciones y mezclas locales.
- `:feature:library`: exploración de categorías, álbumes, artistas, géneros y favoritos, además de carátulas y filas reutilizables.
- `:feature:search`: campo de búsqueda y resultados de canciones.
- `:feature:folders`: exploración de carpetas y canciones de cada carpeta.
- `:feature:player`: minirreproductor, reproductor ampliado, transiciones compartidas de portada y panel de letras.
- `:feature:playlists`: listas locales creadas dentro de la aplicación.
- `:feature:settings`: ajustes de audio, información y comprobación de actualizaciones.

## Reglas

- La biblioteca solo lee la carpeta elegida y conserva el permiso SAF.
- El escaneo incremental no debe borrar la biblioteca ni usar migraciones destructivas.
- No combinar fuentes de escaneo que creen entradas duplicadas.
- Metadatos, carátulas y letras se leen localmente; no buscar archivos externos `.lrc`.
- No añadir descargas de música ni importación/exportación M3U.
- Internet se limita a comprobar y obtener actualizaciones de la aplicación.
- Las animaciones deben ser breves y no mantener trabajo gráfico continuo cuando la interfaz está inactiva.
- Las features consumen componentes compartidos desde `:feature:components` y evitan depender unas de otras para UI reutilizable.
- El color del fondo del reproductor se extrae de carátulas reducidas; no decodificar imágenes originales a resolución completa para fondos.

## Validación

El workflow Android debe ejecutar pruebas unitarias y compilar APK debug y release. Los permisos SD, audio cableado/Bluetooth, notificación y pantalla bloqueada requieren validación en dispositivo real.