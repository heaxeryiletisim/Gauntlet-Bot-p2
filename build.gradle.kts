plugins {
    java
}

group = "com.gauntletbot"
version = "0.2.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://maven.citizensnpcs.co/repo")
}

dependencies {
    // Compiled against the lowest supported API (1.21) so the jar runs on 1.21 - 1.21.11.
    compileOnly("io.papermc.paper:paper-api:1.21-R0.1-SNAPSHOT")

    // Citizens is only needed at compile time; the server provides it at runtime.
    // Override with: gradle build -PcitizensVersion=<version>
    val citizensVersion = providers.gradleProperty("citizensVersion").getOrElse("2.0.35-SNAPSHOT")
    compileOnly("net.citizensnpcs:citizens-main:$citizensVersion") {
        isTransitive = false
    }
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("plugin.yml") {
        expand(props)
    }
}
