# TikTok Minecraft Interactions

Plugin autónomo para PaperMC 26.4: conecta directamente con TikTok LIVE y
retransmite sus eventos al chat de Minecraft. No requiere ejecutar la web ni
otros procesos locales.

## Requisitos

- JDK 25 o superior
- Servidor Paper 26.3 o superior

## Compilar e instalar

```sh
./gradlew build
```

Copia `build/libs/tiktok-minecraft-interactions-1.0.0.jar` a `plugins/` y
reinicia Paper. El JAR incluye Gson y la librería cliente de TikTok.

## Configuración

Edita `plugins/TikTokMinecraftInteractions/config.yml`:

- `tiktok.username`: usuario del LIVE, sin `@`.
- `tiktok.api-key`: opcional; clave de Euler Stream para el firmador de
  conexión. TikTok LIVE usa un protocolo no oficial.
- Si el LIVE está apagado al iniciar Paper, el plugin espera y comprueba su
  estado cada minuto; solo abre el chat cuando lo detecta activo.

La conexión a TikTok usa una librería no oficial y un servicio de firma externo;
TikTok puede cambiar su protocolo sin aviso.

## Chat

- TikTok aparece compacto como `[TK] @usuario › mensaje`; las entradas al LIVE
  se registran en la consola y aparecen en la action bar como
  `[TK] + @usuario se unió al chat`.
- Los regalos de TikTok se anuncian en el chat y como título, con sonido de
  logro; el nombre y la cantidad del combo aparecen al completarse.
- Los mensajes de TikTok se muestran en Minecraft como chat normal; el plugin
  no modifica la whitelist ni procesa comandos de registro.
