# Keep Filament JNI classes and native callbacks intact
-keep class com.google.android.filament.** { *; }
-dontwarn com.google.android.filament.**

# Keep Room entities, DAOs and generated implementations
-keep class com.zane.workout.coredatabase.** { *; }

# Keep Serializable models used by Compose rememberSaveable
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
-keep class com.zane.workout.featurecoach.MarkedPart { *; }
-keep class com.zane.workout.featurecoach.PartRole { *; }
