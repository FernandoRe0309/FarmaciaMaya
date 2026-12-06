plugins {
    application
}

group = "com.farmaciamaya"
version = "0.5.0"

repositories {
    mavenCentral()
}

// JavaFX publica un artefacto por sistema operativo y procesador (PC x86 o ARM, como la Raspberry Pi)
val javafxVersion = "23.0.2"
val isArm = System.getProperty("os.arch") == "aarch64"
val javafxPlatform = System.getProperty("os.name").lowercase().let { os ->
    when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (isArm) "mac-aarch64" else "mac"
        else -> if (isArm) "linux-aarch64" else "linux"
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

// Paquete .deb con Java incluido: ./gradlew packageDeb  →  build/dist/farmacia-maya_<versión>_amd64.deb
// Se instala en /opt/farmacia-maya y agrega "Farmacia Maya" al menú de aplicaciones.
tasks.register<Exec>("packageDeb") {
    group = "distribution"
    description = "Genera el instalador .deb para Linux con jpackage"
    dependsOn(tasks.installDist)

    val libDir = layout.buildDirectory.dir("install/${project.name}/lib")
    val distDir = layout.buildDirectory.dir("dist")
    val icon = layout.projectDirectory.file("src/main/resources/icons/farmacia-maya.png")
    val resources = layout.projectDirectory.dir("src/packaging/linux")
    val jpackage = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
        .map { it.metadata.installationPath.file("bin/jpackage").asFile.absolutePath }
    val mainJar = tasks.jar.flatMap { it.archiveFileName }
    val appVersion = project.version.toString()

    inputs.dir(libDir)
    outputs.dir(distDir)
    doFirst {
        distDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        executable = jpackage.get()
    }
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(
            "--type", "deb",
            "--name", "farmacia-maya",
            "--app-version", appVersion,
            "--vendor", "Farmacia Maya",
            "--description", "Punto de venta e inventario de Farmacia Maya",
            "--input", libDir.get().asFile.absolutePath,
            "--main-jar", mainJar.get(),
            "--main-class", "com.farmaciamaya.Launcher",
            "--icon", icon.asFile.absolutePath,
            "--dest", distDir.get().asFile.absolutePath,
            "--resource-dir", resources.asFile.absolutePath,
            "--java-options", "-Xmx512m",
            // Solo los módulos que usan JavaFX, SQLite y la app; jdk.localedata da el formato de pesos mexicanos
            "--add-modules", "java.base,java.desktop,java.logging,java.sql,java.xml,jdk.unsupported,jdk.localedata,jdk.charsets",
            "--jlink-options", "--strip-debug --no-header-files --no-man-pages",
            "--linux-shortcut",
            "--linux-menu-group", "Office",
            "--linux-app-category", "misc",
        )
    })
}
