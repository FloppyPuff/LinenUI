package linen.ui.motion

/**
 * 全局防冲突共享容器 Key 工厂：
 * 严禁仅用业务实体 `id` 做 Key（同一实体可能在列表、网格、分页 Pager 的不同槽位同时出现），
 * 所有可展开源槽位统一通过此工厂生成确定性唯一标识。
 */
object SharedMotionKeys {

    /**
     * 通用列表项 / 网格卡片唯一 Key。
     * @param scope 来源场景（如 `"home"` / `"grid"` / `"search"`）
     * @param id 业务实体 ID
     * @param slot 可选槽位区分符（同一实体在同一场景出现多次时传入，避免锚点覆盖）
     */
    fun item(
        scope: String,
        id: Any,
        slot: Any? = null,
    ): String = if (slot == null) "item:$scope:$id" else "item:$scope:$id:$slot"

    /** 设置页 / 分组导航行唯一 Key。 */
    fun settingItem(route: String): String = "setting:$route"

    /** 独立创建 / 操作按钮唯一 Key（供顶栏 `+` / `+ 新建` / FAB 等使用）。 */
    fun createAction(scene: String): String = "create:$scene"

    /**
     * 预加载分页容器（如 `HorizontalPager`）内的操作按钮唯一 Key。
     * 必须带上当前页标识 [pageKey]（如日期、页码、TabId），防止邻页预加载按钮覆盖注册表坐标。
     */
    fun pagedAction(scene: String, pageKey: Any): String = createAction("$scene:$pageKey")

    /**
     * 空态卡内新建按钮唯一 Key（带分页标识 [pageKey]）。
     * 保存成功后空态卡片往往会消失，配合 [isEmptyStateAction] 可自动触发安全退场兜底。
     */
    fun emptyStateAction(pageKey: Any): String = "$EMPTY_STATE_ACTION_PREFIX$pageKey"

    /** 判断一次转场是否源自空态新增按钮（源控件消失时返回需走原位微缩淡出兜底）。 */
    fun isEmptyStateAction(key: String?): Boolean =
        key?.startsWith(EMPTY_STATE_ACTION_PREFIX) == true

    private const val EMPTY_STATE_ACTION_PREFIX = "create:empty_state:"
}
