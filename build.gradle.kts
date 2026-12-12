plugins {
    java
}

group = "dev.luisb"
version = "1.0.0"

repositories {
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
    mavenCentral()
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.4.build.+")
    compileOnly("org.xerial:sqlite-jdbc:3.54.1.0")
    compileOnly("com.google.code.gson:gson:2.15.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.processResources {
    filteringCharset = "UTF-8"
}

