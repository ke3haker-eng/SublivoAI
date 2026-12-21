# Keep native audio processor JNI entrypoints
-keep class com.sublivo.ai.audio.NativeAudioProcessor {
    native <methods>;
}

# Keep optional Sherpa-ONNX / Whisper reflection bridges if added dynamically
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Keep ML Kit translation models
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Keep Room entities & Gson models
-keep class com.sublivo.ai.data.local.** { *; }
-keep class com.sublivo.ai.data.model.** { *; }
-keepattributes Signature
-keepattributes *Annotation*
