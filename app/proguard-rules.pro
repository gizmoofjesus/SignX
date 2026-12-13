-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-keep class com.gizmo.signalwear.data.** { *; }
-keep class com.gizmo.signalwear.ui.Route { *; }
-keep class com.gizmo.signalwear.ui.*Route { *; }
