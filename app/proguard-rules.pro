# Engine consumer ProGuard rules are bundled automatically via :engine's consumerProguardFiles.
# App-level keep & release-safety rules below cover JNI, AI/ML/NPU runtimes, and :app models
# when building minified release/preview APKs.

# --- Native JNI Entry Points (JxlDecoder, LiteRT, QNN, ONNX, QuickJS) ---
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class org.koitharu.kotatsu.core.image.JxlDecoder { *; }

# --- Gemini Nano / ML Kit GenAI Prompt, Summarization & OCR Text Recognition (github flavor) ---
-keep class com.google.mlkit.** { *; }
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.vision.common.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.aicore.** { *; }
-keep class com.google.android.apps.aicore.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.tasks.**
-dontwarn com.google.android.aicore.**
-dontwarn com.google.android.apps.aicore.**

# --- LiteRT-LM Local LLM Runtime (github flavor) ---
-keep class com.google.ai.edge.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.**

# --- ONNX Runtime Android JNI & Native Bridge (github flavor) ---
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# --- Qualcomm QNN NPU & TFLite / LiteRT Delegates (github flavor) ---
-keep class com.qualcomm.** { *; }
-keep class com.qualcomm.qti.** { *; }
-dontwarn com.qualcomm.**
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.litert.**
-keep class org.tensorflow.lite.** { *; }
-keep interface org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# --- QuickJS fallback ---
-keep class app.cash.quickjs.** { *; }
-dontwarn app.cash.quickjs.**

# --- App @Serializable Models, Enums, Biometric, Crash Handler, Diagnostics & Crosswalk ---
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**
-keep class org.nemuri.app.crash.** { *; }
-keep class org.nemuri.app.core.diagnostics.** { *; }
-keep class org.nemuri.app.core.crosswalk.** { *; }
-keep @kotlinx.serialization.Serializable class org.nemuri.app.** { *; }
-keep enum org.nemuri.app.** { *; }
