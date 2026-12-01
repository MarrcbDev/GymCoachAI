# Configuración de AdMob para GymCoachAI

Este proyecto ya incluye el SDK de Google Mobile Ads, la carga de anuncios recompensados,
la interfaz del botón y la verificación SSV mediante Cloudflare Worker.

## Identificadores

- AdMob App ID: `ca-app-pub-4176197861594843~4381959403`
- Rewarded Ad Unit ID: `ca-app-pub-4176197861594843/4689081164`
- Worker SSV callback: `https://gymcoachai-api.mecno227.workers.dev/ssv`

## 1. GitHub Actions (variables del repositorio)

En GitHub abre el repositorio → Settings → Secrets and variables → Actions → Variables
(tabla **Variables**, no Secrets) y crea:

| Nombre | Valor |
|---|---|
| `ADMOB_APP_ID` | `ca-app-pub-4176197861594843~4381959403` |
| `ADMOB_REWARDED_ID` | `ca-app-pub-4176197861594843/4689081164` |
| `BACKEND_URL` | `https://gymcoachai-api.mecno227.workers.dev/` |

El workflow `android-build.yml` ya lee estas tres variables. No hace falta cambiar el YAML.
Los IDs de AdMob no son secretos; pueden almacenarse como GitHub Actions Variables.

## 2. Cloudflare Worker

En `worker/wrangler.toml` ya queda configurado:

`ADMOB_AD_UNIT_ID = "ca-app-pub-4176197861594843/4689081164"`

Sube el cambio al repositorio. El workflow `Deploy Cloudflare Worker` se ejecuta al detectar
cambios en `worker/**`. También puedes ejecutarlo manualmente desde Actions.

Confirma en Cloudflare que el Worker tenga el binding Durable Object `QUOTA` y que el
despliegue termine correctamente.

## 3. Configurar SSV en AdMob

En AdMob:

1. Apps → GymCoachAI → Ad units → abre la unidad recompensada.
2. Advanced settings → Server-side verification → Edit.
3. Callback URL:
   `https://gymcoachai-api.mecno227.workers.dev/ssv`
4. Guarda y usa **Verify URL** / **Use verified URL** si AdMob lo solicita.
5. Guarda los cambios.

Importante: la ruta implementada en este Worker es `/ssv`, no `/admob/ssv`.

## 4. Ajustes de la recompensa

El Worker está configurado para entregar 5 mensajes por anuncio y permitir hasta 10 anuncios
por usuario al día. El límite gratuito diario está en 20 mensajes. La zona horaria es
`America/Bogota`.

## 5. Compilar y probar

1. Haz push de los cambios a `main` o `master`.
2. Espera a que termine `Build GymCoachAI Android + Wear OS`.
3. Descarga el APK Android desde Artifacts e instálalo.
4. Inicia sesión con una cuenta Firebase y abre Coach IA.
5. Espera a que aparezca habilitado el botón del anuncio.
6. Completa el anuncio y espera la confirmación del servidor.

Para las primeras pruebas, usa anuncios de prueba o el modo de prueba de AdMob. No hagas clic
repetidamente en anuncios reales ni intentes generar impresiones propias: puede infringir las
políticas de tráfico inválido de Google.

## Cómo está conectado

- `app/build.gradle.kts`: recibe los IDs de GitHub Actions y los incorpora al APK.
- `AndroidManifest.xml`: declara el App ID de AdMob.
- `RewardedAdManager.kt`: carga y muestra el anuncio y envía el Firebase UID en `user_id`.
- `worker/src/index.js`: verifica la firma SSV de Google, comprueba la unidad publicitaria
  y acredita los mensajes una sola vez por `transaction_id`.
- `worker/wrangler.toml`: fija la unidad publicitaria permitida.

La recompensa se acredita en el servidor después de recibir y validar la notificación SSV;
no depende únicamente del callback local del teléfono.
