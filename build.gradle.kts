plugins {
    java
    checkstyle
    id("com.gradleup.shadow") version "8.3.6"
    id("com.diffplug.spotless") version "7.0.4"
}

group = "com.fracturedsmp"
version = "4.0.0"

description = "FracturedSMP - a modular economy and SMP core plugin for Paper"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("net.luckperms:api:5.4")
    compileOnly("org.apache.logging.log4j:log4j-core:2.24.1")

    implementation("org.xerial:sqlite-jdbc:3.55.0.0") {
        exclude(group = "org.slf4j")
    }
    implementation("com.zaxxer:HikariCP:5.1.0")

    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.16")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing", "-parameters"))
}

tasks.processResources {
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand("version" to project.version.toString())
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

checkstyle {
    toolVersion = "10.21.0"
    configFile = file("config/checkstyle/checkstyle.xml")
    isIgnoreFailures = false
    maxWarnings = 0
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat("1.27.0")
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

tasks.shadowJar {
    archiveClassifier.set("")
    archiveBaseName.set("FracturedSMP")
    archiveVersion.set(project.version.toString())
    mergeServiceFiles()
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/module-info.class")
    manifest {
        attributes(
            mapOf(
                "Implementation-Title" to "FracturedSMP",
                "Implementation-Version" to project.version.toString()
            )
        )
    }
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.register<Copy>("copyV4Assets") {
    group = "distribution"
    description = "Copies built v4.x.x jars to the v4 assets folder."
    onlyIf { file("/home/vsad").isDirectory }
    from(layout.buildDirectory.dir("libs")) {
        include("FracturedSMP-4.*.jar")
        exclude("*-plain.jar")
    }
    into(file("/home/vsad/Assets/Development/FractureSMPPlugin/v4"))
}

tasks.shadowJar {
    finalizedBy("copyV4Assets")
}
