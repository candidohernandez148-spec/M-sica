# Actualizaciones automáticas de Música

Música consulta las versiones estables publicadas en GitHub Releases al iniciar y, después, aproximadamente cada 24 horas cuando Android dispone de conexión. La consulta y descarga se ejecutan en segundo plano. La biblioteca local no se envía ni se modifica.

## Publicar una actualización

1. Genera el APK **release** de Música.
2. Fírmalo con el mismo archivo de clave y certificado que se usó para firmar la versión instalada. No cambies el `applicationId` (`com.musicaplayer`).
3. Incrementa `versionCode` respecto a la versión anterior y asigna el nuevo `versionName`.
4. Crea un GitHub Release estable (no prerelease) en este repositorio.
5. Adjunta un único APK firmado. Se recomienda llamarlo `musica.apk` o incluir `universal` en el nombre. Si adjuntas varios APK, el universal debe identificarse claramente.
6. Publica el Release.

El actualizador compara el paquete y el número de versión, comprueba que el certificado de firma coincide con el de la aplicación instalada y, si GitHub proporciona el digest SHA-256 del recurso, también lo valida. Solo entonces deja el APK disponible para instalar.

## Qué sucede en el teléfono

- La descarga se realiza solo desde GitHub Releases y únicamente cuando hay una versión estable más reciente.
- Cuando termina, Música muestra el aviso al estar abierta.
- Android solicita la confirmación final de instalación. Si es la primera vez, quizá debas permitir a Música instalar aplicaciones desde esa fuente en Ajustes.
- La actualización conserva los datos privados de la app, la base Room y los permisos SAF siempre que el APK use la misma firma y el mismo identificador de aplicación.

Android no permite que una aplicación normal se instale a sí misma silenciosamente. La confirmación del sistema es obligatoria.
