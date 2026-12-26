# LinenUI 组件速查手册（COMPONENTS.md）

> 所有组件 100% 读取 `LocalLinenColors.current`、统一 `ContinuousRoundedCornerShape`、遵循 `LocalReducedMotion` 与 `LocalLinenHaptics`，零 `material-icons-extended` 依赖。

---

## 1. 主题与基础设施

| API | 包 | 说明 |
| :--- | :--- | :--- |
| `LinenCobaltTheme` | `linen.ui.theme` | 根主题容器：注入色票、字体、15 槽位 M3 排版、连续圆角、触感、速度档位、玻璃开关与无障碍降级；支持 `updateSystemBars`。 |
| `LinenColorScheme` | `linen.ui.theme` | `CLASSIC`（系统级 iOS/ColorOS 无影经典 + OLED 纯黑深色）/ `CHRISTMAS`（圣诞专属），每套明暗双票均通过 WCAG AA 对比度单测。 |
| `LinenStrings` / `LocalLinenStrings` | `linen.ui.theme` | 全局中英文文案表（`LinenStrings.Chinese` / `English`），覆盖搜索占位符、日期格式、配色与动效档位标签、无障碍描述。 |
| `LinenCardPalette` | `linen.ui.theme` | 6 色矿物 / 圣诞低饱和卡片色盘（含旧 16 色种子映射与自定义 HEX 收敛）。 |
| `ContinuousRoundedCornerShape` | `linen.ui.theme` | iOS G2 平滑连续圆角，线程安全有界 FIFO 缓存，防 `NaN/Infinity` 与非凸阴影异常。 |
| `LinenMotion` | `linen.ui.theme` | 双轨物理动效中枢（`Spatial` 弹簧 + `Effects` 特效时长解耦），三档速度 `SNAPPY` / `SMOOTH` / `ELEGANT`。 |
| `LocalLinenHaptics` | `linen.ui.haptics` | 7 级语义触感（`TICK` / `SEGMENT` / `CLICK` / `CONFIRM` / `REJECT` / `MENU_OPEN` / `HOVER_TICK`），内置 `HapticCooldownPolicy` 防连震。 |
| `LinenLineIcons` / `LinenNavIcons` | `linen.ui.components` | 57 枚统一描边线性图标 + 通用导航双态图标（`Home` / `Grid` / `Compass` / `Profile` / `Today` / `Settings`，兼容 `Schedule*` 别名）。 |

## 2. 布局、导航与实时玻璃

| 组件 | 核心特性 |
| :--- | :--- |
| `LinenGlassScaffold` | 内置兄弟分层玻璃源，自动清空 `content` 内的 `LocalGlassBackdrop` 防 Vulkan 自引用；计入状态栏与导航栏初始高度。 |
| `LinenCollapsingTopBar` | 滚动折叠大标题 + 两段式无边界渐进边缘模糊 + 回顶点击语义；副标题高度正式计入布局测量。 |
| `LinenSecondaryTopBar` | 二级页吸顶顶栏，保留兄弟玻璃源透传返回与操作按钮，标题含 `heading()` 语义。 |
| `LinenFloatingTabBar` + `rememberLinenTabPagerSync` + `linenTabPagerTransition` | 悬浮液态玻璃底栏，完整支持 RTL 镜像、拖拽续飞、fontScale 感知文字测量；配 `rememberLinenTabPagerSync` 无竞态双向同步与 `linenTabPagerTransition` 景深切页修饰符。 |
| `LinenFloatingReturnCapsule` | 悬浮返回胶囊（`REALTIME_GLASS` / `SPECULAR_GLASS` / `CLASSIC_PEBBLE`）。 |
| `LinenGroupedCard` / `LinenRuledSectionHead` / `LinenListRow` / `LinenFormCaption` | 分组卡片自动注入 `LocalOnCardSurface`；列表行防 `trailingText` 挤扁主标题。 |

## 3. 按钮与选择控件

