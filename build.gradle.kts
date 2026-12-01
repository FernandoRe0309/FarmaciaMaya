plugins {
    application
}

group = "com.farmaciamaya"
version = "0.1.0"

repositories {
    mavenCentral()
}

// JavaFX publica un artefacto por sistema operativo
val javafxVersion = "21.0.6"
val javafxPlatform = System.getProperty("os.name").lowercase().let { os ->
    when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (System.getProperty("os.arch") == "aarch64") "mac-aarch64" else "mac"
        else -> "linux"
    }
}

dependencies {
    for (module in listOf("base", "graphics", "controls")) {
        implementation("org.openjfx:javafx-$module:$javafxVersion:$javafxPlatform")
    }
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
    implementation("at.favre.lib:bcrypt:0.10.2")

    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
}

application {
    mainClass = "com.farmaciamaya.Launcher"
}

// Permite elegir la base de datos: gradle run -Pdb=/ruta/prueba.db
tasks.named<JavaExec>("run") {
    providers.gradleProperty("db").orNull?.let { systemProperty("farmacia.db", it) }
}

tasks.test {
    useJUnitPlatform()
}
