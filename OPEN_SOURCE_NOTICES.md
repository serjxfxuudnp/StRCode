# 开源声明

## 一、本项目代码

StRCode 项目自身的源码采用 MIT License 授权，完整文本见随包附带的 `LICENSE` 文件。版权署名主体为 StRYINL。

MIT 许可的核心内容：允许任何人免费使用、复制、修改、合并、发布、分发、再授权及销售本软件及其副本；条件是必须在所有副本或实质性部分中保留上述版权声明和本许可声明。软件按"原样"提供，不作任何明示或暗示的担保，作者或版权持有人不对任何索赔、损害或其他责任负责。

## 二、直接依赖

以下组件在 `app/build.gradle` 中直接声明，版本以构建文件为准。表中 SPDX 为许可证的标准标识。

| 组件 | Maven 坐标 | 版本 | 许可证（SPDX） | 版权方 | 主页 |
|---|---|---|---|---|---|
| AndroidX AppCompat | androidx.appcompat:appcompat | 1.6.1 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX Core | androidx.core:core | 1.12.0 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX Activity | androidx.activity:activity | 1.8.2 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX RecyclerView | androidx.recyclerview:recyclerview | 1.3.2 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX DrawerLayout | androidx.drawerlayout:drawerlayout | 1.2.0 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX Multidex | androidx.multidex:multidex | 2.0.1 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| AndroidX Annotation | androidx.annotation:annotation | 1.7.1 | Apache-2.0 | The Android Open Source Project | developer.android.com/jetpack/androidx |
| Material Components for Android | com.google.android.material:material | 1.11.0 | Apache-2.0 | Google LLC | m3.material.io |
| Gson | com.google.code.gson:gson | 2.10.1 | Apache-2.0 | Google LLC | github.com/google/gson |
| OkHttp | com.squareup.okhttp3:okhttp | 4.12.0 | Apache-2.0 | Square, Inc. | square.github.io/okhttp |

## 三、传递依赖

以下组件由上表依赖间接引入，已确认随 APK 一并打包。

| 组件 | 引入来源 | 许可证（SPDX） | 版权方 |
|---|---|---|---|
| Kotlin 标准库 | OkHttp | Apache-2.0 | JetBrains s.r.o. |
| Kotlinx Coroutines | OkHttp | Apache-2.0 | JetBrains s.r.o. |
| Okio | OkHttp | Apache-2.0 | Square, Inc. |
| AndroidX Arch Core | AppCompat / Activity | Apache-2.0 | The Android Open Source Project |
| AndroidX Lifecycle | AppCompat / Activity | Apache-2.0 | The Android Open Source Project |
| AndroidX Collection | AndroidX Core | Apache-2.0 | The Android Open Source Project |
| AndroidX Fragment | AppCompat | Apache-2.0 | The Android Open Source Project |
| AndroidX CoordinatorLayout | Material | Apache-2.0 | The Android Open Source Project |
| AndroidX ViewPager2 | Material | Apache-2.0 | The Android Open Source Project |
| AndroidX Transition | AppCompat | Apache-2.0 | The Android Open Source Project |
| AndroidX Emoji2 | AppCompat | Apache-2.0 | The Android Open Source Project |
| AndroidX DynamicAnimation | Material | Apache-2.0 | The Android Open Source Project |

上述 AndroidX 组件均属 Android Jetpack，统一采用 Apache License 2.0。完整清单以构建产物 `app/build/outputs/logs/` 下的依赖报告为准。

## 四、构建工具

构建过程使用以下工具，它们不进入最终 APK，仅用于编译和打包。

| 工具 | 版本 | 许可证（SPDX） | 版权方 |
|---|---|---|---|
| Gradle | 8.7 | Apache-2.0 | Gradle Inc. |
| Android Gradle Plugin | 8.5.2 | Apache-2.0 | The Android Open Source Project |
| AndResGuard | 1.2.21 | Apache-2.0 | Tencent |

## 五、许可证文本

Apache License 2.0 与 MIT License 的完整文本分别见：

- Apache License 2.0：https://www.apache.org/licenses/LICENSE-2.0
- MIT License：https://opensource.org/licenses/MIT

Apache License 2.0 允许商业使用、修改、分发、专利授权及私用，条件是保留版权与许可声明、对修改过的文件标注变更、随分发保留 NOTICE 文件（如组件提供）。该许可不提供任何担保，作者不对使用后果承担责任。

## 六、字体与品牌资源

应用内置的 `code.ttf`、`OZ.ttf` 字体文件及各图标、品牌图形，版权归原权利人所有，仅随本软件一并分发。未经许可不得单独提取、转售、再授权或用于其他软件。

## 七、第三方服务

本软件不内置任何商业大模型的权重或数据。对话与图片生成依赖用户在设置中自行配置的第三方模型接口，相关数据的存储与处理遵循对应服务商的政策，与本项目代码许可无关。
