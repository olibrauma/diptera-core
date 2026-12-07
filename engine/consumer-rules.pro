# msgpack looks up MessageBuffer's implementation class by name at runtime.
-keep class org.msgpack.core.buffer.MessageBuffer* { *; }
# JDK classes referenced from the kept MessageBuffer that Android does not have. Never reached on Android.
-dontwarn sun.nio.ch.DirectBuffer
