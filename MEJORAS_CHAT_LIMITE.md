# GymCoachAI – mejoras de límite y chats

## Cambios incluidos

- Límite diario del servicio incluido: 20 mensajes por usuario.
  - `worker/wrangler.toml`: `DAILY_LIMIT = "20"`.
  - `worker/src/index.js`: valor predeterminado de respaldo `20`.
- Indicador de cuota más discreto en la cabecera del chat, separado del nombre del modelo.
- Exportación del chat local a JSON (`GymCoachAI-chat.json`).
- Importación de JSON exportado por GymCoachAI. La importación reemplaza la conversación actual, conserva los roles, mensajes, fechas y sugerencias, y deja el historial cargado para continuar la conversación.
- Los chats continúan almacenándose localmente en Room; no se envían a Firestore.

## Aplicar el nuevo límite en Cloudflare

Después de subir los cambios, despliega el Worker:

```bash
cd worker
npm install
npx wrangler deploy
```

Si el Worker tiene una variable `DAILY_LIMIT` configurada desde el panel de Cloudflare, esa variable prevalece sobre `wrangler.toml`; cámbiala también a `20` en Workers & Pages → Settings → Variables.

El límite se aplica por usuario y día, con reinicio según `America/Bogota`.

## Anuncios recompensados – estado

Todavía no se activa un sistema de recompensas en producción. El proyecto no tiene una cuenta/app de AdMob ni un identificador de unidad publicitaria. Se debe crear la cuenta y registrar GymCoachAI antes de habilitar recompensas reales.

Se recomienda usar anuncios recompensados y validar la recompensa en servidor mediante Server-Side Verification (SSV). No se debe incrementar el cupo desde un callback local de Android: una app modificada podría falsificarlo. La unidad de prueba oficial para rewarded ads Android es:

`ca-app-pub-3940256099942544/5224354917`

Esta unidad sirve para probar la presentación del anuncio, pero no equivale a una configuración de producción ni establece por sí sola un sistema seguro de créditos. Antes de publicar, reemplázala por la unidad propia y configura el callback SSV.

## Correos de verificación Outlook/Yahoo

El registro actual usa `FirebaseUser.sendEmailVerification()`. Por eso el envío sigue a cargo del sistema de correos de Firebase Authentication; Cloudflare no está enviando esos correos.

Primeras comprobaciones:

1. Firebase Console → Authentication → Templates → Email address verification: revisa el nombre/remitente, asunto, plantilla y dominio de acción.
2. Comprueba Spam/Correo no deseado y busca `noreply` o el nombre de la app.
3. En Authentication → Settings / Authorized domains, confirma los dominios utilizados por los enlaces.
4. Para usar un dominio propio en el remitente y enlaces, configura el dominio personalizado para los correos de Authentication y publica exactamente los registros DNS TXT/CNAME que Firebase indique. No inventes ni reutilices registros SPF; el dominio debe tener un solo registro SPF combinado.
5. Reenvía una verificación después de aplicar cambios y revisa si Firebase informa un error de cuota o envío.

Si la entrega sigue fallando, la solución más controlable es generar el enlace de verificación con Firebase Admin SDK en un backend confiable y enviarlo con un proveedor transaccional (por ejemplo Resend, Postmark o SendGrid). No se debe enviar un enlace fabricado ni aceptar como verificado al usuario sin validar el código de Firebase.

## Continuidad de contexto de chats importados

Al importar un chat, la app repuebla la tabla local `chat_messages`. El flujo de envío ya utiliza los últimos 12 mensajes de `messages` como historial para el backend, así que el chat importado continúa usando el contexto reciente sin copiarlo a la nube. Los chats largos conservan el archivo completo localmente, pero solo se mandan los últimos 12 mensajes en cada solicitud.
