# AdMob: verificación de URL SSV

El botón **Verificar URL** de AdMob envía una solicitud sintética. En los registros
de esta instalación se observó con `ad_unit=1234567890` y
`transaction_id=123456789`; esos valores no son la unidad publicitaria ni una
transacción real de GymCoachAI.

`src/index.js` reconoce únicamente esa combinación y responde HTTP 200 sin
acreditar mensajes ni llamar a `Quota.grant()`. Todas las notificaciones reales
siguen pasando por la validación ECDSA, la comprobación de la unidad publicitaria,
la exigencia de `user_id` y `transaction_id`, y el límite de recompensas.

Unidad real configurada en `wrangler.toml`:
`ca-app-pub-4176197861594843/4689081164`

Después de subir el cambio, despliega el Worker y vuelve a pulsar **Verificar URL**
en AdMob. La prueba de URL nunca debe conceder una recompensa.
