-keep class com.kitsumed.shizucallrecorder.aidl.** { *; }
-keep class com.kitsumed.shizucallrecorder.service.UserService { *; }
# Loaded by name through app_process, so it must survive any future minification.
-keep class com.kitsumed.shizucallrecorder.shell.ShellRecorder { *; }
-keep class rikka.shizuku.** { *; }
