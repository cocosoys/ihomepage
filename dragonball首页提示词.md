# Dragonball（龙珠 C）首页・完整细节提示词

> 用途：把本文件内容整段或分段提交给其他 AI，用于 1:1 复刻这个 Minecraft 体素风格的「龙珠主题服务器首页」。
> 所有尺寸、颜色、时长、数量均来自现有工程源码（Vue3 + Vite + three.js），可直接作为硬性规格。
> 若对方是
>
> **文生图 / 文生视频 AI**
>
> ：用「第二部分」。
> 若对方是
>
> **前端 /three.js 代码 AI**
>
> ：用「第三部分」，并把「第一部分主提示词」一并贴上。
> 想一次性交代全部：直接整段复制「第一部分」。



***

## 第一部分・主提示词（可整段复制）

请构建一个 Minecraft 服务器的「龙珠（Dragon Ball）主题全屏首页」，技术上使用 Vue 3（组合式 API `<script setup>`）、Vite 5、three.js 实现，整体为 Minecraft 体素（voxel）像素美术，所有纹理使用最近邻过滤（NearestFilter）保持硬边像素感，关闭抗锯齿，阴影使用 PCFSoftShadowMap。页面占满整个浏览器视口（100vw × 100vh，禁止出现滚动条），使用透视相机，FOV 38，近裁面 0.1，远裁面 260。

**整体氛围**：场景是那美克星风格的黄昏残阳战场。背景为近黑的暖黑色 #0a0704，指数雾 FogExp2 颜色 #140b06、密度 0.026。天空是一个半径 90 的 BackSide 球体，用自定义着色器做三段垂直渐变：天顶 #0a0704、中段 #2e1206、地平线焰橙 #b03a10，过渡使用 smoothstep。光照包含：半球光（天空色 #5a4a6a、地面色 #2a1a0c、强度 0.6）；主方向光 #ffe2b0 强度 0.95、位置 (7,13,6)、投射 1024² 阴影；橙色轮廓光 #ff7a18 强度 0.65、位置 (-6,4,-8)。

**碎裂地表**：用 InstancedMesh 单 drawcall 渲染三层漂浮碎石，随机数使用固定种子保证每次结果一致。第一层石头 150 块、半径 1.6–13、基准高度 -0.55、方块尺寸 1、染色 #8a7050、不倾斜；第二层圆石 60 块、半径 2.2–11、高度 -0.2、尺寸 0.8、染色 #6b5638、随机倾斜；第三层基岩 26 块、半径 6–15、高度 0.4、尺寸 1.3、染色 #4a3a28、随机倾斜。每块带随机方位角、±0.35 的高度抖动、随机 Y 旋转、±0.7 的 X/Z 倾斜、0.7–1.6 的随机缩放。角色脚下加一个半径 1.5 的黑色半透明（opacity 0.42）圆形接触阴影。

**体素角色**：身高 4.4 世界单位（单位 U = 4.4/32），标准 Minecraft 六盒模型，像素尺寸为：头 8×8×8、身体 8×12×4、左右手臂各 4×12×4、左右腿各 4×12×4。皮肤为单张纹理逐面 UV 裁切，材质为 MeshLambertMaterial、alphaTest 0.35；自动识别 legacy 64×32（左肢镜像）、modern 64×64（独立左肢 + 1.08 倍 overlay 第二层）、DBC 紧凑 128×64 三种布局。四肢枢轴在肩 / 髋（盒顶），头与躯干绕盒中心旋转。头发是真正的 3D 立体尖刺（不是贴图），使用 flatShading 的 Lambert 材质，每 3 个发刺用一个 0.7 倍暗色材质。提供四种发型：悟空黑发（16 个发刺、色 #141008）、悟空超赛（26 个发刺、色 #ffcf1a）、特兰克斯黑发（9 个发刺、色 #1c1408）、特兰克斯超赛（17 个发刺、色 #ffe023）。头发组相对头中心下移 4U 挂在颈枢轴上。

**气焰**：复刻 DBC 的**粒子火壳**（`EntityAura2.func_70071_h_` + `EntityCusPar` + `RenderCusPar.fieldPass2`），不是面片。
> 说明：`RenderAura2` 里那 16 个交叉倾斜面只在 `CLIENT_DA14` 开启时才画；真正决定观感的是 `CLIENT_DA13` 的粒子系统 —— 每 tick 在玩家周围体积内生成一批大火焰帧方片，各自上升 / 长大 / 淡出，叠成**动态的立体火壳**。

