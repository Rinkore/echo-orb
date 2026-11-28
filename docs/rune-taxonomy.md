# 回声球符文分类与叠加

当前共有 **74 枚启用符文**：主要 19、辅助 19、修饰 27、回响 9。另有 12 个仅为旧档保留的物品 ID，不计入启用数。参见[核心机制](core-mechanics.md)了解连发、世界权限与回收规则。

## 三层分类

| 层级 | 作用 | 是否限制叠加 |
| --- | --- | --- |
| 大类（Role） | 决定在网格中何时、在哪里生效 | 否 |
| 流派（School） | 描述功能，决定物品名与槽位边框色 | 否 |
| 叠加规则 / 互斥组（Stack Rule / Group） | 决定同名或同组效果能否并存 | 是 |

| 大类 | 数量 | 意义 | 基础色 |
| --- | ---: | --- | --- |
| `MAIN` 主要 | 19 | 产生动作，按网格扫描顺序抽取。 | `#38BDF8` |
| `SUPPORT` 辅助 | 19 | 通过直接邻接或中继连接辅助主要节点。 | `#F59E0B` |
| `MODIFIER` 修饰 | 27 | 修改整个球的飞行、相位、回收或背包等属性。 | `#4ADE80` |
| `ECHO` 回响 | 9 | 为直接邻接的主节点增加触发、条件或复读。 | `#C084FC` |

## 流派与成员

同一流派并不意味着互斥。符文以注册短 ID 列出（物品 ID 使用 `echo_orb:rune_` 前缀）。

| 流派 | 大类 | 色值 | 启用成员 |
| --- | --- | --- | --- |
| `IMPACT` 力场 | 主要 | `#22D3EE` | `shockwave`、`singularity_pull` |
| `MOTION` 位移 | 主要 | `#60A5FA` | `grapple_pull`、`void_platform`、`owner_homing`、`blink_teleport`、`swap_position`、`speed_surge` |
| `TERRAIN` 地形 | 主要 | `#14B8A6` | `precision_mine`、`sponge_absorb`、`obsidian_condense` |
| `DEVICE` 机关 | 主要 | `#818CF8` | `glimmer_beacon`、`redstone_pulse`、`redstone_entity_counter`、`redstone_signal_sampler`、`mechanical_toggle`、`echo_radar` |
| `LIFE` 生命 | 主要 | `#10B981` | `vitality_pulse`、`area_harvest` |
| `AMPLIFY` 增幅 | 辅助 | `#FBBF24` | `power_amp`、`area_expand`、`duration_extend`、`support_relay`、`support_use_limit` |
| `MULTICAST` 连发 | 辅助 | `#FB923C` | `double_cast`、`triple_cast`、`quad_cast` |
| `SPLIT` 分裂 | 辅助 | `#FDE047` | `split_two`、`split_three`、`star_burst`、`cluster_bomb`、`child_track_mother` |
| `HARVEST` 采掘 | 辅助 | `#A3E635` | `magnet_pickup`、`silk_touch`、`fortune_amp` |
| `WARD` 守护 | 辅助 / 修饰 | `#F87171` | `support_insulator`、`terrain_protect`、`ally_exempt` / `mod_ore_filter`、`mod_orb_immune`、`mod_backpack_storage` |
| `KINETIC` 物理 | 修饰 | `#4ADE80` | `speed_boost`、`air_brake`、`mod_elasticity_up`、`mod_elasticity_down`、`mod_gravity_up`、`mod_gravity_down`、`mod_bounces_up`、`mod_bounces_down`、`precision_focus`、`mod_scatter`、`ground_hug`、`brief_hover`、`homing`、`mod_impact_lock`、`mod_child_split` |
| `PHASE` 相位 | 修饰 | `#94A3B8` | `mod_fluid_bounce`、`mod_fluid_pass`、`mod_pierce`、`phase_through` |
| `RECOVERY` 回收 | 修饰 | `#F472B6` | `mod_recovery_drop`、`mod_recovery_destroy`、`mod_recovery_return`、`mod_recovery_teleport`、`mod_recovery_tether` |
| `TRIGGER` 触发 | 回响 | `#C084FC` | `trigger_on_hit`、`trigger_timer`、`trigger_deathrattle` |
| `META` 元编程 | 回响 | `#E879F9` | `echo_counter`、`echo_threshold`、`echo_low_speed`、`meta_echo_repeat`、`meta_alpha`、`meta_omega` |

## 叠加与连发

- **可叠加 (`STACKABLE`)**：同名可多枚生效，例如威力增幅、极速推进；仍遵守各自的数值上限及连接规则。
- **同名唯一 (`UNIQUE_BY_NAME`)**：同一结算范围内只计一枚。例如同一节点的两枚精准采集只算一枚，但不因此排斥时运增幅；具体效果仍可有优先级。
- **同组互斥 (`UNIQUE_BY_TYPE`)**：同一结算范围内按槽位顺序取最后生效者。流派同名不代表其成员都属于互斥组。

| 互斥组 | 范围 | 成员 |
| --- | --- | --- |
| `RECOVERY` 回收 | 全局 | 五种回收修饰符文。`NONE` 是无回收符文的默认模式。 |
| `FLUID` 流体 | 全局 | 水上漂、幽灵潜行。`PASS` 完全忽略水/岩浆的流体阻力与推力。 |
| `TRACKING` 追踪 | 全局 | 自瞄追踪、首响锁定。 |
| `SPLIT` 分裂 | 单个主节点的连接范围（含中继）；可达槽位中槽号最大者生效 | 二分裂、三叉分裂、星形爆散、子母弹。子球归母不属于此互斥组。 |

连发按物理槽位对整跳去重，仅增加抽取数。抽出的每个主节点独立结算相连辅助与回响、分裂、参与数和耐久。未能支付的节点和后续节点不执行，先前已执行的节点不撤销。

## 获取与预览

- 单一 **Echo Orb** 创造标签页支持按大类与流派过滤；符文石形状区分大类，镶嵌色与槽位边框标识流派。红色冲突提示表示叠加限制，不是同流派限制。
- 隔绝符文由空白符文与黏土球合成，减弹符文保留白羊毛，地形保护改用烧制红砖。归巢追踪、子球归母、连锁分裂分别使用空白符文配指南针与末影珍珠、指南针与紫水晶碎片、回响碎片与海晶砂粒（Prismarine Crystals）。
- 以下三枚均为无序合成：提速用空白符文、火焰弹和糖；回响：低速阈值用空白符文、蜂蜜瓶和红石比较器；限次用空白符文、时钟和红石火把。
- 百纳符文用空白符文与箱子无序合成。装入背包后，其他槽可收纳普通物品并按原有上限堆叠；取下百纳符文后仍可取出已存物品，但不能继续放入。潜影盒等禁止嵌套的物品不可放入。
- 高阶球与进阶符文还可从结构箱获取；普通世界生成不会给球附带内置符文。

## 废弃与兼容

`AlwaysCast` 是已废弃的存档键，读取时忽略，保存时不再写入。12 个停用的旧符文 ID 为 `material_sensor`、`mod_hitbox_up`、`mod_hitbox_down`、`support_dir_up`、`support_dir_down`、`support_dir_left`、`support_dir_right`、`support_overload_core`、`time_slow`、`excavate_3x3`、`healing_wave`、`echo_cond_skip`。它们不进入配方、结构战利品池或创造标签页，也不参与网格连线或玩法计算；仅保留物品注册 ID 以兼容旧存档。这些注册 ID 与旧存档键的兼容标记预定在下个大版本移除。
