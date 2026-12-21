# LinenUI 设计与工程规范（DESIGN.md）

> 本文件面向开发者与 AI 编码助手：新建应用复用 `LinenUI` 时，请直接遵守以下配色体系、实时玻璃引擎约束、组件语义、触感分级与动效物理不变量，避免破坏已验收质感与 120Hz 流畅度。

---

## 1. 三套精品明暗配色与排版体系（`theme/LinenCobaltTokens.kt`、`ContinuousRoundedCornerShape.kt`）

全站所有组件 **100% 读取 `LocalLinenColors.current`**，严禁在业务页面硬编码明暗色值。每套主题的开关、选中指示、日历顶帽、按钮等控件主色统一由色票收敛管理（一套主题一套统一控件主色）。

### 1.1 三套主题 × 明暗 = 6 套色票
- **`LinenColorScheme.SOFT_BENTO`（雾紫，默认）**
  - 浅色：冷雾灰画布 `#F5F5F9` → 无硬框纯白浮卡 `#FFFFFF`（冷调弥散投影）→ 曜石黑核心锚点 `#141418` → 薰衣草紫 `#6B4EFF` 点缀（WCAG AA `onCobalt` ≥ 4.5:1）。
  - 深色：冷夜幕炭灰画布 `#111118`（非纯黑）→ 无硬框暗浮卡 `#1A1A24`（`0.5dp` 顶部极淡高光）→ 防眩光珍珠白核心锚点 `#EAEAF2 → #DCDCE6` + `#121216` 深字 → 暗底柔雾紫 `#B8A4FF`。
- **`LinenColorScheme.PURE_MONO`（黑白）**
  - 浅色：纯白画布 `#FFFFFF` → 无阴影浅灰卡 `#F6F6F8`（`lightCardHasShadow = false`）→ 顶栏浮岛 `#F2F2F6` → 曜石黑核心锚点 `#111113` → 瑞士钴蓝 `#2563EB` 点缀。
  - 深色：纯中性炭灰 `#161618` → 无硬框卡片 `#202024` → 防眩光珍珠白锚点 `#F0F0F3 → #E2E2E6` → `#7AAEFF` 钴蓝点缀。
- **`LinenColorScheme.CHRISTMAS`（圣诞）**
  - 浅色：暖羊皮纸画布 `#F7F4EE` → 温暖雪白浮卡 → 圣诞绯红 `#C03A4B` 与松绿点缀。
  - 深色：深冬冷松夜幕 `#0F1412` → 暗松浮卡 → 柔和亮莓红 `#EA7180` 点缀。
  - 配套独立跨主题氛围层 `ChristmasSnowOverlay`（可独立开关，自动监听 `Lifecycle.State.RESUMED` 暂停与 `rememberReducedMotion()` 降级）。

### 1.2 双展示可变字体与连续圆角（Squircle）
- **数字与标题字体**：`DisplayFontFamily` 通过 `LinenDisplayFont` 在 **`SPACE_GROTESK`（默认）** 与 **`GOOGLE_SANS_FLEX`** 间全局切换（自动配置 `FontVariation.weight(400..700)` 与 `tnum` 等宽数字）；中文正文回退 `LinenUiFont`，HEX/路径使用 `LinenMonoFont`。
- **全站连续圆角**：`ContinuousRoundedCornerShape` 提供 iOS 级平滑曲率过渡（带线程安全 LRU `ContinuousOutlineCache`），`LinenCobaltTheme` 自动注入 `LinenMaterialShapes` 兜底原生 Material3 组件；阴影轮廓通过 `shape.shadowCompatibleShape()` 防非凸路径异常。
- **零图标库依赖**：内置 57 枚统一描边线性图标 `LinenLineIcons` 与底部导航微表情图标 `LinenNavIcons`，无需引入 `material-icons-extended`。

---

## 2. 实时玻璃引擎与按钮表面层级（`LinenGlassBackdrop.kt`、`LinenButtons.kt`、`LinenPebbleSurface.kt`）