mod 权威参数：

- 每 tick 3 次循环 × 2 颗（`jinryuudragonbc` 与 `jinryuumodscore` 两张 `bens_particles.png`），稳态约 66 颗可见
- 生成盒：x/z ∈ ±(玩家宽×3×1.3)/2 = ±1.17 格；y = rand×(身高×1.4) − 身高/2 − 0.3（脚下一路到头顶上方）
- 上升：moty = (rand×0.9+0.9) × (life×0.07)，life = 0.8×身高 → 0.09~0.18 格/tick（≈1.8~3.6 格/秒）
- 寿命 21 tick；尺寸随寿命线性 0 → 32px×data5（1.38~2.76 格）
- 透明度：每 tick ±0.08，0 → 0.4（5 tick）→ 0（约 6 tick），之后保持 0 直到寿命结束
- 相机朝向方片（data42=0）、无自转、普通混合 `glBlendFunc(770,771)`、`depthMask(false)`、`alphaFunc > 0.0039`
- 颜色 = 气焰色（帧贴图本身是纯白 255,255,255，全靠 tint 上色）；帧取两张贴图 row4（dbc col0~7 / modscore col0~2）
- L3 组（`colL3 > 0`）：life×0.8、宽度×0.8、y 固定 −1.0、用 `colorl3`
- 界王拳额外挂第二个火壳（mod `DBCKiTech:1235` 的 aura2）

各形态口径：

| 形态 | 颜色 | 粒子峰值 alpha | L3 | 额外 |
|---|---|---|---|---|
| 常态 | #ffffff | 0.55 | — | — |
| 超赛 | #ffe14d | 0.55 | colorl3 #EFFAFA（峰值 0.2） | — |
| 界王拳 | #fe0000 | 0.55 | — | 红色随机折线闪电 + 第二个火壳（峰值 0.4） |

实现口径：`InstancedBufferGeometry` 单 drawcall + 着色器内做相机朝向 billboard；所有长度按 K = 身高/1.8 从 mod 的「格」换算到本场景单位；随机数按 tick 播种保证可复现。

另有一个爆气环：8 个火焰面、仰角 50°、方位角依次为 \[90,0,-45,180,-90,-136,136,45]、生命周期 20 帧。

**龟派气功（Kamehameha）**：波束为七盒结构而非圆柱 —— 核心是 5×5 沿 Z 轴拉伸的长射线，波前头部包含 20×20×20 的膨大块、5×30×5 竖翼、5×5×30 横翼、以及 25×15×15 / 15×25×15 / 15×15×25 三个外壳，截面呈「十字翼 + 球状头」。波束总长 17、半径 0.34，初始方向归一化向量 (-1,-0.16,0.62)，加法混合，带 0.82～1 的脉冲与自转。配套一个青色 #bfefff 蓄力掌心球（半径 0.34，缩放 0.25→1.2，最高 opacity 0.85），位置始终取双手中点；一个金色 #ffdd66 圆环（Torus），变身瞬间扩张到约 5.2 倍；一个青色点光源（范围 22，强度最高 7）。场景中还漂浮 60 个（窄屏 36 个）橙色 #ff9a3c 上升余烬粒子。

**播放时间轴（单镜头，总时长 4200ms）**：①蓄力 1100ms—— 角色下沉 0.22、双臂收拢、掌心球出现、战力值从 0 涨到 900,000；②变身 600ms—— 切换超赛、金发金焰、标题点亮、战力跳到 150,000,000、金环扩张、镜头推进；③波束 900ms—— 双臂前伸（旋转 -1.30）、波束伸出、点光源增强；④终态定格 1600ms—— 波束淡出、手臂回落、角色轻微浮动。运镜三个关键帧：蓄力位 (3.8,1.9,14) 看向 (0,2.5,0)；爆发位 (2.5,1.5,5.2) 看 (0,2.9,0)；终态位 (4.4,2.2,14) 看 (-0.8,3.1,0)，缓动函数 ease = 1-(1-x)^3。

**交互**：鼠标 / 触摸拖拽可水平旋转视角（范围 ±0.85），滚轮缩放（范围 -2.5～7）；右下角控制面板可切换三种形态与四种发型、并提供「重播爆发」按钮；支持 URL 深链参数 `?form=base|ssj|kaioken&hair=goku|ssj|trunk|strunk&phase=`，面板操作回写 URL；左下角 IP 按钮点击复制服务器地址；尊重系统 prefers-reduced-motion（降级为静态终态）。

