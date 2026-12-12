plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

group = "dev.luisb"
version = "1.0.0"

repositories {
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
    mavenCentral()
    maven("https://jitpack.io") {
        name = "jitpack"
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.4.build.+")
    implementation("com.github.jwdeveloper.TikTok-Live-Java:Client:1.13.1-Release")
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    implementation("com.google.code.gson:gson:2.15.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.processResources {
    filteringCharset = "UTF-8"
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.shadowJar {
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
    relocate("io.github.jwdeveloper.tiktok", "dev.luisb.tiktokminecraftinteractions.internal.tiktok")
    relocate("io.github.jwdeveloper.dependance", "dev.luisb.tiktokminecraftinteractions.internal.dependance")
    relocate("com.google.gson", "dev.luisb.tiktokminecraftinteractions.internal.gson")
    relocate("com.google.protobuf", "dev.luisb.tiktokminecraftinteractions.internal.protobuf")
    relocate("org.java_websocket", "dev.luisb.tiktokminecraftinteractions.internal.websocket")
    relocate("org.slf4j", "dev.luisb.tiktokminecraftinteractions.internal.slf4j")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

