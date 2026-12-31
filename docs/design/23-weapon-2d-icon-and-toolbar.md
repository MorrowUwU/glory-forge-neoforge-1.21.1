# 顶栏调整与自定义 2D 物品图标（降低物品栏/背包渲染压力）

## 1. 顶栏调整（蓝图绘制台）
- 撤销/重做从主顶栏移除，移入 3D 场景顶栏（与「透视」按钮同一行）：三按钮统一 46×14、同一按钮主题与铜金边框，间距 4；仅在绘制台显示（锻造台/精修不显示）。
- 「检查」按钮移至主顶栏最右侧：布局中加入可伸缩占位 `topSpacer`，按钮 `marginRight=0` 贴齐右栏面板右边框。

## 2. 自定义 2D 物品图标
### 数据与校验
- `BlueprintManifest` 新增可选字段 `iconPng`（Base64 PNG，默认 ""，JSON 可选字段向后兼容）；所有 manifest 构造/拷贝（编辑、重命名、切模板、增删形态、sanitize、快照、读库等）均保留该字段。
- 新增 `WeaponIconData`：纯函数校验 PNG 签名 + IHDR，限制原始字节 ≤32KB、宽高 1~128px；提供 `encodeValidated(byte[])` 与 `decodeAndValidate(base64)`。
- 新增服务端 op `set_icon`（仅蓝图绘制台）：校验 Base64 PNG 后经 `BlueprintEdits.withIcon` 更新蓝图（空串清除），同步会话并写入蓝图库；锻造台拒绝。
- 成品数据组件 `ModDataComponents.WEAPON_ICON`（String Base64，持久化 + 网络同步，`ByteBufCodecs.stringUtf8(48000)`）；`WeaponFactory.create` 在蓝图带图标时写入成品。

### 界面（蓝图绘制台 → 属性页底部）
- 新增「物品图标」分区：左侧 44×44 预览框（`SpriteTexture` 绑定动态纹理，无图标显示「无」、无效显示「无效」并红字），右侧「上传图标」「清除图标」按钮，下方提示「PNG ≤32KB · 建议 64×64」。
- 「上传图标」使用 LDLib2 文件对话框（`.png` 过滤，起始目录 `blueprints`），客户端读文件并做字节上限 + `WeaponIconData` + `NativeImage.read` 可解码校验后，将 Base64 通过 `set_icon` 发给服务端；成功后服务端同步刷新预览。「清除图标」发空串清除。

### 渲染（仅 GUI 上下文，减少物品栏/背包压力）
- 新增 `WeaponIconRenderer`：按 Base64 内容 SHA-256 前 24 位缓存动态纹理（`DynamicTexture` + `TextureManager.register`，LRU 64 超出释放旧纹理）。
- `WeaponBlueprintRenderer.renderByItem`：当 `ItemDisplayContext.GUI` 且成品带 `WEAPON_ICON` 时，直接按 1×1 满格平面绘制图标（`RenderType.entityTranslucent` + `bufferSource`，与 GUI 批量绘制同管线，无需 3D 网格烘焙/材质/动画），绘制失败才回退原 3D 渲染；手持/展示等其他上下文仍走 3D。

## 3. 验证
- 单元测试：新增 `WeaponIconDataTest`（合法 PNG 头/非方形/非法签名/超尺寸/超大小/坏 Base64、`withIcon` 保留与清除、JSON 往返与旧 JSON 兼容），全量 **221/221** 通过。
- 实机临时冒烟 13/13 PASS：撤销/重做与透视同栏同尺寸（46×14）且右侧有间距、「检查」右边缘与右栏边框对齐（差值 1px 内→最终 marginRight=0 贴齐）；`set_icon` 后蓝图 manifest 保存图标且属性页预览显示图案；上传文件对话框可打开；用该蓝图组装出的成品携带 `WEAPON_ICON` 组件，HUD 快捷栏与背包中显示 2D 四色图标（像素核验 32×32 物理像素/16×16 GUI 格，方向正确），不再走 3D 渲染。
- 测后清理脚手架/测试世界/测试蓝图并 sha256 还原 `build.gradle`/`GloryForgeClient.java`/`run/options.txt`，`prepareClientRun` 无 quickPlay 残留。
