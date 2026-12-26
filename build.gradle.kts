plugins {
    java
    id("com.gradleup.shadow") version "8.3.6"
}

group = "com.fracturedsmp"
version = "6.2.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.helpch.at/releases")
    maven("https://repo.codemc.io/repository/creatorfromhell/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("net.luckperms:api:5.5")
    compileOnly("me.clip:placeholderapi:2.11.6") {
        exclude(group = "org.spigotmc", module = "spigot-api")
    }
    compileOnly("net.milkbowl.vault:VaultUnlockedAPI:2.16") {
        exclude(group = "org.bukkit", module = "bukkit")
        exclude(group = "org.spigotmc", module = "spigot-api")
    }

    implementation("com.github.ben-manes.caffeine:caffeine:3.2.2")
    implementation("com.zaxxer:HikariCP:6.2.1")
    implementation("com.mysql:mysql-connector-j:9.1.0")
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")

    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("net.luckperms:api:5.5")
    testImplementation("me.clip:placeholderapi:2.11.6")
    testImplementation("net.milkbowl.vault:VaultUnlockedAPI:2.16")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
    }

    test {
        useJUnitPlatform()
    }

    shadowJar {
        archiveBaseName.set("FracturedSMP")
        archiveVersion.set(project.version.toString())
        archiveClassifier.set("")
        mergeServiceFiles()
        relocate("com.zaxxer.hikari", "com.fracturedsmp.libs.hikari")
        relocate("com.github.benmanes.caffeine", "com.fracturedsmp.libs.caffeine")
    }

    build {
        dependsOn(test, shadowJar)
    }
}
