-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-keep class com.gizmo.signx.nfc.SignXNfcService { *; }
-keep class com.gizmo.signx.data.** { *; }
-keep class com.gizmo.signx.ui.Route { *; }
-keep class com.gizmo.signx.ui.*Route { *; }
-keep class org.xrpl.xrpl4j.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn com.google.common.**
-dontwarn java.beans.ConstructorProperties
-dontwarn java.beans.Transient
-dontwarn javax.naming.Context
-dontwarn javax.naming.InitialContext
-dontwarn javax.naming.NamingException
-dontwarn javax.servlet.ServletContainerInitializer
-dontwarn org.codehaus.janino.ClassBodyEvaluator
-dontwarn org.immutables.value.**
