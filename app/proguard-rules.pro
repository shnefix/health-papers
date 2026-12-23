# Real names in error reports
-dontobfuscate
# The text reader's engine calls these classes by name, which R8 cannot see
-keep class com.google.android.libraries.vision.visionkit.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
