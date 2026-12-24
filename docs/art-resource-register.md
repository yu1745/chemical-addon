# 美术资源登记表

> 2026-12-23 随项目清洗删去已移除资源的行；9 月之后新增或重绘的资源尚未补登。
>
> 盘点日期：2026-09-06。以当前工作区（含尚未提交的压滤机修改）为准。此表登记美术采用状态；代码功能完成状态仍以 [progress.md](progress.md) 为正本。

## 状态口径

| 状态 | 含义 |
|---|---|
| 临时站位 | 当前外观尚未作为正式美术验收采用；包括脚本生成、借用材质、简化模型及已有动态渲染。沿用本次要求的状态文字。 |
| 已经采用正式实现 | 正式资源已经替换并接入，完成客户端视觉验收，确认采用后才改为此状态。 |

本次按项目负责人的判断，所有条目初始化为「临时站位」，「已经采用正式实现」为 0。借用 Create / Forge 渲染基础设施或拥有连接纹理、动画，不自动等于正式美术；后续正式方案仍可复用这些基础设施。

按可独立替换的资源组登记，同一组的方向贴图、连接变体或蒙版合并一行；多方块整机表现独立分类，不以控制器贴图代替。表中路径相对 `src/main/resources/assets/chemicaladdon/`；生成的方块状态与模型还需检查 `src/generated/resources/assets/chemicaladdon/`。

## 方块贴图

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 分液口 `decant_port` | `textures/block/decant_port.png` | 临时站位 |
| 分液软管 `decant_hose` | `textures/block/decant_hose.png` | 临时站位 |
| 反应釜控制器 `reactor_controller` | `textures/block/reactor_controller.png`、`textures/block/reactor_controller_open.png` | 临时站位 |
| 丝杆压滤机动力头 `filter_press` | `textures/block/filter_press.png`、`textures/block/filter_press_cake_marker.png`、`textures/block/filter_press_feed_marker.png`、`textures/block/filter_press_wash_marker.png` | 临时站位 |
| 过滤机框架 `filter_press_frame` | `textures/block/filter_press_frame.png`、`textures/block/filter_press_frame_end.png` | 临时站位 |
| 过滤机滤面 `filter_press_screen` | `textures/block/filter_press_screen.png` | 临时站位 |
| 过滤机管汇端 `filter_press_manifold` | `textures/block/filter_press_manifold_bottom.png`、`textures/block/filter_press_manifold_front.png`、`textures/block/filter_press_manifold_side.png`、`textures/block/filter_press_manifold_top.png` | 临时站位 |
| 沉淀池控制器 `settling_basin` | `textures/block/settling_basin.png` | 临时站位 |
| 煅烧炉控制器 `furnace_controller` | `textures/block/furnace_controller.png` | 临时站位 |
| 电解槽 `electrolyzer` | `textures/block/electrolyzer.png` | 临时站位 |
| 温度计（表贴） `thermometer_panel` | `textures/block/thermometer.png` | 临时站位 |
| 压力表（表贴） `pressure_gauge_panel` | `textures/block/pressure_gauge.png` | 临时站位 |
| pH 计（表贴） `ph_gauge_panel` | `textures/block/ph_gauge.png` | 临时站位 |
| 波美计（表贴） `baume_gauge_panel` | `textures/block/baume_gauge.png` | 临时站位 |
| 浊度计（表贴） `turbidity_gauge_panel` | `textures/block/turbidity_gauge.png` | 临时站位 |
| 液位计（表贴） `liquid_level_gauge_panel` | `textures/block/liquid_level_gauge.png` | 临时站位 |
| 搅拌头 `stirring_head` | `textures/block/stirring_head_bottom.png`、`textures/block/stirring_head_side.png`、`textures/block/stirring_head_top.png` | 临时站位 |
| 气体分布器 `gas_distributor` | `textures/block/gas_distributor.png`、`textures/block/gas_distributor_back.png`、`textures/block/gas_distributor_front.png`、`textures/block/gas_distributor_side.png` | 临时站位 |
| 催化托盘 `catalyst_tray` | `textures/block/catalyst_tray_back.png`、`textures/block/catalyst_tray_front.png`、`textures/block/catalyst_tray_side.png` | 临时站位 |
| 计量投料口 `metering_inlet` | `textures/block/metering_inlet_back.png`、`textures/block/metering_inlet_front.png`、`textures/block/metering_inlet_side.png` | 临时站位 |
| 化学玻璃 `chemical_glass` | `textures/block/clear_glass.png` + `clear_glass/*.png`（16 张）；借用匠魂贴图与连接纹理方案，归属见 [THIRD_PARTY.md](../THIRD_PARTY.md) | 临时站位 |
| 共用 / 附属纹理 `gauge_needle` | `textures/block/gauge_needle.png` | 临时站位 |
| 共用 / 附属纹理 `stirring_impeller` | `textures/block/stirring_impeller.png` | 临时站位 |
| 共用 / 附属纹理 `stirring_shaft` | `textures/block/stirring_shaft.png` | 临时站位 |

