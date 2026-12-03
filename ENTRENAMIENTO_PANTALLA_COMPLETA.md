# Nuevo modo de entrenamiento

- La sesión activa ocupa toda la pantalla y oculta temporalmente las barras del sistema y la navegación inferior.
- La vista usa segmentos de progreso en la parte superior, temporizador circular, fase actual, ronda y controles de pausa/finalización.
- `WorkoutForegroundService` mantiene un servicio en primer plano y un `PARTIAL_WAKE_LOCK` mientras el cronómetro está activo, para que el proceso pueda continuar contando con la pantalla apagada.
- Al cambiar entre trabajo y descanso se publica una notificación de alta prioridad en el canal `Cambios de ejercicio`, configurado con sonido y vibración.
- Pausar libera el servicio y reanudar vuelve a iniciarlo; finalizar o reiniciar lo detiene.

## Permisos y comportamiento

Se declaran `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` y `WAKE_LOCK`. Android 13 o posterior requiere que el usuario permita notificaciones para ver los avisos. El usuario también puede silenciar el canal desde los ajustes de notificaciones del sistema.

El servicio usa el tipo `dataSync` por compatibilidad con el target SDK actual y tiene el límite de duración de los servicios de ese tipo en las versiones recientes de Android. Está pensado para sesiones normales, no para mantener cronómetros indefinidos. El cronómetro continúa durante el bloqueo normal de pantalla; forzar la detención de la app, reiniciar el teléfono o que el sistema termine el proceso no está cubierto por esta implementación.
