plugins {
    kotlin("jvm") version "2.0.21"
    application
}
repositories { mavenCentral() }
kotlin { jvmToolchain(21) }
application {
    mainClass.set("miumiu.MainKt")
    applicationDefaultJvmArgs=listOf("-Xms16m","-XX:+UseSerialGC","-Xmn12m","-XX:TieredStopAtLevel=1","-XX:MinHeapFreeRatio=10","-XX:MaxHeapFreeRatio=25")
}

// Only pure types. Do not package network services, mod entry points or their resources.
kotlin.sourceSets.main {
    kotlin.srcDirs("../common/core/src/main/kotlin", "../common/ui/src/main/kotlin")
    kotlin.include("*.kt", "**/dango/utils/Color.kt", "**/dango/ui/Layout.kt", "**/dango/musicui/Spring.kt")
}
tasks.processResources {
    from("../modern/src/main/resources") {
        include("assets/dangomusic/shaders/quad.*", "assets/dangomusic/shaders/ui/*")
    }
    from("../common/ui/src/main/resources") { include("assets/dangomusic/fonts/*") }
}
distributions.main { contents { from("../LICENSE") } }
val sdk = providers.gradleProperty("sdk").orElse("D:/MiuMiu/sdk")
dependencies {
    implementation(project(":audio"))
    implementation("net.jthink:jaudiotagger:3.0.1")
    for (artifact in listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl")) {
        val path = "${sdk.get()}/$artifact-3.3.3"
        implementation(files("$path.jar"))
        runtimeOnly(files("$path-natives-windows.jar"))
    }
}
tasks.register("runtimeAudit") {
    doLast { configurations.runtimeClasspath.get().files.sortedBy { it.name }.forEach {
        check(it.isFile)
        println(it.name)
    } }
}

tasks.register<JavaExec>("catalogCheck") {
    dependsOn("testClasses")
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("miumiu.CatalogCheckKt")
    args(providers.gradleProperty("fixtures").orElse("D:/MiuMiu/app-data/audio-test").get())
}

val buildMedia by tasks.registering(Exec::class) {
    onlyIf { System.getProperty("os.name").startsWith("Windows") }
    inputs.files("native/media.cpp","native/buttons.h","native/build.cmd")
    outputs.file(layout.buildDirectory.file("media/media.dll"))
    environment("JAVA_HOME",System.getProperty("java.home"))
    commandLine("cmd.exe","/d","/c","native\\build.cmd")
}
distributions.main { contents { from(buildMedia) { into("lib") } } }

tasks.register<JavaExec>("stabilityCheck") {
    dependsOn("testClasses")
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("miumiu.StabilityCheckKt")
    args(providers.gradleProperty("fixtures").orElse("D:/MiuMiu/app-data/audio-test").get())
}

tasks.register<JavaExec>("backendCheck") {
    dependsOn("testClasses")
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("miumiu.BackendCheckKt")
}
