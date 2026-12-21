# LinenUI — Soft Airy Bento UI / 实时玻璃 / 触感 / 无缝物理动效源码套件

> 从 Cadence (`app.cadence.android`, v1.13.6) 完整抽离并深度打磨的纯净 Jetpack Compose 模板套件（Template Kit）：**零业务耦合、零 `material-icons-extended` 依赖、全 6 套色票 WCAG AA 对比度达标、内置冷却防连震触感引擎、自带 23 套纯 JVM 回归单测、附带 `:gallery` 演示模块、开箱即用**。

---

## 1. 包含资产

```text
LinenUI/
├── README.md                          # 接入指南与依赖基线（本文件）
├── DESIGN.md                          # 设计语言、实时玻璃、触感规范、3 层 Z 轴动效引擎与 120Hz 红线（可直接喂给 AI Agent）
├── COMPONENTS.md                      # 全部组件速查手册与核心特性说明
├── licenses/                          # OFL 1.1 字体许可（保留随包分发）
│   ├── OFL-SpaceGrotesk.txt
│   └── OFL-GoogleSansFlex.txt
├── res/font/                          # 双展示可变字体（Space Grotesk 默认 / Google Sans Flex 可切换，tnum 等宽数字专用）
│   ├── space_grotesk.ttf
│   ├── space_grotesk_bold.ttf
│   └── google_sans_flex.ttf
├── src/linen/ui/                      # 39 个纯净 Kotlin 源文件（默认包名 linen.ui）
│   ├── theme/                         # 三套明暗配色 Token（雾紫/黑白/圣诞）、双字体、连续圆角（Squircle）、双轨物理动效中枢 LinenMotion、16 色莫兰迪色板
│   ├── haptics/                       # 7 种语义触感引擎 LinenHaptics（TICK / SEGMENT / CLICK / CONFIRM / REJECT / MENU_OPEN / HOVER_TICK）
│   ├── motion/                        # ColorOS 级共享容器变形引擎、景深模糊、锚点注册表、并发保护、预测返回速率采样、通用 Key 工厂
│   ├── navigation/                    # 悬浮底栏与 HorizontalPager 连续进度映射及防竞态闸门（TabPagerProgressMapping / TapSwitchDriveGate）
│   └── components/                    # 实时玻璃背景引擎与两段式渐进边缘模糊、玻璃/卵石按钮、57 枚线性图标集、悬浮玻璃底栏、液态分段胶囊、月历日期选择器、滚轮时间选择器、抽屉、弹窗、Toast、果冻交互、滑块、开关、飘雪氛围层、纯 Kotlin 快速模糊等
└── test/linen/ui/                     # 18 份纯 JVM 单元测试（不依赖 Android 真机/Robolectric）
```

---

## 2. 推荐依赖基线

- **SDK**：`minSdk = 26` · `compileSdk >= 35`（推荐 `compileSdk = 37`；API 31+ 自动启用实时玻璃与景深 `BlurEffect`，API 34+ 自动启用 2D 预测性返回）
- **核心依赖**（已彻底移除 `material-icons-extended`，图标统一内置于 `LinenLineIcons` / `LinenNavIcons`）：
  - `androidx.core:core-ktx:1.16.0+`
  - `androidx.activity:activity-compose:1.10.1+`（提供 `PredictiveBackHandler`）
  - `androidx.lifecycle:lifecycle-runtime-compose:2.9.1+`（供 `ChristmasSnowOverlay` 生命周期感知暂停使用）
  - `androidx.compose:compose-bom:2026.09.00`（`compose.ui 1.12.1` / `material3 1.4.0` 或较新稳定版）
  - `androidx.compose.ui:ui` / `ui-graphics` / `ui-util`
  - `androidx.compose.foundation:foundation`
  - `androidx.compose.material3:material3`
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2+`
- **单测依赖**：`junit:junit:4.13.2`、`org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2+`
- **Manifest 建议**：在 `<application>` 与主 `<activity>` 添加 `android:enableOnBackInvokedCallback="true"` 以启用系统 2D 预测性返回。

---

## 3. 2 分钟接入新项目（PowerShell 7）

假设新项目包名为 `com.example.myapp`，工程根目录为 `$AppRoot`：

```powershell
$Kit = "D:\DesktopFolder\Code\LinenUI"
$AppRoot = "D:\DesktopFolder\Code\MyNewApp"
$PkgPath = "com\example\myapp"
$PkgName = "com.example.myapp"

