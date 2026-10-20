# 美术资源登记表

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
| 化工砖 `chemical_brick` | `textures/block/chemical_brick.png` | 临时站位 |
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
| 换热器 `heat_exchanger` | `textures/block/heat_exchanger.png` | 临时站位 |
| 压缩机 `compressor` | `textures/block/compressor.png` | 临时站位 |
| 温度计 `thermometer` | `textures/block/thermometer.png` | 临时站位 |
| 温度计面板 `thermometer_panel` | `textures/block/thermometer_panel.png` | 临时站位 |
| 压力表 `pressure_gauge` | `textures/block/pressure_gauge.png` | 临时站位 |
| 压力表面板 `pressure_gauge_panel` | `textures/block/pressure_gauge_panel.png` | 临时站位 |
| 电导率计 `conductivity_gauge` | `textures/block/conductivity_gauge.png` | 临时站位 |
| 电导率计面板 `conductivity_gauge_panel` | `textures/block/conductivity_gauge_panel.png` | 临时站位 |
| pH 计 `ph_gauge` | `textures/block/ph_gauge.png` | 临时站位 |
| pH 计面板 `ph_gauge_panel` | `textures/block/ph_gauge_panel.png` | 临时站位 |
| 波美计 `baume_gauge` | `textures/block/baume_gauge.png` | 临时站位 |
| 波美计面板 `baume_gauge_panel` | `textures/block/baume_gauge_panel.png` | 临时站位 |
| 浊度计 `turbidity_gauge` | `textures/block/turbidity_gauge.png` | 临时站位 |
| 浊度计面板 `turbidity_gauge_panel` | `textures/block/turbidity_gauge_panel.png` | 临时站位 |
| 液位计 `liquid_level_gauge` | `textures/block/liquid_level_gauge.png` | 临时站位 |
| 液位计面板 `liquid_level_gauge_panel` | `textures/block/liquid_level_gauge_panel.png` | 临时站位 |
| 终点结晶器 `crystallizer_controller` | `textures/block/crystallizer_controller.png` | 临时站位 |
| 搅拌头 `stirring_head` | `textures/block/stirring_head_bottom.png`、`textures/block/stirring_head_side.png`、`textures/block/stirring_head_top.png` | 临时站位 |
| 气体分布器 `gas_distributor` | `textures/block/gas_distributor.png`、`textures/block/gas_distributor_back.png`、`textures/block/gas_distributor_front.png`、`textures/block/gas_distributor_side.png` | 临时站位 |
| 催化托盘 `catalyst_tray` | `textures/block/catalyst_tray_back.png`、`textures/block/catalyst_tray_front.png`、`textures/block/catalyst_tray_side.png` | 临时站位 |
| 计量投料口 `metering_inlet` | `textures/block/metering_inlet_back.png`、`textures/block/metering_inlet_front.png`、`textures/block/metering_inlet_side.png` | 临时站位 |
| 过程状态发送器 `process_state_transmitter` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| 化工 PLC `plc_controller` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| PLC 输入输出模块 `plc_io` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| 试纸检测箱 `test_paper_detector` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| ORP / pe 计 `orp_gauge` | 借用 `textures/block/pressure_gauge.png`；尚无独立材质 | 临时站位 |
| 流量计 `flow_meter` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| 固体料层计 `solid_bed_gauge` | 借用 `textures/block/chemical_brick.png`；尚无独立材质 | 临时站位 |
| 化学玻璃 `chemical_glass` | `textures/block/clear_glass.png` + `clear_glass/*.png`（16 张）；借用匠魂贴图与连接纹理方案，归属见 [THIRD_PARTY.md](../THIRD_PARTY.md) | 临时站位 |
| 共用 / 附属纹理 `gauge_needle` | `textures/block/gauge_needle.png` | 临时站位 |
| 共用 / 附属纹理 `stirring_impeller` | `textures/block/stirring_impeller.png` | 临时站位 |
| 共用 / 附属纹理 `stirring_shaft` | `textures/block/stirring_shaft.png` | 临时站位 |

