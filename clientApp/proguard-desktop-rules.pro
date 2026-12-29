# JavaFX: the toolkit, the rendering pipeline and the web and media engines are loaded by name and called from native code
-keep class javafx.** { *; }
-keep class com.sun.javafx.** { *; }
-keep class com.sun.glass.** { *; }
-keep class com.sun.prism.** { *; }
-keep class com.sun.scenario.** { *; }
-keep class com.sun.marlin.** { *; }
-keep class com.sun.pisces.** { *; }
-keep class com.sun.openpisces.** { *; }
-keep class com.sun.webkit.** { *; }
-keep class com.sun.java.scene.web.** { *; }
-keep class com.sun.media.** { *; }
-keep class netscape.javascript.** { *; }

# SLF4J: the provider is found through ServiceLoader
-keep class org.slf4j.simple.** { *; }

# SQLite: the driver is found through ServiceLoader and called from native code
-keep class org.sqlite.** { *; }

# Ktor: the engine and the JSON serialization provider are found through ServiceLoader
-keep class io.ktor.client.engine.cio.CIOEngineContainer { *; }
-keep class io.ktor.serialization.kotlinx.json.KotlinxSerializationJsonExtensionProvider { *; }

# Coil: the network fetcher and the SVG decoder are found through ServiceLoader
-keep class coil3.network.ktor3.internal.KtorNetworkFetcherServiceLoaderTarget { *; }
-keep class coil3.svg.internal.SvgDecoderServiceLoaderTarget { *; }
