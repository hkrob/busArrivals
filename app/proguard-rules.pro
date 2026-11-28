-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class app.busarrivals.**$$serializer { *; }
-keepclassmembers class app.busarrivals.** { *** Companion; }
-keepclasseswithmembers class app.busarrivals.** { kotlinx.serialization.KSerializer serializer(...); }

# Glance widget receiver and WorkManager workers are created by reflection from the manifest/WorkManager.
-keep class app.busarrivals.widget.** extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
# Glance creates the widget's refresh callback by class name (actionRunCallback<RefreshAction>).
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
# osmdroid reads tile sources and overlays reflectively in a few places.
-dontwarn org.osmdroid.**
# R8 full mode (AGP 9's default) drops no-argument constructors it can't see being called. Room builds WorkManager's
# database by reflection: without this the app crashes at launch (NoSuchMethodException: WorkDatabase_Impl.<init>).
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.** { <init>(...); }
-keep class * extends androidx.work.InputMerger { <init>(); }
