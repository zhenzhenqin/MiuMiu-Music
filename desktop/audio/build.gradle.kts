plugins { kotlin("jvm") }
repositories { mavenCentral() }
kotlin { jvmToolchain(21) }

kotlin.sourceSets.main {
    kotlin.srcDir("../../common/core/src/main/kotlin")
    kotlin.include("*.kt", "**/music/AudioDecoder.kt", "**/music/AudioOutput.kt", "**/music/Mp3Probe.kt")
}
sourceSets.main {
    java.srcDir("../../common/core/src/main/java")
    java.include("**/music/FlacReader.java", "**/jorbis/DangoVorbis.java")
}
dependencies {
    implementation("javazoom:jlayer:1.0.1")
    implementation("org.jcraft:jorbis:0.0.17")
}
tasks.register<JavaExec>("audioCheck") {
    dependsOn("testClasses")
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("miumiu.audio.AudioCheckKt")
    args(providers.gradleProperty("fixtures").orElse("D:/MiuMiu/app-data/audio-test").get())
}
