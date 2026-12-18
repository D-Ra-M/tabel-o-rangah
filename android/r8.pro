# The system instantiates these components from the manifest.
-keep class ru.dram.tabel.MainActivity { public <init>(); }
-keep class ru.dram.tabel.ShareProvider { public <init>(); }
-keep class ru.dram.tabel.ShareCleanup { public <init>(); }
-keepattributes RuntimeVisibleAnnotations,InnerClasses,EnclosingMethod
-keep class ru.dram.tabel.MainActivity$Files {
    @android.webkit.JavascriptInterface <methods>;
}
# Keep release stack traces usable without an external mapping file.
-dontobfuscate
