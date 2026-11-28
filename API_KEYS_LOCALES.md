# API Keys locales (BYOK)

GymCoachAI mantiene sin cambios el servicio incluido: las cuentas registradas usan el Cloudflare Worker, con límite diario de 20 mensajes. En ese modo, el texto nuevo está limitado a 150 caracteres tanto en la interfaz como en el Worker.

Si el usuario selecciona **Mi API Key**, la llamada sale directamente del dispositivo al proveedor elegido. La clave se cifra con Android Keystore y se guarda en `secure_settings`; no se envía a Firebase, Firestore ni Cloudflare. Los mensajes enviados a un proveedor externo sí se comparten con ese proveedor para generar la respuesta, según sus propias condiciones de servicio.

Proveedores incluidos:
- OpenAI (Chat Completions)
- Anthropic Claude (Messages API)
- Google Gemini (Generative Language API)
- DeepSeek (API compatible con OpenAI)
- OpenRouter (API compatible con OpenAI)
- Groq (API compatible con OpenAI)

En Ajustes, el usuario selecciona proveedor, pega su clave y la guarda. Después puede escribir el nombre del modelo o pulsar **Cargar modelos disponibles**. Cada proveedor conserva su clave y modelo por separado. El límite de 150 caracteres y la cuota diaria solo se aplican cuando `useBackend` está activo (servicio incluido); con una API Key propia no se aplica ese límite de la app.

## Seguridad y requisitos
- Las claves son personales: el usuario paga el consumo directamente al proveedor.
- No incluyas claves reales en el repositorio, `BuildConfig`, Firebase, Cloudflare secrets ni logs.
- Las claves se cifran con AES-GCM usando una clave no exportable de Android Keystore.
- Se conserva la clave OpenAI cifrada de versiones anteriores mediante compatibilidad con su alias y su preferencia anterior.
- Las llamadas BYOK son directas desde el dispositivo. Para una aplicación distribuida comercialmente, un backend propio reduce la exposición a instrumentación del dispositivo, aunque no evita que el proveedor facture a la clave del usuario.