## 物品贴图

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 氯化铵 `ammonium_chloride` | `textures/item/ammonium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化铵晶粒 `ammonium_chloride_grain` | `textures/item/ammonium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 铵离子试纸 `ammonium_paper` | `textures/item/ammonium_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 氯化钡试纸 `barium_chloride_paper` | `textures/item/barium_chloride_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 氯化钙 `calcium_chloride` | `textures/item/calcium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化钙晶粒 `calcium_chloride_grain` | `textures/item/calcium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 碱式碳酸铜 `copper_carbonate` | `textures/item/copper_carbonate.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 样品瓶 `fluid_vial` | `textures/item/fluid_vial.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成锥形瓶轮廓 | Helium 稿（2026-12-24，待用户验收） |
| fluid_vial_mask `fluid_vial_mask` | `textures/item/fluid_vial_mask.png`；锥形瓶液体蒙版，与 `fluid_vial` 一起验收 | Helium 稿（2026-12-24，待用户验收） |
| 石膏 `gypsum` | `textures/item/gypsum.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成片状石膏晶体 | Helium 稿（2026-12-24，待用户验收） |
| 硬度试纸 `hardness_paper` | `textures/item/hardness_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成双色指示区 | Helium 稿（2026-12-24，待用户验收） |
| 有效氯试纸 `hypochlorite_paper` | `textures/item/hypochlorite_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 石灰石 `limestone` | `textures/item/limestone.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成层理灰岩块 | Helium 稿（2026-12-24，待用户验收） |
| 石蕊试纸 `litmus_paper` | `textures/item/litmus_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成红紫蓝分区 | Helium 稿（2026-12-24，待用户验收） |
| 氯化镁 `magnesium_chloride` | `textures/item/magnesium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化镁晶粒 `magnesium_chloride_grain` | `textures/item/magnesium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 混合盐渣 `mixed_residue` | `textures/item/mixed_residue.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成描边盐渣块 | Helium 稿（2026-12-24，待用户验收） |
| 酚酞试纸 `phenolphthalein_paper` | `textures/item/phenolphthalein_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 氯化钾 `potassium_chloride` | `textures/item/potassium_chloride.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成浅粉菱形钾盐晶 | Helium 稿（2026-12-24，待用户验收） |
| 氯化钾晶粒 `potassium_chloride_grain` | `textures/item/potassium_chloride_grain.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 生石灰 `quicklime` | `textures/item/quicklime.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成多孔熟料块 | Helium 稿（2026-12-24，待用户验收） |
| 岩盐 `rock_salt` | `textures/item/rock_salt.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成立方岩盐晶 | Helium 稿（2026-12-24，待用户验收） |
| 粗海盐 `raw_salt`、洗涤海盐 `washed_salt` | `textures/item/`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）分别生成湿结盐块与结晶盐堆 | Helium 稿（2026-12-24，待用户验收） |
| 转鼓刮片机 `drum_flaker` | `models/block/drum_flaker*.json`、`textures/block/drum_flaker_drum.png`，其余借用 Create 与原版贴图 | 临时站位 |
| 旋转喷淋器 `sprayer` | `models/block/sprayer*.json`、`textures/block/sprayer_*.png`、`pipe_flange_face.png`，由 `tools/gen_machine_textures.py` 生成 | 重做稿（2026-12-23，待用户验收） |
| 盐酸合成炉 `acid_synthesizer` | `models/block/acid_synthesizer_*.json`、`textures/block/acid_*.png`、`chlorine_flame*.png`、`copper_band.png`，同上脚本 | 重做稿（2026-12-23，待用户验收） |
| 回转窑、球磨机、棒磨机 `rotary_kiln` `ball_mill` `rod_mill` | `models/block/rotary_kiln*.json`、`ball_mill*.json`、`rod_mill*.json`、`drum_roller.json`、`ring_gear_teeth.json`，贴图由 `tools/gen_machine_textures.py` 生成 | Helium 稿（2026-12-24，待用户验收） |
| 颚式破碎机、斗式提升机、振动筛 `jaw_crusher` `bucket_elevator` `vibrating_screen` | `models/block/` 下同名前缀的 JSON，由 `tools/gen_solids_models.py` 生成 | Helium 稿（2026-12-24，待用户验收） |
| 转鼓过滤机 `drum_filter` | `models/block/drum_filter*.json`、`textures/block/filter_*.png`，由 `tools/gen_solids_models.py` 与 `tools/gen_machine_textures.py` 生成 | Helium 稿（2026-12-24，待用户验收） |
| 多层焙烧炉 `hearth_roaster` | `models/block/hearth_roaster_*.json`、`textures/block/roaster_*.png`，同上两个脚本 | Helium 稿（2026-12-24，待用户验收） |
| 盐耙 `salt_rake` | `models/block/salt_rake.json`，借用 Create 与原版贴图 | 临时站位 |
| 岩盐晶粒 `rock_salt_grain` | `textures/item/rock_salt_grain.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 硝酸银试纸 `silver_nitrate_paper` | `textures/item/silver_nitrate_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 熟石灰 `slaked_lime` | `textures/item/slaked_lime.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成 | Helium 稿（2026-12-24，待用户验收） |
| 纯碱 `soda_ash` | `textures/item/soda_ash.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成平顶白粉堆 | Helium 稿（2026-12-24，待用户验收） |
| 重碱 `sodium_bicarbonate` | `textures/item/sodium_bicarbonate.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成高尖白粉堆 | Helium 稿（2026-12-24，待用户验收） |
| 硫磺 `sulfur` | `textures/item/sulfur.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成不规则黄色晶体 | Helium 稿（2026-12-24，待用户验收） |
| 温度调试棒 `temperature_debug` | `textures/item/temperature_debug.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成玻璃温度计（创造栏已隐藏） | Helium 稿（2026-12-24，待用户验收） |
| 五氧化二钒催化剂 `vanadium_pentoxide` | `textures/item/vanadium_pentoxide.png`；固体通用模板按物种着色 | 临时站位 |
| 广泛 pH 试纸 `wide_ph_paper` | `textures/item/wide_ph_paper.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成五段比色条 | Helium 稿（2026-12-24，待用户验收） |
| 漂白粉 `bleaching_powder` | `textures/item/bleaching_powder.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成绑口麻袋与浅青标签 | Helium 稿（2026-12-24，待用户验收） |
| 碳酸镁 / 氢氧化镁 / 氢氧化铁 / 氢氧化亚铁 / 氢氧化铜及其晶粒、十水碳酸钠及晶粒、石膏/石灰石/生石灰/熟石灰/纯碱/重碱/硫磺/碱式碳酸铜晶粒 | `textures/item/*.png`；由 `tools/gen_tab_icons.py`（经 `gen_species.py`）生成差异化形体 | Helium 稿（2026-12-24，待用户验收） |

