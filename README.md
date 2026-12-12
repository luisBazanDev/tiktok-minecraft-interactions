# TikTok Minecraft Interactions

Base mínima de un plugin para PaperMC 26.4.

## Requisitos

- JDK 25 o superior
- Servidor Paper 26.4

Paper 26.4 aún puede publicar builds alpha. La dependencia usa la última build
disponible de la API 26.4; para builds reproducibles, fija el número de build
en `build.gradle.kts`.

## Compilar

```sh
./gradlew build
```

El JAR se genera en `build/libs/`. Cópialo a la carpeta `plugins/` del servidor.