**UI 覆盖层（HTML，叠在 3D 画布之上）**：顶部居中为当前相位小字（12px、字距 0.5em、橙色发光）；左上角为竖排（writing-mode: vertical-rl）服务器名大标题（30–64px、字重 900、骨白色、带发光与 3px 褐色硬阴影，最多显示 6 个字、逐字入场），旁边竖排英文副标题「DRAGON BLOCK C」，并配一条 2px 金色渐变竖线；右上角为「BATTLE POWER」标签 + 亮绿色 #7cff6b 等宽战力数字（Consolas、带绿色发光）+ 形态名；左下角为 IP 复制按钮（Consolas、左侧 2px 橙色边框）、口号、在线人数（带 8px 圆点）、操作提示；右下角为切角（clip-path）半透明黑底按钮组，选中态为金底黑字。窄屏（<768px）下标题改为横排、面板全宽、隐藏操作提示。

**数据**：通过 GET `/api/plugins/ihomepages/homepage/config`、`/live`、`/action/list` 读取，字段含 branding.server-name、branding.slogan、server.ip、live.online、live.max、live.show-online-count；兜底值：服务器名「Minecraft Server」、口号「从零开始・建造一切・永不删档」。开发环境由本地 mock 拦截 `/homepage/*`（dev 端口 5188）。



***

## 第二部分・文生图 / 文生视频 AI 专用提示词

### 2.1 静态画面（中文）

Minecraft 体素像素风格，龙珠主题，黄昏残阳下的破碎漂浮岩石战场，地平线橙红色焰光、天顶墨黑，一个方块构成的超级赛亚人角色站在碎石中央，金色立体尖刺头发，周身环绕金色火焰气焰与上升火星，双手向前推出青蓝色龟派气功波束，波束带十字翼与球状波头、发光强烈，画面有体积雾与像素硬边质感，电影级光影，暗色调高对比，居中构图，16:9。

### 2.2 静态画面（英文关键词，可附加）

Minecraft voxel art, Dragon Ball theme, Super Saiyan blocky character, golden spiky 3D hair, glowing golden flame aura, floating ember particles, charging a cyan-blue Kamehameha energy beam, cross-shaped fins and bulbous beam head, shattered floating rock battlefield, dusk sunset, orange horizon glow fading to black sky, volumetric fog, hard pixel edges, nearest-neighbor pixelated texture, dramatic cinematic lighting, dark moody high contrast, centered composition, 16:9.

### 2.3 动画 / 视频分镜（按时间轴）

单镜头一镜到底，共 4 个阶段：①蓄力（角色下沉、双臂收拢、掌心聚起青色光球、火星环绕）；②变身（头发由黑变金、金色气焰爆发、金色冲击环扩张、镜头快速推近）；③龟派气功（双臂前推、青蓝波束从掌心射出并贯穿画面、强光闪烁）；④终态定格（波束消散、角色金发站立、轻微浮动）。镜头先远后近再拉远，全程保持像素体素风格，无写实皮肤、无模糊柔边。

### 2.4 负面提示词（避免出现）

写实真人、照片级、柔边、抗锯齿模糊、高清圆润皮肤、多余手指、肢体畸形、圆柱状激光、现代都市、文字水印、低分辨率噪点、非方块的流畅毛发、二次元赛璐璐脸（必须是 Minecraft 方块脸）。



***

## 第三部分・前端 /three.js 代码 AI 专用提示词

### 3.1 工程与构建约束



* Vue 3 + Vite 5，`<script setup>` 组合式 API；three.js 以本地 vendor 模块方式引入（不要写死 npm 依赖）。

* `base: './'`（相对路径，便于子目录托管）；构建输出目录指向 `src/main/resources/pages-dist/dragonball`，`emptyOutDir: true`、`assetsInlineLimit: 0`。

* three.js 拆成独立 manual chunk（命名 `three`），`chunkSizeWarningLimit: 700`。

* 渲染器：`new THREE.WebGLRenderer({ antialias: false, powerPreference: 'high-performance' })`，`shadowMap.enabled = true`、`shadowMap.type = PCFSoftShadowMap`。

* 像素比：桌面 `min(devicePixelRatio, 2)`，容器宽 <768 时 `min(devicePixelRatio, 1.5)` 并降低粒子数。

* 组件卸载 / 主题切换时必须完整 dispose：几何体、材质、renderer 全部释放；`document.hidden` 时暂停 tick，恢复时把隐藏时长补回时间轴，避免跳相位；用 ResizeObserver 监听容器尺寸。

