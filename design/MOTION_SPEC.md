# Money Manager Ex 浩科优化版 — 动效与微交互规范（风格 C · 冰雾拟态毛玻璃）

## 1. 动效语言与节制原则

- **视觉母题**：通透冰雾玻璃在轻盈气流上的“低惯性阻尼微动（Crisp Frosted Motion）”，无炫技弹性抖动、无掉帧模糊重绘。
- **渲染约束（流畅性底线）**：所有交互动效仅驱动 GPU 合成属性（`translationY`、`scaleX`、`scaleY`、`alpha`）及 `ProgressBar` 整型进度动画；严禁在滚动列表中逐帧重算实时模糊或频繁触发 `requestLayout()`。
- **无障碍退化**：当系统 `Settings.Global.ANIMATOR_DURATION_SCALE == 0` 或用户开启减少动态效果时，全部过渡时长自动降为 `0ms` 直接到位。

## 2. 界面状态与手势动效清单

| 交互场景 | 触发手势/状态 | 动效曲线与时长 | 中断/取消回退 |
| --- | --- | --- | --- |
| 首页 2×2 快捷卡片 / 扩展中心卡片按压 | `ACTION_DOWN` / `UP` / `CANCEL` | `scaleX/Y: 1.0 → 0.975` (`90ms` Decelerate)，抬起回弹 `1.0` (`140ms` FastOutSlowIn) | `ACTION_CANCEL` 立即取消在途动画并复位 `scale=1.0` |
| 主操作胶囊按钮「+ 记一笔」按压与滚动避让 | 按压 / 列表滚动 | 按压 `scale 0.96` (`90ms`)；上滑隐藏 `translationY +120dp` + `alpha 0` (`200ms` AccelerateDecelerate)，回顶平滑复位 | 随时反向滚动可从当前 `translationY` 平滑折返，无跳变 |
| 金额隐私切换（眼睛图标） | 点击导航栏眼睛按钮 | 净资产总计、总资产/负债胶囊与收支数字执行 `alpha 1.0 → 0.35 → 1.0` (`160ms`) 轻柔淡切 | 连续快速点击自动 cancel 上一次动画并立即以最新隐私态渲染 |
| 本月收支进度条加载 | 数据加载完成 | `ObjectAnimator` `progress 0 → target` (`420ms`, `DecelerateInterpolator(1.6f)`) | 重新刷新时先 cancel 旧 animator 再从当前值过渡 |
| 首页首屏卡片入场 | 首次进入首页 | 仅首次创建做轻微上浮显现 (`translationY 10dp → 0dp`, `alpha 0 → 1`, `220ms`, 每层错峰 `35ms`) | 旋转或快速切走时直接终态展示，不阻塞点击 |
| 弹窗 / 溢出菜单 / 更新提示框 | 打开与关闭 | AppCompat / Material 标准缩放淡入（背景压暗 `dimAmount 0.56`，高不透明冰雾卡面杜绝透字） | 返回键或点击外部立即安全收起，无残留遮罩 |
