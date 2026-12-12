# Services and receivers are kept by the manifest; keep system helpers used via reflection-safe calls.
-keep class com.arc.launcher.system.** { *; }
