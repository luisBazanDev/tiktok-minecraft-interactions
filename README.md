# TikTok Minecraft Interactions

Plugin autónomo para PaperMC 26.4: conecta directamente con Restream Chat y
TikTok LIVE, guarda las asociaciones en SQLite y administra la whitelist. No
requiere ejecutar la web ni otros procesos locales.

## Requisitos

- JDK 25 o superior
- Servidor Paper 26.4

## Compilar e instalar

```sh
./gradlew build
```

Copia `build/libs/tiktok-minecraft-interactions-1.0.0.jar` a `plugins/` y
reinicia Paper. El JAR incluye SQLite, Gson y la librería cliente de TikTok.

## Configuración

Edita `plugins/TikTokMinecraftInteractions/config.yml`:

- `tiktok.username`: usuario del LIVE, sin `@`.
- `tiktok.api-key`: opcional; clave de Euler Stream para el firmador de
  conexión. TikTok LIVE usa un protocolo no oficial.
- Si el LIVE está apagado al iniciar Paper, el plugin espera y comprueba su
  estado cada minuto; solo abre el chat cuando lo detecta activo.
- `restream.client-id` y `restream.client-secret`: credenciales de la app OAuth.
- `restream.access-token` y `restream.refresh-token`: tokens OAuth existentes.
  El plugin los refresca y guarda en
  `plugins/TikTokMinecraftInteractions/restream-tokens.json`.
- `restream.expires-at`: vencimiento Unix en milisegundos del access token; usa
  `0` si no se conoce; el plugin lo refresca si hay refresh token y credenciales
  OAuth.

Si ya tenías una sesión OAuth de Restream, copia sus tokens aquí o copia el
archivo `restream-tokens.json` a la carpeta del plugin. El plugin no necesita
iniciar una web para conectar.

La conexión a TikTok usa una librería no oficial y un servicio de firma externo;
TikTok puede cambiar su protocolo sin aviso.

## Chat y whitelist

- En TikTok: `!registrar nombre` vincula el usuario de TikTok con el nombre de
  Minecraft y lo añade a la whitelist.
- Si vuelve a registrar otro nombre, el anterior se quita de la whitelist.
- Un nombre de Minecraft vinculado a otra cuenta no se puede reclamar.
- El primer registro se anuncia en el chat del juego; los registros se anotan
  en la consola.
- TikTok aparece compacto como `[TK] @usuario › mensaje`; las entradas al LIVE
  se anuncian como `[TK] + @usuario se unió al chat`.
- Los regalos de TikTok se anuncian en el chat y como título, con sonido de
  logro; el nombre y la cantidad del combo aparecen al completarse.
- Los mensajes normales de Restream también se muestran en Minecraft. Los
  comandos de TikTok no se retransmiten.

Los datos se guardan en
`plugins/TikTokMinecraftInteractions/registrations.sqlite`. La whitelist se
activa y se restaura desde SQLite al iniciar el plugin.
