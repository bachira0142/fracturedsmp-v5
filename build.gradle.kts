plugins {
    java
    id("com.gradleup.shadow") version "8.3.6"
}

group = "com.fracturedsmp"
version = "4.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.helpch.at/releases")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.11.6") {
        exclude(group = "org.spigotmc", module = "spigot-api")
    }

    implementation("com.zaxxer:HikariCP:6.2.1") {
        exclude(group = "org.slf4j")
    }
    implementation("com.mysql:mysql-connector-j:9.1.0")
    implementation("org.xerial:sqlite-jdbc:3.47.1.0") {
        exclude(group = "org.slf4j")
    }

    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing"))
    }

    processResources {
        val props = mapOf("version" to project.version.toString())
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    test {
        useJUnitPlatform()
    }

    shadowJar {
        archiveBaseName.set("FracturedLobby")
        archiveVersion.set(project.version.toString())
        archiveClassifier.set("")
        mergeServiceFiles()
        relocate("com.zaxxer.hikari", "com.fracturedsmp.lobby.libs.hikari")
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/module-info.class")
    }

    jar {
        enabled = false
    }

    build {
        dependsOn(test, shadowJar)
    }
}