### 2.1 全局实时玻璃架构与铁律
- **独立兄弟源原则（Vulkan 自引用红线）**：底层滚动内容挂 `Modifier.linenGlassSource(backdropState)`；所有玻璃顶栏、底栏、悬浮按钮、Toast 与浮层**必须作为同级兄弟节点**挂在源容器外部，**严禁**将任何采样玻璃或 `GraphicsLayer` 嵌套进 `linenGlassSource` 子树（Android 17 / Vulkan 会触发 `RenderNode::prepareTreeImpl` 自引用崩溃）。
- **两段式无边界渐进边缘模糊**：顶栏与底栏区域统一用 `Modifier.linenProgressiveGlassEdge(...)`，高顶栏须传固定物理 `featherHeightDp`（配合 `clipRect` 防内容穿帮），禁止退回百分比羽化。
- **降采样与滚动节流**：表面模糊层采用 `0.25x`（`GLASS_SURFACE_RECORD_DOWNSCALE`）降采样，折射透镜层采用 `0.45x`（`GLASS_LENS_RECORD_DOWNSCALE`）；滚动期按 `GLASS_SOURCE_SCROLL_MIN_INTERVAL_NANOS`（~60Hz）节流录制，静止或滚动结束强制刷新最终帧；关闭 `LocalGlassBlurEnabled`、开启系统「移除动画」或低于 API 31 时零离屏开销回退。
- **瞬态浮层离线模糊**：上下文菜单等瞬态浮层使用 `WindowBlurBackdrop` + 纯 Kotlin `FastBitmapBlur`（3-pass BoxBlur）与 `linenContextGlassSurface`（含 Vibrancy 饱和度增益与世界锁定），不引入滚动期每帧模糊。

### 2.2 按钮三态材质与表面层级

通过 `resolveButtonGlassMode(...)` 自动裁决四种渲染态：
1. `REALTIME_GLASS`：API 31+、开启模糊与玻璃按钮、非卡片表面且存在兄弟 `LinenGlassBackdrop`（顶栏与悬浮按钮）。
2. `SPECULAR_GLASS`：卡片内部按钮（`LocalOnCardSurface == true`）或无实时源时的零离屏镜面玻璃卵石（防滚动掉帧与自引用）。
3. `CLASSIC_PEBBLE`：关闭 `LocalGlassButtonsEnabled` 时统一回退经典实体卵石材质。
4. `DISABLED_FLAT`：禁用态扁平低对比度样式。

| 组件 | 物理规格 | 材质与语义规则 |
| :--- | :--- | :--- |
| **一级主按钮** (`LinenPrimaryButton`) | 通栏 `48.dp` / 独立 `42.dp`，`CircleShape` | 浅色曜石黑顶光胶囊 + 白字；深色珍珠白防眩光胶囊 + 黑字（支持 `ANCHOR_BUTTON` 实时玻璃） |
| **顶栏按钮** (`LinenBackButton` / `LinenTopBarIconButton` / `LinenTopBarTonalButton`) | 正圆 `42×42.dp` / 胶囊高 `42.dp`，水平内边距 `16.dp` | 浅色禁用 `well` 作底色；走 `PEBBLE_BUTTON` 实时玻璃或纯白 + `0.75dp` 描边卵石，无脏阴影 |
| **次级按钮** (`LinenSecondaryButton`) | 高 `44.dp`，`CircleShape` | 自动感知 `LocalOnCardSurface`：页面画布走 `SECONDARY`，纯白卡片/弹窗内切换 `CARD_SECONDARY` 防融白 |
| **卡片内三阶操作胶囊** (`LinenCardActionButton`) | 高 `38.dp`，`CircleShape`，水平内边距 `16.dp` | 无硬框：`NEUTRAL`、`ACCENT`、`DANGER`（深色提亮玫瑰红胶囊保证可读性） |
| **精简悬浮玻璃底栏** (`LinenFloatingTabBar`) | `52.dp` 外壳 + `4.dp` 内边距 + `44.dp` 同心滑块 | 仅选中项显示图标与标签、未选中仅图标；支持跟手弹性拖拽、`VelocityTracker` 续飞、通过 `TabPagerProgressMapping` + `TapSwitchDriveGate` 与 `HorizontalPager` 实时同步；AA 对比度 `>= 4.5` 由单测守护 |
| **通用表单与选择器** | `LinenTextField`、`LinenSearchBar`、`LinenChip`/`LinenFilterChipRow`、`LinenCheckbox`/`LinenRadioRow`、`LinenLinearProgress`/`LinenCircularIndicator`、`LinenSkeleton`/`linenShimmer`、`LinenEmptyState`/`LinenErrorState`、`LinenBadgeDot`/`LinenCountBadge`、`LinenSegmentedPillRow`、`LinenSlider`、`LinenDatePickerDialog`、`LinenWheelTimePickerDialog`、`LinenModalBottomSheet`、`LinenModalDialog`、`LinenToastOverlay` | 统一连续圆角、景深背板、无障碍语义与触感联动（详表见 [COMPONENTS.md](./COMPONENTS.md)） |

