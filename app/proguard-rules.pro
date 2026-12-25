# kotlinx.serialization keeps generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.pxl.txt2voice.** {
    *** Companion;
}
-keepclasseswithmembers class com.pxl.txt2voice.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pxl.txt2voice.**$$serializer { *; }

# Media3
-dontwarn androidx.media3.**

# sherpa-onnx：C++ JNI 按名字查找这些类，不能被混淆或裁剪
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** { *; }
