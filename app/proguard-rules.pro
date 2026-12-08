# SQLCipher uses JNI.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class app.ledgerline.core.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class app.ledgerline.core.**$$serializer { *; }
# Plaid Link
-keep class com.plaid.** { *; }
-dontwarn com.plaid.**