## 物品贴图

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 氧化铝 `alumina` | `textures/item/alumina.png`；固体通用模板按物种着色 | 临时站位 |
| 氢氧化铝 `aluminium_hydroxide` | `textures/item/aluminium_hydroxide.png`；固体通用模板按物种着色 | 临时站位 |
| 氨气检测试纸 `ammonia_gas_paper` | `textures/item/ammonia_gas_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 氯化铵 `ammonium_chloride` | `textures/item/ammonium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化铵晶粒 `ammonium_chloride_grain` | `textures/item/ammonium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 硝酸铵 `ammonium_nitrate` | `textures/item/ammonium_nitrate.png`；固体通用模板按物种着色 | 临时站位 |
| 铵离子试纸 `ammonium_paper` | `textures/item/ammonium_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 硫酸铵 `ammonium_sulfate` | `textures/item/ammonium_sulfate.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化钡试纸 `barium_chloride_paper` | `textures/item/barium_chloride_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 铝土矿 `bauxite` | `textures/item/bauxite.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化钙 `calcium_chloride` | `textures/item/calcium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化钙晶粒 `calcium_chloride_grain` | `textures/item/calcium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 亚硫酸钙 `calcium_sulfite` | `textures/item/calcium_sulfite.png`；固体通用模板按物种着色 | 临时站位 |
| 氯气检测试纸 `chlorine_gas_paper` | `textures/item/chlorine_gas_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 蓝钴玻璃焰色镜 `cobalt_glass` | `textures/item/cobalt_glass.png`；脚本生成的物品图案 | 临时站位 |
| 碱式碳酸铜 `copper_carbonate` | `textures/item/copper_carbonate.png`；固体通用模板按物种着色 | 临时站位 |
| 硫酸铜 `copper_sulfate` | `textures/item/copper_sulfate.png`；固体通用模板按物种着色 | 临时站位 |
| 硫酸铜晶粒 `copper_sulfate_grain` | `textures/item/copper_sulfate_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 亚铁铁离子试纸 `ferrous_ferric_paper` | `textures/item/ferrous_ferric_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 滤渣 `filter_cake` | `textures/item/filter_cake.png`；固体通用模板按物种着色 | 临时站位 |
| 样品瓶 `fluid_vial` | `textures/item/fluid_vial.png`；脚本生成的物品图案 | 临时站位 |
| fluid_vial_mask `fluid_vial_mask` | `textures/item/fluid_vial_mask.png`；采样瓶液体蒙版，与 fluid_vial 一起验收 | 临时站位 |
| 石膏 `gypsum` | `textures/item/gypsum.png`；固体通用模板按物种着色 | 临时站位 |
| 硬度试纸 `hardness_paper` | `textures/item/hardness_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 有效氯试纸 `hypochlorite_paper` | `textures/item/hypochlorite_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 碘 `iodine` | `textures/item/iodine.png`；固体通用模板按物种着色 | 临时站位 |
| 石灰石 `limestone` | `textures/item/limestone.png`；固体通用模板按物种着色 | 临时站位 |
| 石蕊试纸 `litmus_paper` | `textures/item/litmus_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 氯化镁 `magnesium_chloride` | `textures/item/magnesium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化镁晶粒 `magnesium_chloride_grain` | `textures/item/magnesium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 二氧化锰 `manganese_dioxide` | `textures/item/manganese_dioxide.png`；固体通用模板按物种着色 | 临时站位 |
| 混合盐渣 `mixed_residue` | `textures/item/mixed_residue.png`；脚本生成的物品图案 | 临时站位 |
| 硝酸盐亚硝酸盐试纸 `nitrate_nitrite_paper` | `textures/item/nitrate_nitrite_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 氮氧化物检测试纸 `nox_gas_paper` | `textures/item/nox_gas_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 酚酞试纸 `phenolphthalein_paper` | `textures/item/phenolphthalein_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 磷矿 `phosphate_rock` | `textures/item/phosphate_rock.png`；固体通用模板按物种着色 | 临时站位 |
| 磷石膏 `phosphogypsum` | `textures/item/phosphogypsum.png`；固体通用模板按物种着色 | 临时站位 |
| 钾明矾 `potassium_alum` | `textures/item/potassium_alum.png`；固体通用模板按物种着色 | 临时站位 |
| 钾明矾晶粒 `potassium_alum_grain` | `textures/item/potassium_alum_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 氯化钾 `potassium_chloride` | `textures/item/potassium_chloride.png`；固体通用模板按物种着色 | 临时站位 |
| 氯化钾晶粒 `potassium_chloride_grain` | `textures/item/potassium_chloride_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 硝酸钾 `potassium_nitrate` | `textures/item/potassium_nitrate.png`；固体通用模板按物种着色 | 临时站位 |
| 硝酸钾晶粒 `potassium_nitrate_grain` | `textures/item/potassium_nitrate_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 硫氰酸钾试纸 `potassium_thiocyanate_paper` | `textures/item/potassium_thiocyanate_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 生石灰 `quicklime` | `textures/item/quicklime.png`；固体通用模板按物种着色 | 临时站位 |
| 岩盐 `rock_salt` | `textures/item/rock_salt.png`；固体通用模板按物种着色 | 临时站位 |
| 岩盐晶粒 `rock_salt_grain` | `textures/item/rock_salt_grain.png`；晶粒模板按物种着色 | 临时站位 |
| 硝酸银试纸 `silver_nitrate_paper` | `textures/item/silver_nitrate_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 熟石灰 `slaked_lime` | `textures/item/slaked_lime.png`；固体通用模板按物种着色 | 临时站位 |
| 纯碱 `soda_ash` | `textures/item/soda_ash.png`；固体通用模板按物种着色 | 临时站位 |
| 重碱 `sodium_bicarbonate` | `textures/item/sodium_bicarbonate.png`；固体通用模板按物种着色 | 临时站位 |
| 亚硫酸盐试纸 `sulfite_paper` | `textures/item/sulfite_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 硫磺 `sulfur` | `textures/item/sulfur.png`；固体通用模板按物种着色 | 临时站位 |
| 二氧化硫检测试纸 `sulfur_dioxide_gas_paper` | `textures/item/sulfur_dioxide_gas_paper.png`；试纸模板 / 指示色 | 临时站位 |
| 温度调试棒 `temperature_debug` | `textures/item/temperature_debug.png`；调试物品贴图，单独保留登记 | 临时站位 |
| 尿素 `urea` | `textures/item/urea.png`；固体通用模板按物种着色 | 临时站位 |
| 五氧化二钒催化剂 `vanadium_pentoxide` | `textures/item/vanadium_pentoxide.png`；固体通用模板按物种着色 | 临时站位 |
| 广泛pH试纸 `wide_ph_paper` | `textures/item/wide_ph_paper.png`；试纸模板 / 指示色 | 临时站位 |

