# 反应釜整体机壳 · 三维外观样机 v1

阶段：**几何样机，尚未接入游戏，仍属于「临时站位」**。

实景对照见 [Create 游戏实景研究](../reference-study.md)。2026-09-06 已直接修改 Blender 原生材质：使用按方块单位映射的 UV、16 texel/格的明确砖缝和木纹图案、分面明暗；替换此前量化噪声和反光材质。输出来自 Blender 实际渲染，没有使用图像模型重绘或整图像素化。

风格依据是同目录 `approved-concept.png`：整个多方块的顶边、底边和四角形成一套连续外框，**木质在包边中间，黄铜压住两侧棱线**。内部保留砖、玻璃与功能部件的独立墙格。没有裸原木立柱，也没有逐方块重复的小机壳面板。

## 交付

- `output/reactor-prototype-v1.blend`：可编辑 Blender 工程，含 Small、Medium、Large、Before、Clearance、Overview、PixelCloseup 七个场景。
- `output/pixelcloseup.png`：直接由 Blender 渲染的局部近景，用于检查纹理像素，而不是将整张成图降分辨率。
- `output/overview.png`：三种尺寸的同尺度比较。
- `output/small.png` / `medium.png` / `large.png`：独立外观预览。
- `output/before.png`：中型釜隐藏附加外框，墙体、玻璃和部件布局与 Medium 相同。
- `output/clearance.png`：角部、顶部、底部部件的包边让位样例。
- `output/geometry-check.json`：尺寸与包边/部件预留区检查结果。
- `config.json` + `build_scene.py` + `pixel_materials.py`：可复现的参数、几何和材质构建脚本；亦嵌入 `.blend` 的 Text 数据块。

## 几何约定

1 Blender 单位 = 1 Minecraft 方块。样机用 Blender Z 轴朝上；未来游戏适配需转换至 MC Y 轴朝上。

| 样机 | 外尺寸（宽×深×高） | 内部墙环层数 | 玻璃布局 |
|---|---|---|---|
| Small | 3×3×3 | 1 | 侧面单格观察窗 |
| Medium | 5×5×5 | 3 | 正面局部开窗、侧面竖窗 |
| Large | 7×7×7 | 5 | 正面与侧面大面积玻璃，功能格保留 |

尺寸依据：`ReactorControllerBlockEntity.minSize/maxSize/minRings/maxRings` 当前允许外宽 3～7、墙环层数 1～5；封顶高度 = 墙环层数 + 底板 1 + 顶盖 1。本轮展示封顶釜，避免将 `getHeight()` 的内部墙环数误作外部总高度。

`VesselBlockEntity.tryAssemble` 检查完整底板、周边墙环与完整/全空顶盖。搅拌头按 `StirringHeadBlock` 的现有规则占据顶盖格，上接竖轴；概念图中的额外横梁没有作为游戏结构要求带入样机。

## 自动包边的拟议规则

- 整体边框宽 **6/16 格**，黄铜压边宽 **1/16 格**；木质位于两条压边之间。
- 边框截面粗细不随釜尺寸缩放，仅长度随整机宽、高延伸。木纹由预览材质生成，不拉伸现有游戏纹理。
- 外框薄覆于壳体表面，不替换底层石头方块。脚本将这些对象标为 `layer = AutoFrame`。
- 每个功能部件预留 **13/16 格见方**的正面空间；样机法兰面板宽 0.64 格。包边与预留区重叠时进行矩形裁切，让位于部件。
- `Clearance` 特意把部件放到角部和顶底边界，检查被裁开的边框。这些是**离线几何探针，不代表当前每一种端口都允许这样放置或能正常绑定**。
- 当前造型中少量凸出壳体的厚度需在游戏适配阶段审查相邻方块、碰撞与遮挡；本样机没有添加或验证游戏碰撞箱。

## 检查范围与限制

构建时检查各样机生成的全部包边矩形不侵入同面部件预留区，再检查包含转角接缝与顶部翻边的实际三维包围盒不侵入部件预留体积，并检查盒体法线朝外；另枚举 3～7 的宽、高组合及六个边界位置，共 150 个尺寸/位置案例，校验裁切算法。它们不替代客户端射线交互、结构绑定、能力代理或流体渲染测试。

根据“核心在于 Blender 生成的要是像素效果”的反馈，`pixel_materials.py` 直接建立原生节点材质。盒体按各面创建 `BlockUnits` UV，坐标以方块为单位；先乘 16 再向下取整，生成错缝砖纹和分段纵向木纹，不随模型长度拉伸。黄铜面使用明暗边框，细压棱保持单像素宽的几何截面。材质使用五色离散色板与基于面法线的简单明暗，去掉写实反射、AO 和像素材质的小倒角。金属面轮廓由几何和面内边界表达，不强行把整个模型轮廓栅格化。

构建报告检查 11 个像素材质的 texel 标记、无 Noise/WhiteNoise 节点，以及盒体 UV 存在和缩放为 1。灯光仍用于玻璃、仪表底色与摄影棚地面；Cycles 降噪用于这些非像素材质的采样噪点。玻璃、液面和仪表的细几何尚未完成统一的游戏资源像素化，不宣称已经完成全资产正式美术。

这些材质节点、透明玻璃/液面和仪表仍是样机表现，**不是正式像素 PNG/UV 贴图、化学颜色或真实读数**。未改变 `src/`、`tools/gen_species.py`、反应逻辑、注册与服务器。本轮不需要 Gradle 测试或打包；后续若接入游戏资源和渲染，再按仓库影响范围验证。

参考过本仓库釜结构、搅拌头渲染以及 Create `FluidTankRenderer` 的控制器集中渲染方式。未来外框接入仍优先复用 Create 渲染设施；当前 `.blend` 并不直接导出为游戏格式。

## 重建

在仓库根目录运行（PowerShell）：

```powershell
& 'C:/Program Files/Blender Foundation/Blender 4.5/blender.exe' --background --threads 8 --python art/reactor/prototype-v1/build_scene.py
```

修改 `config.json` 的尺寸、包边截面或渲染分辨率后重建。只渲染指定场景可追加 `-- --only Medium,Overview`；只生成工程可追加 `-- --no-render`。保持三个 variants 条目的 Small/Medium/Large 名称，供总览引用。

在 Blender 打开工程，通过顶部场景选择器切换；`<名称> | Reactor` 集合是模型，`<名称> | Studio` 是布景。Overview 使用集合实例，独立样机编辑会同步反映到总览。