### 3.2 必须实现的模块（建议拆分）



1. `createPlayer(skinUrl, { height:4.4, hair })`：六盒模型 + 皮肤 UV 裁切 + 立体头发；暴露 `setSkin / setHair / parts / ready`。

2. `createAuraShell(opts)`：粒子火壳（InstancedBufferGeometry 单 drawcall，相机朝向 billboard）+ 42 火星 + 可选闪电；暴露 `update / setColor / setColorL3 / setAlpha / setEnabled / setLightning`。粒子贴图两张：`bens_particles.png`（jinryuudragonbc）+ `bens_particles_jrm.png`（jinryuumodscore），按 32px 帧拼成图集。

3. `createAuraRing(ringUrl, opts)`：8 面爆气环，方位角 \[90,0,-45,180,-90,-136,136,45]。

4. `createBeam(spriteUrl, { length:17, radius:0.34, rect:[0,0,80,40] })`：七盒结构，暴露 `update(k,t) / setColor`。

5. `createBlockField(texture, placements, size)`：InstancedMesh 单 drawcall 碎石。

6. 场景控制器：维护时间轴 t0、形态 / 发型状态、运镜与用户 orbit/zoom，暴露 `tick / selectForm / selectHair / replay / staticFinal / dispose`。

### 3.3 形态表（直接照抄的数据结构）



```
const DB_FORMS = {
  base:    { label:'常态 · 黑发',  hair:'goku', skin:'goku', beam:0x66d9ff, bp:'9,000',       aura:{ color:0xffffff, speed:20 } },
  ssj:     { label:'超赛 · 金发',  hair:'ssj',  skin:'ssj',  beam:0x9fe8ff, bp:'150,000,000', aura:{ color:0xffe14d, speed:20, colL3:0xEFFAFA } },
  kaioken: { label:'界王拳 · 红焰', hair:'goku', skin:'goku', beam:0xff5a4a, bp:'180,000,000', aura:{ color:0xfe0000, speed:20, lightning:true, lightningRed:true, aura2:true } }
}
const DB_HAIRS = ['goku','ssj','trunk','strunk']
const DB_T = { charge:1100, transform:600, beam:900, settle:1600 } // 合计 4200ms
```

### 3.4 色板（CSS 变量，直接照抄）



```
--bg:#0a0704; --acc:#ffcf1a; --acc2:#ff7a18; --bone:#f4ead2;
--dim:#a8895a; --dim2:#6b5636; --glow:rgba(255,122,24,.55);
--panel-bg:rgba(10,7,4,.72); --panel-bd:#3a2e14;
--on-bg:#ffcf1a; --on-fg:#160f02; --on-bd:#fff3c4;
--replay-bg:rgba(224,52,43,.16); --replay-bd:#e0342b;
/* 战力数字专用亮绿 #7cff6b，字体 Consolas / Courier New，等宽数字 tnum */
```

### 3.5 验收标准（完成后自检）



* 任意分辨率（含 21:9、16:10、1366×768）背景铺满全屏，无黑边、无滚动条；UI 不被裁切、无元素重叠。

* 四种发型、三种形态切换时气焰 / 波束颜色与上表一致；界王拳可见红色闪电。

* 时间轴四段时长准确，总时长 4200ms；重播可回到初始并重新播放。

* 拖拽旋转、滚轮缩放、IP 复制、URL 深链、reduced-motion 均可用。

* 卸载后无 GPU 泄漏（几何体 / 材质 /renderer 已 dispose）。



***

## 附：素材与目录事实清单（供对方理解，不必生成）



* 素材根目录：`dragonball-assets/`，分 `blocks/`（20 张 Minecraft 方块贴图）、`chars/dbc/`（10 个角色皮肤）、`fx/dbc/`（16 张气焰 / 能量特效）。

* 当前场景实际使用：皮肤 `chars/dbc/goku.png`、`goku_ssj.png`、`trunks1.png`；特效 `fx/dbc/bens_particles.png`（jinryuudragonbc，帧 row4 col0~7）、`fx/dbc/bens_particles_jrm.png`（jinryuumodscore，帧 row4 col0~2）、`fx/dbc/auraring.png`、`fx/dbc/energy.png`（波束头部光晕的颜色源）；方块 `blocks/stone.png`、`cobblestone.png`、`bedrock.png`。

* 资源在代码中必须动态绑定（如 `:src`），不要写成会被构建器当模块解析的静态相对路径。