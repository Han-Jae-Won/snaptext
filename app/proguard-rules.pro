# KOMORAN Korean morphological analyzer (loads serialized model resources via reflection/resources)
-keep class kr.co.shineware.** { *; }
-dontwarn kr.co.shineware.**

# ML Kit optional/dynamic references
-dontwarn com.google.mlkit.**
-dontwarn org.slf4j.**


# ONNX Runtime (handwriting): its native library looks these classes up by name.
-keep class ai.onnxruntime.** { *; }
