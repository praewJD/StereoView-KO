# Third-party notices and corresponding source / build information

The original app license applies to its own code. Third-party components retain their own licenses, copyright notices, and rights; the noncommercial restriction on the DepthView KO application does not restrict the rights granted by third-party licenses. Reverse engineering / modification to exercise LGPL library rights is not restricted by this edition.

Runtime dependency coordinates and cached license metadata: app/src/main/assets/licenses/runtime-dependencies.csv. The same directory contains license texts and notice files extracted from installed build artifacts. Some cached POM files have no license text; verify against upstream before public distribution.
- AndroidX and Media3: https://github.com/androidx/androidx and https://github.com/androidx/media (Apache-2.0; preserve notices).
- Android Material: https://github.com/material-components/material-components-android (Apache-2.0).
- Kotlin and kotlinx.coroutines: https://github.com/JetBrains/kotlin and https://github.com/Kotlin/kotlinx.coroutines (Apache-2.0).
- OkHttp/Okio: https://github.com/square/okhttp and https://github.com/square/okio (Apache-2.0).
- jcifs-ng 2.1.10: https://github.com/AgNO3/jcifs-ng (LGPL). Exact release source: https://repo.maven.apache.org/maven2/eu/agno3/jcifs/jcifs-ng/2.1.10/jcifs-ng-2.1.10-sources.jar . Replace the dependency in the app Gradle file and rebuild the complete app using its source to use a modified library.
- Bouncy Castle: https://github.com/bcgit/bc-java (Bouncy Castle license). Exact version is listed in runtime-dependencies.csv.
- SLF4J: https://github.com/qos-ch/slf4j (MIT).
- FFmpeg licensing: https://ffmpeg.org/legal.html . Use the exact source, configure flags and corresponding build scripts for the distributed binary; source and build instructions must remain available. No claim that an unverified prebuilt binary is compliant.
NeoXR and Jellyfin's Media3 FFmpeg wrapper are under GPL-3.0. Decode artifact: org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1, https://github.com/jellyfin/jellyfin-androidx-media/tree/v1.5.0%2B1 . Obtain all pinned source submodules and build scripts from that revision (git clone --recurse-submodules --branch v1.5.0+1 https://github.com/jellyfin/jellyfin-androidx-media.git). The FFmpeg and Media3 submodules are part of the corresponding source. Glide 4.16.0: https://github.com/bumptech/glide (BSD/Apache).
Verified original Jellyfin tag commit 9bbeb8b73a05ec3f09751a6589cc87ce651585d6; FFmpeg b98349b2055a93b2a22381bc1a4c09c229f2b3cb; Media3 df887a942222914836081f868067960eb0149547.