---

## 3. 语义触感系统（`haptics/LinenHaptics.kt`）

全应用统一经由 `LocalLinenHaptics.current` 触发，严格遵守应用开关、系统触摸振动开关与省电模式约束，禁止散落原始 `HapticFeedback` 调用：
- `tick()`：轻量棘轮刻度（切换 Tab、开关、列表项展开、回顶吸附）
- `segmentTick()`：分段胶囊与离散刻度切换清脆反馈（统一 Vibrator 通道）
- `click()`：清脆实体确认（打开卡片、点击按钮）
- `confirm()`：成功完成反馈（保存成功、导入完成）
- `reject()`：校验失败 / 越界拦截 / 危险操作拒绝
- `menuOpen()`：长按上下文菜单弹出确认级 Pop 触感
- `hoverTick()`：一指扫选菜单项时的极轻线性马达刻度触感（缓存 `PRIMITIVE_LOW_TICK@0.40f`，严格轻于 `TICK@0.62f`）
- **冷却防连震（`HapticCooldownPolicy`）**：每类语义触感独立最小间隔（`HOVER_TICK 22ms` / `TICK 28ms` / `SEGMENT 35ms` / `CLICK 40ms` / `CONFIRM|REJECT|MENU_OPEN 90ms`），互不阻塞且彻底杜绝快速滑扫糊震。
- **全版本兼容**：`AndroidManifest.xml` 预声明 `VIBRATE` 权限；API 29 补齐 `EFFECT_DOUBLE_CLICK` / `EFFECT_HEAVY_CLICK`；API 33+ 交由 `VibrationAttributes.USAGE_TOUCH` 原生管控系统触摸振动开关。

---

## 4. 系统级双轨物理动效中枢（`theme/LinenMotion.kt`、`motion/`）

### 4.1 空间弹簧表（`SMOOTH 1.00x` 基准，$k = (2\pi / T)^2$）

| 槽位 | 基准周期 $T$ | 阻尼比 $d$ | 适用场景 |
| :--- | :--- | :--- | :--- |
| `InteractivePressDown` | `0.15s` | `0.95` | 按钮/卡片按下下沉（`ELEGANT` 档上限钳制 `1.06x` 防发粘） |
| `Interactive` (Release) | `0.18s` | `0.88` | 按压松手回弹、拖拽与预测返回跟手 |
| `Micro` | `0.24s` | `0.84` | 开关滑块、图标微表情、弹窗入场、微状态切换 |
| `Compact` | `0.31s` | `0.86` | 悬浮底栏胶囊落位、分段滑块、悬浮返回胶囊 |
| `PagerSnap` | `0.33s` | `0.98` | 顶层 Tab `HorizontalPager` 相邻切页耦合吸附 |
| `Surface` | `0.36s` | `0.95` | BottomSheet 入场、翻页、折叠面板 |
| `ContainerEnter` | `0.285s` | `1.00` | 全屏容器展开（临界阻尼高响应零过冲，前 100ms 达成约六成位移） |
| `ContainerExit` | `0.335s` | `1.00` | 全屏容器收起、BottomSheet 退场、弹窗收起（柔和落位保留余韵） |
| `jellyRebound` | `0.24s` | `0.68` | 果冻按压/拖拽释放 Q 弹收敛 |
| `menuAnchorRebound` | `0.24s` | `0.78` | 长按菜单聚焦源卡片微弹回正 |

