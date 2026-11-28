# Modelos de IA y propuestas interactivas

## Modelos

La lista local ahora filtra modelos de embeddings, moderación, generación de imágenes, vídeo, audio, TTS, transcripción, tiempo real y tareas especializadas.

- Gemini: modelos generales actuales `gemini-4-*`, `gemini-3.8-flash` y `gemini-3.5-flash-lite`.
- Claude: modelos conversacionales Claude Opus/Sonnet 4.x y 5.x, y Haiku 4.5/5.x.
- Los demás proveedores conservan sus modelos conversacionales y excluyen IDs que claramente son para tareas especializadas.

El modelo predeterminado de Gemini es `gemini-3.8-flash`; el de Claude es `claude-haiku-5-5`. Los modelos retirados que estuvieran guardados en preferencias se reemplazan por el predeterminado del proveedor.

## Gemini: error de conexión

`Failed to connect to generativelanguage.googleapis.com/...:443` es un fallo de conexión HTTPS, no una respuesta HTTP de Gemini ni un rechazo del ID del modelo. Probar otra red, DNS privado Automático y desactivar VPN/bloqueadores permite aislar la causa. El código ahora muestra un mensaje de diagnóstico más claro.

## Claude: acciones interactivas

La integración de Claude ahora declara la herramienta `gymcoach_reply` con el esquema de respuesta de GymCoachAI. Cuando Claude devuelve un bloque `tool_use`, la app convierte su `input` estructurado al formato que ya procesa `AiAssistant`, para mostrar las propuestas y sus botones. Las acciones solo se ejecutan después de que el usuario pulse el botón de propuesta.

Si el modelo decide responder solo con texto, no se inventan botones ni acciones.