## 物品外观补充（动态桶与方块物品）

| 资源 / ID | 当前资源或实现 | 状态 |
|---|---|---|
| 空气桶 `air_bucket` | `models/item/air_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氨气桶 `ammonia_bucket` | `models/item/ammonia_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氨水桶 `ammonia_water_bucket` | `models/item/ammonia_water_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化铵液桶 `ammonium_chloride_solution_bucket` | `models/item/ammonium_chloride_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 硝酸铵液桶 `ammonium_nitrate_solution_bucket` | `models/item/ammonium_nitrate_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 硫酸铵液桶 `ammonium_sulfate_solution_bucket` | `models/item/ammonium_sulfate_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 饱和盐水桶 `brine_bucket` | `models/item/brine_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化钙液桶 `calcium_chloride_solution_bucket` | `models/item/calcium_chloride_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 亚硫酸钙浆桶 `calcium_sulfite_slurry_bucket` | `models/item/calcium_sulfite_slurry_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 二氧化碳桶 `carbon_dioxide_bucket` | `models/item/carbon_dioxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 一氧化碳桶 `carbon_monoxide_bucket` | `models/item/carbon_monoxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 烧碱液桶 `caustic_soda_solution_bucket` | `models/item/caustic_soda_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯气桶 `chlorine_bucket` | `models/item/chlorine_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 硫酸铜液桶 `copper_sulfate_solution_bucket` | `models/item/copper_sulfate_solution_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 石膏浆桶 `gypsum_slurry_bucket` | `models/item/gypsum_slurry_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 盐酸桶 `hydrochloric_acid_bucket` | `models/item/hydrochloric_acid_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氢气桶 `hydrogen_bucket` | `models/item/hydrogen_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氯化氢桶 `hydrogen_chloride_bucket` | `models/item/hydrogen_chloride_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 石灰乳桶 `milk_of_lime_bucket` | `models/item/milk_of_lime_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| mixture_bucket `mixture_bucket` | `models/item/mixture_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 硝酸桶 `nitric_acid_bucket` | `models/item/nitric_acid_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 一氧化氮桶 `nitric_oxide_bucket` | `models/item/nitric_oxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 氮气桶 `nitrogen_bucket` | `models/item/nitrogen_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
| 二氧化氮桶 `nitrogen_dioxide_bucket` | `models/item/nitrogen_dioxide_bucket.json`；Forge 动态桶模型，复用原版桶底图与流体蒙版/着色，无独立桶 PNG | 临时站位 |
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
| 釜：终点结晶器 `crystallizer_controller` | 实体继承反应釜，但当前客户端未为其独立 BE 类型注册 Renderer；已有控制器静态外观，内容物渲染接入待补。作为釜的预配置单列，不是第五种通用拓扑 | 临时站位 |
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
| `air` | `textures/fluid/air_still.png` / `air_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `ammonia` | `textures/fluid/ammonia_still.png` / `ammonia_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `carbon_dioxide` | `textures/fluid/carbon_dioxide_still.png` / `carbon_dioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `carbon_monoxide` | `textures/fluid/carbon_monoxide_still.png` / `carbon_monoxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `chlorine` | `textures/fluid/chlorine_still.png` / `chlorine_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `hydrogen` | `textures/fluid/hydrogen_still.png` / `hydrogen_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `hydrogen_chloride` | `textures/fluid/hydrogen_chloride_still.png` / `hydrogen_chloride_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `mixture` | `textures/fluid/mixture_still.png` / `mixture_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `nitric_oxide` | `textures/fluid/nitric_oxide_still.png` / `nitric_oxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `nitrogen` | `textures/fluid/nitrogen_still.png` / `nitrogen_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `nitrogen_dioxide` | `textures/fluid/nitrogen_dioxide_still.png` / `nitrogen_dioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `oxygen` | `textures/fluid/oxygen_still.png` / `oxygen_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `sulfur_dioxide` | `textures/fluid/sulfur_dioxide_still.png` / `sulfur_dioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `sulfur_trioxide` | `textures/fluid/sulfur_trioxide_still.png` / `sulfur_trioxide_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |
| `thermal_oil` | `textures/fluid/thermal_oil_still.png` / `thermal_oil_flow.png` 及对应 `.mcmeta`；现有基础纹理 / 着色 | 临时站位 |

## 统计

计数单位为表中资源组，非 PNG 数、注册物品数或工作量；不同类目可能引用同一底图。

| 类目 | 临时站位 | 已经采用正式实现 |
|---|---:|---:|
| 方块贴图 | 43 | 0 |
| 物品贴图 | 58 | 0 |
| 物品外观补充（动态桶与方块物品） | 32 | 0 |
| 多方块结构渲染 | 5 | 0 |
| 部件动态渲染（配合整机验收） | 4 | 0 |
| 流体贴图（补充范围） | 15 | 0 |
| 合计 | 157 | 0 |

## 维护与边界

- 替换资源时更新对应行；整机几何、材质、动画及不同尺寸/朝向的客户端表现一起验收后，才将多方块条目标为「已经采用正式实现」。填入采用日期和资源/提交依据。
- 本表来自源码、注册、资源文件及生成脚本的快速盘点，未启动客户端作逐项视觉检查。本次只新增文档，不运行资源生成、测试、构建或服务器。
- 塔式资源当前不入现有资源统计：`tower_controller` / `tower_packing` 及原吸收塔已撤销，见 [塔式复审](../plans/04-tower.md)。未来重新实现时新增条目。旧 `filter_press_plate` 已由框架/滤面替代，也不重复登记。
- `plans/README.md` 的“塔和炉尚未完成”是较粗的计划表述；当前源码已有炉式垂直切片（见 progress），但没有专属炉 Renderer。不能据此漏记炉，也不能写成完整炉式美术已完成。
- 贴图来源主要为 [gen_species.py](../tools/gen_species.py)，方块采用关系见 [AllBlocks.java](../src/main/java/com/yu1745/chemicaladdon/registry/AllBlocks.java)，动态渲染接入见 [ChemicalAddonClient.java](../src/main/java/com/yu1745/chemicaladdon/ChemicalAddonClient.java)。脚本表内条目数及旧注释不作为当前注册数量。
