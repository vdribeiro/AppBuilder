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
