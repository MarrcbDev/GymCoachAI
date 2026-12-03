# Cambios de cuenta y Wear OS

## Cierre de sesión

- Cierra Firebase Auth.
- Limpia Room: perfil, chat, rutinas, recordatorios, sesiones, condiciones de salud y mapeos de sincronización.
- Elimina fotos de perfil locales, la base heredada `fitness_app.db`, claves API cifradas y preferencias locales vinculadas a la cuenta.
- Limpia el resumen local recibido desde Wear OS y cancela las alarmas guardadas.
- La app vuelve al flujo de bienvenida/inicio de sesión. Los datos remotos de Firebase se conservan para el próximo inicio de sesión.

## Eliminación de cuenta

- Solicita reautenticación: contraseña para cuentas de correo o verificación de Google para cuentas Google.
- Borra las subcolecciones `routines`, `reminders`, `sessions` y, si el consentimiento médico está activo, `health_conditions`.
- Borra el documento raíz `users/{uid}`, elimina el usuario de Firebase Auth y limpia los datos locales.
- Si falla la eliminación remota, no informa éxito ni reanuda la sincronización si ya comenzó el borrado, para evitar recrear documentos eliminados.

**Importante:** después de publicar estos cambios, despliega también las reglas actualizadas de `firestore.rules`. Ahora permiten al propietario eliminar su documento de usuario y borrar sus documentos de salud incluso al retirar el consentimiento.

## Wear OS

- Ajustes incluye una pantalla de conexión que consulta periódicamente los nodos conectados mediante Wearable Data Layer.
- Muestra nombre/estado del reloj, permite actualizar el estado y abrir la aplicación Wear OS (o los ajustes Bluetooth si no está instalada).
- La pantalla no sustituye el emparejamiento del sistema: el usuario debe vincular el reloj desde Wear OS/Bluetooth. La sincronización de entrenamientos sigue llegando mediante el listener existente.

## Validación

Se verificó la estructura XML del manifiesto y el balance estructural de los archivos Kotlin modificados. No se ejecutó una compilación Gradle en este entorno: el ZIP de origen no incluye `gradlew` ni el wrapper JAR, y no hay una instalación local de Gradle. El workflow existente de GitHub Actions compila `:app:assembleDebug` y `:wear:assembleDebug`.