# 1. 拷贝源码、字体、OFL 许可与纯 JVM 单测
New-Item -ItemType Directory -Force -Path "$AppRoot\app\src\main\res\font", "$AppRoot\licenses" | Out-Null
Copy-Item "$Kit\src\linen\ui" "$AppRoot\app\src\main\java\$PkgPath\ui" -Recurse -Force
Copy-Item "$Kit\res\font\*" "$AppRoot\app\src\main\res\font\" -Force
Copy-Item "$Kit\licenses\*" "$AppRoot\licenses\" -Force
Copy-Item "$Kit\test\linen\ui" "$AppRoot\app\src\test\java\$PkgPath\ui" -Recurse -Force

# 2. 批量替换默认包名 `linen.ui` 与字体 `R` 导入
Get-ChildItem "$AppRoot\app\src\main\java\$PkgPath\ui","$AppRoot\app\src\test\java\$PkgPath\ui" -Recurse -Filter *.kt | ForEach-Object {
    $c = Get-Content -Raw -Encoding UTF8 $_.FullName
    $c = $c -replace '\blinen\.ui\.R\b[^\r\n]*', "$PkgName.R"
    $c = $c -replace '\blinen\.ui\b', "$PkgName.ui"
    [System.IO.File]::WriteAllText($_.FullName, $c, (New-Object System.Text.UTF8Encoding($false)))
}
```

接入后先跑一次单元测试验证全部物理、玻璃、圆角、排版与导航数学不变量通过：

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

---

## 4. 最小根壳用法示例

`LinenCobaltTheme` 已内置提供 `LocalLinenColors`、`LocalColorScheme`、`LocalDisplayFontFamily`、`LocalLinenTypography`、`LocalReducedMotion`、`LocalMotionSpeedPreset`、`LocalGlassBlurEnabled`、`LocalGlassButtonsEnabled`、`LocalLinenHaptics` 与 `LocalOverscrollFactory provides null`，无需在外层重复包一层 `CompositionLocalProvider`：

```kotlin
LinenCobaltTheme(
    themeMode = LinenThemeMode.SYSTEM,
    colorScheme = LinenColorScheme.SOFT_BENTO, // 可选 PURE_MONO / CHRISTMAS
    displayFont = LinenDisplayFont.SPACE_GROTESK, // 可选 GOOGLE_SANS_FLEX
    hapticsEnabled = true,
    motionSpeed = MotionSpeedPreset.SMOOTH, // 可选 SNAPPY / ELEGANT
    glassBlurEnabled = true,
    glassButtonsEnabled = true,
) {
    val glassBackdrop = rememberLinenGlassBackdropState()
    // 兄弟节点分层：底层内容挂 Modifier.linenGlassSource(glassBackdrop)，
    // 顶栏/底栏/悬浮按钮/Toast/浮层作为同级兄弟挂 linenGlassSurface / linenProgressiveGlassEdge。
}
```

详细视觉 Token、三套配色、实时玻璃分层约束、按钮三态降级、3 层 Z 轴容器接法与 120Hz 性能红线，请阅读同目录的 [DESIGN.md](./DESIGN.md)。

---

## 5. 本地校验与 Gallery 演示工程

本仓库根工程即零侵入 Android Library（`sourceSets` 直接映射 `src/`、`res/`、`test/`），并附带独立 `:gallery` 演示模块（`gallery/`），可在不搬动模板目录的前提下原地构建校验：

```powershell
# 使用 Android Studio 自带 JBR（勿用 IDEA JBR）
$env:JAVA_HOME = 'D:\Software\Common\AS\jbr'
$gradle = "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.8.1-bin\a2l6ltp3k1vth6lwipzm5p2jp\gradle-9.8.1\bin\gradle.bat"

# 1. 跑全部 23 套纯 JVM 单测
& $gradle testDebugUnitTest

# 2. 构建 Gallery 演示 App
& $gradle :gallery:assembleDebug
```

## 6. 开源协议

本项目代码随源项目采用 **GNU GPL v3**（见 [LICENSE](./LICENSE)）；随包字体 `Space Grotesk` 与 `Google Sans Flex` 遵循 **SIL OFL 1.1**（见 [licenses/](./licenses/)）。
