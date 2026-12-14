# Keep AndroidViewModel constructors used by ViewModelProvider's reflective factory.
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}
# Preserve source locations for retrace; dependencies provide their own consumer rules.
-keepattributes SourceFile,LineNumberTable
