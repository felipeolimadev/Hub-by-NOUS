# Hub — native build contract

The pinned NDK is 27.2.12479018 and target ABI remains arm64-v8a. Staging resolves the installed host-specific LLVM prebuilt directory (Windows, Linux or Darwin), requires an actual target libc++_shared.so and rejects missing or ambiguous toolchains. SDK resolution remains androidSdkRoot, ANDROID_SDK_ROOT, ANDROID_HOME, then local.properties. CMake, optional MNN inputs, vendored runtime libraries and target identity remain unchanged.

Do not replace the native runtime or silently skip its verification to pass CI. Distribution remains blocked until the official Design System integration and a validated native Android build are complete. A portability source change is not proof of a successful Linux build. Validate the actual APK native libraries, ABI, signature, JVM/lint gates and on-device inference before release approval.

Current tasks are in the [Hub backlog](https://github.com/users/felipeolimadev/projects/1/views/4); this document is a technical contract.