## 物品外观补充（动态桶与方块物品）

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 氨气桶 `ammonia_bucket` | `models/item/ammonia_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氨水桶 `ammonia_water_bucket` | `models/item/ammonia_water_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化铵液桶 `ammonium_chloride_solution_bucket` | `models/item/ammonium_chloride_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 饱和盐水桶 `brine_bucket` | `models/item/brine_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化钙液桶 `calcium_chloride_solution_bucket` | `models/item/calcium_chloride_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 二氧化碳桶 `carbon_dioxide_bucket` | `models/item/carbon_dioxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 烧碱液桶 `caustic_soda_solution_bucket` | `models/item/caustic_soda_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯气桶 `chlorine_bucket` | `models/item/chlorine_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 石膏浆桶 `gypsum_slurry_bucket` | `models/item/gypsum_slurry_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 盐酸桶 `hydrochloric_acid_bucket` | `models/item/hydrochloric_acid_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氢气桶 `hydrogen_bucket` | `models/item/hydrogen_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化氢桶 `hydrogen_chloride_bucket` | `models/item/hydrogen_chloride_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 石灰乳桶 `milk_of_lime_bucket` | `models/item/milk_of_lime_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| mixture_bucket `mixture_bucket` | `models/item/mixture_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氧气桶 `oxygen_bucket` | `models/item/oxygen_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 纯碱液桶 `soda_ash_solution_bucket` | `models/item/soda_ash_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 重碱浆桶 `sodium_bicarbonate_slurry_bucket` | `models/item/sodium_bicarbonate_slurry_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 二氧化硫桶 `sulfur_dioxide_bucket` | `models/item/sulfur_dioxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 三氧化硫桶 `sulfur_trioxide_bucket` | `models/item/sulfur_trioxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 硫酸桶 `sulfuric_acid_bucket` | `models/item/sulfuric_acid_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 导热油桶 `thermal_oil_bucket` | `models/item/thermal_oil_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 方块物品外观（对应上表全部方块） | 普通 BlockItem 复用方块模型；仪表另有 `VesselGaugeItemRenderer`。随对应方块逐项验收，不能因没有 item PNG 而漏记 | 临时站位 |

## 多方块结构渲染

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 釜：反应釜 `reactor_controller` | `ReactorControllerRenderer` + `VesselFluidRenderer`；现有壳体、液位/气相/沉积表现。已确认整机「木质居中、黄铜压棱」包边方向；2026-09-06 制作 [Blender 外观样机](../art/reactor/prototype-v1/README.md)，已在原生 Blender 材质中实现按方块尺度的像素砖纹/木纹及分面明暗，尚未接入游戏或完成正式材质验收 | 临时站位 |
| 池：沉淀池 `settling_basin` | `SettlingBasinRenderer` + `VesselFluidRenderer`；液面与底泥层，外壳仍使用现有方块材质 | 临时站位 |
| 炉：煅烧炉 `furnace_controller` | 已有炉结构代码与静态方块外观；客户端未注册专属炉内容物 Renderer，炉膛/料层等整体表现尚待制作 | 临时站位 |
| 专机：丝杆压滤机 `filter_press` | `FilterPressRenderer` + `FilterPressStructure`；三种滤面尺寸、multipart 框架与端口、旋转丝杆和移动压板。几何由 `tools/gen_filter_press_models.py` 生成，材质仍占位，未做客户端实机视觉验收 | 临时站位 |

## 部件动态渲染（配合整机验收）

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 搅拌头 / 轴 / 叶轮 | `StirringHeadRenderer`；已有旋转、叶轮与液位跟随 | 临时站位 |
| 分液软管 | `DecantHoseRenderer`；软管部件表现 | 临时站位 |
| 催化托盘 | `CatalystTrayRenderer` + `models/block/catalyst_tray_internal.json`；内部托盘表现 | 临时站位 |
| 世界内仪表 | `VesselGaugeRenderer` / `VesselGaugeItemRenderer`；共用表盘、指针与读数表现 | 临时站位 |

## 流体贴图（补充范围）

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| `ammonia` | `textures/fluid/ammonia_still.png` / `ammonia_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `carbon_dioxide` | `textures/fluid/carbon_dioxide_still.png` / `carbon_dioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `chlorine` | `textures/fluid/chlorine_still.png` / `chlorine_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `hydrogen` | `textures/fluid/hydrogen_still.png` / `hydrogen_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `hydrogen_chloride` | `textures/fluid/hydrogen_chloride_still.png` / `hydrogen_chloride_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `mixture` | `textures/fluid/mixture_still.png` / `mixture_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `oxygen` | `textures/fluid/oxygen_still.png` / `oxygen_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `sulfur_dioxide` | `textures/fluid/sulfur_dioxide_still.png` / `sulfur_dioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `sulfur_trioxide` | `textures/fluid/sulfur_trioxide_still.png` / `sulfur_trioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `thermal_oil` | `textures/fluid/thermal_oil_still.png` / `thermal_oil_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |

## 统计

计数单位为表中资源组，非 PNG 数、注册物品数或工作量；不同类目可能引用同一底图。

| 类目 | 临时站位 | 已经采用正式实现 |
|---|---:|---:|
| 方块贴图 | 27 | 0 |
| 物品贴图 | 31 | 0 |
| 物品外观补充（动态桶与方块物品） | 22 | 0 |
| 多方块结构渲染 | 4 | 0 |
| 部件动态渲染（配合整机验收） | 4 | 0 |
| 流体贴图（补充范围） | 10 | 0 |
| 合计 | 98 | 0 |

## 维护与边界

- 替换资源时更新对应行；整机几何、材质、动画及不同尺寸/朝向的客户端表现一起验收后，才将多方块条目标为「已经采用正式实现」。填入采用日期和资源/提交依据。
- 本表来自源码、注册、资源文件及生成脚本的快速盘点，未启动客户端作逐项视觉检查。本次只新增文档，不运行资源生成、测试、构建或服务器。
- 塔式资源当前不入现有资源统计：`tower_controller` / `tower_packing` 及原吸收塔已撤销。未来重新实现时新增条目。旧 `filter_press_plate` 已由框架/滤面替代，也不重复登记。
- `plans/README.md` 的“塔和炉尚未完成”是较粗的计划表述；当前源码已有炉式垂直切片（见 progress），但没有专属炉 Renderer。不能据此漏记炉，也不能写成完整炉式美术已完成。
- 贴图来源主要为 [gen_species.py](../tools/gen_species.py)，方块采用关系见 [AllBlocks.java](../src/main/java/com/yu1745/chemicaladdon/registry/AllBlocks.java)，动态渲染接入见 [ChemicalAddonClient.java](../src/main/java/com/yu1745/chemicaladdon/ChemicalAddonClient.java)。脚本表内条目数及旧注释不作为当前注册数量。
