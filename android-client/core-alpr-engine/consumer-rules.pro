# ONNX Runtime and OpenCV are called from native code through JNI; keep their Java surface.
-keep class ai.onnxruntime.** { *; }
-keep class org.opencv.** { *; }
