# Only unused icons are stripped: the full Material icon set is most of the app's size.
# Everything else is kept whole and unrenamed, because the stream extractor and its script
# engine look classes up by name.
-dontobfuscate
-dontoptimize
-keepattributes *
-keep class !androidx.compose.material.icons.**,** { *; }
-dontwarn **