### 4.2 三档速度 + 独立系统降级
- **三档用户速度**（不提供「关闭」档）：`SNAPPY (0.78x, +0.03d, effects 0.80x)` / `SMOOTH (1.00x)` / `ELEGANT (1.18x, +0.01d, effects 1.12x)`。
- **独立系统「移除动画」通道**：`LocalReducedMotion`（由 `observeReducedMotionState()` 实时监听 `ANIMATOR_DURATION_SCALE == 0`）单独承载无障碍降级——启用时退化为 `snap()` 或轻量纯淡入淡出（`REDUCED_MOTION_FADE_MS`），跳过撒花与实时模糊。
- **双轨解耦**：空间属性走 `Spatial.*` 弹簧；透明度/遮罩/颜色走 `Effects.*`，时长锚定在配对空间周期 $T$ 的 **35%–50%**，早于位移干净收尾。

### 4.3 3 层 Z 轴无缝容器栈与手势接力
1. **`Z=0` 主空间层**：主 Tab `HorizontalPager`（外层嵌套局部禁用横滑时 `userScrollEnabled` 必须基于 `settledPage`）+ `LinenFloatingTabBar`，外挂 `Modifier.depthBackgroundTransition(...)`；
2. **`Z=0.5` 独立压暗层**：`DepthScrimOverlay`（全屏覆盖不随 `Z=0` 缩放，防四周露边）；
3. **`Z=1` 一级 `ContainerTransformHost`**：承载详情页 / 设置二级页；
4. **`Z=2` 二级 `ContainerTransformHost`**：承载全屏编辑页（弹出时驱动 `Z=1` 同步景深退场）。

可展开源控件修饰链顺序不可颠倒：
```kotlin
Modifier
    .motionAnchor(
        key = SharedMotionKeys.item("home", item.id),
        cornerRadiusDp = 24f,
        surfaceColor = colors.card, // 必须精确等于控件实际背景底色
    )
    .motionPressScale() // 必须在 motionAnchor 内层，仅缩放绘制层，不污染锚点坐标
```

---

## 5. 120Hz 性能与防回归红线

1. **禁止在滚动项内挂载实时模糊或 `dropShadow`/`shadow()`**；全局实时玻璃严格走兄弟源 + 滚动 60Hz 节流 + `0.25x` 降采样，禁止主背景全时 `alwaysRecord` 或引入 Haze 每项实时模糊；卡片层次优先用 `1.dp` 细边框区分。
2. **所有高频动画与滚动状态必须在 `graphicsLayer {}` / `drawBehind {}` / `drawWithContent {}` / `derivedStateOf` 中延后读取**，避免逐帧重组。
3. **高密度列表/网格按压**优先使用零空闲分配的 `LinenPressScaleIndication` 单例，滚动期零 `Animatable` 分配。
4. **容器变形不变量**：
   - 空载时不得挂载 `blockUnderlyingTouches`；收起飞行卸载交互子树改绘零命中区 `targetSnapshotLayer`，支持 0ms 连点抢占；
   - 严禁 `GraphicsLayer` 自引用录制（Android 17 / Vulkan 禁忌）；
   - `MotionAnchorRegistry` 过渡期冻结 `boundsInRoot`、滚动视口与底栏上沿，避免重复扣减底栏安全高度；
   - `PredictiveBackVelocityTracker.computeReleaseVelocity(directionSign)` 在 `1f → 0f` 收起时**必须传 `-1f`**。
5. **系统 Stretch Overscroll**：`LinenCobaltTheme` 默认注入 `LocalOverscrollFactory provides null`，子页勿恢复系统 Stretch FBO。
6. **托管二级页返回键**：凡托管于 `ContainerTransformHost` 内的页面，须先判断 `if (!LocalContainerHandlesBack.current)` 再注册 `BackHandler`。
