# TikTok Minecraft Interactions

Plugin PaperMC 26.4 que conecta el chat del proyecto `ejemplo-proyecto-antiguo`
con Minecraft, registra pares TikTok/Minecraft en SQLite y los añade a la
whitelist.

## Requisitos

- JDK 25 o superior
- Servidor Paper 26.4
- El proyecto Node.js de `ejemplo-proyecto-antiguo` ejecutándose en el mismo
  host o en una dirección accesible desde Paper

Paper 26.4 aún puede publicar builds alpha. La dependencia usa la última build
disponible de la API 26.4.

## Compilar

```sh
./gradlew build
```

El JAR se genera en `build/libs/`. Cópialo a la carpeta `plugins/` del servidor.

## Conectar el chat

1. En `ejemplo-proyecto-antiguo/.env`, configura `MINECRAFT_BRIDGE_TOKEN` con
   un secreto aleatorio compartido; por ejemplo, genera uno con
   `openssl rand -hex 32`.
2. Copia el mismo secreto a `plugins/TikTokMinecraftInteractions/config.yml`,
   en `bridge.token`. Ajusta `bridge.url` si el proceso Node.js no está en el
   mismo host que Paper.
3. Reinicia el servidor Paper y el proceso del proyecto antiguo.

El servidor Node.js acepta conexiones WebSocket autenticadas en
`/api/minecraft/chat`. Los mensajes de TikTok y Restream se retransmiten como
texto plano al chat de Minecraft. Solo los comentarios de TikTok pueden
ejecutar comandos.

## Comandos de TikTok

- `!registrar nombre` añade el usuario de Minecraft a la whitelist.
- Volver a usarlo cambia el nombre vinculado y quita de la whitelist el nombre
  anterior. Un usuario de Minecraft que ya esté vinculado a otra cuenta no se
  puede reclamar.

Los registros se guardan en `plugins/TikTokMinecraftInteractions/registrations.sqlite`.
El plugin habilita la whitelist y vuelve a aplicar los registros guardados al
iniciar. Los comandos se enrutan mediante `ChatCommandRouter` para poder añadir
otros después.