| 组件 | 核心特性 |
| :--- | :--- |
| `LinenPrimaryButton` | `WIDE` (48dp) / `PILL` (42dp)；`tone = INK`（默认曜石黑/珍珠白锚点）或 `ACCENT`（`cobaltFill`/`onCobalt` 实色强调）。 |
| `LinenSecondaryButton` / `LinenCompactTonalButton` / `LinenCardActionButton` | 自动感知 `LocalOnCardSurface` 防白卡融白；三阶卡片操作 `NEUTRAL` / `ACCENT` / `DANGER`。 |
| `LinenTopBarIconButton` / `LinenBackButton` / `LinenTopBarTonalButton` / `LinenTopBarPrimaryButton` / `LinenTopBarActionCluster` | 统一顶栏玻璃卵石按钮家族，单次清晰触感。 |
| `LinenSwitchRow` | `toggleable(Role.Switch)` 完整状态语义，支持 `enabled`。 |
| `LinenCheckbox` / `LinenCheckboxRow` | 连续圆角复选框，带矢量对勾路径绘制动画。 |
| `LinenRadioButton` / `LinenRadioRow` | 圆点单选框与 `selectable(Role.RadioButton)` 整行选项。 |
| `LinenSegmentedPillRow` | 液态弹性滑块分段胶囊（仅用户交互触发触感，避免程序化更新误震）。 |
| `LinenChip` / `LinenFilterChipRow` | 过滤/标签/可移除胶囊芯片，平滑底色与描边插值。 |
| `LinenSliderRow` | 增量防越界滑块，内置触感刻度、`progressBarRangeInfo`、`setProgress` 无障碍调节与可选步进按钮。 |

## 4. 输入、状态、反馈与浮层

| 组件 | 核心特性 |
| :--- | :--- |
| `LinenTextField` / `LinenSearchBar` | 连续圆角凹槽输入、聚焦/错误平滑描边、清除按钮、密码显隐、字数计数；搜索栏在兄弟玻璃层自动启用实时玻璃。 |
| `LinenEmptyState` / `LinenErrorState` | 优雅空态与错误态，支持 `compact` 卡片内模式及 `actionAnchorKey` 容器变形起飞挂接。 |
| `LinenSkeletonBox` / `LinenSkeletonLine` / `LinenSkeletonCard` / `Modifier.linenShimmer` | 绘制期柔和微光骨架屏，零重组零离屏层，减少动态自动静止。 |
| `LinenLinearProgress` / `LinenCircularIndicator` | 确定/不确定双态线性进度条与圆头细环加载指示器。 |
| `LinenPill` / `LinenStatusBadge` / `LinenBadgeDot` / `LinenCountBadge` | 药丸徽标、状态点、小红点与 `99+` 等宽数字未读气泡。 |
| `LinenToastOverlay` | 底部悬浮提示微胶囊，`liveRegion` 朗读播报（请挂载 `Modifier.align(Alignment.BottomCenter)`）。 |
| `LinenModalBottomSheet` / `LinenModalDialog` | 景深缩放背板 + 玻璃移出快照录制 + 内容区 `LocalOnCardSurface` + `imePadding()`/`systemBarsPadding()`。 |
| `LinenDatePickerDialog` | 月历日期选择器，支持可选 `minDate`/`maxDate` 范围禁用与完整日期无障碍语义。 |
| `LinenWheelTimePickerDialog` | 双滚轮时间选择器，内置冒号 `:` 分隔符与可选 `minuteStep`（1–30 分钟）。 |

## 5. 氛围与动效引擎

- **`ContainerTransformHost` + `Modifier.motionAnchor` + `Modifier.motionPressScale`**：3 层 Z 轴共享容器变形引擎，支持 2D 预测性返回、多槽位并发抓拍、现代零子组合 `ModifierNodeElement` 按压 3D 压感倾斜。
- **`jellyTouchInput` / `jellySurfaceTransform`**：Q 弹果冻按压与拖拽物理形变。
- **`LinenPressScaleIndication`**：高密度滚动列表零空闲分配按压缩放单例。
- **`ChristmasSnowField`** & **`ConfettiBurstOverlay`**：跨主题生命周期感知飘雪氛围层（支持 `calmTabIndex` 指定高密度降噪页）与撒花粒子反馈。
