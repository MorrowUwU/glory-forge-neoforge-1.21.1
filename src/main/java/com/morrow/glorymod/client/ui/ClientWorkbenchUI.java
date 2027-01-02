package com.morrow.glorymod.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.SceneEditor;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.SceneObject;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.math.Ray;
import com.lowdragmc.lowdraglib2.math.Transform;
import com.lowdragmc.lowdraglib2.gui.texture.ColorBorderTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Tab;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TabView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.assembly.MazeGenerator;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.assembly.QualityMath;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.PartTemplateRef;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintException;
import com.morrow.glorymod.blueprint.BlueprintFormRef;
import com.morrow.glorymod.blueprint.BlueprintIO;
import com.morrow.glorymod.blueprint.BlueprintLink;
import com.morrow.glorymod.blueprint.BlueprintPart;
import com.morrow.glorymod.blueprint.BlueprintPort;
import com.morrow.glorymod.blueprint.BlueprintValidator;
import com.morrow.glorymod.blueprint.WeaponIconData;
import com.morrow.glorymod.client.render.WeaponIconRenderer;
import com.morrow.glorymod.client.render.PartMaterialResolver;
import com.morrow.glorymod.client.scene.HandAnchorSceneObject;
import com.morrow.glorymod.client.scene.PartSceneObject;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.config.data.MaterialDef;
import com.morrow.glorymod.config.data.PartTemplateDef;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.ObjImporter;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.PartShape;
import com.morrow.glorymod.geometry.PartShapeParams;
import com.morrow.glorymod.material.MaterialForms;
import com.morrow.glorymod.material.MaterialCostCalculator;
import com.morrow.glorymod.net.payload.C2SBlueprintOpPayload;
import com.morrow.glorymod.net.payload.C2SCancelChallengePayload;
import com.morrow.glorymod.net.payload.C2SFillPartPayload;
import com.morrow.glorymod.net.payload.C2SImportBlueprintPayload;
import com.morrow.glorymod.net.payload.C2SMazeSubmitPayload;
import com.morrow.glorymod.net.payload.C2SRequestAssemblyPayload;
import com.morrow.glorymod.net.payload.C2SRequestPolishStartPayload;
import com.morrow.glorymod.net.payload.C2SRequestReplacePayload;
import com.morrow.glorymod.net.payload.C2SSubmitPolishPayload;
import com.morrow.glorymod.net.payload.C2SUpdatePartTransformPayload;
import com.morrow.glorymod.net.payload.S2CMazeResultPayload;
import com.morrow.glorymod.net.payload.S2CMazeStartPayload;
import com.morrow.glorymod.net.payload.S2CNoticePayload;
import com.morrow.glorymod.net.payload.S2CPolishResultPayload;
import com.morrow.glorymod.net.payload.S2CPolishStartPayload;
import com.morrow.glorymod.net.payload.S2CReplaceResultPayload;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartProblemAnalyzer;
import com.morrow.glorymod.form.FormAnimSupport;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.polish.PolishGrid;
import com.morrow.glorymod.net.payload.C2SRefineWeaponPayload;
import com.morrow.glorymod.refine.GemCatalog;
import com.morrow.glorymod.refine.WeaponRefineService;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.AssemblyProgress;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.WeaponMeshes;
import com.morrow.glorymod.replace.AttrDiff;
import com.morrow.glorymod.weapon.WeaponFactory;
import com.morrow.glorymod.workbench.WeaponWorkbenchBlockEntity;
import com.morrow.glorymod.workbench.WorkbenchSession;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * 客户端工作台界面（M8 完整版，仅客户端加载）。
 *
 * <p>布局：顶栏（蓝图名称/类型/新建/导入/导出/撤销重做/校验/组装）+ 左栏（部件层级树与增删）+
 * 中栏（SceneEditor 多面体场景，支持面拾取与 Gizmo）+ 右栏（属性 / 多面体 / UV / 形态四标签页）+ 底部状态栏。</p>
 *
 * <p>迷宫、打磨与替换小游戏弹窗沿用 M4-M7 的遮罩弹窗；蓝图表单弹窗使用 LDLib2 {@link Dialog}。
 * 所有蓝图修改通过 C2S 包发送，服务端校验后回同步 session（revision 变化触发客户端刷新）。</p>
 */
public final class ClientWorkbenchUI {

    private static Session active;
    static ItemStack craftStack(){return active!=null?active.workStack():Minecraft.getInstance().player.getMainHandItem();}

    /**
     * 工艺界面（铭文/宝石/打磨/改形编辑）用的部件三维预览数据。
     * <ul>
     *   <li>{@code mesh/baked}：原始（未变换）网格，供改形计算、体积/攻击距离估算使用；</li>
     *   <li>{@code displayMesh/displayBaked}：按该部件在成品武器里的实际变换（当前形态的旋转 + 有效缩放）烘焙后的显示网格，
     *       供 3D 预览绘制与铭文/宝石/瑕疵图层、拾取使用（docs/71），与成品实际外观一致。</li>
     * </ul>
     */
    record CraftPartPreview(com.morrow.glorymod.geometry.BakedPartMesh baked, com.morrow.glorymod.geometry.PartMeshData mesh,
                            Map<String, com.morrow.glorymod.client.render.PartMaterialResolver.PartLook> looks,
                            com.morrow.glorymod.geometry.PartMeshData displayMesh,
                            com.morrow.glorymod.geometry.BakedPartMesh displayBaked) {
        CraftPartPreview(com.morrow.glorymod.geometry.BakedPartMesh baked, com.morrow.glorymod.geometry.PartMeshData mesh,
                         Map<String, com.morrow.glorymod.client.render.PartMaterialResolver.PartLook> looks) {
            this(baked, mesh, looks, mesh, baked);
        }
    }

    static CraftPartPreview craftPartPreview(String partId) {
        Session s = active;
        if (s == null || partId == null) return null;
        PartSceneObject obj = s.objects.get(partId);
        if (obj == null || obj.meshData() == null || obj.bakedMesh() == null) return null;
        TransformData tf = craftPartRenderTransform(partId);
        var disp = com.morrow.glorymod.geometry.PartRenderSpace.displayMesh(obj.meshData(), tf);
        if (disp == null) {
            return new CraftPartPreview(obj.bakedMesh(), obj.meshData(), obj.renderLooks());
        }
        return new CraftPartPreview(obj.bakedMesh(), obj.meshData(), obj.renderLooks(), disp.data(), disp.baked());
    }

    /**
     * 部件在成品武器当前外观下的有效变换（与世界渲染 drawParts / targetTransforms 同口径）：
     * 位置/旋转取当前形态目标；非魔法部件的缩放锁定为形态 0 基础缩放，魔法部件取当前形态目标缩放。
     * 供工艺界面 3D 预览把部件缩放/旋转烘焙进显示网格，避免预览是「未缩放的裸网格」而与实际部件不一致。
     */
    static TransformData craftPartRenderTransform(String partId) {
        try {
            ItemStack stack = craftStack();
            AssemblyProgress prog = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            if (prog == null || partId == null) {
                return TransformData.IDENTITY;
            }
            List<PartState> parts = prog.parts();
            PartState target = null;
            for (PartState p : parts) {
                if (partId.equals(p.partId())) {
                    target = p;
                    break;
                }
            }
            if (target == null) {
                return TransformData.IDENTITY;
            }
            com.morrow.glorymod.weapon.WeaponForms forms = stack.get(ModDataComponents.WEAPON_FORMS.get());
            if (forms == null || forms.forms().isEmpty()) {
                return target.transform();
            }
            Map<String, TransformData> baseMap = forms.basePartTransforms(parts);
            TransformData base = baseMap.getOrDefault(partId, target.transform());
            com.morrow.glorymod.weapon.WeaponForm form = forms.currentForm();
            Map<String, TransformData> formMap = form != null ? form.partTransforms() : Map.of();
            TransformData dst = formMap.getOrDefault(partId, base);
            float sx = target.allowFloating() ? dst.sx() : base.sx();
            float sy = target.allowFloating() ? dst.sy() : base.sy();
            float sz = target.allowFloating() ? dst.sz() : base.sz();
            return new TransformData(dst.px(), dst.py(), dst.pz(), dst.qx(), dst.qy(), dst.qz(), dst.qw(), sx, sy, sz);
        } catch (Throwable ignored) {
            return TransformData.IDENTITY;
        }
    }

    /**
     * 预览对指定部件应用一次修改后的武器属性变化（客户端本地估算，供换材/镶嵌前的「效果变化」使用）。
     * 只比较 AttributeResolver 结算出的材料/模板/打磨/宝石属性（不含攻击距离等模型派生项）。
     */
    /**
     * 预览改形（docs/60 M3）后当前形态的面板攻击距离：仅把指定部件的网格替换为改形后的网格，
     * 其余部件沿用精修场景已解析的网格；不可用时返回 NaN。
     */
    static double previewReachAfterMesh(String partId, PartMeshData replacementMesh) {
        try {
            ItemStack stack = craftStack();
            if (!(stack.getItem() instanceof ModularWeaponItem) || active == null) return Double.NaN;
            AssemblyProgress prog = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            if (prog == null || partId == null) return Double.NaN;
            List<PartState> parts = prog.parts();
            java.util.Map<String, TransformData> tf = new java.util.LinkedHashMap<>();
            for (PartState p : parts) tf.put(p.partId(), p.transform());
            var wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
            String anchor = wm == null ? "" : wm.handAnchorPartId();
            double modelReach = com.morrow.glorymod.weapon.WeaponReach.computeReach(parts, tf, anchor, p -> {
                if (p.partId().equals(partId)) return replacementMesh;
                PartSceneObject o = active.objects.get(p.partId());
                return o != null ? o.meshData() : null;
            });
            return com.morrow.glorymod.weapon.WeaponReach.effectiveReach(modelReach);
        } catch (Throwable t) {
            return Double.NaN;
        }
    }

    static List<AttrDiff> previewWeaponDiff(String partId, java.util.function.UnaryOperator<PartState> change) {
        try {
            ItemStack stack = craftStack();
            if (!(stack.getItem() instanceof ModularWeaponItem)) {
                return List.of();
            }
            AssemblyProgress prog = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            com.morrow.glorymod.weapon.WeaponStats stats = stack.get(ModDataComponents.WEAPON_STATS.get());
            if (prog == null || stats == null || partId == null) {
                return List.of();
            }
            List<PartState> before = prog.parts();
            List<PartState> after = new ArrayList<>(before.size());
            boolean found = false;
            for (PartState p : before) {
                if (p.partId().equals(partId)) {
                    after.add(change.apply(p));
                    found = true;
                } else {
                    after.add(p);
                }
            }
            if (!found) {
                return List.of();
            }
            double eff = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(
                    stack.get(ModDataComponents.WEAPON_BASE.get()));
            var r1 = com.morrow.glorymod.material.AttributeResolver.resolve(before, stats.weaponType(), stats.quality(), eff);
            var r2 = com.morrow.glorymod.material.AttributeResolver.resolve(after, stats.weaponType(), stats.quality(), eff);
            if (!r1.ok() || !r2.ok()) {
                return List.of();
            }
            return com.morrow.glorymod.replace.ReplaceDiff.diff(r1.stats().attributes(), r2.stats().attributes()).stream()
                    .filter(d -> Math.abs(d.delta()) > 1e-6).toList();
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private ClientWorkbenchUI() {
    }

    /** 原版铁砧没有工作台实体，直接进入精修。仅在整个菜单构建成功后接收输入与同步消息。 */
    static ModularUI create(UIElement root, WeaponWorkbenchBlockEntity workbench, Player player) {
        Session session = new Session(workbench, player, root);
        session.forceRefine = workbench == null;
        try {
            session.build();
            ModularUI menu = WorkbenchUI.finish(root, player);
            active = session;
            return menu;
        } catch (RuntimeException | LinkageError failure) {
            session.editor.scene.releaseRendererResource();
            throw failure;
        }
    }

    // ---- S2C 入口（客户端主线程）

    /** 只把服务端事件投递给当前仍打开的工作台界面，避免发给已关闭界面的旧 Session（其 root 已脱离屏幕）。 */
    private static boolean isMinigameEnabled() {
        try {
            return GloryConfig.MINIGAMES_ENABLED.get();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isLiveSession(Session s) {
        if (s == null) {
            return false;
        }
        ModularUI mui = s.root.getModularUI();
        if (mui == null || mui.isRemoved()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.screen instanceof ModularUIContainerScreen cs && cs.getMenu().getModularUI() == mui;
    }

    /**
     * 在 NeoForge ScreenEvent.KeyPressed.Pre（早于原版 Screen.keyPressed 的 ESC 关屏逻辑）拦截弹窗按键：
     * ESC 优先关闭最上层 Dialog，其次只关闭迷宫/打磨等弹窗并通知服务端取消挑战，不关闭整个工作台界面。
     * 迷宫打开时接管 WASD / 方向键（仅当上层没有打开 Dialog 时；不受底层残留 TextField 焦点影响），并记录按住状态以支持连走。
     */
    public static boolean handleModalKeyPre(net.minecraft.client.gui.screens.Screen screen, int keyCode) {
        Session s = active;
        if (!isLiveSession(s)) {
            return false;
        }
        Dialog topDialog = null;
        for (UIElement child : s.root.getChildren()) {
            if (child instanceof Dialog d) {
                topDialog = d;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (topDialog != null) {
                topDialog.close();
                return true;
            }
            if (s.modalOverlay != null) {
                s.dismissModal(true);
                return true;
            }
            return false;
        }
        if (topDialog == null && s.activeGame == Session.GameKind.MAZE && s.maze != null && !s.mazeSubmitted
                && s.modalOverlay != null) {
            int dir = mazeDirForKey(keyCode);
            if (dir >= 0) {
                boolean isNewPress = !s.mazeHeldDirs.contains(dir);
                if (isNewPress) {
                    s.mazeHeldDirs.add(dir);
                }
                long now = System.currentTimeMillis();
                if (isNewPress || now - s.mazeLastStepMs >= 120L) {
                    s.mazeLastStepMs = now;
                    s.mazeHoldStartMs = now;
                    s.moveMaze(dir);
                }
                return true;
            }
        }
        return false;
    }

    /** 松开按键时从按住队列移除；迷宫打开期间吞掉方向键松开事件，避免触发底层按钮/焦点行为。 */
    public static boolean handleModalKeyReleasePre(net.minecraft.client.gui.screens.Screen screen, int keyCode) {
        Session s = active;
        if (!isLiveSession(s)) {
            return false;
        }
        int dir = mazeDirForKey(keyCode);
        if (dir >= 0) {
            s.mazeHeldDirs.remove(Integer.valueOf(dir));
            return s.activeGame == Session.GameKind.MAZE && s.modalOverlay != null;
        }
        return false;
    }

    private static int mazeDirForKey(int keyCode) {
        int fixed = switch (keyCode) {
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_W -> 0;
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_D -> 1;
            case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_S -> 2;
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_A -> 3;
            default -> -1;
        };
        if (fixed >= 0) {
            return fixed;
        }
        // 兼容玩家自定义的移动键位绑定
        var opt = Minecraft.getInstance().options;
        if (keyCode == opt.keyUp.getKey().getValue()) return 0;
        if (keyCode == opt.keyRight.getKey().getValue()) return 1;
        if (keyCode == opt.keyDown.getKey().getValue()) return 2;
        if (keyCode == opt.keyLeft.getKey().getValue()) return 3;
        return -1;
    }

    public static void onMazeStart(S2CMazeStartPayload payload) {
        if (!isMinigameEnabled()) {
            return;
        }
        Session s = active;
        if (isLiveSession(s)) {
            s.beginMaze(payload);
        }
    }

    public static void onMazeResult(S2CMazeResultPayload payload) {
        Session s = active;
        if (isLiveSession(s)) {
            s.finishMaze(payload);
        }
    }

    // ---- 工艺记录（精修页右上「记录」弹窗查看最近的操作结果） ----
    private record CraftLogEntry(long time, String text, boolean error) {
    }

    private static final int CRAFT_LOG_MAX = 12;
    private static final ArrayDeque<CraftLogEntry> CRAFT_LOG = new ArrayDeque<>();

    private static void recordCraftLog(String text, boolean error) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (text.startsWith("! ") || text.startsWith("+ ")) {
            text = text.substring(2);
        }
        synchronized (CRAFT_LOG) {
            CraftLogEntry last = CRAFT_LOG.peekLast();
            if (last != null && last.text().equals(text) && System.currentTimeMillis() - last.time() < 1200L) {
                return;
            }
            CRAFT_LOG.addLast(new CraftLogEntry(System.currentTimeMillis(), text, error));
            while (CRAFT_LOG.size() > CRAFT_LOG_MAX) {
                CRAFT_LOG.removeFirst();
            }
        }
    }

    /**
     * 工艺/组装结果提示改在工作台界面内显示：底部状态栏（与其它提示同位置、同层级、同配色）。
     * 工作台界面已不在时返回 false，由调用方退化为动作栏提示（不再写入聊天栏）。
     */
    public static boolean showCraftMessage(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        Session s = active;
        if (s == null || s.statusLabel == null) {
            return false;
        }
        ModularUI mui = s.root.getModularUI();
        if (mui == null || mui.isRemoved()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ModularUIContainerScreen cs) || cs.getMenu().getModularUI() != mui) {
            return false;
        }
        recordCraftLog(text, craftMessageIsError(text));
        hintStatus(text, craftMessageIsError(text));
        return true;
    }

    /** 结果提示是否为失败/警告语义（决定状态栏红字还是普通字色）。 */
    private static boolean craftMessageIsError(String text) {
        if (text == null) {
            return false;
        }
        if (text.startsWith("!") || text.startsWith("材料不足") || text.startsWith("缺少")) {
            return true;
        }
        return text.contains("不足") || text.contains("缺少") || text.contains("无效") || text.contains("失败")
                || text.contains("请先") || text.contains("已变") || text.contains("最多") || text.contains("已耗尽")
                || text.contains("不合法") || text.contains("不完整") || text.contains("没有可用");
    }

    /** 将临时提示显示到工作台底部状态栏（与既有提示同位置、同层级、同配色）。 */
    public static void hintStatus(String text, boolean error) {
        Session s = active;
        if (s != null && s.statusLabel != null) {
            // 状态栏单行显示、不裁切换行，避免变长后的提示按旧宽度被截断
            s.statusLabel.textStyle(t -> t.textWrap(TextWrap.NONE));
            s.setStatus(text, error);
            // 工艺叠层打开时底层界面不 tick，状态栏不会自动重排；主动触发一次布局计算，
            // 让提示按新文字宽度完整显示（与正常 tick 时的排版结果一致）。
            ModularUI mui = s.root.getModularUI();
            if (mui != null) {
                s.statusLabel.markTaffyStyleDirty();
                try {
                    java.lang.reflect.Method calc = ModularUI.class.getDeclaredMethod("calculateStyleAndLayout");
                    calc.setAccessible(true);
                    calc.invoke(mui);
                } catch (Throwable ignored) {
                    try {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc.screen != null) {
                            mui.init(mc.screen.width, mc.screen.height);
                        }
                    } catch (Throwable ignored2) {
                    }
                }
            }
        }
    }

    public static void onNotice(S2CNoticePayload payload) {
        Session s = active;
        if (isLiveSession(s)) {
            s.showNotice(payload);
        }
    }

    public static void onPolishStart(S2CPolishStartPayload payload) {
        if (!isMinigameEnabled()) {
            return;
        }
        Session s = active;
        if (isLiveSession(s)) {
            s.beginPolish(payload);
        }
    }

    public static void onPolishResult(S2CPolishResultPayload payload) {
        Session s = active;
        if (isLiveSession(s)) {
            s.finishPolish(payload);
        }
    }

    public static void onReplaceResult(S2CReplaceResultPayload payload) {
        Session s = active;
        if (isLiveSession(s)) {
            s.finishReplace(payload);
        }
    }

    /** 页面最上部居中的大标题：参考图书法字做成贴图（乳白字底 + 暖橙金描边），按比例居中绘制。 */
    private static final class BannerTitle extends UIElement {
        private static final float DISPLAY_HEIGHT = 32f;
        private final Component title;
        private final ResourceLocation texture;
        private final int texW;
        private final int texH;

        BannerTitle(String title, ResourceLocation texture, int texW, int texH) {
            this.title = Component.literal(title == null ? "" : title);
            this.texture = texture;
            this.texW = texW;
            this.texH = texH;
        }

        @Override
        public void drawBackgroundOverlay(GUIContext guiContext) {
            super.drawBackgroundOverlay(guiContext);
            if (texture == null || texW <= 0 || texH <= 0) {
                return;
            }
            float drawH = DISPLAY_HEIGHT;
            float drawW = drawH * texW / texH;
            float x = getPositionX() + (getSizeWidth() - drawW) / 2f;
            float y = getPositionY() + (getSizeHeight() - drawH) / 2f;
            // 先冲刷此前已排队的 UI 绘制（如根面板底色），避免立即绘制的标题被后续 flush 盖住变暗
            guiContext.graphics.flush();
            float[] prevColor = com.mojang.blaze3d.systems.RenderSystem.getShaderColor();
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            var pose = guiContext.graphics.pose();
            // 轻微细节优化：在暖米色底上加一层 1.4px 的柔和暖棕投影，字形、尺寸与布局不变
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.14f, 0.08f, 0.03f, 0.42f);
            pose.pushPose();
            pose.translate(x + 0.8f, y + 1.4f, 0f);
            pose.scale(drawW / texW, drawH / texH, 1f);
            guiContext.graphics.blit(texture, 0, 0, texW, texH, 0f, 0f, texW, texH, texW, texH);
            pose.popPose();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            pose.pushPose();
            pose.translate(x, y, 0f);
            pose.scale(drawW / texW, drawH / texH, 1f);
            guiContext.graphics.blit(texture, 0, 0, texW, texH, 0f, 0f, texW, texH, texW, texH);
            pose.popPose();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(prevColor[0], prevColor[1], prevColor[2], prevColor[3]);
        }
    }

    private static final class Session {
        private static final long SEND_INTERVAL_NANOS = 100_000_000L;
        private static final long UV_SEND_INTERVAL_NANOS = 90_000_000L;
        private static final int MAX_HISTORY = 50;
        private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");

        // 统一复古铜金主题色板：暖米色羊皮纸底 + 深棕木/皮革面板 + 铜金描边与暖金字
        private static final int COL_BG = 0xF2DCD1BB;
        private static final int COL_PANEL = 0xFF2C2219;
        private static final int COL_CARD = 0xFF362A1E;
        private static final int COL_INPUT = 0xFF1F1811;
        private static final int COL_LINE = 0xFF9A6E32;
        private static final int COL_TEXT = 0xFFF2E6CC;
        private static final int COL_DIM = 0xFFBFAE8C;
        private static final int COL_ACCENT = 0xFFE0A84C;
        private static final int COL_GOLD = 0xFFFFD98A;
        private static final int COL_SILVER = 0xFFDDD5C4;
        private static final int COL_OK = 0xFFA6D17D;
        private static final int COL_WARN = 0xFFF0B450;
        private static final int COL_DANGER = 0xFFE8776A;
        private static final int COL_PRIMARY = 0xFFA8682A;
        private static final int COL_PRIMARY_HOVER = 0xFFC78539;
        private static final int COL_PRIMARY_PRESSED = 0xFF84511F;
        private static final int COL_BTN = 0xFF5A4430;
        private static final int COL_BTN_HOVER = 0xFF73583B;
        private static final int COL_BTN_PRESSED = 0xFF3F3020;
        private static final int COL_BTN_LINE = 0xFFB0803C;
        private static final int COL_BTN_LINE_LIT = 0xFFF0BC68;
        private static final int COL_SELECTED_BG = 0xFF8A5A22;
        private static final int COL_SELECTED_HOVER = 0xFF9B6828;
        private static final int COL_SELECTED_LIT = 0xFFB27C36;
        private static final int COL_SELECTED_PRESSED = 0xFF7A501E;

        private final WeaponWorkbenchBlockEntity workbench;
        private final Player player;
        private final UIElement root;
        private final WorkbenchSceneEditor editor = new WorkbenchSceneEditor();
        private UIElement leftPanel;
        private UIElement rightPanel;
        private UIElement centerPanel;
        private UIElement topBar;
        private final List<Tab> editorTabButtons = new ArrayList<>();
        private float lastLayoutW = -1f;
        private float lastLayoutH = -1f;
        private final Map<String, PartSceneObject> objects = new LinkedHashMap<>();
        private final Vector3f anchor;
        private HandAnchorSceneObject handArmObj;
        private boolean showArmPreview = true;

        // 选中状态
        private String selectedId;
        private int selectedFace = -1;
        private int previewFormIndex = -1;
        private String selectedPartLabelStr = "未选择部件";

        // 撤销/重做（Blueprint JSON 快照栈；restore_snapshot 服务端保留当前 fills/polish 防材料复制）
        private final Deque<String> undoStack = new ArrayDeque<>();
        private final Deque<String> redoStack = new ArrayDeque<>();
        private long lastUvSentNanos;
        private long lastSentNanos;

        // 顶栏
        private Label bpTitleLabel;
        private Label bpBaseLabel;
        private Label hashLabel;
        private TypeBarDropdown weaponTypeBar;
        private boolean syncingWeaponSelector;

        // 左栏
        private ScrollerView treeScroller;

        // 右栏公共
        private Label selectedTitle;
        private Label selectedSubTitle;
        private Label statusLabel;
        private Label diagSummaryLabel;

        // 属性页
        private Label tplLabel, tplBonusLabel, budgetInfoLabel;
        private InlineDropdown<ResourceLocation> templateDropdown;
        private String templateDropdownKey = "";
        private boolean syncingTemplateDropdown;
        private TextField slotField;
        private Button requiredSlotCheck;
        private boolean requiredSlotChecked;
        private Button allowFloatingCheck;
        private boolean allowFloatingChecked;
        private boolean syncingToggles;
        private InlineDropdown<String> parentDropdown;
        private boolean syncingParentDropdown;
        private Label portsLabel;
        private Label partMaterialInfoLabel;
        private boolean materialShift;
        private String materialDetails(PartState p){
            if(!materialShift||p==null)return "";
            var lines=new ArrayList<String>();
            for(var fill:p.fills()){var def=GloryData.material(fill.materialId());if(def!=null)lines.addAll(com.morrow.glorymod.craft.Care.details(def));}
            return "\n"+String.join("\n",lines);
        }
        private Button partMaterialButton;
        private TextField linkPortField, linkToPartField, linkToPortField;
        private UIElement linksContainer;
        private String linksListKey = "";

        // 多面体页
        private Label meshInfoLabel, selFaceLabel;
        private TextField cubeWField, cubeHField, cubeDField;
        private TextField scaleXField, scaleYField, scaleZField;
        private TextField vertexIndexField, vxField, vyField, vzField;
        private TextField extrudeDistField, meshGroupField, addFaceIndicesField, addFaceGroupField;
        private TextField importLengthField;
        private boolean importTintFromMaterial = true;
        private TextField edgeV0Field, edgeV1Field, edgeTField;
        private Label edgeInfoLabel;
        private int edgeCursor = 0;
        private String edgeFaceKey = "";
        private int pendingEdgeVertexIndex = -1;
        private String pendingEdgeVertexPart = "";
        private String meshInfoKey = "";
        private boolean showMeshHandles = true;
        private Button meshHandleToggleBtn;
        private TabView rightTabs;
        private Tab meshTabButton;
        private UIElement meshTabPage;
        private Button quickSlotsEntryButton;
        private String quickSlotsEntryButtonText = "";
        private UIElement iconPreviewBox;
        private String iconPreviewKey = "";

        // UV 页
        private UvCanvasWidget uvCanvas;
        private Label uvInfoLabel;
        private TextField uvAtlasField, u0Field, v0Field, u1Field, v1Field, uvRotField;
        private String uvFieldKey = "";

        // 形态/手持页
        private Label anchorLabel;
        private UIElement formsContainer;
        private UIElement formsTabPage;
        private String formsListKey = "";

        // 手部姿势调整（Gizmo 拖动/旋转 + 数值微调；偏移仅平移旋转，缩放恒 1）
        private boolean handPoseMode;
        private final Transform handGizmoTransform = new Transform(new SceneObject());
        private TransformData localHandPose = TransformData.IDENTITY;
        private Button handPoseGizmoCheck, armPreviewCheck;
        private boolean handPoseGizmoChecked, armPreviewChecked = true;
        private TextField handPxField, handPyField, handPzField, handRxField, handRyField, handRzField;
        private long lastHandPoseSentNanos;
        // docs/60 M4：入鞘展示（挂点 + 相对姿态）
        private InlineDropdown<String> stowedAnchorDropdown;
        private TextField stowedPxField, stowedPyField, stowedPzField, stowedRxField, stowedRyField, stowedRzField;
        private String stowedSyncKey = "";
        // docs/60 M4：入鞘 3D 预览模式（按 stowed 姿态挂到抽象人体参考上）
        private boolean stowedPreview;
        private Button stowedPreviewCheck;
        private PartSceneObject stowedGuideTorso, stowedGuideLegs, stowedGuideHead, stowedGuideVisor, stowedGuideChestMark;
        // docs/69：入鞘预览里的握点/拔出方向标记（青=握点，橙=拔出方向与行程）
        private PartSceneObject stowedGuideGrip, stowedGuideAxis;
        private com.morrow.glorymod.weapon.SheathSocket.Placement stowedPlacement;
        // docs/67 修订：入鞘预览直接在人体参考上拖动微调整把武器的显示姿态（Gizmo 操纵挂点姿态，只平移旋转、不缩放）
        private final Transform stowedGizmoTransform = new Transform(new SceneObject());
        private String localStowedAnchor = "none";
        private TransformData localStowedTransform = TransformData.IDENTITY;
        private long lastStowedSentNanos;
        private Matrix4f stowedPreviewMatrix;
        private final Quaternionf stowedPreviewRotationQuat = new Quaternionf();
        private float stowedPreviewScale = 1f;
        private static final java.util.List<String> STOWED_ANCHOR_OPTIONS = java.util.List.of("none",
                com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT,
                com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_RIGHT,
                com.morrow.glorymod.blueprint.BlueprintStowed.BACK);

        // 顶点 3D 直接拖动与悬浮编号
        private String activeVertexDragPart = "";
        private TextField newFormIdField;
        private InlineDropdown<ResourceLocation> newFormWeaponDropdown;

        // 会话同步与缓存
        private long lastSeenRevision = -1;
        private final Map<String, PartMeshData> currentMeshes = new HashMap<>();

        // 独立小游戏弹窗（M4-M7 保留）
        private UIElement modalOverlay;
        private GameKind activeGame = GameKind.NONE;

        private enum GameKind {
            NONE, MAZE, POLISH
        }

        // 迷宫状态
        private UIElement mazeGrid;
        private Label mazeHint;
        private final List<ColorRectTexture> mazeCellTextures = new ArrayList<>();
        private int mazeGridWidth;
        private MazeGenerator.MazeInstance maze;
        private java.io.ByteArrayOutputStream mazeMoves;
        private boolean mazeSubmitted;
        private final List<Integer> mazeHeldDirs = new ArrayList<>();
        private long mazeHoldStartMs;
        private long mazeLastStepMs;
        private int mazeCell;
        private int mazeCollisions;
        private int mazeAttemptId;

        // 打磨状态
        private final Button[] polishButtons = new Button[PolishGrid.CELLS];
        private Label polishHint;
        private int[] polishNumbers = new int[PolishGrid.CELLS];
        private byte[] polishOrder = new byte[PolishGrid.CELLS];
        private int polishNextIndex;
        private int polishAttemptId;
        private long polishStartMillis;
        private boolean polishSubmitted;

        // 打磨/镶嵌/铭文精修模式（手持成品武器右键工作台）
        private boolean refineMode;
        private boolean forceRefine;
        private int stationMode = 1; // 0=蓝图绘制台 1=武器锻造台 2=精修
        private UIElement treeBtnsRow1, treeBtnsRow2;
        private Label previewWorstLabel, previewBestLabel, colorPreviewLabel, pageTitleLabel;
        private UIElement previewPartsContainer;
        private final Map<String, ResourceLocation> previewPartMaterials = new HashMap<>();
        private static final ResourceLocation DEFAULT_PREVIEW_MATERIAL = ResourceLocation.fromNamespaceAndPath("glory_forge", "iron");
        private UIElement propsBoxField;
        private UIElement extrasForOrder;
        private UIElement refinePartsContainer;
        private Label refineWeaponLabel, refineSelPartLabel, refinePolishLabel, refineGemCapLabel, refineInsLabel;
        private Button refineTakeButton;
        private UIElement refineInsRow;
        private UIElement refineGemListContainer;
        private UIElement refineStatsBox;
        private Label refineDeltaLabel, refineBottomSummary;
        private UIElement refineSlotBar;
        private Button refineSlotPolish, refineSlotRune, refineSlotGem;
        private Map<String, Double> prevRefineAttrs;
        private int prevRefineRevision = -1;
        private List<AttrDiff> lastRefineDiffs = List.of();
        private TextField inscriptionField;
        private String lastRefineStackSig = "";
        private final Map<String, PartMeshData> refineMeshCache = new HashMap<>();

        // 形态动画编辑（本地草稿 + 播放/时间轴预览 + 保存到蓝图）
        private int animEditFormIndex = -1;
        private JsonObject animDraft;
        private String animDraftFormId = "";
        private boolean animDraftDirty;
        private float animPlayPos;
        private int animPreviewTick;
        private boolean animPlaying;
        private long lastAnimPlayMs;
        private UIElement animEditorPanel;
        private Label animHeaderLabel, animTargetLabel, animDirtyLabel;
        private TextField animDurField, animCommitField, animTickField;
        private UIElement animScaleRow;
        private TextField axField, ayField, azField, arxField, aryField, arzField, asxField, asyField, aszField;
        private Button animPlayButton;
        private boolean syncingAnimFields;
        private Map<String, TransformData> previewTargetMap = Map.of();
        private Map<String, List<String>> lastProblems = Map.of();
        private Label costPreviewLabel;
        private Label stageSummaryLabel, assemblyRangeLabel;
        private Label assemblyFlowLabel;
        private UIElement stageSlotBar;
        private String stageSlotBarKey = "";
        private com.morrow.glorymod.weapon.WeaponStats previewWorstStats, previewBestStats;

        Session(WeaponWorkbenchBlockEntity workbench, Player player, UIElement root) {
            this.workbench = workbench;
            this.player = player;
            this.root = root;
            this.anchor = player.position().toVector3f();
        }

        // ------------------------------------------------------------------ 构建布局

        /** 页面最上部中央的大标题条（书法贴图）。 */
        private void addTitleBanner(String text, String texName, int texW, int texH) {
            ResourceLocation tex = ResourceLocation.fromNamespaceAndPath("glory_forge",
                    "textures/gui/" + texName);
            BannerTitle banner = new BannerTitle(text, tex, texW, texH);
            banner.layout(l -> {
                l.widthPercent(100f);
                l.height(33f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            root.addChild(banner);
        }

        private boolean staged(){return workbench!=null&&!workbench.workpiece().isEmpty();}
        private ItemStack workStack(){return staged()?workbench.workpiece():player.getMainHandItem();}
        void build() {
            boolean onBlueprintTable = workbench != null && workbench.getBlockState().getBlock()
                    instanceof com.morrow.glorymod.workbench.BlueprintTableBlock;
            boolean stagedWeapon = workbench != null && !onBlueprintTable && !workbench.workpiece().isEmpty()
                    && workbench.workpiece().getItem() instanceof ModularWeaponItem;
            boolean shiftRefine = player != null && player.isShiftKeyDown() && !onBlueprintTable
                    && player.getMainHandItem().getItem() instanceof ModularWeaponItem;
            refineMode = forceRefine || stagedWeapon || shiftRefine;
            if (refineMode) {
                stationMode = 2;
                buildRefineLayout();
            } else {
                stationMode = (workbench != null && workbench.getBlockState().getBlock()
                        instanceof com.morrow.glorymod.workbench.BlueprintTableBlock) ? 0 : 1;
                addTitleBanner(stationMode == 0 ? "圖繪機巧" : "爐鋌鑄兵",
                        stationMode == 0 ? "title_blueprint.png" : "title_forge.png",
                        stationMode == 0 ? 1226 : 1310, 273);
                buildTopBar();
                buildMainBody();
                buildBottomBar();
            }
            applyResponsiveLayout(initialRootWidth(), initialRootHeight());

            root.addEventListener(UIEvents.TICK, e -> onUiTick());
            root.addEventListener(UIEvents.KEY_DOWN, this::onKeyDown);
            root.addEventListener(UIEvents.MOUSE_DOWN, e -> {
                // 点击弹窗外半透明遮罩只关闭当前弹窗，不穿透到底层按钮
                if (modalOverlay != null && e.target == modalOverlay) {
                    dismissModal(true);
                    e.stopPropagation();
                }
            });
            root.addEventListener(UIEvents.REMOVED, e -> {
                if (active == this) {
                    active = null;
                }
                clearModalStateOnly();
            });

            // 初始同步（不依赖 revision 变化）
            if (workbench == null) {
                if (refineMode) {
                    refreshRefineAll();
                }
                return;
            }
            WorkbenchSession ws = workbench.session();
            lastSeenRevision = ws.revision();
            if (refineMode) {
                refreshRefineAll();
                return;
            }
            refreshAll(ws, true);
            if (selectedId == null && !ws.parts().isEmpty()) {
                selectPart(ws.parts().get(0).partId(), -1);
            }
        }

        private void buildTopBar() {
            UIElement bar = new UIElement();
            topBar = bar;
            bar.layout(l -> {
                l.widthPercent(100);
                l.height(22f);
                l.flexDirection(FlexDirection.ROW);
                l.alignItems(AlignItems.CENTER);
                l.gapColumn(4f);
                l.flexShrink(0f);
                l.minWidth(0f);
                l.flexWrap(FlexWrap.NO_WRAP);
            });

            if (stationMode == 0) {
                // 蓝图绘制台：左栏显示武器名称；顶栏为蓝图文件操作 + 说明/记录，主操作「检查蓝图」固定在底部结算条
                weaponTypeBar = new TypeBarDropdown();
                List<ResourceLocation> types = sortedWeaponTypes();
                weaponTypeBar.setCandidates(types);
                weaponTypeBar.setValue(WorkbenchSession.DEFAULT_WEAPON_TYPE, false);
                bar.addChild(weaponTypeBar.bar);
                bar.addChild(compactButton("新建", 44f, true, this::openNewBlueprintDialog));
                bar.addChild(compactButton("拓本", 34f, this::openLithographDialog));
                bar.addChild(compactButton("导入", 34f, this::openImportDialog));
                bar.addChild(compactButton("导出", 34f, this::openExportDialog));
                bar.addChild(compactButton("重命名", 44f, this::openRenameBlueprintDialog));
                bar.addChild(compactButton("蓝图文件夹", 58f, this::openBlueprintFolder));
                UIElement topSpacer = new UIElement();
                topSpacer.layout(l -> l.flexGrow(1f).flexShrink(1f).minWidth(0f));
                bar.addChild(topSpacer);
                bar.addChild(compactButton("说明", 34f, this::openWorkbenchHelpDialog));
                bar.addChild(compactButton("记录", 34f, this::openCraftLogDialog));
            } else {
                // 武器锻造台：选择蓝图/材料计划；主操作「组装成武器」固定在底部结算条
                bar.addChild(compactButton("选择蓝图", 56f, this::openBlueprintLibraryDialog));
                bar.addChild(compactButton("导入", 34f, this::openImportDialog));
                bar.addChild(compactButton("蓝图文件夹", 58f, this::openBlueprintFolder));
                bar.addChild(compactButton("检查", 34f, this::openDiagnosticsDialog));
                bar.addChild(compactButton("剑胚", 34f, this::openBaseDialog));
                UIElement topSpacer = new UIElement();
                topSpacer.layout(l -> l.flexGrow(1f).flexShrink(1f).minWidth(0f));
                bar.addChild(topSpacer);
                bar.addChild(compactButton("说明", 34f, this::openWorkbenchHelpDialog));
                bar.addChild(compactButton("记录", 34f, this::openCraftLogDialog));
            }
            root.addChild(bar);
        }

        private void buildMainBody() {
            UIElement body = new UIElement();
            body.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.flexDirection(FlexDirection.ROW);
                l.gapColumn(5f);
                l.minHeight(0f);
            });
            root.addChild(body);

            // ---- 左栏：部件树
            UIElement left = new UIElement();
            leftPanel = left;
            left.layout(l -> {
                l.width(170f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(4f);
                l.paddingAll(4f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            stylePanel(left, COL_PANEL, COL_LINE);
            left.style(s -> s.overlay(new ColorBorderTexture(2, 0xFFB0803C)));
            body.addChild(left);

            // 武器名称：银色，置于部件页面（左栏）上方
            bpTitleLabel = fixedLabel("未选蓝图", 20f, COL_SILVER);
            bpTitleLabel.textStyle(t -> t.fontSize(10.5f));
            bpTitleLabel.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            left.addChild(bpTitleLabel);
            // docs/60 M2：当前蓝图使用的剑胚（无剑胚时隐藏）
            bpBaseLabel = fixedLabel("", 12f, COL_ACCENT);
            bpBaseLabel.textStyle(t -> t.fontSize(8.5f));
            bpBaseLabel.layout(l -> {
                l.widthPercent(100f);
                l.height(14f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            bpBaseLabel.setDisplay(false);
            left.addChild(bpBaseLabel);
            Label leftTitle = fixedLabel("部件", 13f, COL_ACCENT);
            leftTitle.textStyle(t -> t.fontSize(9f));
            left.addChild(leftTitle);
            UIElement treeBtns = row(22f, 4f);
            treeBtns.layout(l -> l.minWidth(0f));
            treeBtns.addChildren(
                    flexButton("+ 部件", 46f, () -> openAddPartDialog(null)),
                    flexButton("+ 子件", 46f, () -> openAddPartDialog(selectedId)),
                    flexButton("删除", 34f, this::removeSelectedPart));
            Button delBtn = (Button) treeBtns.getChildren().get(2);
            styleDangerButton(delBtn, 8f);
            treeBtnsRow1 = treeBtns;
            left.addChild(treeBtns);

            UIElement treeBtns2 = row(22f, 4f);
            treeBtns2.layout(l -> l.minWidth(0f));
            treeBtns2.addChildren(
                    flexButton("重命名", 46f, this::openRenamePartDialog),
                    flexButton("移到根级", 46f, () -> {
                        if (selectedId != null) {
                            sendOp("set_parent", obj("partId", selectedId, "parent", ""), true);
                        }
                    }));
            treeBtnsRow2 = treeBtns2;
            left.addChild(treeBtns2);
            UIElement treeBtns3 = row(22f, 4f);
            treeBtns3.layout(l -> l.minWidth(0f));
            treeBtns3.addChildren(
                    flexButton("存为模板", 46f, this::saveSelectedTemplate),
                    flexButton("模板复制", 46f, this::openTemplateCopyDialog));
            left.addChild(treeBtns3);
            if (stationMode == 1) {
                treeBtns.setDisplay(false);
                treeBtns2.setDisplay(false);
            }
            if (stationMode == 2) {
                treeBtns3.setDisplay(false);
            }

            treeScroller = new ScrollerView();
            treeScroller.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            treeScroller.viewContainer(vc -> vc.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.widthPercent(100);
                l.gapRow(2f);
            }));
            treeScroller.viewPort.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
            treeScroller.viewPort.layout(l -> l.paddingAll(1f));
            themeScroller(treeScroller);
            left.addChild(treeScroller);
            if (stationMode == 1) {
                // docs/54-G：组装页装配流程（纯展示，按 SlotRoles 连接顺序）
                assemblyFlowLabel = wrapLabel("装配顺序  -", COL_DIM);
                left.addChild(assemblyFlowLabel);
            }

            // ---- 中栏：SceneEditor
            UIElement center = new UIElement();
            centerPanel = center;
            center.layout(l -> {
                l.flex(1f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(4f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            body.addChild(center);

            editor.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.widthPercent(100);
                l.flex(1f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            // SceneEditor 默认 flexDirection 是 ROW，且 topBar 宽 100%，必须显式 COLUMN，否则 scene 被挤出右边界
            editor.topBar.layout(l -> {
                l.widthPercent(100);
                l.height(16f);
                l.flexShrink(0f);
                l.minWidth(0f);
            });
            editor.scene.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            editor.scene.setActive(false);
            editor.vertexHandleObjects = () -> objects.values();
            editor.vertexHandleGate = () -> !refineMode && showMeshHandles
                    && meshTabPage != null && meshTabPage.getParent() != null && meshTabPage.isDisplayed()
                    && activeGame == GameKind.NONE;
            center.addChild(editor);
            // 3D 预览下方：槽位直达条（按当前武器类型列出槽位，已放置显示 ✓；点击选中该槽位部件，空槽位在绘制台可直接新建）
            stageSlotBar = row(20f, 4f);
            stageSlotBar.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
                l.gapColumn(4f);
            });
            center.addChild(stageSlotBar);
            stripGizmoSpaceButton();
            themeEditorChrome();
            if (stationMode == 1) {
                // 组装（锻造）界面：不显示移动/旋转/缩放等 Gizmo 按钮，也不挂变换手柄（只读预览）
                editor.disableTransformGizmo();
            }

            editor.getTransformGizmo().setOnDragStart(() -> {
                if (animEditFormIndex < 0 && !isHandPoseGizmoActive() && !stowedPreviewActive()) {
                    pushUndoSnapshot();
                }
            });
            editor.getTransformGizmo().setOnDragEnd(consumed -> {
                if (stowedPreviewActive()) {
                    String a = localStowedAnchor;
                    if (a == null || a.isBlank() || "none".equals(a)) {
                        a = com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT;
                        localStowedAnchor = a;
                    }
                    sendStowedOp(a, localStowedTransform == null ? TransformData.IDENTITY : localStowedTransform);
                    setStatus("入鞘姿态已更新：" + com.morrow.glorymod.blueprint.BlueprintStowed.label(a), false);
                    return;
                }
                if (isHandPoseGizmoActive()) {
                    sendHandPoseToServer(localHandPose);
                    return;
                }
                if (selectedId != null) {
                    PartSceneObject obj = objects.get(selectedId);
                    if (obj != null) {
                        if (animEditFormIndex >= 0) {
                            onAnimGizmoPose(obj);
                        } else if (previewFormIndex < 0) {
                            sendTransform(selectedId, obj);
                        }
                    }
                }
            });

            // ---- 右栏：Inspector + 四标签页
            UIElement right = new UIElement();
            rightPanel = right;
            right.layout(l -> {
                l.width(272f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(3f);
                l.paddingAll(4f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            stylePanel(right, COL_PANEL, COL_LINE);
            right.style(s -> s.overlay(new ColorBorderTexture(2, 0xFFB0803C)));
            body.addChild(right);

            UIElement infoCard = new UIElement();
            infoCard.layout(l -> {
                l.widthPercent(100f);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(1f);
                l.paddingAll(4f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            stylePanel(infoCard, COL_CARD, COL_LINE);
            selectedTitle = fixedLabel(selectedPartLabelStr, 14f, COL_TEXT);
            selectedTitle.textStyle(t -> t.fontSize(9f));
            selectedSubTitle = fixedLabel("未选择部件", 13f, COL_DIM);
            diagSummaryLabel = fixedLabel("检查：-", 13f, COL_ACCENT);
            assemblyRangeLabel = wrapLabel("", COL_DIM);
            assemblyRangeLabel.setDisplay(false);
            infoCard.addChildren(selectedTitle, selectedSubTitle, diagSummaryLabel, assemblyRangeLabel);
            right.addChild(infoCard);

            // 当前打开的页面名称（金色）
            pageTitleLabel = fixedLabel("当前页面  属性", 16f, COL_GOLD);
            pageTitleLabel.textStyle(t -> t.fontSize(9.5f));
            pageTitleLabel.layout(l -> {
                l.widthPercent(100f);
                l.height(16f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            right.addChild(pageTitleLabel);

            TabView tabs = new TabView();
            tabs.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            tabs.tabContentContainer.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.paddingAll(4f);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
                l.widthPercent(100);
            });
            tabs.tabContentContainer.style(s2 -> s2.backgroundTexture(new ColorRectTexture(0x00000000)));
            tabs.tabHeaderContainer.layout(l -> {
                l.flexDirection(FlexDirection.ROW);
                l.widthPercent(100);
                l.minWidth(0f);
                l.minHeight(0f);
            });

            rightTabs = tabs;
            // 页面照常全部构建以保证字段引用非 null，只按台类型挂载对应标签页
            meshTabButton = tab("网格");
            UIElement propsPage = buildPropsTab();
            meshTabPage = buildMeshTab();
            UIElement uvPage = buildUvTab();
            formsTabPage = buildFormsTab();
            UIElement filterPreviewPage = buildFilterPreviewTab();
            if (stationMode == 0) {
                tabs.addTab(tab("属性"), propsPage);
                tabs.addTab(meshTabButton, meshTabPage);
                tabs.addTab(tab("形态"), formsTabPage);
                tabs.addTab(tab("属性预览"), filterPreviewPage);
            } else {
                tabs.addTab(tab("材料"), propsPage);
                tabs.addTab(tab("UV"), uvPage);
            }
            right.addChild(tabs);
        }

        /** 蓝图绘制 / 武器组装共用的底部结算条：第一行状态提示，第二行摘要 + 主操作按钮。 */
        private void buildBottomBar() {
            UIElement bar = new UIElement();
            bar.layout(l -> {
                l.widthPercent(100);
                l.height(40f);
                l.flexShrink(0f);
                l.minWidth(0f);
                l.minHeight(0f);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(2f);
                l.paddingHorizontal(2f);
            });
            UIElement topLine = row(15f, 6f);
            statusLabel = fixedLabel("就绪", 15f, 0xFF4E3D28);
            statusLabel.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.height(15f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            topLine.addChild(statusLabel);
            bar.addChild(topLine);
            UIElement line = row(20f, 6f);
            stageSummaryLabel = fixedLabel("部件 0", 15f, 0xFF4E3D28);
            stageSummaryLabel.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            line.addChild(stageSummaryLabel);
            if (stationMode == 0) {
                line.addChild(compactButton("检查蓝图", 80f, true, this::openDiagnosticsDialog));
            } else {
                line.addChild(compactButton("组装成武器", 92f, true, this::onAssembleClick));
            }
            bar.addChild(line);
            root.addChild(bar);
        }

        // ------------------------------------------------------------------ 属性标签页

        private UIElement buildPropsTab() {
            UIElement page = pageContainer();
            ScrollerView sc = pageScroller(page);
            UIElement box = sc.viewContainer;
            box.layout(l -> l.gapRow(4f));

            // 模板：绘制台以中文下拉切换（不同模板数值不同），锻造台只读展示同一模板名与增益
            UIElement tplBlock = column(2f);
            tplBlock.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            tplBlock.addChild(fixedLabel("模板", 13f, COL_DIM));
            tplLabel = fixedLabel("模板  -", 14f, COL_TEXT);
            tplLabel.layout(l -> l.widthPercent(100f).height(18f).minWidth(0f).flexShrink(0f));
            templateDropdown = new InlineDropdown<>(List.of(), null,
                    id -> Component.literal(templateDisplayLabel(id)),
                    id -> {
                        if (!syncingTemplateDropdown && selectedId != null && id != null) {
                            sendOp("set_part_template", obj("partId", selectedId, "template", id.toString()), true);
                        }
                    }, null);
            templateDropdown.root.layout(l -> l.widthPercent(100f));
            tplBlock.addChildren(tplLabel, templateDropdown.root);
            tplBonusLabel = wrapLabel("模板数值  -", COL_DIM);
            tplBlock.addChild(tplBonusLabel);
            box.addChild(tplBlock);

            // 槽位 + 设定
            UIElement slotRow = row(21f, 4f);
            slotField = field("blade", false);
            flexibleWidth(slotField, 96f);
            slotRow.addChildren(fixedLabel("槽位", 16f, COL_DIM).layout(w(28f)), slotField,
                    compactButton("设定", 38f, () -> {
                        String s = slotField.getText().trim();
                        if (selectedId != null && BlueprintEdits.isValidSlot(s)) {
                            sendOp("set_slot", obj("partId", selectedId, "slot", s), true);
                        } else {
                            setStatus("! 槽位名不合法", true);
                        }
                    }));
            box.addChild(slotRow);

            // 体积预算只读展示（由几何与缩放自动计算）
            UIElement budgetRow = row(19f, 4f);
            budgetInfoLabel = fixedLabel("体积预算 - mb", 13f, COL_ACCENT);
            budgetInfoLabel.layout(l -> l.widthPercent(100f).height(18f).minWidth(0f).flexShrink(0f));
            budgetRow.addChild(budgetInfoLabel);
            box.addChild(budgetRow);

            allowFloatingCheck = new Button();
            styleContainedButton(allowFloatingCheck, 8.5f);
            allowFloatingCheck.layout(l -> {
                l.widthPercent(100);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            allowFloatingCheck.setOnClick(e -> {
                allowFloatingChecked = !allowFloatingChecked;
                updateCheckButton(allowFloatingCheck, "魔法部件", allowFloatingChecked);
                if (selectedId != null) {
                    sendOp("set_allow_floating", obj("partId", selectedId, "allowFloating", allowFloatingChecked), true);
                }
            });
            updateCheckButton(allowFloatingCheck, "魔法部件", false);
            box.addChild(allowFloatingCheck);

            requiredSlotCheck = new Button();
            styleContainedButton(requiredSlotCheck, 8.5f);
            requiredSlotCheck.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            requiredSlotChecked = false;
            updateCheckButton(requiredSlotCheck, "必需槽位", false);
            requiredSlotCheck.setOnClick(e -> {
                requiredSlotChecked = !requiredSlotChecked;
                updateCheckButton(requiredSlotCheck, "必需槽位", requiredSlotChecked);
                if (!syncingToggles && selectedId != null) {
                    String sl = slotField.getText().trim();
                    if (!sl.isEmpty()) {
                        sendOp("set_required_slot", obj("slot", sl, "required", requiredSlotChecked), true);
                    }
                }
            });
            box.addChild(requiredSlotCheck);

            // 父级：内联下拉（同按钮/卡片主题，展开时在自身布局流中撑开，不再用默认 Selector 浮层）
            UIElement parentBlock = column(2f);
            parentBlock.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            parentBlock.addChild(fixedLabel("父级", 13f, COL_DIM));
            parentDropdown = new InlineDropdown<>(List.of(""), "",
                    pv -> Component.literal(pv == null || pv.isEmpty() ? "(根级)" : pv),
                    pv -> {
                        if (!syncingParentDropdown && selectedId != null && pv != null) {
                            sendOp("set_parent", obj("partId", selectedId, "parent", pv), true);
                        }
                    }, null);
            parentBlock.addChild(parentDropdown.root);
            box.addChild(parentBlock);

            partMaterialButton = new Button();
            stylePrimaryButton(partMaterialButton, 9f);
            partMaterialButton.setText(Component.literal("选择材料  ▼"));
            partMaterialButton.layout(l -> {
                l.widthPercent(100f);
                l.height(22f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            partMaterialButton.setOnClick(e -> openPartMaterialPicker());
            box.addChild(partMaterialButton);

            partMaterialInfoLabel = wrapLabel("当前材料  未设定", COL_DIM);
            box.addChild(partMaterialInfoLabel);

            UIElement clearFillRow = row(22f, 4f);
            clearFillRow.layout(l -> l.minWidth(0f));
            clearFillRow.addChildren(
                    flexButton("清空本件", 68f, () -> {
                        if (selectedId != null) {
                            sendOp("clear_fills", obj("partId", selectedId), true);
                        }
                    }),
                    flexButton("清空全部", 68f, () -> sendOp("clear_fills", obj("partId", ""), true)));
            box.addChild(clearFillRow);

            costPreviewLabel = wrapLabel("所需材料：-", COL_ACCENT);
            box.addChild(costPreviewLabel);

            // 端口连接（工作台两站均隐藏，保留数据刷新路径）
            portsLabel = fixedLabel("端口：-", 13f, COL_DIM);
            box.addChild(portsLabel);
            UIElement linkRow1 = row(22f, 4f);
            linkPortField = field("base", "端口", false);
            linkToPartField = field("", "部件", false);
            linkToPortField = field("base", "端口", false);
            flexibleWidth(linkPortField, 58f);
            flexibleWidth(linkToPartField, 58f);
            flexibleWidth(linkToPortField, 52f);
            linkRow1.layout(l -> l.minWidth(0f));
            linkRow1.addChildren(linkPortField,
                    fixedLabel("→", 15f, COL_DIM).layout(l -> {
                        l.width(14f);
                        l.flexShrink(0f);
                    }),
                    linkToPartField, linkToPortField);
            box.addChild(linkRow1);
            UIElement linkBtns = row(22f, 4f);
            linkBtns.addChildren(
                    flexButton("添加连接", 70f, this::sendLinkParts),
                    flexButton("清空连接", 70f, () -> {
                        if (selectedId != null) {
                            sendOp("clear_links", obj("partId", selectedId), true);
                        }
                    }));
            box.addChild(linkBtns);
            linksContainer = new UIElement();
            linksContainer.layout(l -> {
                l.widthPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(1f);
            });
            box.addChild(linksContainer);

            if (stationMode == 1) {
                // 武器锻造台：只保留材料设定与消耗预览（模板只读展示，切换模板仅绘制台可用）
                templateDropdown.root.setDisplay(false);
                slotRow.setDisplay(false);
                budgetRow.setDisplay(false);
                allowFloatingCheck.setDisplay(false);
                requiredSlotCheck.setDisplay(false);
                parentBlock.setDisplay(false);
                portsLabel.setDisplay(false);
                linkRow1.setDisplay(false);
                linkBtns.setDisplay(false);
                linksContainer.setDisplay(false);
            } else if (stationMode == 0) {
                // 蓝图绘制台：外形 / 颜色 / 快捷槽位 / 属性预览
                tplLabel.setDisplay(false);
                requiredSlotCheck.setDisplay(false);
                portsLabel.setDisplay(false);
                linkRow1.setDisplay(false);
                linkBtns.setDisplay(false);
                linksContainer.setDisplay(false);
                partMaterialButton.setDisplay(false);
                partMaterialInfoLabel.setDisplay(false);
                clearFillRow.setDisplay(false);
                costPreviewLabel.setDisplay(false);

                UIElement extras = column(4f);
                extras.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));

                // 快捷槽位入口：点击跳到独立的「快捷槽位」子页面（列出当前武器类型槽位，核心槽位标红）
                extras.addChild(sectionTitle("快捷槽位"));
                quickSlotsEntryButton = new Button();
                styleContainedButton(quickSlotsEntryButton, 8.5f);
                quickSlotsEntryButton.setText(Component.literal("快捷槽位  ›"));
                quickSlotsEntryButton.layout(l -> {
                    l.widthPercent(100f);
                    l.height(22f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                quickSlotsEntryButton.setOnClick(e -> openQuickSlotsDialog());
                extras.addChild(quickSlotsEntryButton);

                extras.addChild(sectionTitle("外观颜色"));
                colorPreviewLabel = fixedLabel("颜色：自动", 14f, COL_DIM);
                extras.addChild(colorPreviewLabel);
                final int[] palette = com.morrow.glorymod.part.RunePattern.PALETTE;
                for (int r = 0; r < 2; r++) {
                    UIElement swRow = row(20f, 4f);
                    swRow.layout(l -> l.widthPercent(100f).height(20f).minWidth(0f).flexShrink(0f));
                    for (int c = 0; c < 5; c++) {
                        final int col = palette[r * 5 + c];
                        Button sw = new Button();
                        sw.noText();
                        sw.buttonStyle(st -> st.baseTexture(new ColorRectTexture(col))
                                .hoverTexture(new ColorRectTexture(col | 0xFF000000))
                                .pressedTexture(new ColorRectTexture((col & 0xFFFEFEFE) >> 1 | 0xFF000000)));
                        sw.style(s -> s.overlay(new ColorBorderTexture(1, 0x55000000)));
                        sw.layout(l -> l.flex(1f).height(18f).minWidth(0f).flexShrink(1f));
                        sw.setOnClick(e -> {
                            if (selectedId != null) sendOp("set_part_color", obj("partId", selectedId, "color", col), true);
                        });
                        swRow.addChild(sw);
                    }
                    extras.addChild(swRow);
                }

                // 物品图标：自定义 2D 图标（上传 PNG），成品在物品栏/背包使用平面图标渲染以降低渲染压力
                extras.addChild(sectionTitle("物品图标"));
                UIElement iconRow = row(50f, 6f);
                iconRow.layout(l -> l.widthPercent(100f).height(50f).minWidth(0f).flexShrink(0f));
                iconPreviewBox = new UIElement();
                iconPreviewBox.layout(l -> {
                    l.width(44f);
                    l.height(44f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                    l.marginVertical(1f);
                    l.flexDirection(FlexDirection.COLUMN);
                    l.alignItems(AlignItems.CENTER);
                    l.justifyContent(AlignContent.CENTER);
                });
                stylePanel(iconPreviewBox, COL_INPUT, COL_LINE);
                UIElement iconBtns = column(4f);
                iconBtns.layout(l -> l.flexGrow(1f).flexShrink(1f).minWidth(0f));
                iconBtns.addChildren(
                        flexButton("上传图标", 90f, this::openIconUploadDialog),
                        flexButton("清除图标", 90f, this::clearBlueprintIcon));
                iconRow.addChildren(iconPreviewBox, iconBtns);
                extras.addChild(iconRow);
                extras.addChild(fixedLabel("PNG 格式 · 建议 64×64 · 不超过 32KB", 12f, COL_DIM));
                extrasForOrder = extras;
                box.addChild(extras);
            }
            for (UIElement child : box.getChildren()) {
                child.layout(l -> l.flexShrink(0f));
            }
            box.layout(l -> l.heightAuto().flexGrow(0f).flexShrink(0f));
            return page;
        }

        /** 快捷槽位子页面（弹窗形式，类似“新建部件”）：列出当前武器类型对应的全部槽位，核心槽位按既有规则标红，点击即可把选中部件设为该槽位并关闭。 */
        private void openQuickSlotsDialog() {
            WorkbenchSession ws = workbench.session();
            ResourceLocation wtId = ws.weaponType();
            com.morrow.glorymod.config.data.WeaponTypeDef wtd =
                    com.morrow.glorymod.config.data.GloryData.weaponType(wtId);
            List<String> slots = new ArrayList<>();
            if (wtd != null) slots.addAll(wtd.effectiveSlots());
            if (slots.isEmpty()) slots.addAll(List.of("blade", "grip"));
            List<String> core = coreSlotListForCurrent();
            PartState sel = selectedPart();
            String curSlot = sel != null ? sel.slot() : "";
            String typeName = weaponTypeLabel(wtId);

            FittedDialog d = baseDialog("快捷槽位", 260f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(fixedLabel("当前武器类型  " + typeName, 15f, COL_GOLD));
            box.addChild(fixedLabel(sel != null
                    ? "选中部件  " + sel.partId() + "  ·  当前槽位  " + sel.slot()
                    : "未选择部件（请先在左侧选择部件）", 13f, COL_DIM));

            UIElement grid = column(6f);
            grid.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            int rows = (slots.size() + 1) / 2;
            for (int i = 0; i < slots.size(); i += 2) {
                UIElement r = row(24f, 6f);
                r.layout(l -> l.widthPercent(100f).height(24f).minWidth(0f).flexShrink(0f));
                for (int j = i; j < Math.min(i + 2, slots.size()); j++) {
                    final String sl = slots.get(j);
                    boolean isCore = core.contains(sl);
                    boolean isCurrent = sl.equals(curSlot);
                    Button b = new Button();
                    styleContainedButton(b, 8.5f);
                    String label = slotLabel(sl);
                    b.setText(Component.literal(label.equals(sl) ? sl : label + "  " + sl));
                    b.layout(l -> {
                        l.flexGrow(1f);
                        l.flexShrink(1f);
                        l.height(24f);
                        l.minWidth(0f);
                    });
                    if (isCurrent) {
                        applyButtonTheme(b, COL_SELECTED_HOVER, COL_SELECTED_LIT, COL_SELECTED_PRESSED);
                        b.style(st -> st.background(rect(COL_SELECTED_BG))
                                .overlay(new ColorBorderTexture(2, 0xFFFFC978)));
                    }
                    if (isCurrent) {
                        int color = isCore ? 0xFFFFC1B5 : 0xFFFFF4DE;
                        b.textStyle(t -> t.textColor(color));
                    } else if (isCore) {
                        // 与左侧部件树一致：核心/必需槽位标红
                        b.textStyle(t -> t.textColor(COL_DANGER));
                    }
                    b.setOnClick(e -> {
                        if (selectedId == null) {
                            setStatus("! 请先选择部件", true);
                            return;
                        }
                        if (isCore) {
                            for (PartState other : ws.parts()) {
                                if (!other.partId().equals(selectedId) && sl.equals(other.slot())) {
                                    setStatus("! 核心槽位只允许一个部件（其余请作为子部件使用其他槽位）", true);
                                    return;
                                }
                            }
                        }
                        sendOp("set_slot", obj("partId", selectedId, "slot", sl), true);
                        setStatus("+ 已将 " + selectedId + " 设为槽位 " + slotLabel(sl), false);
                        d.close();
                    });
                    r.addChild(b);
                }
                if ((slots.size() - i) < 2) {
                    UIElement spacer = new UIElement();
                    spacer.layout(l -> l.flexGrow(1f).flexShrink(1f).minWidth(0f));
                    r.addChild(spacer);
                }
                grid.addChild(r);
            }
            box.addChild(grid);
            d.addContent(box);
            d.setBodyHeight(20f + 15f + 4f + 13f + 4f + 4f + rows * 24f + Math.max(0, rows - 1) * 6f + 8f);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        /** 独立的“属性预览”页：每个部件单独设定预览材料（图标选择窗），按各部件材料估算最差/完美属性区间（仅绘制台挂载到标签栏）。 */
        private UIElement buildFilterPreviewTab() {
            UIElement page = pageContainer();
            ScrollerView sc = pageScroller(page);
            UIElement box = sc.viewContainer;
            box.layout(l -> l.gapRow(4f));

            box.addChild(sectionTitle("部件预览材料"));
            previewPartsContainer = column(3f);
            previewPartsContainer.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            box.addChild(previewPartsContainer);

            box.addChild(sectionTitle("属性区间"));
            // 每个属性独占一行（最差/完美各为一组多行文本，行内不再用分隔符并排）
            previewWorstLabel = wrapLabel("最差\n-", COL_OK);
            previewBestLabel = wrapLabel("完美\n-", COL_WARN);
            box.addChild(previewWorstLabel);
            box.addChild(previewBestLabel);

            for (UIElement child : box.getChildren()) {
                child.layout(l -> l.flexShrink(0f));
            }
            box.layout(l -> l.heightAuto().flexGrow(0f).flexShrink(0f));
            return page;
        }

        private void sendLinkParts() {
            if (selectedId == null) {
                return;
            }
            String fp = linkPortField.getText().trim();
            String tp = linkToPartField.getText().trim();
            String top = linkToPortField.getText().trim();
            if (fp.isEmpty() || tp.isEmpty() || top.isEmpty()) {
                setStatus("! 请先填写本端口、目标部件与目标端口", true);
                return;
            }
            sendOp("link_parts", obj("fromPartId", selectedId, "fromPort", fp,
                    "toPartId", tp, "toPort", top), true);
        }

        // ------------------------------------------------------------------ 多面体标签页

        private UIElement buildMeshTab() {
            UIElement page = pageContainer();
            ScrollerView sc = pageScroller(page);
            UIElement box = sc.viewContainer;
            box.layout(l -> l.gapRow(3f));

            UIElement status = column(1f);
            status.layout(l -> l.widthPercent(100f).paddingAll(4f).minWidth(0f).flexShrink(0f));
            stylePanel(status, COL_CARD, COL_LINE);
            meshInfoLabel = fixedLabel("顶点 - · 面 -", 14f, COL_ACCENT);
            selFaceLabel = fixedLabel("未选中面", 13f, COL_DIM);
            status.addChildren(meshInfoLabel, selFaceLabel);
            box.addChild(status);

            // docs/60 M6：外部导入（OBJ + 同名 PNG → 替换选中部件网格；贴图随蓝图/成品内嵌）
            box.addChild(sectionTitle("外部导入"));
            UIElement impRow = row(22f, 4f);
            importLengthField = floatField(0.6f, 46f);
            flexibleWidth(importLengthField, 46f);
            impRow.addChildren(
                    fixedLabel("长度", 15f, COL_DIM).layout(l -> l.width(26f).flexShrink(0f)),
                    importLengthField,
                    compactButton("导入模型", 70f, this::openImportModelDialog));
            box.addChild(impRow);
            box.addChild(wrapLabel("把 Blender 等导出的 .obj（同名 .png 自动作为贴图）放入游戏目录 glory_import/，再点「导入模型」替换当前选中部件的网格。", COL_DIM));

            box.addChild(sectionTitle("方块"));
            UIElement cubeRow = row(22f, 4f);
            cubeWField = floatField(0.16f, 42f);
            cubeHField = floatField(0.9f, 42f);
            cubeDField = floatField(0.06f, 42f);
            flexibleWidth(cubeWField, 42f);
            flexibleWidth(cubeHField, 42f);
            flexibleWidth(cubeDField, 42f);
            cubeRow.addChildren(fixedLabel("W", 15f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), cubeWField,
                    fixedLabel("H", 15f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), cubeHField,
                    fixedLabel("D", 15f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), cubeDField);
            box.addChild(cubeRow);
            box.addChild(actionButton("重置为方块", () -> {
                float w = floatOr(cubeWField, 0.16f), h = floatOr(cubeHField, 0.9f), d = floatOr(cubeDField, 0.06f);
                sendMeshOp("mesh_cube", obj("w", w, "h", h, "d", d));
            }));

            box.addChild(sectionTitle("缩放网格"));
            UIElement scaleRow = row(22f, 4f);
            scaleXField = floatField(1f, 40f);
            scaleYField = floatField(1f, 40f);
            scaleZField = floatField(1f, 40f);
            flexibleWidth(scaleXField, 40f);
            flexibleWidth(scaleYField, 40f);
            flexibleWidth(scaleZField, 40f);
            scaleRow.addChildren(scaleXField, scaleYField, scaleZField,
                    compactButton("缩放", 40f, () -> sendMeshOp("mesh_scale", obj(
                            "sx", floatOr(scaleXField, 1f),
                            "sy", floatOr(scaleYField, 1f),
                            "sz", floatOr(scaleZField, 1f)))));
            box.addChild(scaleRow);

            box.addChild(sectionTitle("顶点"));
            UIElement vIdxRow = row(22f, 4f);
            vertexIndexField = field("0", false);
            vertexIndexField.setNumbersOnlyInt(0, PartMeshData.MAX_VERTICES - 1);
            flexibleWidth(vertexIndexField, 40f);
            vIdxRow.addChildren(
                    fixedLabel("序号", 15f, COL_DIM).layout(l -> l.width(22f).flexShrink(0f)),
                    vertexIndexField,
                    compactButton("读取", 34f, this::loadVertexFields),
                    compactButton("-1", 22f, () -> stepVertex(-1)),
                    compactButton("+1", 22f, () -> stepVertex(1)));
            box.addChild(vIdxRow);
            UIElement vCoordRow = row(22f, 4f);
            vxField = floatField(0f, 40f);
            vyField = floatField(0f, 40f);
            vzField = floatField(0f, 40f);
            flexibleWidth(vxField, 40f);
            flexibleWidth(vyField, 40f);
            flexibleWidth(vzField, 40f);
            vCoordRow.addChildren(vxField, vyField, vzField,
                    compactButton("移动", 38f, () -> {
                        Integer idx = parseIntSafe(vertexIndexField.getText());
                        if (idx == null) {
                            setStatus("! 顶点序号不合法", true);
                            return;
                        }
                        sendMeshOp("mesh_move_vertex", obj("vertexIndex", idx,
                                "x", floatOr(vxField, 0f), "y", floatOr(vyField, 0f), "z", floatOr(vzField, 0f)));
                    }));
            box.addChild(vCoordRow);

            box.addChild(sectionTitle("细分边"));
            UIElement handleRow = row(22f, 4f);
            meshHandleToggleBtn = compactButton("手柄 · 开", 62f, () -> {
                showMeshHandles = !showMeshHandles;
                meshHandleToggleBtn.setText(showMeshHandles ? "手柄 · 开" : "手柄 · 关");
                syncMeshHandleOverlay();
            });
            handleRow.addChildren(meshHandleToggleBtn,
                    flexButton("上一条边", 48f, () -> cycleEdge(-1)),
                    flexButton("下一条边", 48f, () -> cycleEdge(1)));
            box.addChild(handleRow);
            edgeInfoLabel = fixedLabel("面 #- · 边 0", 13f, COL_DIM);
            box.addChild(edgeInfoLabel);
            UIElement eIdxRow = row(22f, 4f);
            edgeV0Field = field("0", "v0", false);
            edgeV0Field.setNumbersOnlyInt(0, PartMeshData.MAX_VERTICES - 1);
            flexibleWidth(edgeV0Field, 40f);
            edgeV1Field = field("1", "v1", false);
            edgeV1Field.setNumbersOnlyInt(0, PartMeshData.MAX_VERTICES - 1);
            flexibleWidth(edgeV1Field, 40f);
            eIdxRow.addChildren(edgeV0Field,
                    fixedLabel("→", 14f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)),
                    edgeV1Field, compactButton("取面边", 42f, this::fillEdgeFromSelectedFace));
            box.addChild(eIdxRow);
            UIElement eTRow = row(22f, 4f);
            edgeTField = floatField(0.5f, 44f);
            flexibleWidth(edgeTField, 44f);
            eTRow.addChildren(edgeTField, compactButton("中点", 34f, () -> edgeTField.setText("0.5", false)));
            box.addChild(eTRow);
            box.addChild(actionButton("插入顶点", true, this::insertVertexOnEdgeFromUi));

            box.addChild(sectionTitle("面"));
            UIElement extRow = row(22f, 4f);
            extrudeDistField = floatField(0.1f, 44f);
            flexibleWidth(extrudeDistField, 44f);
            extRow.addChildren(
                    compactButton("拉伸", 36f, () -> {
                        if (requireFace()) {
                            sendMeshOp("mesh_extrude", obj("faceIndex", selectedFace,
                                    "distance", floatOr(extrudeDistField, 0.1f)));
                        }
                    }),
                    extrudeDistField,
                    compactButton("删面", 36f, () -> {
                        if (requireFace()) {
                            sendMeshOp("mesh_remove_face", obj("faceIndex", selectedFace));
                        }
                    }));
            box.addChild(extRow);

            UIElement grpRow = row(22f, 4f);
            meshGroupField = field("body", "材质组", false);
            flexibleWidth(meshGroupField, 96f);
            grpRow.addChildren(meshGroupField,
                    compactButton("设组", 34f, () -> {
                        if (requireFace()) {
                            sendMeshOp("mesh_face_group", obj("faceIndex", selectedFace,
                                    "group", meshGroupField.getText().trim()));
                        }
                    }));
            box.addChild(grpRow);

            box.addChild(sectionTitle("用顶点建面"));
            UIElement afRow = row(22f, 4f);
            addFaceIndicesField = field("0,1,5,4", false);
            flexibleWidth(addFaceIndicesField, 100f);
            addFaceGroupField = field("body", "组", false);
            flexibleWidth(addFaceGroupField, 44f);
            afRow.addChildren(addFaceIndicesField, addFaceGroupField);
            box.addChild(afRow);
            box.addChild(actionButton("添加面", () -> {
                List<Integer> indices = parseIntList(addFaceIndicesField.getText());
                if (indices == null) {
                    setStatus("! 请输入 3..8 个用逗号分隔的顶点序号", true);
                    return;
                }
                JsonArray arr = new JsonArray();
                for (Integer i : indices) {
                    arr.add(i);
                }
                JsonObject o = obj("indices", arr, "group", addFaceGroupField.getText().trim());
                sendMeshOp("mesh_add_face", o);
            }));
            return page;
        }

        /** 静默或显式地用选中面的第 edgeCursor 条边填充 v0/v1 输入框。 */
        private void fillEdgeFromSelectedFace() {
            PartMeshData m = currentMesh(selectedId);
            if (m == null || selectedFace < 0 || selectedFace >= m.faces().size() || edgeV0Field == null) {
                return;
            }
            List<Integer> idx = m.faces().get(selectedFace).indices();
            int n = idx.size();
            if (n < 2) {
                return;
            }
            edgeCursor = Math.floorMod(edgeCursor, n);
            int v0 = idx.get(edgeCursor);
            int v1 = idx.get((edgeCursor + 1) % n);
            edgeV0Field.setText(String.valueOf(v0), false);
            edgeV1Field.setText(String.valueOf(v1), false);
        }

        private void cycleEdge(int dir) {
            PartMeshData m = currentMesh(selectedId);
            if (m == null || selectedFace < 0 || selectedFace >= m.faces().size()) {
                setStatus("! 请先在 3D 视图中点击部件上的一个面，再切换该面的边", true);
                return;
            }
            int n = m.faces().get(selectedFace).indices().size();
            edgeCursor = Math.floorMod(edgeCursor + dir, n);
            edgeFaceKey = ""; // 触发刷新同步游标文本
            fillEdgeFromSelectedFace();
            setStatus("已选中边", false);
        }

        private void insertVertexOnEdgeFromUi() {
            PartMeshData m = currentMesh(selectedId);
            if (selectedId == null || m == null) {
                setStatus("! 请先选中蓝图部件", true);
                return;
            }
            Integer v0 = parseIntSafe(edgeV0Field.getText());
            Integer v1 = parseIntSafe(edgeV1Field.getText());
            if (v0 == null || v1 == null) {
                fillEdgeFromSelectedFace();
                v0 = parseIntSafe(edgeV0Field.getText());
                v1 = parseIntSafe(edgeV1Field.getText());
            }
            float t = floatOr(edgeTField, 0.5f);
            if (v0 == null || v1 == null || !MeshOps.isMeshEdge(m, v0, v1)) {
                setStatus("! v0/v1 必须构成网格中真实存在的一条边（也可点“取面边”自动填入）", true);
                return;
            }
            if (!(t > 0.005f && t < 0.995f)) {
                setStatus("! t 必须在 0.05~0.95 之间（不能和端点重合）", true);
                return;
            }
            if (m.vertices().size() >= PartMeshData.MAX_VERTICES) {
                setStatus("! 顶点数已达上限 " + PartMeshData.MAX_VERTICES, true);
                return;
            }
            pendingEdgeVertexIndex = m.vertices().size();
            pendingEdgeVertexPart = selectedId;
            edgeCursor = 0;
            sendMeshOp("mesh_add_edge_vertex", obj("v0", v0, "v1", v1, "t", t));
        }

        /** 同步选中部件的线框、顶点手柄、当前顶点与插入位置预览点到 3D 场景对象。 */
        private void syncMeshHandleOverlay() {
            Integer vi = vertexIndexField != null ? parseIntSafe(vertexIndexField.getText()) : null;
            float et = edgeTField != null ? floatOr(edgeTField, -1f) : -1f;
            // 仅在“网格”标签页激活时显示顶点/线框手柄（其他页面保持干净不干扰建模预览）
            boolean meshTabActive = meshTabPage != null && meshTabPage.getParent() != null && meshTabPage.isDisplayed() && !refineMode;
            for (PartSceneObject o : objects.values()) {
                boolean onSelected = meshTabActive && showMeshHandles && o.partId().equals(selectedId);
                o.setWireframeVisible(onSelected);
                o.setSelectedVertexIndex(onSelected && vi != null ? vi : -1);
                o.setEdgePreviewT(onSelected ? et : -1f);
                if (onSelected) {
                    Integer a = parseIntSafe(edgeV0Field.getText());
                    Integer b = parseIntSafe(edgeV1Field.getText());
                    PartMeshData m = o.meshData() != null ? o.meshData() : currentMesh(selectedId);
                    if (a != null && b != null && m != null && MeshOps.isMeshEdge(m, a, b)) {
                        o.setHighlightedEdge(a, b);
                    } else {
                        o.setHighlightedEdge(-1, -1);
                    }
                }
            }
        }

        private final PartSceneObject.MeshHandleListener meshHandleListener = new PartSceneObject.MeshHandleListener() {
            @Override
            public void onVertexPicked(String partId, int vertexIndex) {
                if (refineMode) {
                    return;
                }
                boolean changedPart = !partId.equals(selectedId);
                selectedId = partId;
                if (changedPart) {
                    selectedFace = -1;
                    edgeFaceKey = "";
                }
                for (PartSceneObject o : objects.values()) {
                    boolean sel = o.partId().equals(partId);
                    o.setSelected(sel);
                    o.setSelectedFace(sel ? selectedFace : -1);
                }
                if (vertexIndexField != null) {
                    vertexIndexField.setText(String.valueOf(vertexIndex), false);
                    loadVertexFields();
                }
                syncEdgeLineHighlight();
                syncMeshHandleOverlay();
                openMeshTab();
                setStatus("已选中顶点 #" + vertexIndex, false);
            }

            @Override
            public void onVertexDragStart(String partId, int vertexIndex) {
                activeVertexDragPart = partId;
                pushUndoSnapshot(); // 每次拖动只记一次撤销快照，松开后一次性提交 mesh_move_vertex
            }

            @Override
            public void onVertexDragging(String partId, int vertexIndex, float x, float y, float z) {
                if (vertexIndexField != null) vertexIndexField.setText(String.valueOf(vertexIndex), false);
                if (vxField != null) vxField.setText(String.format(Locale.ROOT, "%.3f", x), false);
                if (vyField != null) vyField.setText(String.format(Locale.ROOT, "%.3f", y), false);
                if (vzField != null) vzField.setText(String.format(Locale.ROOT, "%.3f", z), false);
                PartSceneObject obj = objects.get(partId);
                if (obj != null && obj.meshData() != null && budgetInfoLabel != null) {
                    Vector3f sc = obj.transform().localScale();
                    int liveBudget = BlueprintEdits.computeBudgetMb(obj.meshData(), sc.x, sc.y, sc.z);
                    budgetInfoLabel.setText(String.format(Locale.ROOT, "体积预算  %d mb · 计算中", liveBudget));
                }
            }

            @Override
            public void onVertexDragEnd(String partId, int vertexIndex, float x, float y, float z) {
                activeVertexDragPart = "";
                if (vertexIndexField != null) vertexIndexField.setText(String.valueOf(vertexIndex), false);
                if (vxField != null) vxField.setText(String.format(Locale.ROOT, "%.3f", x), false);
                if (vyField != null) vyField.setText(String.format(Locale.ROOT, "%.3f", y), false);
                if (vzField != null) vzField.setText(String.format(Locale.ROOT, "%.3f", z), false);
                if (selectedId == null || !selectedId.equals(partId)) {
                    selectedId = partId;
                }
                JsonObject args = obj("partId", partId, "vertexIndex", vertexIndex, "x", x, "y", y, "z", z);
                sendOp("mesh_move_vertex", args, false);
                setStatus(String.format(Locale.ROOT, "顶点 #%d → (%.3f, %.3f, %.3f)", vertexIndex, x, y, z), false);
            }

            @Override
            public void onEdgePicked(String partId, int v0, int v1) {
                if (refineMode) {
                    return;
                }
                selectedId = partId;
                PartMeshData m = currentMesh(partId);
                if (m != null) {
                    boolean found = false;
                    for (int f = 0; f < m.faces().size() && !found; f++) {
                        List<Integer> idx = m.faces().get(f).indices();
                        for (int i = 0; i < idx.size(); i++) {
                            int a = idx.get(i), b = idx.get((i + 1) % idx.size());
                            if ((a == v0 && b == v1) || (a == v1 && b == v0)) {
                                selectedFace = f;
                                edgeCursor = i;
                                found = true;
                                break;
                            }
                        }
                    }
                    edgeFaceKey = partId + ":" + selectedFace + ":" + m.vertices().size() + ":" + edgeCursor;
                }
                for (PartSceneObject o : objects.values()) {
                    boolean sel = o.partId().equals(partId);
                    o.setSelected(sel);
                    o.setSelectedFace(sel ? selectedFace : -1);
                }
                if (edgeV0Field != null) {
                    edgeV0Field.setText(String.valueOf(v0), false);
                    edgeV1Field.setText(String.valueOf(v1), false);
                }
                syncEdgeLineHighlight();
                syncMeshHandleOverlay();
                openMeshTab();
                setStatus("已选中边 " + v0 + "→" + v1, false);
            }
        };

        private void openMeshTab() {
            if (rightTabs != null && meshTabButton != null) {
                rightTabs.selectTab(meshTabButton);
            }
        }

        /** 在选中部件上绘制当前 v0→v1 边的青色细线高亮；其他对象清除。 */
        private void syncEdgeLineHighlight() {
            for (PartSceneObject o : objects.values()) {
                int a = -1, b = -1;
                if (!refineMode && selectedId != null && o.partId().equals(selectedId) && edgeV0Field != null) {
                    Integer v0 = parseIntSafe(edgeV0Field.getText());
                    Integer v1 = parseIntSafe(edgeV1Field.getText());
                    PartMeshData m = o.meshData() != null ? o.meshData() : currentMesh(selectedId);
                    if (v0 != null && v1 != null && m != null && MeshOps.isMeshEdge(m, v0, v1)) {
                        a = v0;
                        b = v1;
                    }
                }
                o.setHighlightedEdge(a, b);
            }
        }

        private void loadVertexFields() {
            PartMeshData m = currentMesh(selectedId);
            Integer idx = parseIntSafe(vertexIndexField.getText());
            if (m == null || idx == null || idx < 0 || idx >= m.vertices().size()) {
                setStatus("! 顶点序号超出范围", true);
                return;
            }
            float[] v = m.vertices().get(idx);
            vxField.setText(String.format(Locale.ROOT, "%.3f", v[0]), false);
            vyField.setText(String.format(Locale.ROOT, "%.3f", v[1]), false);
            vzField.setText(String.format(Locale.ROOT, "%.3f", v[2]), false);
        }

        private void stepVertex(int delta) {
            PartMeshData m = currentMesh(selectedId);
            if (m == null || m.vertices().isEmpty()) {
                return;
            }
            int cur = parseIntSafe(vertexIndexField.getText()) != null ? parseIntSafe(vertexIndexField.getText()) : 0;
            int next = ((cur + delta) % m.vertices().size() + m.vertices().size()) % m.vertices().size();
            vertexIndexField.setText(String.valueOf(next), false);
            loadVertexFields();
        }

        // ------------------------------------------------------------------ UV 标签页

        private UIElement buildUvTab() {
            UIElement page = pageContainer();
            ScrollerView sc = pageScroller(page);
            UIElement box = sc.viewContainer;
            box.layout(l -> l.gapRow(3f));

            UIElement wrap = new UIElement();
            wrap.layout(l -> {
                l.widthPercent(100);
                l.alignItems(AlignItems.CENTER);
            });
            uvCanvas = new UvCanvasWidget();
            uvCanvas.setListener(new UvCanvasWidget.Listener() {
                @Override
                public void onUvSelectFace(int faceIndex) {
                    selectFaceOnly(faceIndex);
                }

                @Override
                public void onUvPreview(PartMeshData previewMesh, PartMeshData.UvFace uv) {
                    PartState part = selectedPart();
                    PartSceneObject obj = selectedId != null ? objects.get(selectedId) : null;
                    if (part != null && obj != null && previewMesh != null) {
                        obj.refresh(part, previewMesh);
                    }
                    syncUvFieldsFromUv(uv, true);
                    updateUvInfoLabel(uv);
                }

                @Override
                public void onUvCommit(PartMeshData.UvFace uv) {
                    if (selectedId != null && selectedFace >= 0) {
                        sendOp("uv_set", obj("partId", selectedId, "faceIndex", selectedFace,
                                "u0", uv.u0(), "v0", uv.v0(), "u1", uv.u1(), "v1", uv.v1(), "rot", uv.rot()), false);
                    }
                }

                @Override
                public void onBeforeUvEdit() {
                    pushUndoSnapshot();
                }
            });
            wrap.addChild(uvCanvas);
            box.addChild(wrap);

            uvInfoLabel = fixedLabel("未选中面", 13f, COL_DIM);
            box.addChild(uvInfoLabel);

            UIElement atlasRow = row(22f, 4f);
            uvAtlasField = field("", "贴图路径 block/iron_block", false);
            flexibleWidth(uvAtlasField, 142f);
            atlasRow.addChildren(uvAtlasField, compactButton("贴图", 40f, () -> {
                if (selectedId != null) {
                    sendOp("uv_atlas", obj("partId", selectedId, "atlas", uvAtlasField.getText().trim()), true);
                }
            }));
            box.addChild(atlasRow);

            UIElement uRow = row(22f, 4f);
            u0Field = floatField(0f, 52f);
            u1Field = floatField(1f, 52f);
            flexibleWidth(u0Field, 52f);
            flexibleWidth(u1Field, 52f);
            uRow.addChildren(fixedLabel("u", 15f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), u0Field,
                    fixedLabel("→", 14f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), u1Field);
            UIElement vRow = row(22f, 4f);
            v0Field = floatField(0f, 52f);
            v1Field = floatField(1f, 52f);
            flexibleWidth(v0Field, 52f);
            flexibleWidth(v1Field, 52f);
            vRow.addChildren(fixedLabel("v", 15f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), v0Field,
                    fixedLabel("→", 14f, COL_DIM).layout(l -> l.width(12f).flexShrink(0f)), v1Field);
            UIElement rotRow = row(22f, 4f);
            uvRotField = field("0", false);
            uvRotField.setNumbersOnlyInt(0, 359);
            flexibleWidth(uvRotField, 48f);
            rotRow.addChildren(fixedLabel("旋转", 15f, COL_DIM).layout(l -> l.width(22f).flexShrink(0f)), uvRotField,
                    compactButton("+90", 36f, () -> {
                        if (requireFace()) {
                            int rot = parseIntSafe(uvRotField.getText()) != null ? parseIntSafe(uvRotField.getText()) : 0;
                            int next = com.morrow.glorymod.geometry.UvOps.cycleRot(rot);
                            uvRotField.setText(String.valueOf(next), false);
                            applyNumericUv(next);
                        }
                    }));
            box.addChildren(uRow, vRow, rotRow);

            box.addChild(actionButton("应用 UV", true, () -> applyNumericUv(null)));
            UIElement uvUndoRow = row(22f, 4f);
            uvUndoRow.addChildren(
                    flexButton("撤销", 44f, this::doUndo),
                    flexButton("重做", 44f, this::doRedo),
                    flexButton("铺满 0-1", 58f, () -> {
                        if (requireFace()) {
                            pushUndoSnapshot();
                            sendOp("uv_set", obj("partId", selectedId, "faceIndex", selectedFace,
                                    "u0", 0f, "v0", 0f, "u1", 1f, "v1", 1f, "rot", 0), false);
                        }
                    }));
            box.addChild(uvUndoRow);
            return page;
        }

        private void applyNumericUv(Integer overrideRot) {
            if (!requireFace()) {
                return;
            }
            PartMeshData m = currentMesh(selectedId);
            if (m == null || selectedFace < 0 || selectedFace >= m.faces().size()) {
                return;
            }
            PartMeshData.UvFace cur = m.uvOf(m.faces().get(selectedFace));
            float u0 = floatOr(u0Field, cur.u0()), v0 = floatOr(v0Field, cur.v0());
            float u1 = floatOr(u1Field, cur.u1()), v1 = floatOr(v1Field, cur.v1());
            int rot = overrideRot != null ? overrideRot
                    : (parseIntSafe(uvRotField.getText()) != null ? parseIntSafe(uvRotField.getText()) : cur.rot());
            pushUndoSnapshot();
            sendOp("uv_set", obj("partId", selectedId, "faceIndex", selectedFace,
                    "u0", u0, "v0", v0, "u1", u1, "v1", v1, "rot", rot), false);
        }

        // ------------------------------------------------------------------ 形态/手持标签页

        private UIElement buildFormsTab() {
            UIElement page = pageContainer();
            ScrollerView sc = pageScroller(page);
            UIElement box = sc.viewContainer;
            box.layout(l -> l.gapRow(4f));

            box.addChild(sectionTitle("手持"));
            anchorLabel = fixedLabel("手持锚点：未设置", 14f, COL_DIM);
            box.addChild(anchorLabel);
            box.addChild(actionButton("设为手持锚点", () -> {
                if (selectedId != null) {
                    sendOp("set_hand_anchor", obj("partId", selectedId), false);
                }
            }));

            armPreviewCheck = new Button();
            styleContainedButton(armPreviewCheck, 8.5f);
            armPreviewCheck.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            armPreviewChecked = true;
            updateCheckButton(armPreviewCheck, "皮肤手臂预览", true);
            armPreviewCheck.setOnClick(e -> {
                armPreviewChecked = !armPreviewChecked;
                updateCheckButton(armPreviewCheck, "皮肤手臂预览", armPreviewChecked);
                showArmPreview = armPreviewChecked;
                syncHandArmVisibility();
                updateGizmoTarget();
            });
            box.addChild(armPreviewCheck);

            handPoseGizmoCheck = new Button();
            styleContainedButton(handPoseGizmoCheck, 8.5f);
            handPoseGizmoCheck.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            handPoseGizmoChecked = false;
            updateCheckButton(handPoseGizmoCheck, "调整手持姿势", false);
            handPoseGizmoCheck.setOnClick(e -> {
                handPoseGizmoChecked = !handPoseGizmoChecked;
                updateCheckButton(handPoseGizmoCheck, "调整手持姿势", handPoseGizmoChecked);
                handPoseMode = handPoseGizmoChecked;
                if (handPoseGizmoChecked) {
                    showArmPreview = true;
                    armPreviewChecked = true;
                    if (armPreviewCheck != null) updateCheckButton(armPreviewCheck, "皮肤手臂预览", true);
                    syncHandArmVisibility();
                    syncHandGizmoTransformFromArm();
                }
                updateGizmoTarget();
                if (handPoseGizmoChecked) {
                    setStatus("手持姿势调整中", false);
                }
            });
            box.addChild(handPoseGizmoCheck);

            handPxField = animNumField(-4f, 4f);
            handPyField = animNumField(-4f, 4f);
            handPzField = animNumField(-4f, 4f);
            UIElement hPosRow = row(21f, 4f);
            hPosRow.addChildren(fixedLabel("位置", 16f, COL_DIM).layout(w(24f)), handPxField, handPyField, handPzField);
            box.addChild(hPosRow);
            handRxField = animNumField(-360f, 360f);
            handRyField = animNumField(-360f, 360f);
            handRzField = animNumField(-360f, 360f);
            UIElement hRotRow = row(21f, 4f);
            hRotRow.addChildren(fixedLabel("旋转", 16f, COL_DIM).layout(w(24f)), handRxField, handRyField, handRzField);
            box.addChild(hRotRow);
            UIElement hBtnRow = row(22f, 4f);
            hBtnRow.addChildren(
                    flexButton("应用姿态", 70f, this::applyHandPoseFields),
                    flexButton("重置姿态", 70f, this::resetHandPose));
            box.addChild(hBtnRow);

            // docs/60 M4：入鞘展示（未手持且背包中有该武器时，第三人称挂腰间/背后；鞘部件在手持时隐藏）
            box.addChild(sectionTitle("入鞘展示"));
            box.addChild(fixedLabel("挂点（挂刀位置；玩家未手持时显示）", 13f, COL_DIM));
            stowedAnchorDropdown = new InlineDropdown<>(STOWED_ANCHOR_OPTIONS, "none",
                    a -> Component.literal(stowedAnchorLabel(a)), null, null);
            box.addChild(stowedAnchorDropdown.root);
            stowedPxField = animNumField(-4f, 4f);
            stowedPyField = animNumField(-4f, 4f);
            stowedPzField = animNumField(-4f, 4f);
            UIElement sPosRow = row(21f, 4f);
            sPosRow.addChildren(fixedLabel("位置", 16f, COL_DIM).layout(w(24f)), stowedPxField, stowedPyField, stowedPzField);
            box.addChild(sPosRow);
            stowedRxField = animNumField(-360f, 360f);
            stowedRyField = animNumField(-360f, 360f);
            stowedRzField = animNumField(-360f, 360f);
            UIElement sRotRow = row(21f, 4f);
            sRotRow.addChildren(fixedLabel("旋转", 16f, COL_DIM).layout(w(24f)), stowedRxField, stowedRyField, stowedRzField);
            box.addChild(sRotRow);
            UIElement sBtnRow = row(22f, 4f);
            sBtnRow.addChildren(
                    flexButton("应用入鞘姿态", 86f, this::applyStowedFields),
                    flexButton("清除入鞘", 70f, this::clearStowed));
            box.addChild(sBtnRow);
            stowedPreviewCheck = new Button();
            styleContainedButton(stowedPreviewCheck, 8.5f);
            stowedPreviewCheck.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            updateCheckButton(stowedPreviewCheck, "预览入鞘状态（可拖动调整）", false);
            stowedPreviewCheck.setOnClick(e -> toggleStowedPreview(!stowedPreview));
            box.addChild(stowedPreviewCheck);
            box.addChild(wrapLabel("预览：半透明方块为人形参考（躯干→腿）；开启后直接用 3D 操纵器拖动/旋转整把武器微调入鞘姿态，自动保存；数值见上方「入鞘展示」。", COL_DIM));

            box.addChild(sectionTitle("形态"));
            formsContainer = new UIElement();
            formsContainer.layout(l -> {
                l.widthPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(5f);
            });
            box.addChild(formsContainer);
            box.addChild(actionButton("返回实时编辑", () -> {
                exitPreviewAndAnimEdit();
                setStatus("+ 已返回实时编辑", false);
            }));
            buildAnimEditorPanel(box);

            box.addChild(sectionTitle("新增形态"));
            box.addChild(fixedLabel("形态 ID（命名空间:路径，新形态的唯一标识）", 13f, COL_DIM));
            newFormIdField = field("glory_forge:form_1", false);
            newFormIdField.layout(l -> l.height(21f));
            box.addChild(newFormIdField);
            List<ResourceLocation> types = sortedWeaponTypes();
            newFormWeaponDropdown = new InlineDropdown<>(types,
                    types.isEmpty() ? WorkbenchSession.DEFAULT_WEAPON_TYPE : (types.size() > 1 ? types.get(1) : types.get(0)),
                    rl -> weaponTypeComponent(rl), null, null);
            box.addChild(newFormWeaponDropdown.root);
            box.addChild(actionButton("添加形态", true, () -> {
                String fid = newFormIdField.getText().trim();
                ResourceLocation frl = ResourceLocation.tryParse(fid);
                ResourceLocation wt = newFormWeaponDropdown.getValue();
                if (frl == null || wt == null) {
                    setStatus("! 形态 ID 不合法（应为 命名空间:路径）", true);
                    return;
                }
                sendOp("add_form", obj("formId", frl.toString(), "weaponType", wt.toString()), true);
            }));
            return page;
        }

        // ------------------------------------------------------------------ 同步与刷新

        private void onUiTick() {
            if(Minecraft.getInstance().screen instanceof CraftScreen)return;
            boolean shift=net.minecraft.client.gui.screens.Screen.hasShiftDown();
            if(materialShift!=shift){materialShift=shift;if(refineMode)lastRefineStackSig="";else if(workbench!=null&&selectedId!=null)syncPartMaterialButton(workbench.session().part(selectedId));}
            // 运行时切换 GUI 缩放或改变窗口尺寸时，ModularUI 不会自动重跑 init，这里主动同步并重算居中位置
            Minecraft mc = Minecraft.getInstance();
            ModularUI mui = root.getModularUI();
            if (mui != null && mc.screen != null
                    && (mui.getScreenWidth() != mc.screen.width || mui.getScreenHeight() != mc.screen.height)) {
                mui.init(mc.screen.width, mc.screen.height);
            }
            float rw = root.getSizeWidth();
            float rh = root.getSizeHeight();
            if (rw > 10f && rh > 10f
                    && (Math.abs(rw - lastLayoutW) > 0.5f || Math.abs(rh - lastLayoutH) > 0.5f)) {
                applyResponsiveLayout(rw, rh);
            }
            // 首次部件同步且布局出尺寸后取景一次：模型居中、完整可见、相机略上调
            framePreviewIfNeeded();

            if (refineMode) {
                if (mui != null && !(mc.screen instanceof ModularUIContainerScreen cs && cs.getMenu().getModularUI() == mui)) {
                    if (active == this) {
                        active = null;
                    }
                    return;
                }
                if (mc.player == null || !(workStack().getItem() instanceof ModularWeaponItem)) {
                    if (mc.player != null) {
                        mc.player.closeContainer();
                    }
                    return;
                }
                String sig = refineStackSignature(workStack());
                if (!sig.equals(lastRefineStackSig)) {
                    lastRefineStackSig = sig;
                    refreshRefineAll();
                }
                return;
            }

            tickAnimPlayback();
            stripGizmoSpaceButton();
            tickScaleGizmoAndHandPose();
            tickVertexHoverAndDragSafety();
            syncEdgeLineHighlight();
            syncMeshHandleOverlay();

            WorkbenchSession ws = workbench.session();
            // 界面已经不是当前屏幕时不再驱动旧弹窗状态
            if (mui != null && !(mc.screen instanceof ModularUIContainerScreen cs && cs.getMenu().getModularUI() == mui)) {
                if (active == this) {
                    active = null;
                }
                return;
            }
            // 关闭挑战绝不能代替玩家请求组装。
            if (ws.phase() == WorkbenchSession.Phase.EDITING && activeGame == GameKind.MAZE) {
                closeModal();
                setStatus("迷宫挑战已结束，已返回编辑模式", false);
            }
            tickMazeHeldMovement();
            if (ws.revision() != lastSeenRevision) {
                lastSeenRevision = ws.revision();
                refreshAll(ws, true);
            }
            // 初始打开时部件同步晚于 build() 到达、或选中部件被删除后，回退选中首个部件
            if (!ws.parts().isEmpty() && (selectedId == null || ws.part(selectedId) == null)) {
                selectPart(ws.parts().get(0).partId(), -1);
            }
        }

        private float initialRootWidth() {
            if (root.getSizeWidth() > 10f) {
                return root.getSizeWidth();
            }
            Minecraft mc = Minecraft.getInstance();
            int sw = mc.screen != null ? mc.screen.width : mc.getWindow().getGuiScaledWidth();
            return WorkbenchUI.fitSize(sw, WorkbenchUI.MAX_WIDTH);
        }

        private float initialRootHeight() {
            if (root.getSizeHeight() > 10f) {
                return root.getSizeHeight();
            }
            Minecraft mc = Minecraft.getInstance();
            int sh = mc.screen != null ? mc.screen.height : mc.getWindow().getGuiScaledHeight();
            return WorkbenchUI.fitSize(sh, WorkbenchUI.MAX_HEIGHT);
        }

        /** 按当前根窗口宽高自适应左右栏宽度、标签页宽度与顶栏换行，避免高 GUI 缩放下内容被挤出屏幕。 */
        private void applyResponsiveLayout(float w, float h) {
            lastLayoutW = w;
            lastLayoutH = h;
            float innerW = Math.max(60f, w - 12f); // root paddingAll(6)

            float leftW = clamp(Math.round(w * 0.20f), 92f, 170f);
            float rightW = clamp(Math.round(w * 0.34f), 148f, 272f);
            // 极窄屏幕下优先保住中间 3D 视口至少 56px
            float centerW = innerW - leftW - rightW - 6f;
            if (centerW < 56f) {
                float deficit = 56f - centerW;
                float cutRight = Math.min(deficit, Math.max(0f, rightW - 124f));
                rightW -= cutRight;
                deficit -= cutRight;
                if (deficit > 0f) {
                    leftW = Math.max(68f, leftW - deficit);
                }
            }
            if (leftPanel != null) {
                final float lw = leftW;
                leftPanel.layout(l -> l.width(lw));
            }
            if (rightPanel != null) {
                final float rw = rightW;
                rightPanel.layout(l -> l.width(rw));
            }

            int tabCount = stationMode == 0 ? 4 : 2;
            float tabW = clamp((rightW - 16f) / tabCount, 24f, 64f);
            for (Tab t : editorTabButtons) {
                t.layout(l -> l.width(tabW));
            }

            if (topBar != null && !refineMode) {
                // 武器名称已移到左栏，顶栏按操作按钮总宽度决定单行 / 两行
                float reserve = stationMode == 0 ? 430f : 330f;
                if (innerW >= reserve + 30f) {
                    topBar.layout(l -> {
                        l.height(22f);
                        l.flexWrap(FlexWrap.NO_WRAP);
                    });
                } else if (innerW >= 180f) {
                    topBar.layout(l -> {
                        l.height(42f);
                        l.flexWrap(FlexWrap.WRAP);
                    });
                } else {
                    topBar.layout(l -> {
                        l.height(60f);
                        l.flexWrap(FlexWrap.WRAP);
                    });
                }
            }
        }

        private static float clamp(float v, float min, float max) {
            return Math.max(min, Math.min(max, v));
        }

        private void refreshAll(WorkbenchSession ws, boolean meshMaybeChanged) {
            ensurePreview(ws.parts());
            if (meshMaybeChanged) {
                currentMeshes.clear();
            }
            // 1. 同步场景对象
            Set<String> alive = new HashSet<>();
            for (PartState p : ws.parts()) {
                alive.add(p.partId());
            }
            List<String> toRemove = new ArrayList<>();
            for (Map.Entry<String, PartSceneObject> e : objects.entrySet()) {
                if (!alive.contains(e.getKey())) {
                    toRemove.add(e.getKey());
                }
            }
            for (String id : toRemove) {
                PartSceneObject obj = objects.remove(id);
                editor.removeSceneObject(obj);
            }

            boolean gizmoDragging = editor.getTransformGizmo().isDragging();
            if (stowedPreviewActive()) {
                updateStowedPreviewMatrix(ws);
            } else {
                stowedPreviewMatrix = null;
            }
            Blueprint bpForDiag = ws.blueprint().orElse(null);
            try {
                lastProblems = PartProblemAnalyzer.analyze(ws.parts(), bpForDiag,
                        GloryConfig.ASSEMBLY_OVERLAP_THRESHOLD.get(),
                        GloryConfig.FORM_FLOATING_TOLERANCE.get());
            } catch (Throwable ex) {
                try {
                    lastProblems = PartProblemAnalyzer.analyze(ws.parts(), bpForDiag, 0.15d, 0.05d);
                } catch (Throwable ignored) {
                    lastProblems = Map.of();
                }
            }
            for (PartState part : ws.parts()) {
                PartMeshData baseMesh = resolveMesh(ws, part.partId());
                PartMeshData mesh = uvCanvas != null ? uvCanvas.effectiveMesh(part.partId(), baseMesh) : baseMesh;
                PartSceneObject obj = objects.get(part.partId());
                TransformData modeTf = transformForCurrentMode(ws, part);
                if (obj == null) {
                    obj = new PartSceneObject(part, mesh);
                    applyTransform(obj, modeTf);
                    obj.setPickListener(this::onPartPicked);
                    obj.setMeshHandleListener(meshHandleListener);
                    editor.addSceneObject(obj);
                    objects.put(part.partId(), obj);
                } else {
                    if (!(gizmoDragging && part.partId().equals(selectedId))) {
                        applyTransform(obj, modeTf);
                    }
                    obj.refresh(part, mesh);
                    obj.setMeshHandleListener(meshHandleListener);
                }
                List<String> probs = displayProblemCodes(lastProblems.get(part.partId()));
                obj.setErrorHighlight(PartProblemAnalyzer.hasRedIssue(probs));
                obj.setWarningHighlight(PartProblemAnalyzer.hasYellowIssue(probs));
                obj.setSelected(part.partId().equals(selectedId));
                if (part.partId().equals(selectedId)) {
                    obj.setSelectedFace(selectedFace);
                }
                if (stationMode == 0 || stationMode == 1) {
                    int pc = part.config() != null ? part.config().previewColorArgb() : 0;
                    if (pc == 0) pc = BlueprintEdits.defaultPaletteColor(partsIndex(ws, part.partId()));
                    boolean solid = stationMode == 0 || part.fills().isEmpty();
                    obj.setSolidPreview(solid, pc);
                } else {
                    obj.setSolidPreview(false, 0);
                }
            }

            // 选中校验与新建后自动选中（顺带同步手柄高亮状态）
            syncEdgeLineHighlight();
            syncMeshHandleOverlay();
            if (selectPartAfterServer != null) {
                if (ws.part(selectPartAfterServer) != null) {
                    selectedId = selectPartAfterServer;
                    selectedFace = -1;
                    selectPartAfterServer = null;
                }
            }
            if (selectedId != null && ws.part(selectedId) == null) {
                selectedId = null;
                selectedFace = -1;
            }
            if (selectedId != null && selectedFace >= 0) {
                PartMeshData m = currentMesh(selectedId);
                if (m == null || selectedFace >= m.faces().size()) {
                    selectedFace = -1;
                }
            }

            // 2. 手持手臂对象
            ensureHandArm(ws);
            syncHandArmVisibility();

            // 3. Gizmo 目标（动画编辑模式允许对选中部件拖动改当前帧；手部姿态模式瞄准手部握点；普通形态预览禁用）
            updateGizmoTarget();

            // 4. 顶栏与树
            Blueprint bp = ws.blueprint().orElse(null);
            bpTitleLabel.setText(Component.literal(bp != null ? bp.manifest().name()
                    : (ws.blueprintId().map(ResourceLocation::getPath).orElse("未命名蓝图"))));
            if (bpBaseLabel != null) {
                var selBase = selectedBase(ws);
                if (selBase != null) {
                    double eff = com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(selBase);
                    bpBaseLabel.setText(Component.literal("剑胚 " + selBase.displayName()
                            + " · 工艺 +" + Math.round((eff - 1.0) * 100) + "%"));
                    bpBaseLabel.setDisplay(true);
                } else {
                    bpBaseLabel.setDisplay(false);
                }
            }
            syncingWeaponSelector = true;
            if (weaponTypeBar != null) {
                weaponTypeBar.setCandidates(sortedWeaponTypes());
                weaponTypeBar.setValue(ws.weaponType(), false);
            }
            syncingWeaponSelector = false;

            rebuildTree(ws);
            refreshAssemblyFlow(ws);
            updateDiagnosticsSummary(ws);

            // 5. 右栏字段
            refreshInspector(ws, bp);
        }

        /** 刷新左栏底部「装配顺序」：按 SlotRoles.assemblyOrder 的连接 BFS 顺序展示步骤（只读展示）。 */
        private void refreshAssemblyFlow(WorkbenchSession ws) {
            if (assemblyFlowLabel == null) {
                return;
            }
            List<PartState> parts = ws == null ? null : ws.parts();
            if (parts == null || parts.isEmpty()) {
                assemblyFlowLabel.setText(Component.literal("装配顺序  -"));
                return;
            }
            java.util.Set<String> coreSlots = new java.util.LinkedHashSet<>(coreSlotListForCurrent());
            List<String> order = com.morrow.glorymod.material.SlotRoles.assemblyOrder(parts, coreSlots);
            StringBuilder sb = new StringBuilder("装配顺序  ");
            int step = 1;
            for (String pid : order) {
                PartState pp = null;
                for (PartState x : parts) {
                    if (x.partId().equals(pid)) {
                        pp = x;
                        break;
                    }
                }
                if (pp == null) {
                    continue;
                }
                if (step > 1) {
                    sb.append(" → ");
                }
                sb.append(step++).append(' ').append(slotLabel(pp.slot()));
            }
            assemblyFlowLabel.setText(Component.literal(sb.toString()));
        }

        private void rebuildTree(WorkbenchSession ws) {
            treeScroller.clearAllScrollViewChildren();
            Blueprint bp = ws.blueprint().orElse(null);
            List<BlueprintPart> ordered = new ArrayList<>();
            if (bp != null) {
                Set<String> ids = bp.partIds();
                Map<String, List<BlueprintPart>> childrenOf = new LinkedHashMap<>();
                List<BlueprintPart> roots = new ArrayList<>();
                for (var e : bp.parts()) {
                    BlueprintPart p = e.part();
                    String parent = p.parent().orElse("");
                    if (!parent.isEmpty() && ids.contains(parent) && !parent.equals(p.id())) {
                        childrenOf.computeIfAbsent(parent, k -> new ArrayList<>()).add(p);
                    } else {
                        roots.add(p);
                    }
                }
                Set<String> visited = new HashSet<>();
                appendTreeNodes(roots, childrenOf, visited, 0, ordered);
                for (var e : bp.parts()) {
                    if (!visited.contains(e.part().id())) {
                        ordered.add(e.part());
                    }
                }
            }

            if (bp == null) {
                for (PartState ps : ws.parts()) {
                    Button b = makeTreeButton(ps.partId(), 0, ps.slot(), ps, ws.handAnchorPartId());
                    treeScroller.addScrollViewChild(b);
                }
                return;
            }
            for (BlueprintPart p : ordered) {
                PartState ps = ws.part(p.id());
                Button b = makeTreeButton(p.id(), indentDepth(bp, p.id()), p.slot(), ps, ws.handAnchorPartId());
                treeScroller.addScrollViewChild(b);
            }
        }

        private void appendTreeNodes(List<BlueprintPart> nodes, Map<String, List<BlueprintPart>> childrenOf,
                                     Set<String> visited, int depth, List<BlueprintPart> out) {
            if (depth > 12) {
                return;
            }
            for (BlueprintPart p : nodes) {
                if (!visited.add(p.id())) {
                    continue;
                }
                out.add(p);
                appendTreeNodes(childrenOf.getOrDefault(p.id(), List.of()), childrenOf, visited, depth + 1, out);
            }
        }

        private int indentDepth(Blueprint bp, String partId) {
            int d = 0;
            String cur = partId;
            Set<String> seen = new HashSet<>();
            while (d < 12 && seen.add(cur)) {
                Optional<BlueprintPart> p = bp.partById(cur);
                if (p.isEmpty() || p.get().parent().isEmpty()) {
                    break;
                }
                cur = p.get().parent().get();
                d++;
            }
            return d;
        }

        private Button makeTreeButton(String partId, int depth, String slot, PartState ps, String handAnchor) {
            StringBuilder sb = new StringBuilder();
            if (depth > 0) {
                sb.append("  ".repeat(depth));
            }
            sb.append(partId).append("  [").append(slotLabel(slot)).append("]");
            Button b = new Button();
            styleContainedButton(b, 8.5f);
            b.setText(Component.literal(sb.toString()));
            b.text.layout(l -> l.flexGrow(1f).flexShrink(1f).minWidth(0f).marginHorizontal(4f));
            b.layout(l -> {
                l.widthPercent(100);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            boolean selected = partId.equals(selectedId);
            // 核心/必需槽位部件名字标红，其它部件暖白；当前选中项用深铜金底 + 亮金边框框住
            List<String> coreSlots = coreSlotListForCurrent();
            boolean isCore = slot != null && coreSlots.contains(slot);
            int color = selected ? (isCore ? 0xFFFFC1B5 : 0xFFFFF4DE) : (isCore ? COL_DANGER : COL_TEXT);
            b.textStyle(t -> t.textColor(color));
            if (selected) {
                b.style(s -> s
                        .background(rect(COL_SELECTED_BG))
                        .overlay(new ColorBorderTexture(2, 0xFFFFC978)));
                applyButtonTheme(b, COL_SELECTED_HOVER, COL_SELECTED_LIT, COL_SELECTED_PRESSED);
            }
            b.setOnClick(e -> selectPart(partId, -1));
            return b;
        }

        private int partsIndex(WorkbenchSession ws, String pid) {
            for (int i = 0; i < ws.parts().size(); i++) {
                if (ws.parts().get(i).partId().equals(pid)) return i;
            }
            return 0;
        }

        private List<String> coreSlotListForCurrent() {
            WorkbenchSession ws = workbench.session();
            java.util.Set<String> set = new java.util.LinkedHashSet<>(ws.requiredSlots());
            com.morrow.glorymod.config.data.WeaponTypeDef wt = com.morrow.glorymod.config.data.GloryData.weaponType(ws.weaponType());
            if (wt != null) {
                set.addAll(wt.effectiveCoreSlots());
            }
            return List.copyOf(set);
        }

        private static String slotLabel(String slot) {
            if (slot == null) return "";
            String fallback = switch (slot) {
                case "blade" -> "剑刃";
                case "guard" -> "护手";
                case "grip" -> "握柄";
                case "pommel" -> "剑首";
                case "axe_head" -> "斧头";
                case "handle" -> "长柄";
                case "pickaxe_head" -> "镐头";
                case "shovel_head" -> "锹头";
                case "hoe_head" -> "锄头";
                case "mace_head" -> "锤头";
                case "trident_head" -> "戟头";
                case "shear_blade" -> "剪刃";
                case "bow_limb" -> "弓臂";
                case "crossbow_body" -> "弩身";
                case "sheath" -> "刀鞘";
                case "core" -> "核心";
                default -> slot;
            };
            return Component.translatableWithFallback("slot.glory_forge." + slot, fallback).getString();
        }

        /** 武器锻造台：打开本地蓝图库选择窗口（列出 blueprints/*.json），点选加载预览，或逐个删除蓝图文件。 */
        private void openBlueprintLibraryDialog() {
            FittedDialog d = baseDialog("选择蓝图", 420f);
            File dir = new File(Minecraft.getInstance().gameDirectory, "blueprints");
            File[] files = dir.isDirectory() ? dir.listFiles((dir1, name) -> name.endsWith(".json")) : null;
            UIElement box = column(3f);
            box.layout(l -> l.flexShrink(0f));
            int count = 0;
            if (files != null) {
                java.util.Arrays.sort(files, java.util.Comparator.comparing(File::getName));
                for (File f : files) {
                    try {
                        String json = java.nio.file.Files.readString(f.toPath(), java.nio.charset.StandardCharsets.UTF_8);
                        String label = f.getName().replace(".json", "");
                        String wtLabel = "";
                        String summary = "";
                        try {
                            com.google.gson.JsonObject jo = JsonParser.parseString(json).getAsJsonObject();
                            com.google.gson.JsonObject man = jo.getAsJsonObject("manifest");
                            String author = "";
                            int formsN = 0, partsN = 0;
                            if (man != null) {
                                if (man.get("name") != null) label = man.get("name").getAsString();
                                if (man.get("primaryWeaponType") != null) {
                                    ResourceLocation r = ResourceLocation.tryParse(man.get("primaryWeaponType").getAsString());
                                    if (r != null) wtLabel = weaponTypeLabel(r);
                                }
                                if (man.get("author") != null && man.get("author").isJsonPrimitive()) {
                                    author = man.get("author").getAsString().trim();
                                }
                                if (man.get("forms") != null && man.get("forms").isJsonArray()) {
                                    formsN = man.get("forms").getAsJsonArray().size();
                                }
                            }
                            if (jo.get("parts") != null && jo.get("parts").isJsonArray()) {
                                partsN = jo.get("parts").getAsJsonArray().size();
                            }
                            // 摘要：作者 · 形态数/部件数 · 校验结果（错误数 > 0 拒绝导出/组装，旧蓝图仅提示）
                            String check = "无法读取";
                            Blueprint pb = BlueprintIO.fromJsonString(json).orElse(null);
                            if (pb != null) {
                                BlueprintValidator.Result vr = BlueprintValidator.validate(pb);
                                long errs = vr.issues().stream().filter(i -> i.severity() == BlueprintValidator.Severity.ERROR).count();
                                long warns = vr.issues().size() - errs;
                                check = errs > 0 ? ("错" + errs + (warns > 0 ? "/警" + warns : ""))
                                        : (warns > 0 ? ("警" + warns) : "通过");
                            }
                            summary = "  ·  " + (author.isEmpty() || "player".equalsIgnoreCase(author) ? "佚名" : author)
                                    + "  ·  " + Math.max(1, formsN) + "形/" + partsN + "件  ·  " + check;
                        } catch (Throwable ignored) { }
                        final String jsonCopy = json;
                        final String displayLabel = label;
                        UIElement fileRow = row(22f, 3f);
                        fileRow.layout(l -> {
                            l.widthPercent(100f);
                            l.height(22f);
                            l.minWidth(0f);
                            l.flexShrink(0f);
                        });
                        Button fb = new Button();
                        styleContainedButton(fb, 8.5f);
                        fb.setText(Component.literal(label + (wtLabel.isEmpty() ? "" : "  ·  " + wtLabel) + summary));
                        fb.layout(l -> {
                            l.flexGrow(1f);
                            l.flexShrink(1f);
                            l.height(22f);
                            l.minWidth(0f);
                        });
                        fb.setOnClick(e -> {
                            sendOp("load_library_blueprint", obj("json", jsonCopy), true);
                            d.close();
                        });
                        Button del = new Button();
                        styleDangerButton(del, 8f);
                        del.setText(Component.literal("删"));
                        del.layout(l -> {
                            l.width(26f);
                            l.height(22f);
                            l.minWidth(0f);
                            l.flexShrink(0f);
                        });
                        del.setOnClick(e -> confirmDeleteBlueprintFile(d, f, displayLabel));
                        fileRow.addChildren(fb, del);
                        box.addChild(fileRow);
                        count++;
                    } catch (Throwable ignored) { }
                }
            }
            if (count == 0) {
                box.addChild(fixedLabel("暂无蓝图", 15f, COL_DIM));
            }
            d.addContent(box);
            d.setBodyHeight(10f + Math.max(1, count) * 25f);
            Button openFolder = new Button();
            styleContainedButton(openFolder, 9f);
            openFolder.setText(Component.literal("打开蓝图文件夹"));
            openFolder.layout(l -> {
                l.width(112f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            openFolder.setOnClick(e -> openBlueprintFolder());
            d.addButton(openFolder);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        /** 删除本地蓝图文件（带确认弹窗）；删除后刷新“选择蓝图”列表。 */
        private void confirmDeleteBlueprintFile(FittedDialog listDialog, File file, String displayLabel) {
            FittedDialog cd = baseDialog("删除蓝图", 240f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(wrapLabel("确定删除蓝图文件「" + displayLabel + "」？", COL_WARN));
            box.addChild(fixedLabel(file.getName(), 13f, COL_DIM));
            cd.addContent(box);
            cd.setBodyHeight(38f);
            Button del = new Button();
            styleDangerButton(del, 9f);
            del.setText(Component.literal("删除"));
            del.layout(l -> {
                l.width(88f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            del.setOnClick(e -> {
                boolean ok;
                try {
                    ok = java.nio.file.Files.deleteIfExists(file.toPath());
                } catch (Throwable t) {
                    ok = false;
                }
                cd.close();
                if (ok) {
                    listDialog.close();
                    openBlueprintLibraryDialog();
                    setStatus("+ 已删除蓝图文件：" + displayLabel, false);
                } else {
                    setStatus("! 删除蓝图文件失败", true);
                }
            });
            Button cancel = new Button();
            styleContainedButton(cancel, 9f);
            cancel.setText(Component.literal("取消"));
            cancel.layout(l -> {
                l.width(80f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            cancel.setOnClick(e -> cd.close());
            cd.addButton(del);
            cd.addButton(cancel);
            cd.show(root);
        }

        private void refreshInspector(WorkbenchSession ws, Blueprint bp) {
            PartState part = selectedPart();
            selectedTitle.setText(Component.literal(part != null ? "选中  " + part.partId() : "未选择部件"));
            PartMeshData m = part != null ? currentMesh(part.partId()) : null;
            String faceTxt = selectedFace >= 0 ? ("#" + selectedFace) : "-";
            String matLook = m != null && selectedFace >= 0 && selectedFace < m.faces().size()
                    ? m.faces().get(selectedFace).group() : "-";
            selectedSubTitle.setText(Component.literal(part != null
                    ? String.format(Locale.ROOT, "槽位 %s  ·  面 %s  ·  组 %s", part.slot(), faceTxt, matLook)
                    : "未选择部件"));

            // 属性页
            refreshTemplateSection(part);
            if (part != null) {
                if (budgetInfoLabel != null && activeVertexDragPart.isEmpty()) {
                    budgetInfoLabel.setText("体积预算  " + part.budgetMb() + " mb");
                }
                if (!slotField.isFocused()) {
                    slotField.setText(part.slot(), false);
                }
                syncingToggles = true;
                allowFloatingChecked = part.allowFloating();
                updateCheckButton(allowFloatingCheck, "魔法部件", allowFloatingChecked);
                String curSlot = slotField.getText().trim();
                boolean req = partSlotRequired(ws, part, curSlot);
                requiredSlotChecked = req;
                updateCheckButton(requiredSlotCheck, "必需槽位", req);
                syncingToggles = false;

                // parent candidates
                List<String> parents = new ArrayList<>();
                parents.add("");
                for (PartState ps : ws.parts()) {
                    if (!ps.partId().equals(part.partId())) {
                        parents.add(ps.partId());
                    }
                }
                syncingParentDropdown = true;
                parentDropdown.setCandidates(parents);
                String curParent = "";
                if (bp != null) {
                    Optional<BlueprintPart> bpp = bp.partById(part.partId());
                    if (bpp.isPresent()) {
                        curParent = bpp.get().parent().orElse("");
                    }
                }
                parentDropdown.setValue(curParent, false);
                syncingParentDropdown = false;

                if (stationMode == 0) {
                    updateBlueprintExtras(part);
                } else if (stationMode == 1) {
                    syncPartMaterialButton(part);
                }

                // 端口与连接
                List<String> portIds = portsOf(bp, part);
                portsLabel.setText(Component.literal("端口：" + (portIds.isEmpty() ? "-" : joinLimit(portIds, 6))));
                String linksKey = part.partId() + "|" + ws.revision() + "|" + part.links().hashCode();
                if (!linksKey.equals(linksListKey)) {
                    linksListKey = linksKey;
                    clearChildrenOf(linksContainer);
                    List<PartLinkView> links = new ArrayList<>();
                    if (bp != null) {
                        Optional<BlueprintPart> bpp = bp.partById(part.partId());
                        if (bpp.isPresent()) {
                            for (BlueprintLink l : bpp.get().links()) {
                                links.add(new PartLinkView(l.port(), l.to(), l.toPort()));
                            }
                        }
                    } else {
                        for (var pl : part.links()) {
                            links.add(new PartLinkView(pl.port(), pl.toPart(), pl.toPort()));
                        }
                    }
                    if (links.isEmpty()) {
                        linksContainer.addChild(fixedLabel("暂无连接", 12f, COL_DIM));
                    }
                    for (PartLinkView l : links) {
                        linksContainer.addChild(fixedLabel(l.port() + " → " + l.to() + ":" + l.toPort(), 12f, COL_ACCENT));
                    }
                }
            } else {
                if (budgetInfoLabel != null) {
                    budgetInfoLabel.setText("体积预算  - mb");
                }
                if (stationMode == 1) {
                    syncPartMaterialButton(null);
                }
                if (stationMode == 0) {
                    refreshQuickSlotsPage(ws);
                }
            }
            if (stationMode == 0) {
                refreshQuickSlotsPage(ws);
                refreshBlueprintIcon(bp);
                refreshPreviewSection(ws);
            } else if (stationMode == 1) {
                updateAssemblyRangePreview(ws);
            }

            if (costPreviewLabel != null) {
                updateCostPreview(ws);
            }

            // 多面体页
            if (m != null) {
                String key = part.partId() + ":" + m.vertices().size() + ":" + m.faces().size() + ":" + ws.revision();
                meshInfoLabel.setText(Component.literal("顶点 " + m.vertices().size() + "  ·  面 " + m.faces().size()
                        + "  ·  分组 " + m.groups().size()));
                selFaceLabel.setText(Component.literal(selectedFace >= 0 && selectedFace < m.faces().size()
                        ? "选中面 #" + selectedFace + "  ·  组 " + m.faces().get(selectedFace).group()
                        : "未选中面"));
                if (pendingEdgeVertexIndex >= 0 && part != null && selectedId.equals(pendingEdgeVertexPart)
                        && m.vertices().size() > pendingEdgeVertexIndex) {
                    int nv = pendingEdgeVertexIndex;
                    pendingEdgeVertexIndex = -1;
                    vertexIndexField.setText(String.valueOf(nv), false);
                    loadVertexFields();
                    edgeCursor = 0;
                    fillEdgeFromSelectedFace();
                    setStatus("+ 已添加顶点 #" + nv + "，可在上方 XYZ 继续自由移动", false);
                }
                String faceKey = (part != null ? part.partId() : "-") + ":" + selectedFace + ":"
                        + m.vertices().size() + ":" + edgeCursor;
                if (!faceKey.equals(edgeFaceKey)) {
                    edgeFaceKey = faceKey;
                    fillEdgeFromSelectedFace();
                }
                if (edgeInfoLabel != null) {
                    edgeInfoLabel.setText(Component.literal(selectedFace >= 0
                            ? "面 #" + selectedFace + "  ·  边 " + edgeCursor : "未选中面"));
                }
                if (selectedFace >= 0 && selectedFace < m.faces().size() && !meshGroupField.isFocused()) {
                    String fg = m.faces().get(selectedFace).group();
                    if (!meshInfoKey.equals(key + ":fg:" + fg)) {
                        meshGroupField.setText(fg, false);
                    }
                }
                meshInfoKey = key;
            } else {
                meshInfoLabel.setText(Component.literal("顶点 -  ·  面 -"));
                selFaceLabel.setText(Component.literal("未选中面"));
            }

            // UV 页
            if (m != null && part != null) {
                uvCanvas.setData(part.partId(), m, selectedFace, resolveUvAtlasTexture(part, m));
                PartMeshData.UvFace uv = selectedFace >= 0 && selectedFace < m.faces().size()
                        ? m.uvOf(m.faces().get(selectedFace)) : null;
                if (uv != null && !uvCanvas.isHoldingPreview(part.partId())) {
                    String key = part.partId() + ":" + selectedFace + ":" + ws.revision();
                    if (!key.equals(uvFieldKey)) {
                        uvFieldKey = key;
                        syncUvFieldsFromUv(uv, false);
                    }
                    updateUvInfoLabel(uv);
                } else if (uv == null) {
                    uvInfoLabel.setText(Component.literal("未选中面"));
                }
            } else {
                uvCanvas.clearPreview();
                uvCanvas.setData("", null, -1, null);
                uvInfoLabel.setText(Component.literal("未选中面"));
            }

            // 形态/手持页
            String anchorId = ws.handAnchorPartId();
            anchorLabel.setText(Component.literal("手持锚点：" + (anchorId.isEmpty() ? "未设置" : anchorId)));
            if (!isHandPoseDragging() && System.nanoTime() - lastHandPoseSentNanos > 400_000_000L) {
                localHandPose = ws.handPoseOffset();
                if (handArmObj != null) handArmObj.setPoseOffset(localHandPose);
            }
            if (!isHandPoseDragging() && System.nanoTime() - lastHandPoseSentNanos > 400_000_000L) {
                syncHandPoseFieldsFromOffset(ws.handPoseOffset());
            }
            if (bp != null) {
                syncStowedFieldsFromBlueprint(bp);
            }
            if (bp != null) {
                StringBuilder fk = new StringBuilder(ws.revision() + ":");
                for (BlueprintFormRef f : bp.manifest().forms()) {
                    fk.append(f.formId()).append(f.weaponType()).append(';');
                }
                String key = fk.toString() + animEditFormIndex + ":" + (bp.manifest().forms().isEmpty() ? "" : bp.animations().hashCode());
                if (!key.equals(formsListKey)) {
                    formsListKey = key;
                    rebuildFormsList(bp);
                }
            } else {
                if (!"none".equals(formsListKey)) {
                    formsListKey = "none";
                    clearChildrenOf(formsContainer);
                    formsContainer.addChild(fixedLabel("未加载蓝图", 12f, COL_DIM));
                }
            }
            refreshSlotBar(ws);
            updateBottomSummary(ws);
        }

        private static List<Map.Entry<ResourceLocation, MaterialDef>> sortedMaterials() {
            List<Map.Entry<ResourceLocation, MaterialDef>> mats = new ArrayList<>(GloryData.materials().entrySet());
            mats.sort(Comparator.comparing(e -> materialDisplayLabel(e.getValue(), e.getKey())));
            return mats;
        }

        private static ItemStack materialIconStack(ResourceLocation id, MaterialDef def) {
            if (def != null) {
                List<String> order = new ArrayList<>();
                order.add(MaterialForms.BLOCK);
                order.add(MaterialForms.INGOT);
                for (String form : order) {
                    ResourceLocation itemId = def.items().get(form);
                    if (itemId != null) {
                        var item = BuiltInRegistries.ITEM.get(itemId);
                        if (item != null && item != Items.AIR) {
                            return new ItemStack(item);
                        }
                    }
                }
                for (ResourceLocation itemId : def.items().values()) {
                    if (itemId != null) {
                        var item = BuiltInRegistries.ITEM.get(itemId);
                        if (item != null && item != Items.AIR) {
                            return new ItemStack(item);
                        }
                    }
                }
            }
            return new ItemStack(Items.BARRIER);
        }

        private List<Map.Entry<ResourceLocation, MaterialDef>> allowedMaterialsFor(PartState part, PartTemplateDef tpl) {
            List<Map.Entry<ResourceLocation, MaterialDef>> out = new ArrayList<>();
            for (Map.Entry<ResourceLocation, MaterialDef> e : sortedMaterials()) {
                if (part == null || com.morrow.glorymod.material.PartMaterialRules.allowsMaterial(part, tpl, e.getKey(), e.getValue())) {
                    out.add(e);
                }
            }
            return out;
        }

        /** 图标材料选择窗：类似创造栏背包的格子，列出当前部件允许的材料；点击后关闭窗口并回调选中项。 */
        private void openMaterialPicker(String title, PartState part, PartTemplateDef tpl,
                                        ResourceLocation selectedId, java.util.function.Consumer<ResourceLocation> onPick) {
            List<Map.Entry<ResourceLocation, MaterialDef>> allowed = allowedMaterialsFor(part, tpl);
            FittedDialog d = baseDialog(title, 236f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            String rule = part == null ? "全部材料"
                    : (com.morrow.glorymod.material.PartMaterialRules.isMagicPart(part) ? "魔法部件 · 仅魔法材料" : "默认部件 · 白名单材料");
            box.addChild(fixedLabel((part != null ? part.partId() : "-") + "  ·  " + rule
                    + "  ·  " + allowed.size() + " 种", 14f, COL_DIM));
            int cols = 5;
            int rows = Math.max(1, (allowed.size() + cols - 1) / cols);
            UIElement grid = column(3f);
            grid.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            if (allowed.isEmpty()) {
                grid.addChild(fixedLabel("当前部件没有可用材料", 15f, COL_DANGER));
            }
            for (int r = 0; r < rows && !allowed.isEmpty(); r++) {
                UIElement rowEl = row(32f, 3f);
                rowEl.layout(l -> {
                    l.widthPercent(100f);
                    l.height(32f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                    l.gapColumn(3f);
                    l.marginVertical(1f);
                });
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    if (idx >= allowed.size()) {
                        break;
                    }
                    Map.Entry<ResourceLocation, MaterialDef> e = allowed.get(idx);
                    ResourceLocation mid = e.getKey();
                    MaterialDef def = e.getValue();
                    String name = materialDisplayLabel(def, mid);
                    boolean selected = mid.equals(selectedId);
                    UIElement cell = new UIElement();
                    cell.layout(l -> {
                        l.width(38f);
                        l.height(32f);
                        l.flexDirection(FlexDirection.COLUMN);
                        l.alignItems(AlignItems.CENTER);
                        l.gapRow(1f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    Button iconBtn = new Button();
                    iconBtn.noText();
                    ItemStack stack = materialIconStack(mid, def);
                    ItemStackTexture base = new ItemStackTexture(stack);
                    ItemStackTexture hover = new ItemStackTexture(stack);
                    hover.setColor(0xFFFFF2D8);
                    ItemStackTexture pressed = new ItemStackTexture(stack);
                    pressed.setColor(0xFFD9B170);
                    iconBtn.buttonStyle(st -> st.baseTexture(base).hoverTexture(hover).pressedTexture(pressed));
                    iconBtn.style(st -> st
                            .overlay(new ColorBorderTexture(selected ? 2 : 1, selected ? COL_ACCENT : COL_LINE))
                            .tooltips(Component.literal(name+" · 按住 Shift 查看详情")));
                    iconBtn.addEventListener(UIEvents.TICK,ev->iconBtn.style(st->st.tooltips(net.minecraft.client.gui.screens.Screen.hasShiftDown()?com.morrow.glorymod.craft.Care.details(def).stream().map(Component::literal).toArray(Component[]::new):new Component[]{Component.literal(name+" · 按住 Shift 查看详情")})));
                    iconBtn.layout(l -> {
                        l.width(22f);
                        l.height(20f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    iconBtn.setOnClick(ev -> {
                        d.close();
                        onPick.accept(mid);
                    });
                    Label nameLabel = fixedLabel(name, 11f, selected ? COL_ACCENT : COL_TEXT);
                    nameLabel.textStyle(ts -> {
                        ts.fontSize(7.5f);
                        ts.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER);
                        ts.textColor(selected ? COL_ACCENT : COL_TEXT);
                    });
                    nameLabel.layout(l -> {
                        l.width(38f);
                        l.height(10f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    cell.addChildren(iconBtn, nameLabel);
                    rowEl.addChild(cell);
                }
                grid.addChild(rowEl);
            }
            box.addChild(grid);
            d.addContent(box);
            d.setBodyHeight(20f + rows * 34f + Math.max(0, rows - 1) * 3f + 4f);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        /**
         * 更换部件材料选择窗：与锻造台「选择制作材料」同一套图标格子风格，
         * 每个材料按当前预算显示生效形态与取整后的消耗数量；点击图标先打开消耗预览与确认，
         * 只有点击「确认更换」才提交换材并消耗材料（与组装一致：先预览、算消耗、确认后消耗）。
         */
        private void openReplacePicker(String partId) {
            if (partId == null || partId.isEmpty()) {
                return;
            }
            ItemStack stack = workStack();
            var progress = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            PartState part = progress == null ? null : progress.parts().stream()
                    .filter(p -> p.partId().equals(partId)).findFirst().orElse(null);
            if (part == null) {
                setStatus("! 请先选择要更换材料的部件", true);
                return;
            }
            PartTemplateDef tpl = part.templateId() != null ? GloryData.partTemplate(part.templateId()) : null;
            record Candidate(ResourceLocation id, MaterialDef def, com.morrow.glorymod.material.MaterialCostRules.CostQuote quote,
                             String name, String itemName, boolean matchesCurrent) {
            }
            List<Candidate> candidates = new ArrayList<>();
            for (Map.Entry<ResourceLocation, MaterialDef> e : allowedMaterialsFor(part, tpl)) {
                MaterialDef def = e.getValue();
                String preferredForm = null;
                if (part.fills().size() == 1 && e.getKey().equals(part.fills().get(0).materialId())) {
                    preferredForm = part.fills().get(0).form();
                }
                // 每种材料只展示按标签规则（金属阈值/木材/魔法/其他）当前生效的一种形态与向上取整数量
                var quote = com.morrow.glorymod.material.MaterialCostRules.quoteForVolume(def, preferredForm, part.budgetMb()).orElse(null);
                if (quote == null) {
                    continue;
                }
                boolean same = false;
                if (part.fills().size() == 1) {
                    var only = part.fills().get(0);
                    same = only.materialId().equals(e.getKey()) && quote.form().equals(only.form()) && only.volumeMb() == quote.volumeMb();
                }
                net.minecraft.world.item.Item qItem = BuiltInRegistries.ITEM.get(quote.itemId());
                String itemName = qItem != null && qItem != Items.AIR
                        ? qItem.getDefaultInstance().getHoverName().getString() : quote.itemId().getPath();
                candidates.add(new Candidate(e.getKey(), def, quote, materialDisplayLabel(def, e.getKey()), itemName, same));
            }
            FittedDialog d = baseDialog("更换部件材料 · " + part.partId(), 256f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(fixedLabel("预算 " + part.budgetMb() + " mb · 更换后恢复完整度，并清除打磨、宝石与铭文", 14f, COL_DIM));
            box.addChild(fixedLabel("点击材料查看消耗，确认后更换", 14f, COL_DIM));
            int cols = 5;
            List<Candidate> visible = candidates.stream().filter(c -> !c.matchesCurrent()).toList();
            int rows = Math.max(1, (visible.size() + cols - 1) / cols);
            UIElement grid = column(3f);
            grid.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            if (visible.isEmpty()) {
                grid.addChild(fixedLabel("当前预算下没有其它可用材料", 15f, COL_DANGER));
            }
            for (int r = 0; r < rows && !visible.isEmpty(); r++) {
                UIElement rowEl = row(46f, 3f);
                rowEl.layout(l -> {
                    l.widthPercent(100f);
                    l.height(46f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                    l.gapColumn(3f);
                    l.marginVertical(1f);
                });
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    if (idx >= visible.size()) {
                        break;
                    }
                    Candidate cand = visible.get(idx);
                    String attrLine = formatAttrMap(cand.def().attributes());
                    String tooltip = cand.name() + " · " + cand.itemName() + " ×" + cand.quote().units()
                            + "（" + cand.quote().volumeMb() + "mb）"
                            + (attrLine.isEmpty() ? "" : "\n" + attrLine) + "\n按住 Shift 查看详情";
                    UIElement cell = new UIElement();
                    cell.layout(l -> {
                        l.width(44f);
                        l.height(46f);
                        l.flexDirection(FlexDirection.COLUMN);
                        l.alignItems(AlignItems.CENTER);
                        l.gapRow(1f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    Button iconBtn = new Button();
                    iconBtn.noText();
                    net.minecraft.world.item.Item priceItem = BuiltInRegistries.ITEM.get(cand.quote().itemId());
                    ItemStack iconStack = priceItem != null && priceItem != Items.AIR
                            ? new ItemStack(priceItem) : materialIconStack(cand.id(), cand.def());
                    ItemStackTexture base = new ItemStackTexture(iconStack);
                    ItemStackTexture hover = new ItemStackTexture(iconStack);
                    hover.setColor(0xFFFFF2D8);
                    ItemStackTexture pressed = new ItemStackTexture(iconStack);
                    pressed.setColor(0xFFD9B170);
                    iconBtn.buttonStyle(st -> st.baseTexture(base).hoverTexture(hover).pressedTexture(pressed));
                    iconBtn.style(st -> st
                            .overlay(new ColorBorderTexture(1, COL_LINE))
                            .tooltips(Component.literal(tooltip)));
                    iconBtn.addEventListener(UIEvents.TICK, ev -> iconBtn.style(st -> st.tooltips(
                            net.minecraft.client.gui.screens.Screen.hasShiftDown()
                                    ? com.morrow.glorymod.craft.Care.details(cand.def()).stream().map(Component::literal).toArray(Component[]::new)
                                    : new Component[]{Component.literal(tooltip)})));
                    iconBtn.layout(l -> {
                        l.width(24f);
                        l.height(22f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    iconBtn.setOnClick(ev -> {
                        d.close();
                        openReplaceConfirm(part.partId(), cand.id(), cand.name(), cand.def(), cand.quote());
                    });
                    Label nameLabel = fixedLabel(cand.name(), 10f, COL_TEXT);
                    nameLabel.textStyle(ts -> {
                        ts.fontSize(7.5f);
                        ts.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER);
                        ts.textColor(COL_TEXT);
                    });
                    nameLabel.layout(l -> {
                        l.width(44f);
                        l.height(10f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    Label costLabel = fixedLabel("×" + cand.quote().units(), 10f, COL_ACCENT);
                    costLabel.textStyle(ts -> {
                        ts.fontSize(7.5f);
                        ts.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER);
                        ts.textColor(COL_ACCENT);
                    });
                    costLabel.layout(l -> {
                        l.width(44f);
                        l.height(10f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    cell.addChildren(iconBtn, nameLabel, costLabel);
                    rowEl.addChild(cell);
                }
                grid.addChild(rowEl);
            }
            box.addChild(grid);
            d.addContent(box);
            float gridHeight = visible.isEmpty() ? 16f : rows * 48f + Math.max(0, rows - 1) * 3f + 4f;
            d.setBodyHeight(36f + gridHeight);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        /**
         * 更换部件材料确认窗：先预览目标材料与按预算算出的消耗清单（含持有数量/是否足够），
         * 仅点击「确认更换」才提交换材并在服务端结算时消耗材料；取消不消耗任何材料。
         */
        private void openReplaceConfirm(String partId, ResourceLocation materialId, String matName, MaterialDef def,
                                        com.morrow.glorymod.material.MaterialCostRules.CostQuote quote) {
            net.minecraft.world.item.Item priceItem = BuiltInRegistries.ITEM.get(quote.itemId());
            int owned = priceItem == null || priceItem == Items.AIR ? 0 : clientCountItem(priceItem);
            int need = quote.units();
            boolean enough = creativePlayer() || owned >= need;
            String itemName = priceItem != null && priceItem != Items.AIR
                    ? priceItem.getDefaultInstance().getHoverName().getString() : quote.itemId().getPath();
            // 效果变化（完成后）：与服务端 CraftServer.apply 的 replace 分支保持同一套结算：
            // 完整度回满，打磨记录/宝石镶嵌/铭文（含金部件双槽）全部清除且不继承
            List<AttrDiff> diffs = previewWeaponDiff(partId, p -> p
                    .withFills(List.of(new MaterialFill(materialId, quote.volumeMb(), null, quote.form())))
                    .withPolish(null).withGems(List.of()).withFinish(com.morrow.glorymod.part.Finish.NEW));

            FittedDialog pv = baseDialog("更换部件材料 · 预览", 284f);
            UIElement box = column(3f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(fixedLabel("部件 " + partId + " → " + matName, 14f, COL_GOLD));
            box.addChild(fixedLabel("生效形态 " + quote.form() + " · 体积 " + quote.volumeMb()
                    + "mb · 完整度回满", 13f, COL_DIM));
            box.addChild(fixedLabel("更换后：打磨、宝石与铭文将会清除，旧材料无法回收", 13f, COL_DANGER));
            box.addChild(fixedLabel("效果变化（完成后）", 13f, COL_ACCENT));
            if (diffs.isEmpty()) {
                box.addChild(fixedLabel("· 主要属性无变化", 13f, COL_DIM));
            } else {
                for (AttrDiff d : diffs) {
                    boolean speed = "attackSpeed".equals(d.attribute());
                    double bv = d.before(), av = d.after();
                    if (speed) {
                        var sp = com.morrow.glorymod.material.StatFormulas.params();
                        bv = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(bv, sp);
                        av = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(av, sp);
                    }
                    if ("reach".equals(d.attribute())) {
                        bv = com.morrow.glorymod.weapon.WeaponReach.effectiveReach(bv);
                        av = com.morrow.glorymod.weapon.WeaponReach.effectiveReach(av);
                    }
                    int dec = "durability".equals(d.attribute()) ? 0 : 2;
                    double delta = "reach".equals(d.attribute()) ? av - bv : d.delta();
                    String line = "· " + attrDisplayLabel(d.attribute()) + " " + fmtNum(bv, dec)
                            + " → " + fmtNum(av, dec) + "（" + fmtSigned(delta) + "）";
                    box.addChild(fixedLabel(line, 13f, (delta >= 0) == (d.delta() >= 0) && diffIsGood(d) ? COL_OK : COL_DANGER));
                }
            }
            box.addChild(fixedLabel("所需材料（确认后消耗，旧材料无法回收）", 13f, COL_ACCENT));
            UIElement costRow = row(22f, 4f);
            Label costLbl = fixedLabel("· " + itemName + "  ×" + need + "   持有 " + owned, 14f, enough ? COL_OK : COL_DANGER);
            costRow.addChild(costLbl);
            box.addChild(costRow);
            if (!enough) {
                box.addChild(fixedLabel("材料不足：还差 " + (need - owned) + " 个 " + itemName, 13f, COL_DANGER));
            }
            box.addChild(fixedLabel("取消不会消耗任何材料", 12f, COL_DIM));
            pv.addContent(box);
            int bodyH = 140 + 13 * Math.max(1, diffs.size()) + (enough ? 0 : 13);
            pv.setBodyHeight(bodyH);
            Button cancel = compactButton("取消", 108f, pv::close);
            Button confirm = compactButton(enough ? "确认更换" : "材料不足", 132f, enough, () -> {
                pv.close();
                if (!enough) {
                    setStatus("! 材料不足：" + itemName + " ×" + need + "（持有 " + owned + "）", true);
                    return;
                }
                com.morrow.glorymod.craft.CraftPacket.request(new com.morrow.glorymod.craft.CraftPacket.Request(
                        "start", "replace", partId, materialId + "|" + quote.form(),
                        0, 0, 0, 0, 0, 0, 0, "", -1, 0.5f, 0.5f, 1f));
            });
            pv.addButton(cancel);
            pv.addButton(confirm);
            pv.show(root);
        }

        /** 刷新属性页「物品图标」预览：显示当前蓝图的自定义 2D 图标（无/无效时显示占位）。 */
        private void refreshBlueprintIcon(Blueprint bp) {
            if (iconPreviewBox == null) return;
            String icon = bp != null && bp.manifest().iconPng() != null ? bp.manifest().iconPng() : "";
            if (icon.equals(iconPreviewKey)) return;
            iconPreviewKey = icon;
            clearChildrenOf(iconPreviewBox);
            if (icon.isEmpty()) {
                iconPreviewBox.style(st -> st.backgroundTexture(rect(COL_INPUT)).overlay(outline(COL_LINE)));
                Label none = fixedLabel("无", 14f, COL_DIM);
                none.textStyle(t -> {
                    t.fontSize(8f);
                    t.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER);
                    t.textColor(COL_DIM);
                });
                iconPreviewBox.addChild(none);
                return;
            }
            WeaponIconRenderer.IconTexture tex = WeaponIconRenderer.textureFor(icon);
            if (tex == null) {
                iconPreviewBox.style(st -> st.backgroundTexture(rect(COL_INPUT)).overlay(outline(COL_LINE)));
                Label bad = fixedLabel("无效", 14f, COL_DANGER);
                bad.textStyle(t -> {
                    t.fontSize(8f);
                    t.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.CENTER);
                    t.textColor(COL_DANGER);
                });
                iconPreviewBox.addChild(bad);
                return;
            }
            com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture sp =
                    com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture.of(tex.location())
                            .setSprite(0, 0, tex.width(), tex.height());
            iconPreviewBox.style(st -> st.backgroundTexture(sp).overlay(new ColorBorderTexture(1, COL_ACCENT)));
        }

        /** 选择本地 PNG 作为蓝图自定义 2D 物品图标（≤32KB、≤128×128），校验后以 Base64 发给服务端保存。 */
        private void openIconUploadDialog() {
            if (currentBlueprint() == null) {
                setStatus("! 请先新建或载入蓝图", true);
                return;
            }
            File startDir = new File(Minecraft.getInstance().gameDirectory, "blueprints");
            if (!startDir.isDirectory()) {
                startDir = Minecraft.getInstance().gameDirectory;
            }
            Dialog fd = Dialog.showFileDialog("选择物品图标（PNG）", startDir, true, null,
                    Dialog.suffixFilter(".png"), Dialog.FileFeature.NONE, file -> {
                        if (file == null || !file.isFile()) {
                            return;
                        }
                        try {
                            byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
                            if (bytes.length > WeaponIconData.MAX_BYTES) {
                                setStatus("! 图标文件过大（最大 32KB），当前 " + bytes.length + " 字节", true);
                                return;
                            }
                            String b64 = WeaponIconData.encodeValidated(bytes);
                            try (com.mojang.blaze3d.platform.NativeImage img =
                                         com.mojang.blaze3d.platform.NativeImage.read(bytes)) {
                                if (img.getWidth() <= 0 || img.getHeight() <= 0) {
                                    throw new IllegalArgumentException("不是有效的 PNG 图片");
                                }
                            } catch (IllegalArgumentException e) {
                                throw e;
                            } catch (Exception e) {
                                throw new IllegalArgumentException("无法解析 PNG 图片");
                            }
                            sendOp("set_icon", obj("icon", b64), true);
                            setStatus("+ 正在设置物品图标...", false);
                        } catch (Exception e) {
                            setStatus("! 图标无效：" + e.getMessage(), true);
                        }
                    });
            fitDialogToScreen(fd);
            fd.style(s -> s.zIndex(300));
            fd.show(root);
        }

        private void clearBlueprintIcon() {
            if (currentBlueprint() == null) {
                return;
            }
            sendOp("set_icon", obj("icon", ""), true);
            setStatus("+ 已清除物品图标", false);
        }

        private String previewMaterialName(ResourceLocation id) {
            MaterialDef def = id != null ? GloryData.material(id) : null;
            return def != null ? materialDisplayLabel(def, id) : (id != null ? id.getPath() : "未设定");
        }

        /** 校正每个部件的预览材料：未设定或不再被该部件允许时回退为铁（若允许）或该部件允许的首个材料。 */
        private void syncPreviewMaterials(WorkbenchSession ws) {
            if (ws == null) return;
            Set<String> alive = new HashSet<>();
            for (PartState p : ws.parts()) {
                alive.add(p.partId());
                PartTemplateDef tpl = GloryData.partTemplate(p.templateId());
                ResourceLocation cur = previewPartMaterials.get(p.partId());
                MaterialDef curDef = cur != null ? GloryData.material(cur) : null;
                if (curDef != null && com.morrow.glorymod.material.PartMaterialRules.allowsMaterial(p, tpl, cur, curDef)) {
                    continue;
                }
                List<Map.Entry<ResourceLocation, MaterialDef>> allowed = allowedMaterialsFor(p, tpl);
                if (allowed.isEmpty()) {
                    previewPartMaterials.remove(p.partId());
                    continue;
                }
                MaterialDef iron = GloryData.material(DEFAULT_PREVIEW_MATERIAL);
                if (iron != null && com.morrow.glorymod.material.PartMaterialRules.allowsMaterial(
                        p, tpl, DEFAULT_PREVIEW_MATERIAL, iron)) {
                    previewPartMaterials.put(p.partId(), DEFAULT_PREVIEW_MATERIAL);
                } else {
                    previewPartMaterials.put(p.partId(), allowed.get(0).getKey());
                }
            }
            previewPartMaterials.keySet().removeIf(id -> !alive.contains(id));
        }

        private void refreshPreviewSection(WorkbenchSession ws) {
            syncPreviewMaterials(ws);
            refreshPreviewPartRows(ws);
            updateAttributeRangePreview(ws);
        }

        /** 属性预览页逐部件列出预览材料按钮，每个部件可单独设定不同材料。 */
        private void refreshPreviewPartRows(WorkbenchSession ws) {
            if (previewPartsContainer == null) return;
            clearChildrenOf(previewPartsContainer);
            if (ws == null || ws.parts().isEmpty()) {
                previewPartsContainer.addChild(fixedLabel("暂无部件", 13f, COL_DIM));
                return;
            }
            for (PartState p : ws.parts()) {
                boolean sel = p.partId().equals(selectedId);
                UIElement r = row(22f, 4f);
                r.layout(l -> {
                    l.widthPercent(100f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                Label nameLbl = fixedLabel(p.partId(), 16f, sel ? COL_ACCENT : COL_TEXT);
                nameLbl.textStyle(t -> t.fontSize(8.5f).textColor(sel ? COL_ACCENT : COL_TEXT));
                nameLbl.layout(l -> {
                    l.flexGrow(1f);
                    l.flexShrink(1f);
                    l.widthAuto();
                    l.height(16f);
                    l.minWidth(0f);
                });
                ResourceLocation matId = previewPartMaterials.get(p.partId());
                Button matBtn = new Button();
                if (sel) {
                    stylePrimaryButton(matBtn, 8f);
                } else {
                    styleContainedButton(matBtn, 8f);
                }
                matBtn.setText(Component.literal(previewMaterialName(matId) + "  ▼"));
                matBtn.layout(l -> {
                    l.width(98f);
                    l.height(18f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                final String pid = p.partId();
                matBtn.setOnClick(e -> openPreviewMaterialPickerFor(pid));
                r.addChildren(nameLbl, matBtn);
                previewPartsContainer.addChild(r);
            }
        }

        private void openPreviewMaterialPickerFor(String pid) {
            if (workbench == null) return;
            PartState part = workbench.session().part(pid);
            if (part == null) {
                return;
            }
            PartTemplateDef tpl = GloryData.partTemplate(part.templateId());
            ResourceLocation cur = previewPartMaterials.get(pid);
            openMaterialPicker("选择预览材料", part, tpl, cur, id -> {
                previewPartMaterials.put(pid, id);
                refreshPreviewSection(workbench.session());
            });
        }

        private void openPartMaterialPicker() {
            PartState part = selectedPart();
            if (part == null) {
                setStatus("! 请先选择部件", true);
                return;
            }
            String pid = part.partId();
            PartTemplateDef tpl = GloryData.partTemplate(part.templateId());
            ResourceLocation cur = part.fills().isEmpty() ? null : part.fills().get(0).materialId();
            openMaterialPicker("选择制作材料", part, tpl, cur, id -> {
                PartState latest = workbench.session().part(pid);
                if (latest == null) {
                    return;
                }
                sendOp("set_part_material", obj("partId", pid, "materialId", id.toString(),
                        "volumeMb", latest.budgetMb()), true);
            });
        }

        private void syncPartMaterialButton(PartState part) {
            if (partMaterialButton == null || partMaterialInfoLabel == null) return;
            if (part == null || part.fills().isEmpty()) {
                partMaterialButton.setText(Component.literal("选择材料  ▼"));
                partMaterialInfoLabel.setText(Component.literal(part == null ? "当前材料  -" : "当前材料  未设定"));
                partMaterialInfoLabel.textStyle(t -> t.textColor(COL_DIM));
                return;
            }
            List<String> partsTxt = new ArrayList<>();
            for (MaterialFill fill : part.fills()) {
                MaterialDef def = GloryData.material(fill.materialId());
                String name = def != null ? materialDisplayLabel(def, fill.materialId()) : fill.materialId().getPath();
                partsTxt.add(name + " " + fill.volumeMb() + "mb");
            }
            partMaterialButton.setText(Component.literal("更换材料  ▼"));
            partMaterialInfoLabel.setText(Component.literal("当前材料  " + String.join("、", partsTxt)+" · 按住 Shift 查看详情"+materialDetails(part)));
            partMaterialInfoLabel.textStyle(t -> t.textColor(COL_OK));
        }

        // ---------------------------------------------------------------- 蓝图绘制台额外属性面板

        private void updateBlueprintExtras(PartState part) {
            if (part == null || part.config() == null) return;
            int pc = part.config().previewColorArgb();
            if (colorPreviewLabel != null) {
                colorPreviewLabel.setText(pc == 0 ? "颜色  自动"
                        : String.format(Locale.ROOT, "颜色  #%06X", pc & 0xFFFFFF));
            }
        }

        private static String templateDisplayLabel(ResourceLocation id) {
            if (id == null) {
                return "模板 -";
            }
            PartTemplateDef def = GloryData.partTemplate(id);
            String fallback = def != null && def.displayName() != null && !def.displayName().isBlank()
                    ? def.displayName() : id.getPath();
            return Component.translatableWithFallback(
                    "part_template." + id.getNamespace() + "." + id.getPath(), fallback).getString();
        }

        private static String templateBonusSummary(PartTemplateDef tpl) {
            if (tpl == null) {
                return "未知模板";
            }
            List<String> parts = new ArrayList<>();
            List<String> order = List.of("attack", "attackSpeed", "durability");
            List<Map.Entry<String, Double>> entries = new ArrayList<>(tpl.attributeBonuses().entrySet());
            entries.sort(java.util.Comparator.comparingInt(e -> {
                int i = order.indexOf(e.getKey());
                return i < 0 ? 99 : i;
            }));
            for (Map.Entry<String, Double> e : entries) {
                if (e.getKey() == null || e.getValue() == null) {
                    continue;
                }
                double v = e.getValue();
                String num = String.format(Locale.ROOT, "%.2f", v);
                while (num.contains(".") && num.endsWith("0")) {
                    num = num.substring(0, num.length() - 1);
                }
                if (num.endsWith(".")) {
                    num = num.substring(0, num.length() - 1);
                }
                if (v > 0 && !num.startsWith("+")) {
                    num = "+" + num;
                }
                parts.add(attrDisplayLabel(e.getKey()) + " " + num);
            }
            if (Math.abs(tpl.weightMultiplier() - 1.0) > 1e-6) {
                parts.add(String.format(Locale.ROOT, "自重 ×%.2f", tpl.weightMultiplier()));
            }
            return parts.isEmpty() ? "无修正" : String.join(" · ", parts);
        }

        /** 刷新属性页模板区：模板中文名、数值增益摘要与（绘制台）当前槽位可用模板下拉。 */
        private void refreshTemplateSection(PartState part) {
            PartTemplateDef tpl = part != null && part.templateId() != null ? GloryData.partTemplate(part.templateId()) : null;
            if (tplLabel != null) {
                tplLabel.setText(Component.literal(part != null
                    ? (stationMode == 1 ? templateDisplayLabel(part.templateId()) : "模板  " + templateDisplayLabel(part.templateId()))
                    : "模板  -"));
            }
            if (tplBonusLabel != null) {
                tplBonusLabel.setText(Component.literal("模板数值  " + (part != null ? templateBonusSummary(tpl) : "-")));
            }
            if (templateDropdown == null) {
                return;
            }
            if (part == null) {
                if (!"empty".equals(templateDropdownKey)) {
                    templateDropdownKey = "empty";
                    syncingTemplateDropdown = true;
                    templateDropdown.setCandidates(List.of());
                    templateDropdown.setValue(null, false);
                    syncingTemplateDropdown = false;
                }
                return;
            }
            List<ResourceLocation> cands = BlueprintEdits.templatesForSlot(part.slot());
            String key = part.slot() + "|" + part.templateId() + "|" + cands;
            if (!key.equals(templateDropdownKey)) {
                templateDropdownKey = key;
                syncingTemplateDropdown = true;
                templateDropdown.setCandidates(cands);
                templateDropdown.setValue(part.templateId(), false);
                syncingTemplateDropdown = false;
            }
        }

        /** 刷新属性页「快捷槽位」入口文字：随当前武器类型变化（弹窗内容在打开时按当时类型实时生成）。 */
        private void refreshQuickSlotsPage(WorkbenchSession ws) {
            if (ws == null || quickSlotsEntryButton == null) return;
            String typeName = weaponTypeLabel(ws.weaponType());
            String txt = "快捷槽位  ·  " + typeName + "  ›";
            if (!txt.equals(quickSlotsEntryButtonText)) {
                quickSlotsEntryButtonText = txt;
                quickSlotsEntryButton.setText(Component.literal(txt));
            }
        }

        private void updateAttributeRangePreview(WorkbenchSession ws) {
            if (previewWorstLabel == null || previewBestLabel == null || ws == null) return;
            try {
                com.morrow.glorymod.material.AttributeResolver.RangePreview rp =
                        com.morrow.glorymod.material.AttributeResolver.previewRange(effectivePartsFor(ws), ws.weaponType(), previewPartMaterials, previewEfficiency(ws));
                // 攻击距离：依据蓝图模型实际长度（握持锚点中部 → 最远顶点），与成品一致保留一位小数
                double reach = -1.0;
                try {
                    java.util.Map<String, TransformData> tfMap = new java.util.LinkedHashMap<>();
                    for (PartState p : ws.parts()) {
                        tfMap.put(p.partId(), p.transform());
                    }
                    var bpForReach = ws.blueprint().orElse(null);
                    var dualForReach = bpForReach == null || bpForReach.manifest().forms().isEmpty() ? null
                            : bpForReach.manifest().forms().get(0).dual().orElse(null);
                    reach = com.morrow.glorymod.weapon.WeaponReach.computeForBlueprint(
                            bpForReach, ws.parts(), tfMap, ws.handAnchorPartId(), dualForReach);
                } catch (Throwable ignored) {
                    reach = -1.0;
                }
                previewWorstLabel.setText("最差\n" + formatPreviewAttrs(rp.worst(), reach));
                previewBestLabel.setText("完美\n" + formatPreviewAttrs(rp.best(), reach));
                previewWorstStats = rp.worst();
                previewBestStats = rp.best();
            } catch (Throwable t) {
                previewWorstLabel.setText("最差\n-");
                previewBestLabel.setText("完美\n-");
                previewWorstStats = null;
                previewBestStats = null;
            }
        }

        /** 属性预览文本：标题后每个属性独占一行（攻击 / 攻速 / 重量 / 耐久 / 攻击距离）。 */
        private static String formatPreviewAttrs(com.morrow.glorymod.weapon.WeaponStats st, double reach) {
            if (st == null || st.attributes().isEmpty()) return "-";
            double atk = st.attributes().getOrDefault("attack", 0.0);
            double dur = st.attributes().getOrDefault("durability", 0.0);
            double spdOffset = st.attributes().getOrDefault("attackSpeed", 0.0);
            double weight = st.attributes().getOrDefault("weight", 0.0);
            com.morrow.glorymod.material.StatFormulas.Params sp = com.morrow.glorymod.material.StatFormulas.params();
            double speed = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(spdOffset, sp);
            String base = String.format(Locale.ROOT, "攻击  %.2f\n攻速  %.2f\n重量  %.2f kg\n耐久  %.0f", atk, speed, weight, dur);
            return reach >= 0.0 ? base + String.format(Locale.ROOT, "\n攻击距离  %.1f 格",
                    com.morrow.glorymod.weapon.WeaponReach.effectiveReach(reach)) : base;
        }

        /** 武器组装台：按当前材料计划估算最差/完美属性区间，显示在右侧信息卡并供底部摘要使用。 */
        private void updateAssemblyRangePreview(WorkbenchSession ws) {
            if (assemblyRangeLabel == null) return;
            if (stationMode != 1) {
                assemblyRangeLabel.setDisplay(false);
                return;
            }
            assemblyRangeLabel.setDisplay(true);
            if (ws == null || ws.parts().isEmpty()) {
                assemblyRangeLabel.setText(Component.literal("成品预估  尚无部件"));
                assemblyRangeLabel.textStyle(t -> t.textColor(COL_DIM));
                previewWorstStats = null;
                previewBestStats = null;
                return;
            }
            boolean allFilled = ws.parts().stream().allMatch(p -> !p.fills().isEmpty() && p.filledMb() > 0);
            if (!allFilled) {
                long filled = ws.parts().stream().filter(p -> !p.fills().isEmpty()).count();
                assemblyRangeLabel.setText(Component.literal("成品预估  待填充材料（" + filled + "/" + ws.parts().size() + "）"));
                assemblyRangeLabel.textStyle(t -> t.textColor(COL_DIM));
                previewWorstStats = null;
                previewBestStats = null;
                return;
            }
            try {
                var rp = com.morrow.glorymod.material.AttributeResolver.previewRange(effectivePartsFor(ws), ws.weaponType(), (ResourceLocation) null, previewEfficiency(ws));
                previewWorstStats = rp.worst();
                previewBestStats = rp.best();
                assemblyRangeLabel.setText(Component.literal(
                        "成品预估\n最差  " + formatRangeLine(rp.worst()) + "\n"
                                + "完美  " + formatRangeLine(rp.best())));
                assemblyRangeLabel.textStyle(t -> t.textColor(COL_TEXT));
            } catch (Throwable t) {
                previewWorstStats = null;
                previewBestStats = null;
                assemblyRangeLabel.setText(Component.literal("成品预估  -"));
                assemblyRangeLabel.textStyle(ts -> ts.textColor(COL_DIM));
            }
        }

        /** 信息卡用紧凑属性行（攻/速/耐/重，单行）。 */
        private static String formatRangeLine(com.morrow.glorymod.weapon.WeaponStats st) {
            if (st == null || st.attributes().isEmpty()) return "-";
            double atk = st.attributes().getOrDefault("attack", 0.0);
            double dur = st.attributes().getOrDefault("durability", 0.0);
            double spdOffset = st.attributes().getOrDefault("attackSpeed", 0.0);
            double weight = st.attributes().getOrDefault("weight", 0.0);
            var sp = com.morrow.glorymod.material.StatFormulas.params();
            double speed = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(spdOffset, sp);
            return String.format(Locale.ROOT, "攻 %.2f  速 %.2f  耐 %.0f  重 %.2fkg", atk, speed, dur, weight);
        }

        /** 预览下方槽位条：按当前武器类型列出槽位与占用情况，点击选中/新建/切换该槽位部件。 */
        private void refreshSlotBar(WorkbenchSession ws) {
            if (stageSlotBar == null || ws == null) return;
            com.morrow.glorymod.config.data.WeaponTypeDef wt = GloryData.weaponType(ws.weaponType());
            List<String> slots = new ArrayList<>();
            if (wt != null) slots.addAll(wt.effectiveSlots());
            if (slots.isEmpty()) slots.addAll(List.of("blade", "grip"));
            StringBuilder key = new StringBuilder(ws.weaponType().toString()).append('|')
                    .append(selectedId == null ? "" : selectedId).append('|');
            for (String sl : slots) {
                int cnt = 0;
                for (PartState p : ws.parts()) if (sl.equals(p.slot())) cnt++;
                key.append(sl).append(':').append(cnt).append(',');
            }
            if (key.toString().equals(stageSlotBarKey)) return;
            stageSlotBarKey = key.toString();
            clearChildrenOf(stageSlotBar);
            PartState sel = selectedPart();
            List<String> core = coreSlotListForCurrent();
            for (String sl : slots) {
                List<PartState> inSlot = new ArrayList<>();
                for (PartState p : ws.parts()) if (sl.equals(p.slot())) inSlot.add(p);
                String label = slotLabel(sl);
                String name = label.equals(sl) ? sl : label;
                String txt = name + (inSlot.isEmpty() ? "  ·  空" : "  ·  ✓" + (inSlot.size() > 1 ? String.valueOf(inSlot.size()) : ""));
                Button chip = compactButton(txt, 92f, () -> {
                    if (inSlot.isEmpty()) {
                        if (stationMode == 0) {
                            openAddPartDialog(null, sl);
                        } else {
                            setStatus("! 槽位 " + name + " 尚无部件", true);
                        }
                    } else if (inSlot.size() == 1) {
                        selectPart(inSlot.get(0).partId(), -1);
                    } else {
                        int idx = 0;
                        if (sel != null) {
                            int cur = inSlot.indexOf(sel);
                            if (cur >= 0) idx = (cur + 1) % inSlot.size();
                        }
                        selectPart(inSlot.get(idx).partId(), -1);
                    }
                });
                chip.layout(l -> {
                    l.flexGrow(1f);
                    l.flexShrink(1f);
                    l.minWidth(0f);
                });
                boolean selHere = sel != null && sl.equals(sel.slot());
                if (selHere) {
                    applyButtonTheme(chip, COL_SELECTED_HOVER, COL_SELECTED_LIT, COL_SELECTED_PRESSED);
                    chip.style(st -> st.background(rect(COL_SELECTED_BG)).overlay(new ColorBorderTexture(2, 0xFFFFC978)));
                    chip.textStyle(t -> t.textColor(0xFFFFF4DE));
                } else if (core.contains(sl)) {
                    chip.textStyle(t -> t.textColor(COL_GOLD));
                }
                stageSlotBar.addChild(chip);
            }
        }

        private record CostSummary(String text, String shortageText, boolean any) {}

        /** docs/60 M2（修订）：当前会话选用的剑胚定义（未选/类型不符返回 null）。 */
        private static com.morrow.glorymod.config.data.WeaponBaseDef selectedBase(WorkbenchSession ws) {
            return ws == null ? null : com.morrow.glorymod.blueprint.WeaponBaseRules
                    .resolveSelected(ws.baseId(), ws.weaponType());
        }

        /** 结算/预览视角部件：会话自选 fills + 所选剑胚底料（不修改会话部件）。 */
        private static List<PartState> effectivePartsFor(WorkbenchSession ws) {
            if (ws == null) {
                return List.of();
            }
            var def = selectedBase(ws);
            return def == null ? ws.parts()
                    : com.morrow.glorymod.blueprint.WeaponBaseRules.withBaseFills(ws.parts(), def, ws.weaponType());
        }

        /** 当前所选剑胚的工艺系数（无剑胚 1.0）。 */
        private static double previewEfficiency(WorkbenchSession ws) {
            return com.morrow.glorymod.blueprint.WeaponBaseRules.efficiencyOf(selectedBase(ws));
        }

        private CostSummary computeCostSummary(WorkbenchSession ws) {
            try {
                Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(effectivePartsFor(ws), GloryData::material);
                if (cost.isEmpty()) return new CostSummary("未设定", "", false);
                List<String> partsTxt = new ArrayList<>();
                List<String> missingTxt = new ArrayList<>();
                int shown = 0;
                for (Map.Entry<ResourceLocation, Integer> e : cost.entrySet()) {
                    var item = BuiltInRegistries.ITEM.get(e.getKey());
                    String name = item != null && item != Items.AIR
                            ? Component.translatable(item.getDescriptionId()).getString() : e.getKey().getPath();
                    int have = creativePlayer() ? Integer.MAX_VALUE : (item == null ? 0 : clientCountItem(item));
                    if (have < e.getValue()) missingTxt.add(name + "×" + (e.getValue() - have));
                    if (shown++ < 3) partsTxt.add(name + "×" + e.getValue());
                }
                String txt = String.join("、", partsTxt);
                if (cost.size() > 3) txt += " 等" + cost.size() + "种";
                var sb = selectedBase(ws);
                if (sb != null && ws.baseId().isPresent()) {
                    txt = txt.isEmpty() ? "" : txt + " · ";
                    txt += "剑胚 " + sb.displayName() + "×1";
                    if (!creativePlayer() && com.morrow.glorymod.item.WeaponBaseItem.count(player, ws.baseId().get()) < 1) {
                        missingTxt.add("剑胚 " + sb.displayName() + "×1");
                    }
                }
                String miss = String.join("、", missingTxt.size() > 3 ? missingTxt.subList(0, 3) : missingTxt);
                if (missingTxt.size() > 3) miss += " 等" + missingTxt.size() + "种";
                return new CostSummary(txt, miss, true);
            } catch (Throwable t) {
                return new CostSummary("-", "", false);
            }
        }

        /** 背包缺料明细（需要 / 持有）：底部摘要与「材料不足」弹窗共用。 */
        private record MissingMaterial(ItemStack icon, String name, int need, int have) {}

        private List<MissingMaterial> missingMaterials(WorkbenchSession ws) {
            List<MissingMaterial> out = new ArrayList<>();
            if (ws == null || creativePlayer()) return out;
            try {
                Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(effectivePartsFor(ws), GloryData::material);
                for (Map.Entry<ResourceLocation, Integer> e : cost.entrySet()) {
                    var item = BuiltInRegistries.ITEM.get(e.getKey());
                    if (item == null || item == Items.AIR || e.getValue() == null || e.getValue() <= 0) continue;
                    int have = clientCountItem(item);
                    if (have < e.getValue()) {
                        out.add(new MissingMaterial(new ItemStack(item),
                                Component.translatable(item.getDescriptionId()).getString(), e.getValue(), have));
                    }
                }
            } catch (Throwable ignored) {
            }
            var sb = selectedBase(ws);
            if (ws.baseId().isPresent() && sb != null && !creativePlayer()) {
                int haveBase = com.morrow.glorymod.item.WeaponBaseItem.count(player, ws.baseId().get());
                if (haveBase < 1) {
                    out.add(new MissingMaterial(com.morrow.glorymod.item.WeaponBaseItem.stackFor(ws.baseId().get()),
                            sb.displayName() + "（剑胚）", 1, haveBase));
                }
            }
            return out;
        }

        /** 点击「组装成武器」：先核对背包材料；缺料时直接弹出缺料清单，不进入锤击试炼。 */
        private void onAssembleClick() {
            WorkbenchSession ws = workbench == null ? null : workbench.session();
            List<MissingMaterial> missing = missingMaterials(ws);
            if (!missing.isEmpty()) {
                openShortageDialog(missing);
                return;
            }
            PacketDistributor.sendToServer(new C2SRequestAssemblyPayload());
        }

        /** 醒目的缺料弹窗：逐项列出物品图标、需要 / 持有 / 还缺数量，避免玩家只听到提示音却不知道原因。 */
        private void openShortageDialog(List<MissingMaterial> missing) {
            if (missing == null || missing.isEmpty()) return;
            FittedDialog d = baseDialog("材料不足 · 无法组装", 340f);
            UIElement box = column(4f);
            box.layout(l -> l.widthPercent(100f).minWidth(0f));
            int total = 0;
            for (MissingMaterial m : missing) total += Math.max(0, m.need() - m.have());
            box.addChild(fixedLabel("背包材料不足，无法组装成武器", 15f, COL_DANGER));
            box.addChild(fixedLabel("共缺 " + total + " 件材料，请补齐以下物品后再组装：", 13f, COL_TEXT));
            for (MissingMaterial m : missing) {
                UIElement r = row(22f, 6f);
                UIElement icon = new UIElement();
                icon.layout(l -> {
                    l.width(20f);
                    l.height(20f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                icon.style(st -> st.backgroundTexture(new ItemStackTexture(m.icon()))
                        .overlay(new ColorBorderTexture(1, COL_LINE)));
                Label txt = fixedLabel(m.name() + "  需要 " + m.need() + " · 持有 " + m.have()
                        + " · 还缺 " + (m.need() - m.have()), 14f, COL_DANGER);
                r.addChildren(icon, txt);
                box.addChild(r);
            }
            box.addChild(fixedLabel("补齐后即可开始锻造。", 12f, COL_DIM));
            d.addContent(box);
            d.setBodyHeight(68f + 25f * missing.size());
            d.addButton(compactButton("知道了", 110f, d::close));
            d.show(root);
        }

        private String rangeTeaser() {
            if (previewWorstStats == null || previewBestStats == null) return "";
            double w = previewWorstStats.attribute("attack", Double.NaN);
            double b = previewBestStats.attribute("attack", Double.NaN);
            if (Double.isNaN(w) || Double.isNaN(b)) return "";
            return String.format(Locale.ROOT, "攻击 %.2f~%.2f", w, b);
        }

        /** 底部结算条第二行摘要：部件/必需槽位/材料计划/消耗/属性区间。 */
        private void updateBottomSummary(WorkbenchSession ws) {
            if (stageSummaryLabel == null || ws == null) return;
            List<PartState> parts = ws.parts();
            int n = parts.size();
            int filled = 0;
            for (PartState p : parts) if (!p.fills().isEmpty()) filled++;
            StringBuilder sb = new StringBuilder();
            boolean danger = false;
            boolean dim = false;
            if (n == 0) {
                sb.append("部件 0 · 尚未创建部件");
                dim = true;
            } else if (stationMode == 0) {
                sb.append("部件 ").append(n);
                List<String> req = ws.requiredSlots();
                if (req != null && !req.isEmpty()) {
                    int reqFilled = 0;
                    for (String r : req) {
                        for (PartState p : parts) {
                            if (r.equals(p.slot())) {
                                reqFilled++;
                                break;
                            }
                        }
                    }
                    sb.append(" · 必需槽位 ").append(reqFilled).append('/').append(req.size());
                }
                sb.append(" · 材料 ").append(filled).append('/').append(n);
                CostSummary cs = computeCostSummary(ws);
                sb.append(" · 消耗 ").append(cs.text());
                if (creativePlayer()) {
                    sb.append("（创造模式不消耗）");
                } else if (!cs.shortageText().isEmpty()) {
                    sb.append(" · 缺 ").append(cs.shortageText());
                    danger = true;
                }
                String range = rangeTeaser();
                if (!range.isEmpty()) sb.append(" · 预览 ").append(range);
            } else {
                sb.append("部件 ").append(n).append(" · 材料 ").append(filled).append('/').append(n).append(" 已填");
                CostSummary cs = computeCostSummary(ws);
                sb.append(" · 消耗 ").append(cs.text());
                if (creativePlayer()) {
                    sb.append("（创造模式不消耗）");
                } else if (!cs.shortageText().isEmpty()) {
                    sb.append(" · 缺 ").append(cs.shortageText());
                    danger = true;
                }
                if (filled < n) danger = true;
                String range = rangeTeaser();
                if (!range.isEmpty()) sb.append(" · 预估 ").append(range);
            }
            stageSummaryLabel.setText(Component.literal(sb.toString()));
            final int color = danger ? 0xFFB5452F : (dim ? 0xFF7A6A55 : 0xFF4E3D28);
            stageSummaryLabel.textStyle(t -> t.textColor(color));
        }

        /** 蓝图绘制 / 武器组装说明弹窗（右上「说明」）。 */
        private void openWorkbenchHelpDialog() {
            boolean design = stationMode == 0;
            FittedDialog d = baseDialog(design ? "蓝图说明" : "组装说明", 400f);
            UIElement box = column(3f);
            box.layout(l -> l.widthPercent(100f).minWidth(0f));
            box.addChild(fixedLabel("流程", 14f, COL_ACCENT));
            if (design) {
                box.addChild(fixedLabel("· 左栏添加/选择部件；中间 3D 拖动 Gizmo 调整位置、旋转、缩放。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 右栏「属性」设模板/槽位/魔法部件/颜色，「网格」编辑顶点与面。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 「形态」配可切换形态与动画；「属性预览」按参考材料看最差/完美属性。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 预览下方槽位标签：点击选中该槽位部件，空槽位可直接新建。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 底部显示必需槽位、材料需求与成品预估。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 右下「检查蓝图」查看校验；空手右键绘制台编辑，手持纸右键出图。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 右上「记录」查看最近结果；失败原因显示在底部状态栏。", 14f, COL_DIM));
            } else {
                box.addChild(fixedLabel("· 顶部「选择蓝图」载入设计；左栏选择部件，中间查看 3D 预览。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 右栏「材料」为选中部件设定材料并算消耗；「UV」可调贴图。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 预览下方槽位标签可快速选中该槽位部件；右侧卡片显示成品预估。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 底部显示材料填充情况与成品预估。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 右下「组装成武器」开始锻造。", 14f, COL_TEXT));
                box.addChild(fixedLabel("· 结果与失败原因显示在底部状态栏；右上「检查」「记录」随时可查。", 14f, COL_TEXT));
            }
            d.addContent(box);
            d.setBodyHeight(design ? 128f : 112f);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void rebuildFormsList(Blueprint bp) {
            clearChildrenOf(formsContainer);
            List<BlueprintFormRef> forms = bp.manifest().forms();
            for (int i = 0; i < forms.size(); i++) {
                BlueprintFormRef ref = forms.get(i);
                // 行高 24 + 间距 6：按钮（19 高 + 上下各 1 边距）完整落在行内，相邻行边框不会相叠
                UIElement r = row(24f, 6f);
                r.layout(l -> l.minWidth(0f));
                String text = i + " · " + weaponTypeLabel(ref.weaponType()) + (ref.dual().isPresent() ? " · 双持" : "");
                Label lbl = fixedLabel(text, 16f, (i == previewFormIndex || i == animEditFormIndex) ? COL_GOLD : COL_TEXT);
                lbl.layout(l -> {
                    l.flex(1f);
                    l.widthAuto();
                    l.minWidth(0f);
                    l.flexShrink(1f);
                });
                int idx = i;
                r.addChildren(lbl, compactButton("预览", 32f, () -> previewForm(idx)),
                        compactButton("双持", 32f, () -> openFormDualDialog(idx)));
                if (i > 0) {
                    r.addChild(compactButton("动画", 34f, () -> enterAnimEdit(idx)));
                    r.addChild(compactButton("删", 26f, () -> {
                        if (animEditFormIndex == idx) {
                            exitPreviewAndAnimEdit();
                        }
                        sendOp("remove_form", obj("formId", ref.formId().toString()), true);
                    }));
                }
                formsContainer.addChild(r);
            }
            if (forms.isEmpty()) {
                formsContainer.addChild(fixedLabel("暂无形态", 12f, COL_DIM));
            }
        }

        private static List<String> partIdsOf(List<PartState> parts) {
            List<String> ids = new ArrayList<>();
            if (parts != null) {
                for (PartState p : parts) {
                    ids.add(p.partId());
                }
            }
            return ids;
        }

        /** 双持预览：把左手组摆到左侧握持点（姿态偏移绕握点旋转），右手组保持原位。 */
        private void applyDualLeftPreview(PartSceneObject obj, TransformData partTf, com.morrow.glorymod.weapon.DualWield dual,
                                          Map<String, TransformData> targets) {
            String anchorPid = dual.offhandAnchorPartId();
            TransformData anchorTf = targets.getOrDefault(anchorPid, TransformData.IDENTITY);
            TransformData pose = dual.offhandPoseOffset();
            Quaternionf pq = new Quaternionf(pose.qx(), pose.qy(), pose.qz(), pose.qw()).normalize();
            Matrix4f invPose = new Matrix4f().translate(pose.px(), pose.py(), pose.pz()).rotate(pq).invert();
            Matrix4f anchorInv = new Matrix4f(transformToMatrix(anchorTf)).invert();
            // 左手握点相对场景原点的显示位置（始终按对象自身局部空间旋转缩放）
            Vector3f grip = new Vector3f(-0.78f, 0.0f, 0.16f);
            Matrix4f m = new Matrix4f().translate(anchor.x + grip.x, anchor.y + grip.y, anchor.z + grip.z);
            m.mul(invPose).mul(anchorInv).mul(transformToMatrix(partTf));
            Vector3f pos = m.getTranslation(new Vector3f());
            Quaternionf rot = m.getNormalizedRotation(new Quaternionf()).normalize();
            Vector3f scl = m.getScale(new Vector3f());
            obj.transform().position(pos);
            obj.transform().rotation(rot);
            obj.transform().localScale(new Vector3f(
                    Math.abs(scl.x) < 1e-4f ? 1f : scl.x,
                    Math.abs(scl.y) < 1e-4f ? 1f : scl.y,
                    Math.abs(scl.z) < 1e-4f ? 1f : scl.z));
        }

        private static Matrix4f transformToMatrix(TransformData t) {
            Quaternionf q = new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize();
            return new Matrix4f().translate(t.px(), t.py(), t.pz()).rotate(q).scale(t.sx(), t.sy(), t.sz());
        }

        /** docs/60 M5：形态双持分组编辑弹窗（右手/左手切换、左手锚点、左手握姿偏移）。 */
        private void openFormDualDialog(int formIndex) {
            WorkbenchSession ws = workbench == null ? null : workbench.session();
            Blueprint bp = ws == null ? null : ws.blueprint().orElse(null);
            if (bp == null || formIndex < 0 || formIndex >= bp.manifest().forms().size()) {
                return;
            }
            BlueprintFormRef ref = bp.manifest().forms().get(formIndex);
            com.morrow.glorymod.weapon.DualWield existing = ref.dual().orElse(null);
            List<String> partIds = partIdsOf(ws.parts());
            if (partIds.isEmpty()) {
                setStatus("! 请先添加部件再设置双持", true);
                return;
            }
            java.util.LinkedHashSet<String> leftSet = new java.util.LinkedHashSet<>();
            if (existing != null) {
                leftSet.addAll(existing.offhandParts());
            } else {
                // 默认把最后一个部件分给左手，方便快速开启
                leftSet.add(partIds.get(partIds.size() - 1));
            }
            String[] anchorHolder = {existing != null && leftSet.contains(existing.offhandAnchorPartId())
                    ? existing.offhandAnchorPartId() : leftSet.iterator().next()};
            TransformData initPose = existing != null ? existing.offhandPoseOffset() : TransformData.IDENTITY;
            float[] euler = FormAnimSupport.quaternionToEulerDegrees(initPose);

            FittedDialog d = baseDialog("形态双持 · " + weaponTypeLabel(ref.weaponType()), 380f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(wrapLabel("双持：把本形态的部件拆成右手组与左手组两把（不做镜像/复制，不占副手物品）。主手持有且副手为空时生效。", COL_DIM));
            box.addChild(fixedLabel("部件分组（点按钮切换右手/左手）", 12f, COL_DIM));
            for (String pid : partIds) {
                PartState ps = ws.part(pid);
                UIElement row = row(20f, 4f);
                Label nm = fixedLabel(pid + (ps != null ? " · " + slotLabel(ps.slot()) : ""), 12f, COL_TEXT);
                nm.layout(l -> { l.flex(1f); l.widthAuto(); l.minWidth(0f); l.flexShrink(1f); });
                Button sideBtn = compactButton(leftSet.contains(pid) ? "左手" : "右手", 50f, () -> {
                });
                sideBtn.setOnClick(e -> {
                    if (leftSet.contains(pid)) {
                        if (leftSet.size() <= 1) {
                            setStatus("! 左手组至少保留一个部件", true);
                            return;
                        }
                        leftSet.remove(pid);
                    } else {
                        if (leftSet.size() >= partIds.size() - 1) {
                            setStatus("! 右手组至少保留一个部件", true);
                            return;
                        }
                        leftSet.add(pid);
                    }
                    sideBtn.setText(Component.literal(leftSet.contains(pid) ? "左手" : "右手"));
                    if (!leftSet.contains(anchorHolder[0])) {
                        anchorHolder[0] = leftSet.iterator().next();
                    }
                });
                row.addChildren(nm, sideBtn);
                box.addChild(row);
            }
            Label anchorLbl = fixedLabel("", 12f, COL_TEXT);
            Runnable refreshAnchorLabel = () -> anchorLbl.setText(Component.literal("左手锚点：" + anchorHolder[0]));
            refreshAnchorLabel.run();
            Button anchorBtn = compactButton("切换左手锚点", 94f, () -> {
                List<String> opts = new ArrayList<>(leftSet);
                if (opts.isEmpty()) {
                    return;
                }
                int idx = opts.indexOf(anchorHolder[0]);
                anchorHolder[0] = opts.get((idx + 1) % opts.size());
                refreshAnchorLabel.run();
            });
            UIElement anchorRow = row(20f, 4f);
            anchorRow.addChildren(anchorLbl, anchorBtn);
            box.addChild(anchorRow);

            box.addChild(fixedLabel("左手握姿偏移（相对左手锚点，和右手握姿同一套语义）", 12f, COL_DIM));
            TextField px = animNumField(-4f, 4f), py = animNumField(-4f, 4f), pz = animNumField(-4f, 4f);
            px.setText(fmtF(initPose.px()), false);
            py.setText(fmtF(initPose.py()), false);
            pz.setText(fmtF(initPose.pz()), false);
            UIElement posRow = row(21f, 4f);
            posRow.addChildren(fixedLabel("位置", 16f, COL_DIM).layout(w(24f)), px, py, pz);
            box.addChild(posRow);
            TextField rx = animNumField(-360f, 360f), ry = animNumField(-360f, 360f), rz = animNumField(-360f, 360f);
            rx.setText(fmtF(euler[0]), false);
            ry.setText(fmtF(euler[1]), false);
            rz.setText(fmtF(euler[2]), false);
            UIElement rotRow = row(21f, 4f);
            rotRow.addChildren(fixedLabel("旋转", 16f, COL_DIM).layout(w(24f)), rx, ry, rz);
            box.addChild(rotRow);

            UIElement btnRow = row(22f, 4f);
            btnRow.addChildren(
                    flexButton("应用双持", 78f, () -> {
                        if (leftSet.isEmpty() || leftSet.size() >= partIds.size()) {
                            setStatus("! 左手组与右手组都必须非空", true);
                            return;
                        }
                        if (!leftSet.contains(anchorHolder[0])) {
                            setStatus("! 左手锚点必须属于左手组", true);
                            return;
                        }
                        TransformData pose = FormAnimSupport.fromEulerDegrees(
                                floatOr(px, 0f), floatOr(py, 0f), floatOr(pz, 0f),
                                floatOr(rx, 0f), floatOr(ry, 0f), floatOr(rz, 0f), 1f, 1f, 1f);
                        if (!TransformData.isValid(pose) || Math.abs(pose.px()) > 4f
                                || Math.abs(pose.py()) > 4f || Math.abs(pose.pz()) > 4f) {
                            setStatus("! 左手握姿位置需在 ±4 米以内", true);
                            return;
                        }
                        JsonArray arr = new JsonArray();
                        for (String pid : leftSet) {
                            arr.add(pid);
                        }
                        sendOp("set_form_dual", obj("formId", ref.formId().toString(), "enabled", true,
                                "offhandParts", arr, "offhandAnchorPartId", anchorHolder[0],
                                "px", pose.px(), "py", pose.py(), "pz", pose.pz(),
                                "qx", pose.qx(), "qy", pose.qy(), "qz", pose.qz(), "qw", pose.qw()), true);
                        d.close();
                        setStatus("已设置双持：左手组 " + leftSet.size() + " 个部件，锚点 " + anchorHolder[0], false);
                    }),
                    flexButton("清除双持", 70f, () -> {
                        sendOp("set_form_dual", obj("formId", ref.formId().toString(), "enabled", false), true);
                        d.close();
                        setStatus("已清除该形态的双持设置", false);
                    }));
            box.addChild(btnRow);
            d.addContent(box);
            d.setBodyHeight(132f + partIds.size() * 24f);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void previewForm(int formIndex) {
            WorkbenchSession ws = workbench.session();
            Blueprint bp = ws.blueprint().orElse(null);
            if (bp == null || formIndex < 0 || formIndex >= bp.manifest().forms().size()) {
                previewFormIndex = -1;
                applyLiveTransforms(ws);
                return;
            }
            stopAnimEditOnly();
            exitHandPoseMode();
            previewFormIndex = formIndex;
            BlueprintFormRef ref = bp.manifest().forms().get(formIndex);
            Map<String, TransformData> base = new LinkedHashMap<>();
            for (PartState p : ws.parts()) {
                base.put(p.partId(), p.transform());
            }
            var animJson = ref.switchAnimation().map(bp.animations()::get).orElse(null);
            Map<String, TransformData> targets = new LinkedHashMap<>();
            for (PartState p : ws.parts()) {
                // 使用动画轨道末帧（无轨道则保持基础姿态，不套用演示倾斜）；魔法部件允许缩放
                targets.put(p.partId(), constrainAnimScale(
                        FormAnimSupport.target(animJson, p.partId(), p.transform()), p));
            }
            previewTargetMap = targets;
            com.morrow.glorymod.weapon.DualWield previewDual = ref.dual().orElse(null);
            java.util.Set<String> leftIds = previewDual == null || previewDual.validate(partIdsOf(ws.parts())) != null
                    ? java.util.Set.of() : previewDual.offhandSet();
            for (PartState p : ws.parts()) {
                PartSceneObject obj = objects.get(p.partId());
                if (obj == null) {
                    continue;
                }
                if (!leftIds.isEmpty() && leftIds.contains(p.partId())) {
                    applyDualLeftPreview(obj, targets.getOrDefault(p.partId(), p.transform()),
                            previewDual, targets);
                } else {
                    applyTransform(obj, targets.getOrDefault(p.partId(), p.transform()));
                }
            }
            editor.setTransformGizmoTarget(null);
            refreshFormsHighlightSoon();
            setStatus("+ 正在预览形态 " + formIndex + "（" + weaponTypeLabel(ref.weaponType())
                    + (previewDual != null ? " · 双持：右手组在中央，左手组显示在左侧" : "") + "）", false);
        }

        private void applyLiveTransforms(WorkbenchSession ws) {
            for (PartState p : ws.parts()) {
                PartSceneObject obj = objects.get(p.partId());
                if (obj != null) {
                    applyTransform(obj, p.transform());
                }
            }
            updateGizmoTarget();
            refreshFormsHighlightSoon();
        }

        private void refreshFormsHighlightSoon() {
            formsListKey = ""; // 强制下次刷新重绘高亮
            refreshInspector(workbench.session(), workbench.session().blueprint().orElse(null));
        }

        /**
         * 当前页面实际参与「红/黄框与诊断计数」的问题代码：蓝图绘制台（stationMode=0）尚处于设计阶段、
         * 不要求填充材料，未填充材料（NO_MATERIAL）不算问题；与「蓝图检查」弹窗过滤规则保持一致，
         * 避免出现「蓝图校验通过 / 错0 警0」却仍显示红框与红字计数。
         */
        private List<String> displayProblemCodes(List<String> codes) {
            return PartProblemAnalyzer.forPage(codes, stationMode == 0);
        }

        private void updateDiagnosticsSummary(WorkbenchSession ws) {
            Blueprint bp = ws.blueprint().orElse(null);
            if (bp == null) {
                diagSummaryLabel.setText(Component.literal("草稿"));
                diagSummaryLabel.textStyle(t -> t.textColor(COL_ACCENT));
                return;
            }
            try {
                BlueprintValidator.Result r = BlueprintValidator.validate(bp);
                long errors = r.issues().stream().filter(i -> i.severity() == BlueprintValidator.Severity.ERROR).count();
                long warns = r.issues().size() - errors;
                int redCount = 0, yellowCount = 0;
                if (lastProblems != null) {
                    for (List<String> cs : lastProblems.values()) {
                        List<String> shown = displayProblemCodes(cs);
                        if (PartProblemAnalyzer.hasRedIssue(shown)) redCount++;
                        else if (PartProblemAnalyzer.hasYellowIssue(shown)) yellowCount++;
                    }
                }
                diagSummaryLabel.setText(Component.literal(String.format(Locale.ROOT,
                        "错 %d · 警 %d · 红 %d · 黄 %d", errors, warns, redCount, yellowCount)));
                final int redC = redCount, yelC = yellowCount, errC = (int) errors, warnC = (int) warns;
                diagSummaryLabel.textStyle(ts -> ts.textColor(redC > 0 || errC > 0 ? COL_DANGER : (warnC > 0 || yelC > 0 ? COL_WARN : COL_OK)));
            } catch (Throwable t) {
                diagSummaryLabel.setText(Component.literal("检查不可用"));
            }
        }

        // ------------------------------------------------------------------ 选择与拾取

        private void selectPart(String partId, int faceIndex) {
            if (refineMode) {
                selectRefinePart(partId);
                return;
            }
            selectedId = partId;
            selectedFace = faceIndex;
            if (animEditFormIndex < 0) {
                previewFormIndex = -1;
            }
            refreshAll(workbench.session(), false);
            if (animEditFormIndex >= 0) {
                applyAnimDraftTransforms();
                syncAnimFieldsFromSelected();
            }
        }

        private void selectFaceOnly(int faceIndex) {
            selectedFace = faceIndex;
            for (PartSceneObject obj : objects.values()) {
                boolean sel = obj.partId().equals(selectedId);
                obj.setSelected(sel);
                obj.setSelectedFace(sel ? faceIndex : -1);
            }
            refreshInspector(workbench.session(), workbench.session().blueprint().orElse(null));
        }

        private void onPartPicked(String partId, int faceIndex) {
            if (refineMode) {
                selectRefinePart(partId);
                return;
            }
            boolean changedPart = !partId.equals(selectedId);
            selectedId = partId;
            selectedFace = faceIndex;
            for (PartSceneObject obj : objects.values()) {
                boolean sel = obj.partId().equals(selectedId);
                obj.setSelected(sel);
                obj.setSelectedFace(sel ? faceIndex : -1);
            }
            refreshAll(workbench.session(), false);
        }

        private void removeSelectedPart() {
            if (selectedId == null) {
                setStatus("! 请先选中一个部件", true);
                return;
            }
            String id = selectedId;
            selectedId = null;
            selectedFace = -1;
            sendOp("remove_part", obj("partId", id), true);
        }

        private void syncHandArmVisibility() {
            ensureHandArm(workbench.session());
            if (handArmObj == null) {
                return;
            }
            // docs/67：入鞘预览时自动隐藏皮肤手臂参考，避免与挂腰姿态重叠；退出预览后恢复原开关状态
            boolean shouldShow = showArmPreview && !stowedPreviewActive()
                    && !workbench.session().handAnchorPartId().isEmpty()
                    && objects.get(workbench.session().handAnchorPartId()) != null;
            boolean attached = handArmObj.getScene() != null;
            if (shouldShow && !attached) {
                editor.addSceneObject(handArmObj);
            } else if (!shouldShow && attached) {
                editor.removeSceneObject(handArmObj);
            }
        }

        private void ensureHandArm(WorkbenchSession ws) {
            if (handArmObj == null) {
                handArmObj = new HandAnchorSceneObject(() -> {
                    String aid = workbench.session().handAnchorPartId();
                    return aid == null || aid.isEmpty() ? null : objects.get(aid);
                }, player);
                handArmObj.setPoseOffset(localHandPose);
            }
        }

        // ------------------------------------------------------------------ 手部姿态 Gizmo 与缩放限制

        private boolean isHandPoseGizmoActive() {
            return handPoseMode && !refineMode && !stowedPreviewActive() && handArmObj != null && handArmObj.getScene() != null
                    && showArmPreview && modalOverlay == null;
        }

        private boolean isHandPoseDragging() {
            return isHandPoseGizmoActive() && editor.getTransformGizmo().isDragging();
        }

        private boolean handPoseTabWasDisplayed;

        private void exitHandPoseMode() {
            handPoseMode = false;
            handPoseTabWasDisplayed = false;
            if (handPoseGizmoCheck != null && handPoseGizmoChecked) {
                handPoseGizmoChecked = false;
                updateCheckButton(handPoseGizmoCheck, "调整手持姿势", false);
            }
        }

        /** 统一决定 3D Gizmo 当前操纵对象（手部握点偏移 / 选中部件 / 禁用）。引用不变时 LDLib2 内部幂等返回。 */
        private void updateGizmoTarget() {
            if (refineMode || stationMode == 1) {
                editor.setTransformGizmoTarget(null);
                return;
            }
            if (stowedPreviewActive()) {
                if (!editor.getTransformGizmo().isDragging()) {
                    syncStowedGizmoFromLocal();
                }
                editor.setTransformGizmoTarget(stowedGizmoTransform, this::onStowedGizmoChanged);
                return;
            }
            if (isHandPoseGizmoActive()) {
                editor.setTransformGizmoTarget(handGizmoTransform, this::onHandGizmoChanged);
                return;
            }
            if (previewFormIndex >= 0 && animEditFormIndex < 0) {
                editor.setTransformGizmoTarget(null);
            } else if (selectedId != null && (animEditFormIndex < 0 || animDraft != null)) {
                PartSceneObject obj = objects.get(selectedId);
                if (obj != null) {
                    editor.setTransformGizmoTarget(obj.transform(), () -> onTransformChanged(selectedId, obj));
                } else {
                    editor.setTransformGizmoTarget(null);
                }
            } else {
                editor.setTransformGizmoTarget(null);
            }
        }

        private void syncHandGizmoTransformFromArm() {
            if (handArmObj == null) {
                return;
            }
            Matrix4f worldGrip = handArmObj.handGripWorldMatrix();
            if (worldGrip == null) {
                return;
            }
            Vector3f pos = worldGrip.getTranslation(new Vector3f());
            Quaternionf rot = worldGrip.getNormalizedRotation(new Quaternionf()).normalize();
            handGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
            handGizmoTransform.position(pos);
            handGizmoTransform.rotation(rot);
            handGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
        }

        private void onHandGizmoChanged() {
            if (!isHandPoseGizmoActive()) {
                return;
            }
            // 手部绝不接受缩放：强制 scale 回到 1，仅用位置与四元数计算相对锚点的局部偏移
            handGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
            Matrix4f anchorClean = handArmObj.cleanAnchorWorldMatrix();
            if (anchorClean == null) {
                return;
            }
            Vector3f wPos = new Vector3f(handGizmoTransform.position());
            Quaternionf wRot = new Quaternionf(handGizmoTransform.rotation()).normalize();
            Matrix4f worldGrip = new Matrix4f().translate(wPos).rotate(wRot);
            Matrix4f localOff = new Matrix4f(anchorClean).invert().mul(worldGrip);
            Vector3f lp = localOff.getTranslation(new Vector3f());
            Quaternionf lq = localOff.getNormalizedRotation(new Quaternionf()).normalize();

            TransformData next = WorkbenchSession.sanitizeHandPoseOffset(new TransformData(
                    Math.round(lp.x * 10000f) / 10000f, Math.round(lp.y * 10000f) / 10000f, Math.round(lp.z * 10000f) / 10000f,
                    lq.x, lq.y, lq.z, lq.w, 1f, 1f, 1f));
            localHandPose = next;
            handArmObj.setPoseOffset(next);
            syncHandPoseFieldsFromOffset(next);
            handGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));

            long now = System.nanoTime();
            if (now - lastHandPoseSentNanos >= 150_000_000L) {
                lastHandPoseSentNanos = now;
                sendHandPoseToServer(next);
            }
        }

        private void sendHandPoseToServer(TransformData t) {
            TransformData safe = WorkbenchSession.sanitizeHandPoseOffset(t);
            sendOp("set_hand_pose", obj("px", safe.px(), "py", safe.py(), "pz", safe.pz(),
                    "qx", safe.qx(), "qy", safe.qy(), "qz", safe.qz(), "qw", safe.qw()), false);
        }

        private void applyHandPoseFields() {
            TransformData cur = localHandPose;
            float[] e = FormAnimSupport.quaternionToEulerDegrees(cur);
            float px = floatOr(handPxField, cur.px()), py = floatOr(handPyField, cur.py()), pz = floatOr(handPzField, cur.pz());
            float rx = floatOr(handRxField, e[0]), ry = floatOr(handRyField, e[1]), rz = floatOr(handRzField, e[2]);
            TransformData t = WorkbenchSession.sanitizeHandPoseOffset(
                    FormAnimSupport.fromEulerDegrees(px, py, pz, rx, ry, rz, 1f, 1f, 1f));
            if (Math.abs(t.px()) > 4f || Math.abs(t.py()) > 4f || Math.abs(t.pz()) > 4f) {
                setStatus("! 手部偏移需在 ±4 米以内", true);
                return;
            }
            localHandPose = t;
            if (handArmObj != null) handArmObj.setPoseOffset(t);
            sendHandPoseToServer(t);
            syncHandPoseFieldsFromOffset(t);
            if (!isHandPoseDragging()) {
                syncHandGizmoTransformFromArm();
            }
            setStatus(String.format(Locale.ROOT, "手持姿态已应用 (%.2f, %.2f, %.2f)", px, py, pz), false);
        }

        private void resetHandPose() {
            localHandPose = TransformData.IDENTITY;
            if (handArmObj != null) handArmObj.setPoseOffset(TransformData.IDENTITY);
            sendHandPoseToServer(TransformData.IDENTITY);
            syncHandPoseFieldsFromOffset(TransformData.IDENTITY);
            if (!isHandPoseDragging()) {
                syncHandGizmoTransformFromArm();
            }
            setStatus("手持姿态已重置", false);
        }

        private static String stowedAnchorLabel(String anchor) {
            if (anchor == null || anchor.isEmpty() || "none".equals(anchor)) {
                return "不入鞘";
            }
            return com.morrow.glorymod.blueprint.BlueprintStowed.label(anchor) + "（" + anchor + "）";
        }

        private void syncStowedFieldsFromBlueprint(Blueprint bp) {
            if (stowedAnchorDropdown == null || bp == null) {
                return;
            }
            var stOpt = bp.manifest().stowed();
            String anchor = stOpt.map(com.morrow.glorymod.blueprint.BlueprintStowed::anchor).orElse("none");
            TransformData t = stOpt.map(com.morrow.glorymod.blueprint.BlueprintStowed::transform).orElse(TransformData.IDENTITY);
            String key = anchor + "|" + t.px() + "," + t.py() + "," + t.pz() + ","
                    + t.qx() + "," + t.qy() + "," + t.qz() + "," + t.qw();
            if (key.equals(stowedSyncKey)) {
                return;
            }
            boolean hadStowedPreviewChange = stowedSyncKey.length() > 0 && !stowedSyncKey.equals(key) && stowedPreviewActive();
            stowedSyncKey = key;
            stowedAnchorDropdown.setValue(anchor, false);
            boolean draggingStowed = stowedPreviewActive() && editor.getTransformGizmo().isDragging();
            if (!draggingStowed) {
                localStowedAnchor = anchor;
                localStowedTransform = t;
            }
            if (hadStowedPreviewChange) {
                refreshStowedPreviewObjects();
            }
            float[] e = FormAnimSupport.quaternionToEulerDegrees(t);
            if (!stowedPxField.isFocused()) stowedPxField.setText(fmtF(t.px()), false);
            if (!stowedPyField.isFocused()) stowedPyField.setText(fmtF(t.py()), false);
            if (!stowedPzField.isFocused()) stowedPzField.setText(fmtF(t.pz()), false);
            if (!stowedRxField.isFocused()) stowedRxField.setText(fmtF(e[0]), false);
            if (!stowedRyField.isFocused()) stowedRyField.setText(fmtF(e[1]), false);
            if (!stowedRzField.isFocused()) stowedRzField.setText(fmtF(e[2]), false);
        }

        private void applyStowedFields() {
            Blueprint bp = workbench == null ? null : workbench.session().blueprint().orElse(null);
            String anchor = stowedAnchorDropdown == null ? "none" : stowedAnchorDropdown.getValue();
            if (anchor == null || "none".equals(anchor)) {
                sendStowedOp("", TransformData.IDENTITY);
                localStowedAnchor = "none";
                localStowedTransform = TransformData.IDENTITY;
                if (stowedPreviewActive()) {
                    refreshStowedPreviewObjects();
                }
                setStatus("已清除入鞘展示", false);
                return;
            }
            TransformData cur = bp == null ? TransformData.IDENTITY
                    : bp.manifest().stowed().map(com.morrow.glorymod.blueprint.BlueprintStowed::transform).orElse(TransformData.IDENTITY);
            float[] e = FormAnimSupport.quaternionToEulerDegrees(cur);
            float px = floatOr(stowedPxField, cur.px()), py = floatOr(stowedPyField, cur.py()), pz = floatOr(stowedPzField, cur.pz());
            float rx = floatOr(stowedRxField, e[0]), ry = floatOr(stowedRyField, e[1]), rz = floatOr(stowedRzField, e[2]);
            TransformData t = FormAnimSupport.fromEulerDegrees(px, py, pz, rx, ry, rz, 1f, 1f, 1f);
            if (!TransformData.isValid(t) || Math.abs(t.px()) > 4f || Math.abs(t.py()) > 4f || Math.abs(t.pz()) > 4f) {
                setStatus("! 入鞘姿态位置需在 ±4 米以内", true);
                return;
            }
            sendStowedOp(anchor, t);
            localStowedAnchor = anchor;
            localStowedTransform = t;
            stowedSyncKey = "";
            if (stowedPreviewActive()) {
                refreshStowedPreviewObjects();
                syncStowedGizmoFromLocal();
            }
            setStatus("入鞘展示已更新：" + com.morrow.glorymod.blueprint.BlueprintStowed.label(anchor), false);
        }

        private void clearStowed() {
            sendStowedOp("", TransformData.IDENTITY);
            localStowedAnchor = "none";
            localStowedTransform = TransformData.IDENTITY;
            stowedSyncKey = "";
            if (stowedPreviewActive()) {
                refreshStowedPreviewObjects();
                syncStowedGizmoFromLocal();
            }
            setStatus("已清除入鞘展示", false);
        }

        private void sendStowedOp(String anchor, TransformData t) {
            sendOp("set_stowed", obj("anchor", anchor == null ? "" : anchor,
                    "px", t.px(), "py", t.py(), "pz", t.pz(),
                    "qx", t.qx(), "qy", t.qy(), "qz", t.qz(), "qw", t.qw()), false);
        }

        private void syncHandPoseFieldsFromOffset(TransformData t) {
            if (handPxField == null || t == null) {
                return;
            }
            TransformData safe = WorkbenchSession.sanitizeHandPoseOffset(t);
            float[] e = FormAnimSupport.quaternionToEulerDegrees(safe);
            if (!handPxField.isFocused()) handPxField.setText(fmtF(safe.px()), false);
            if (!handPyField.isFocused()) handPyField.setText(fmtF(safe.py()), false);
            if (!handPzField.isFocused()) handPzField.setText(fmtF(safe.pz()), false);
            if (!handRxField.isFocused()) handRxField.setText(fmtF(e[0]), false);
            if (!handRyField.isFocused()) handRyField.setText(fmtF(e[1]), false);
            if (!handRzField.isFocused()) handRzField.setText(fmtF(e[2]), false);
        }

        /** 每帧同步手部 Gizmo 位置与缩放按钮可见性/模式禁用。 */
        private void tickScaleGizmoAndHandPose() {
            if (refineMode || stationMode == 1) {
                editor.getTransformGizmo().setEnabled(false);
                if (editor.gizmoBar.isDisplayed()) {
                    editor.gizmoBar.setDisplay(false);
                }
                editor.setTransformGizmoTarget(null);
                return;
            }
            editor.getTransformGizmo().setEnabled(true);
            if (!editor.gizmoBar.isDisplayed()) {
                editor.gizmoBar.setDisplay(true);
            }
            boolean fDisp = formsTabPage != null && formsTabPage.isDisplayed();
            if (handPoseMode && handPoseTabWasDisplayed && !fDisp) {
                exitHandPoseMode();
            }
            handPoseTabWasDisplayed = fDisp;
            // 非魔法部件变形动画禁用缩放；勾选“魔法部件”的部件在动画编辑中允许缩放
            PartState selForScale = selectedPart();
            boolean animMagicScale = animEditFormIndex >= 0 && selForScale != null && selForScale.allowFloating();
            boolean scaleBlocked = (animEditFormIndex >= 0 && !animMagicScale) || isHandPoseGizmoActive();
            if (scaleBlocked && editor.getTransformGizmoMode() == TransformGizmo.Mode.SCALE) {
                editor.setTransformGizmoMode(TransformGizmo.Mode.TRANSLATE);
            }
            boolean showScaleRow = animEditFormIndex >= 0 && animMagicScale;
            if (animScaleRow != null && animScaleRow.isDisplayed() != showScaleRow) {
                animScaleRow.setDisplay(showScaleRow);
            }
            if (scaleGizmoToggleEl == null && editor.gizmoBar.getChildren().size() > 2) {
                scaleGizmoToggleEl = editor.gizmoBar.getChildren().get(2);
            }
            if (scaleGizmoToggleEl != null && scaleGizmoToggleEl.isDisplayed() == scaleBlocked) {
                scaleGizmoToggleEl.setDisplay(!scaleBlocked);
            }
            if (isHandPoseGizmoActive()) {
                if (!isHandPoseDragging()) {
                    if (System.nanoTime() - lastHandPoseSentNanos > 400_000_000L) {
                        TransformData wsOff = workbench.session().handPoseOffset();
                        localHandPose = wsOff;
                        handArmObj.setPoseOffset(wsOff);
                    } else {
                        handArmObj.setPoseOffset(localHandPose);
                    }
                    syncHandGizmoTransformFromArm();
                }
                updateGizmoTarget();
            }
        }

        /** 每帧更新悬浮顶点高亮与编号提示，并在左键松开时兜底结束拖动（防止拖出窗口卡死）。 */
        private void tickVertexHoverAndDragSafety() {
            ModularUI mui = root.getModularUI();
            boolean uiDragActive = mui != null && mui.getDragHandler() != null
                    && mui.getDragHandler().isDragging()
                    && mui.getDragHandler().getDraggingObject() == SceneEditor.SCENE_OBJECT_DRAGGING;
            boolean anyDragging = false;
            for (PartSceneObject o : objects.values()) {
                if (o.isVertexDragging()) {
                    anyDragging = true;
                    if (!uiDragActive) {
                        o.finishVertexDrag();
                        o.setHoveredVertexIndex(-1);
                    } else {
                        o.setHoveredVertexIndex(o.hoveredVertexIndex());
                        PartMeshData dm = o.meshData();
                        if (dm != null && budgetInfoLabel != null) {
                            Vector3f sc = o.transform().localScale();
                            int b = BlueprintEdits.computeBudgetMb(dm, sc.x, sc.y, sc.z);
                            budgetInfoLabel.setText(String.format(Locale.ROOT, "体积预算  %d mb · 计算中", b));
                        }
                        continue;
                    }
                }
            }
            if (anyDragging) {
                return;
            }
            boolean cursorInScene = false;
            ModularUI hoverMui = root.getModularUI();
            if (hoverMui != null) {
                float mx = hoverMui.getLastMouseX() - editor.scene.getContentX();
                float my = hoverMui.getLastMouseY() - editor.scene.getContentY();
                cursorInScene = mx >= 0f && mx <= editor.scene.getContentWidth()
                        && my >= 0f && my <= editor.scene.getContentHeight();
            }
            boolean canHover = !refineMode && modalOverlay == null && showMeshHandles
                    && meshTabPage != null && meshTabPage.isDisplayed() && activeGame == GameKind.NONE
                    && cursorInScene && !editor.isCameraMoving() && !editor.getTransformGizmo().isDragging();
            String tip = null;
            String hitPart = null;
            int hitVertex = -1;
            if (canHover) {
                Ray ray = editor.getMouseRay().orElse(null);
                if (ray != null) {
                    for (PartSceneObject o : objects.values()) {
                        if (!o.wireframeVisible()) {
                            continue;
                        }
                        int vi = o.pickVertexWorld(ray);
                        if (vi >= 0 && o.meshData() != null && vi < o.meshData().vertices().size()) {
                            hitPart = o.partId();
                            hitVertex = vi;
                            float[] p = o.meshData().vertices().get(vi);
                            tip = String.format(Locale.ROOT, "顶点 #%d  (%.3f, %.3f, %.3f)  按住拖动", vi, p[0], p[1], p[2]);
                            break;
                        }
                    }
                }
            }
            for (PartSceneObject o : objects.values()) {
                o.setHoveredVertexIndex(o.partId().equals(hitPart) ? hitVertex : -1);
            }
            editor.vertexTip = tip;
        }

        private UIElement scaleGizmoToggleEl;
        private boolean spaceToggleRemoved;

        /** 移除 Gizmo 栏第 4 个“坐标系（本地/全局空间）”按钮，固定使用世界坐标轴，并缓存缩放按钮引用。 */
        private void stripGizmoSpaceButton() {
            List<UIElement> ch = editor.gizmoBar.getChildren();
            if (scaleGizmoToggleEl == null && ch.size() > 2) {
                scaleGizmoToggleEl = ch.get(2);
            }
            if (!spaceToggleRemoved) {
                spaceToggleRemoved = true;
                if (ch.size() > 3) {
                    editor.gizmoBar.removeChild(ch.get(3));
                }
            }
            editor.getTransformGizmo().setSpace(TransformGizmo.Space.GLOBAL);
        }

        /** 带屏幕空间悬浮文字提示的 SceneEditor：在光标旁绘制顶点编号与坐标（自动避开深度缓冲遮挡）。 */
        private static final class WorkbenchSceneEditor extends SceneEditor {
            String vertexTip;
            java.util.function.Supplier<Iterable<PartSceneObject>> vertexHandleObjects;
            java.util.function.BooleanSupplier vertexHandleGate;

            /** 网格页顶点优先：先在所有显示顶点手柄的部件里按射线距离选最近顶点，命中即直接开始拖动。 */
            @Override
            protected void onMouseDown(UIEvent event) {
                if (event.button == 0 && event.target == scene && vertexHandleGate != null
                        && vertexHandleGate.getAsBoolean() && vertexHandleObjects != null) {
                    Ray ray = getMouseRay().orElse(null);
                    if (ray != null) {
                        PartSceneObject bestObj = null;
                        int bestVi = -1;
                        double bestPerp = Double.POSITIVE_INFINITY;
                        double bestDepth = Double.POSITIVE_INFINITY;
                        for (PartSceneObject o : vertexHandleObjects.get()) {
                            if (o == null || !o.wireframeVisible() || o.meshData() == null) {
                                continue;
                            }
                            int vi = o.pickVertexWorld(ray);
                            if (vi < 0) {
                                continue;
                            }
                            double perp = o.vertexPerpDistance(vi, ray);
                            float[] lv = o.meshData().vertices().get(vi);
                            Vector3f vw = o.transform().localToWorldMatrix()
                                    .transformPosition(new Vector3f(lv[0], lv[1], lv[2]), new Vector3f());
                            double depth = new Vector3f(vw).sub(ray.startPos()).dot(new Vector3f(ray.getDirection()).normalize());
                            if (perp < bestPerp - 0.0015 || (Math.abs(perp - bestPerp) <= 0.0015 && depth < bestDepth)) {
                                bestPerp = perp;
                                bestDepth = depth;
                                bestObj = o;
                                bestVi = vi;
                            }
                        }
                        if (bestObj != null && bestObj.beginVertexDragAt(ray, bestVi)) {
                            startDrag(SCENE_OBJECT_DRAGGING, null);
                            event.stopPropagation();
                            return;
                        }
                    }
                }
                super.onMouseDown(event);
            }

            /**
             * 解析计算的“相机→屏幕光标”射线：不依赖深度缓冲读回的 lastHit（后者在 GUI 缩放/手柄透明绘制或光标刚移动时易偏），
             * 让 Gizmo、面拾取、顶点拾取与拖动统一使用与光标严格对应的射线。
             */
            @Override
            public Optional<Ray> getMouseRay() {
                var renderer = scene.getRenderer();
                ModularUI mui = getModularUI();
                if (renderer == null || mui == null) {
                    return super.getMouseRay();
                }
                float cw = scene.getContentWidth(), ch = scene.getContentHeight();
                if (cw <= 1f || ch <= 1f) {
                    return super.getMouseRay();
                }
                float mx = mui.getLastMouseX() - scene.getContentX();
                float my = mui.getLastMouseY() - scene.getContentY();
                float nx = mx / scene.getContentWidth();
                float ny = my / scene.getContentHeight();

                Vector3f eye = new Vector3f(renderer.getEyePos());
                Vector3f f = new Vector3f(renderer.getLookAt()).sub(eye);
                if (f.lengthSquared() < 1e-10f) {
                    return super.getMouseRay();
                }
                f.normalize();
                Vector3f worldUp = new Vector3f(renderer.getWorldUp());
                Vector3f r = new Vector3f(f).cross(worldUp);
                if (r.lengthSquared() < 1e-8f) {
                    r = new Vector3f(1f, 0f, 0f);
                }
                r.normalize();
                Vector3f u = new Vector3f(r).cross(f).normalize();
                float ndcX = nx * 2f - 1f;
                float ndcY = 1f - ny * 2f;

                if (renderer.isOrtho()) {
                    float halfH = renderer.getViewHalfHeight(1f);
                    float halfW = halfH * (scene.getContentWidth() / scene.getContentHeight());
                    Vector3f origin = new Vector3f(eye)
                            .add(new Vector3f(r).mul(ndcX * halfW))
                            .add(new Vector3f(u).mul(ndcY * halfH));
                    return Optional.of(Ray.create(origin, f, 1000f));
                }
                float tanHalf = (float) Math.tan(Math.toRadians(renderer.getFov() * 0.5));
                float aspect = scene.getContentWidth() / scene.getContentHeight();
                Vector3f dir = new Vector3f(f)
                        .add(new Vector3f(r).mul(ndcX * tanHalf * aspect))
                        .add(new Vector3f(u).mul(ndcY * tanHalf)).normalize();
                return Optional.of(Ray.create(eye, dir, 500f));
            }

            @Override
            public void drawBackgroundOverlay(GUIContext guiContext) {
                super.drawBackgroundOverlay(guiContext);
                if (vertexTip != null && !vertexTip.isEmpty()) {
                    Font font = guiContext.mc.font;
                    float maxX = scene.getContentX() + scene.getContentWidth() - font.width(vertexTip) - 8f;
                    float x = Math.max(scene.getContentX() + 4f, Math.min(maxX, (float) guiContext.localMouseX + 14f));
                    float y = Math.max(scene.getContentY() + 4f, (float) guiContext.localMouseY - 18f);
                    font.drawInBatch(vertexTip, x, y, 0xFFFFF4DE, true,
                            guiContext.graphics.pose().last().pose(), guiContext.graphics.bufferSource(),
                            Font.DisplayMode.SEE_THROUGH, 0xE8241A10, 0xF000F0);
                    guiContext.graphics.flush();
                }
            }
        }

        // ------------------------------------------------------------------ 变换

        private void onTransformChanged(String partId, PartSceneObject obj) {
            if (partId == null || !partId.equals(selectedId)) {
                return;
            }
            if (animEditFormIndex >= 0) {
                onAnimGizmoPose(obj);
                return;
            }
            long now = System.nanoTime();
            if (now - lastSentNanos >= SEND_INTERVAL_NANOS) {
                lastSentNanos = now;
                sendTransform(partId, obj);
            }
        }

        private void sendTransform(String partId, PartSceneObject obj) {
            TransformData data = readTransform(obj);
            if (TransformData.isValid(data)) {
                PacketDistributor.sendToServer(new C2SUpdatePartTransformPayload(partId, data));
            }
        }

        private boolean stowedPreviewActive() {
            return stowedPreview && stationMode == 0 && workbench != null;
        }

        private static com.morrow.glorymod.blueprint.BlueprintStowed stowedOf(WorkbenchSession ws) {
            if (ws == null || ws.blueprint().isEmpty()) {
                return null;
            }
            return ws.blueprint().get().manifest().stowed().orElse(null);
        }

        /** 入鞘预览姿态旋转（武器空间 → 预览世界）：绕 X 翻转 Y（身体模型 +Y 向下 → 世界 +Y 向上）· 挂点姿态 · 武器竖直绕 Z 180°。 */
        private static Quaternionf stowedPreviewRotation(com.morrow.glorymod.blueprint.BlueprintStowed st) {
            Quaternionf q = new Quaternionf().rotationX((float) Math.PI);
            if (st != null) {
                TransformData s = st.transform();
                q.mul(new Quaternionf(s.qx(), s.qy(), s.qz(), s.qw()).normalize());
            }
            q.mul(new Quaternionf().rotationZ((float) Math.PI));
            return q.normalize();
        }

        /** 身体模型局部空间的腰/背挂点偏移（与 StowedWeaponRenderer / SheathSocket 共用同一常量表）。 */
        private static float[] stowedAnchorOffset(String anchor) {
            return com.morrow.glorymod.weapon.SheathSocket.anchorOffset(anchor);
        }

        /** 入鞘预览中「武器包围盒中心」的世界相对坐标（未加场景 anchor）：颈部基准 1.55 + 翻转 Y 后的（挂点偏移 + stowed 平移）。 */
        private static Vector3f stowedPreviewOffset(com.morrow.glorymod.blueprint.BlueprintStowed st) {
            if (st == null) {
                return new Vector3f(0f, 1.55f, 0f);
            }
            TransformData s = st.transform();
            float[] ao = stowedAnchorOffset(st.anchor());
            // 身体模型局部空间（+Y 向下、-Z 向前）经绕 X 翻转 Y（x,-y,-z）映射到预览世界
            return new Vector3f(ao[0] + s.px(), 1.55f - ao[1] - s.py(), -ao[2] - s.pz());
        }

        private static String resolveStowedAnchorId(WorkbenchSession ws, List<PartState> parts) {
            String declared = ws == null ? null : ws.handAnchorPartId();
            if (declared != null && !declared.isEmpty()) {
                for (PartState p : parts) {
                    if (declared.equals(p.partId())) {
                        return declared;
                    }
                }
            }
            for (String slot : new String[]{"grip", "handle"}) {
                for (PartState p : parts) {
                    if (slot.equals(p.slot())) {
                        return p.partId();
                    }
                }
            }
            return parts.isEmpty() ? null : parts.get(0).partId();
        }

        private static Matrix4f partMatrix(TransformData t) {
            return new Matrix4f().translate(t.px(), t.py(), t.pz())
                    .rotate(new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize())
                    .scale(t.sx(), t.sy(), t.sz());
        }

        /**
         * 计算入鞘预览的整组变换矩阵 G（蓝图武器空间 → 预览世界相对场景 anchor），
         * 与 {@code WeaponBlueprintRenderer.renderStowed} 共用 {@link com.morrow.glorymod.weapon.SheathSocket}
         * （同一套锚点刚体对齐、包围盒居中、1.05/跨度归一化、stowed 姿态与腰/背挂点偏移），
         * 同时更新握点/拔出方向标记。
         */
        private void updateStowedPreviewMatrix(WorkbenchSession ws) {
            stowedPreviewMatrix = null;
            stowedPlacement = null;
            if (ws == null || ws.parts().isEmpty()) {
                return;
            }
            List<PartState> parts = ws.parts();
            java.util.Map<String, TransformData> transforms = new java.util.LinkedHashMap<>();
            for (PartState p : parts) {
                transforms.put(p.partId(), p.transform());
            }
            java.util.Set<String> sheathIds = com.morrow.glorymod.material.SheathRules.sheathPartIds(parts,
                    com.morrow.glorymod.material.SheathRules.coreSlotsForType(ws.weaponType()));
            com.morrow.glorymod.weapon.SheathSocket.BoundsLookup lookup = p -> {
                PartMeshData mesh = resolveMesh(ws, p.partId());
                float[] b = mesh != null ? mesh.bounds() : null;
                if (b == null || b.length < 6) {
                    PartSceneObject o = objects.get(p.partId());
                    if (o != null) {
                        b = o.localBounds();
                    }
                }
                return b;
            };
            com.morrow.glorymod.blueprint.BlueprintStowed st = previewStowed();
            com.morrow.glorymod.weapon.SheathSocket.Placement placement =
                    com.morrow.glorymod.weapon.SheathSocket.compute(parts, transforms, ws.handAnchorPartId(), st,
                            sheathIds, lookup);
            if (placement == null) {
                return;
            }
            stowedPlacement = placement;
            float[] ao = com.morrow.glorymod.weapon.SheathSocket.anchorOffset(st.anchor());
            Matrix4f g = new Matrix4f();
            g.translate(0f, 1.55f, 0f);
            g.rotate(new Quaternionf().rotationX((float) Math.PI));
            g.translate(ao[0], ao[1], ao[2]);
            g.mul(placement.poseMatrix());
            stowedPreviewMatrix = g;
            // G = 均匀缩放 × 旋转 × 平移；getNormalizedRotation 不会去除缩放（带缩放会得到错误四元数导致部件各自绕轴转偏、看起来断开），
            // 必须先按列长还原为纯旋转矩阵再取四元数。
            float scl = (float) Math.sqrt(g.m00() * g.m00() + g.m10() * g.m10() + g.m20() * g.m20());
            if (!(scl > 1e-5f) || !Float.isFinite(scl)) {
                scl = 1f;
            }
            stowedPreviewScale = scl;
            Matrix4f rotOnly = new Matrix4f(g).scale(1f / scl);
            stowedPreviewRotationQuat.set(rotOnly.getUnnormalizedRotation(new Quaternionf()).normalize());
            updateStowedSocketGuides(placement);
        }

        /** 更新入鞘预览中的握点块（青）与拔出方向条（橙，长度=拔刀行程）。 */
        private void updateStowedSocketGuides(com.morrow.glorymod.weapon.SheathSocket.Placement placement) {
            if (!stowedPreviewActive() || placement == null) {
                return;
            }
            ensureStowedSocketGuides();
            if (stowedGuideGrip == null || stowedGuideAxis == null) {
                return;
            }
            Vector3f gripBody = placement.gripPos();
            Vector3f drawBody = placement.drawDirection();
            // 身体局部空间（+Y 向下、-Z 向前）→ 预览世界（+Y 向上、+Z 为玩家正面）：绕 X 翻转 Y/Z 并抬到颈部基准 1.55
            Vector3f gripPv = new Vector3f(gripBody.x, 1.55f - gripBody.y, -gripBody.z);
            Vector3f dirPv = new Vector3f(drawBody.x, -drawBody.y, -drawBody.z);
            if (dirPv.lengthSquared() < 1e-8f) {
                dirPv.set(0f, 1f, 0f);
            }
            dirPv.normalize();
            Vector3f gripPos = new Vector3f(anchor.x + gripPv.x, anchor.y + gripPv.y, anchor.z + gripPv.z);
            Quaternionf gripRot = new Quaternionf().rotationX((float) Math.PI)
                    .mul(placement.gripRot()).normalize();
            stowedGuideGrip.transform().position(gripPos);
            stowedGuideGrip.transform().rotation(gripRot);
            stowedGuideGrip.transform().localScale(new Vector3f(1f, 1f, 1f));

            float len = Math.max(0.2f, Math.min(2.5f, placement.pullDistance()));
            Quaternionf axisRot = new Quaternionf()
                    .rotationTo(new Vector3f(0f, 1f, 0f), dirPv).normalize();
            stowedGuideAxis.transform().position(new Vector3f(gripPos).fma(len * 0.5f, dirPv));
            stowedGuideAxis.transform().rotation(axisRot);
            stowedGuideAxis.transform().localScale(new Vector3f(1f, len, 1f));
        }

        private void ensureStowedSocketGuides() {
            try {
                if (stowedGuideGrip == null) {
                    stowedGuideGrip = createSocketGuide("__socket_grip",
                            PartMeshData.cube(0.05f, 0.05f, 0.05f, ""), 0xE800E5FF);
                }
                if (stowedGuideAxis == null) {
                    stowedGuideAxis = createSocketGuide("__socket_axis",
                            PartMeshData.cube(0.022f, 1.0f, 0.022f, ""), 0xE8FF9F1C);
                }
            } catch (Throwable failure) {
                GloryForge.LOGGER.warn("[glory_forge] stowed socket guide failed: {}", failure.toString());
                stowedGuideGrip = null;
                stowedGuideAxis = null;
            }
        }

        private PartSceneObject createSocketGuide(String id, PartMeshData mesh, int argb) {
            PartState fake = new PartState(id, "sheath",
                    ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "standard_sheath"),
                    "", 100, List.of(), List.of(), TransformData.IDENTITY, false);
            PartSceneObject o = new PartSceneObject(fake, mesh);
            o.setSolidPreview(true, argb);
            o.transform().position(new Vector3f(anchor.x, anchor.y + 1f, anchor.z));
            o.transform().rotation(new Quaternionf());
            o.transform().localScale(new Vector3f(1f, 1f, 1f));
            editor.addSceneObject(o);
            return o;
        }

        private void toggleStowedPreview(boolean on) {
            stowedPreview = on && stationMode == 0 && workbench != null;
            if (stowedPreview) {
                exitHandPoseMode();
                initLocalStowedFromBlueprint();
            }
            if (stowedPreviewCheck != null) {
                updateCheckButton(stowedPreviewCheck, "预览入鞘状态（可拖动调整）", stowedPreview);
            }
            syncHandArmVisibility();
            refreshStowedPreviewObjects();
            if (stowedPreview) {
                syncStowedGizmoFromLocal();
                updateGizmoTarget();
                frameStowedPreview();
                String socketHint = stowedPlacement == null ? ""
                        : String.format(java.util.Locale.ROOT, "；青块=握点，橙条=拔出方向(行程≈%.2f)", stowedPlacement.pullDistance());
                setStatus("入鞘预览：半透明方块为人体参考；拖动 3D 操纵器可直接微调武器入鞘姿态（自动保存）" + socketHint, false);
            } else {
                editor.setTransformGizmoTarget(null);
                updateGizmoTarget();
                setStatus("已退出入鞘预览", false);
            }
        }

        /** 预览用当前入鞘姿态：优先本地正在拖动的值；未设置时预览默认左腰，方便直接拖到合适位置。 */
        private com.morrow.glorymod.blueprint.BlueprintStowed previewStowed() {
            String a = localStowedAnchor;
            if (a == null || a.isBlank() || "none".equals(a)) {
                a = com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT;
            }
            TransformData t = localStowedTransform == null ? TransformData.IDENTITY : localStowedTransform;
            return new com.morrow.glorymod.blueprint.BlueprintStowed(a, t);
        }

        private void initLocalStowedFromBlueprint() {
            Blueprint bp = currentBlueprint();
            var stOpt = bp == null ? java.util.Optional.<com.morrow.glorymod.blueprint.BlueprintStowed>empty()
                    : bp.manifest().stowed();
            if (stOpt.isPresent()) {
                localStowedAnchor = stOpt.get().anchor();
                localStowedTransform = stOpt.get().transform();
            } else {
                localStowedAnchor = com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT;
                localStowedTransform = TransformData.IDENTITY;
            }
        }

        private void syncStowedGizmoFromLocal() {
            if (!stowedPreviewActive()) {
                return;
            }
            com.morrow.glorymod.blueprint.BlueprintStowed st = previewStowed();
            Vector3f off = stowedPreviewOffset(st);
            Quaternionf rot = stowedPreviewRotation(st);
            stowedGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
            stowedGizmoTransform.position(new Vector3f(anchor.x + off.x, anchor.y + off.y, anchor.z + off.z));
            stowedGizmoTransform.rotation(rot);
            stowedGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
        }

        /** 3D 操纵器拖动/旋转整把武器的入鞘挂点姿态：只改挂点偏移与相对旋转（缩放恒 1），实时写字段并节流保存。 */
        private void onStowedGizmoChanged() {
            if (!stowedPreviewActive()) {
                return;
            }
            stowedGizmoTransform.localScale(new Vector3f(1f, 1f, 1f));
            Vector3f wPos = new Vector3f(stowedGizmoTransform.position());
            Quaternionf wRot = new Quaternionf(stowedGizmoTransform.rotation()).normalize();
            String a0 = localStowedAnchor;
            if (a0 == null || a0.isBlank() || "none".equals(a0)) {
                a0 = com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT;
            }
            float[] ao = stowedAnchorOffset(a0);
            float rx = wPos.x - anchor.x, ry = wPos.y - anchor.y, rz = wPos.z - anchor.z;
            float px = rx - ao[0];
            float py = 1.55f - ao[1] - ry;
            float pz = -ao[2] - rz;
            if (Math.abs(px) > 4f || Math.abs(py) > 4f || Math.abs(pz) > 4f) {
                return;
            }
            // 预览姿态 = Rx(180°) * qStowed * Rz(180°)；反解 qStowed = Rx * qPose * Rz（180° 旋转自逆）
            Quaternionf q = new Quaternionf().rotationX((float) Math.PI);
            q.mul(wRot);
            q.mul(new Quaternionf().rotationZ((float) Math.PI));
            q.normalize();
            TransformData next = new TransformData(r4(px), r4(py), r4(pz), q.x, q.y, q.z, q.w, 1f, 1f, 1f);
            if (!TransformData.isValid(next)) {
                return;
            }
            String a = localStowedAnchor;
            if (a == null || a.isBlank() || "none".equals(a)) {
                a = com.morrow.glorymod.blueprint.BlueprintStowed.WAIST_LEFT;
            }
            localStowedAnchor = a;
            localStowedTransform = next;
            syncStowedFieldTexts();
            refreshStowedPreviewObjects();
            long now = System.nanoTime();
            if (now - lastStowedSentNanos >= 120_000_000L) {
                lastStowedSentNanos = now;
                sendStowedOp(a, next);
            }
        }

        private static float r4(float v) {
            return Math.round(v * 10000f) / 10000f;
        }

        private void syncStowedFieldTexts() {
            if (stowedAnchorDropdown != null) {
                stowedAnchorDropdown.setValue(localStowedAnchor == null ? "none" : localStowedAnchor, false);
            }
            TransformData t = localStowedTransform == null ? TransformData.IDENTITY : localStowedTransform;
            float[] e = FormAnimSupport.quaternionToEulerDegrees(t);
            if (stowedPxField != null && !stowedPxField.isFocused()) stowedPxField.setText(fmtF(t.px()), false);
            if (stowedPyField != null && !stowedPyField.isFocused()) stowedPyField.setText(fmtF(t.py()), false);
            if (stowedPzField != null && !stowedPzField.isFocused()) stowedPzField.setText(fmtF(t.pz()), false);
            if (stowedRxField != null && !stowedRxField.isFocused()) stowedRxField.setText(fmtF(e[0]), false);
            if (stowedRyField != null && !stowedRyField.isFocused()) stowedRyField.setText(fmtF(e[1]), false);
            if (stowedRzField != null && !stowedRzField.isFocused()) stowedRzField.setText(fmtF(e[2]), false);
        }

        private void refreshStowedPreviewObjects() {
            if (workbench == null) {
                return;
            }
            WorkbenchSession ws = workbench.session();
            if (stowedPreviewActive()) {
                updateStowedPreviewMatrix(ws);
            } else {
                stowedPreviewMatrix = null;
            }
            for (PartState p : ws.parts()) {
                PartSceneObject o = objects.get(p.partId());
                if (o != null) {
                    applyTransform(o, transformForCurrentMode(ws, p));
                }
            }
            if (stowedPreviewActive()) {
                ensureStowedBodyGuide();
                if (!editor.getTransformGizmo().isDragging()) {
                    syncStowedGizmoFromLocal();
                }
            } else {
                removeStowedBodyGuide();
            }
        }

        private void ensureStowedBodyGuide() {
            try {
                if (stowedGuideLegs == null) {
                    stowedGuideLegs = createBodyGuide("__body_legs", 0.46f, 0.72f, 0.24f, 1.55f - 0.75f - 0.36f, 0f, 0x7090A4B8);
                }
                if (stowedGuideTorso == null) {
                    stowedGuideTorso = createBodyGuide("__body_torso", 0.5f, 0.75f, 0.25f, 1.55f - 0.375f, 0f, 0x7090A4B8);
                }
                if (stowedGuideHead == null) {
                    stowedGuideHead = createBodyGuide("__body_head", 0.46f, 0.46f, 0.46f, 1.55f + 0.23f, 0f, 0x7090A4B8);
                }
                // 正面标识：头部前侧亮色面罩 + 胸口前侧徽记（预览世界 +Z 为玩家正面；身体局部 -Z 向前经翻转 Y 得 +Z）
                if (stowedGuideVisor == null) {
                    stowedGuideVisor = createBodyGuide("__body_visor", 0.34f, 0.11f, 0.03f, 1.55f + 0.27f, 0.245f, 0xE8FFC857);
                }
                if (stowedGuideChestMark == null) {
                    stowedGuideChestMark = createBodyGuide("__body_front_mark", 0.24f, 0.20f, 0.03f, 1.55f - 0.30f, 0.14f, 0xE8FFB300);
                }
            } catch (Throwable failure) {
                GloryForge.LOGGER.warn("[glory_forge] stowed body guide failed: {}", failure.toString());
                removeStowedBodyGuide();
            }
        }

        private PartSceneObject createBodyGuide(String id, float w, float h, float d, float centerY, float zOffset, int argb) {
            PartMeshData mesh = PartMeshData.cube(w, h, d, "");
            // docs/67 修订：参考方块使用真实模板 id（此前传 null，在不可变模板表上 get(null) 抛 NPE 被 catch 吞掉，人形参考完全不显示）
            PartState fake = new PartState(id, "sheath", ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "standard_sheath"),
                    "", 100, List.of(), List.of(), TransformData.IDENTITY, false);
            PartSceneObject o = new PartSceneObject(fake, mesh);
            o.setSolidPreview(true, argb);
            o.transform().position(new Vector3f(anchor.x, anchor.y + centerY, anchor.z + zOffset));
            o.transform().rotation(new Quaternionf());
            o.transform().localScale(new Vector3f(1f, 1f, 1f));
            editor.addSceneObject(o);
            return o;
        }

        private boolean isStowedGuide(PartSceneObject obj) {
            return obj != null && (obj == stowedGuideTorso || obj == stowedGuideLegs || obj == stowedGuideHead
                    || obj == stowedGuideVisor || obj == stowedGuideChestMark
                    || obj == stowedGuideGrip || obj == stowedGuideAxis);
        }

        private void removeStowedBodyGuide() {
            for (PartSceneObject o : new PartSceneObject[]{stowedGuideTorso, stowedGuideLegs, stowedGuideHead,
                    stowedGuideVisor, stowedGuideChestMark, stowedGuideGrip, stowedGuideAxis}) {
                if (o != null) {
                    try { editor.removeSceneObject(o); } catch (Throwable ignored) {}
                }
            }
            stowedGuideTorso = null;
            stowedGuideLegs = null;
            stowedGuideHead = null;
            stowedGuideVisor = null;
            stowedGuideChestMark = null;
            stowedGuideGrip = null;
            stowedGuideAxis = null;
            stowedPlacement = null;
        }

        private void frameStowedPreview() {
            if (!stowedPreviewActive()) {
                return;
            }
            float cw = editor.scene.getContentWidth(), ch = editor.scene.getContentHeight();
            if (cw <= 2f || ch <= 2f) {
                return;
            }
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            boolean any = false;
            List<PartSceneObject> all = new ArrayList<>(objects.values());
            for (PartSceneObject g : new PartSceneObject[]{stowedGuideTorso, stowedGuideLegs, stowedGuideHead,
                    stowedGuideVisor, stowedGuideChestMark, stowedGuideGrip, stowedGuideAxis}) {
                if (g != null) all.add(g);
            }
            Vector3f tmp = new Vector3f();
            for (PartSceneObject obj : all) {
                float[] b = obj.localBounds();
                if (b == null || b.length < 6) continue;
                Matrix4f world = obj.transform().localToWorldMatrix();
                for (int i = 0; i < 8; i++) {
                    tmp.set((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]);
                    world.transformPosition(tmp);
                    minX = Math.min(minX, tmp.x); maxX = Math.max(maxX, tmp.x);
                    minY = Math.min(minY, tmp.y); maxY = Math.max(maxY, tmp.y);
                    minZ = Math.min(minZ, tmp.z); maxZ = Math.max(maxZ, tmp.z);
                }
                any = true;
            }
            if (!any) return;
            Vector3f center = new Vector3f((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f);
            float hx = (maxX - minX) * 0.5f, hy = (maxY - minY) * 0.5f, hz = (maxZ - minZ) * 0.5f;
            float radius = Math.max(0.05f, (float) Math.sqrt(hx * hx + hy * hy + hz * hz));
            float aspect = Math.max(0.35f, cw / ch);
            float tanHalf = (float) Math.tan(Math.toRadians(30.0));
            float zoom = clamp(Math.max(radius / tanHalf, radius / (tanHalf * aspect)) * 1.16f, 0.6f, 64f);
            editor.scene.setCenter(center);
            editor.scene.setCameraYawAndPitch(-135f, 32f);
            editor.scene.setZoom(zoom);
        }

        private void applyTransform(PartSceneObject obj, TransformData t) {
            if (stowedPreviewActive() && obj != null && !isStowedGuide(obj)) {
                if (stowedPreviewMatrix == null && workbench != null) {
                    updateStowedPreviewMatrix(workbench.session());
                }
                Matrix4f g = stowedPreviewMatrix;
                if (g != null) {
                    Vector3f pos = g.transformPosition(new Vector3f(t.px(), t.py(), t.pz()), new Vector3f());
                    Quaternionf rot = new Quaternionf(stowedPreviewRotationQuat)
                            .mul(new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize()).normalize();
                    float scl = stowedPreviewScale;
                    obj.transform().position(new Vector3f(anchor.x + pos.x, anchor.y + pos.y, anchor.z + pos.z));
                    obj.transform().rotation(rot);
                    obj.transform().localScale(new Vector3f(t.sx() * scl, t.sy() * scl, t.sz() * scl));
                    return;
                }
            }
            obj.transform().position(new Vector3f(anchor.x + t.px(), anchor.y + t.py(), anchor.z + t.pz()));
            obj.transform().rotation(new Quaternionf(t.qx(), t.qy(), t.qz(), t.qw()).normalize());
            obj.transform().localScale(new Vector3f(t.sx(), t.sy(), t.sz()));
        }

        private TransformData readTransform(PartSceneObject obj) {
            Vector3f pos = obj.transform().position();
            Quaternionf rot = obj.transform().rotation();
            Vector3f scale = obj.transform().localScale();
            return new TransformData(
                    pos.x - anchor.x, pos.y - anchor.y, pos.z - anchor.z,
                    rot.x, rot.y, rot.z, rot.w,
                    scale.x, scale.y, scale.z);
        }

        // ------------------------------------------------------------------ 网络与撤销

        private Blueprint currentBlueprint() {
            return workbench.session().blueprint().orElse(null);
        }

        private PartMeshData currentMesh(String partId) {
            if (partId == null) {
                return null;
            }
            if (!currentMeshes.containsKey(partId)) {
                currentMeshes.put(partId, resolveMesh(workbench.session(), partId));
            }
            return currentMeshes.get(partId);
        }

        private static PartMeshData resolveMesh(WorkbenchSession ws, String partId) {
            return ws.blueprint().flatMap(bp -> BlueprintEdits.partMesh(bp, partId)).orElse(null);
        }

        private void sendMeshOp(String op, JsonObject args) {
            if (selectedId == null) {
                setStatus("! 请先选中一个部件", true);
                return;
            }
            args.addProperty("partId", selectedId);
            sendOp(op, args, true);
        }

        private void sendOp(String op, JsonObject args, boolean pushUndo) {
            if (pushUndo) {
                pushUndoSnapshot();
            }
            PacketDistributor.sendToServer(new C2SBlueprintOpPayload(op, args.toString()));
        }

        private void pushUndoSnapshot() {
            Blueprint bp = currentBlueprint();
            if (bp == null) {
                return;
            }
            try {
                String json = BlueprintIO.toJsonString(bp);
                undoStack.addFirst(json);
                while (undoStack.size() > MAX_HISTORY) {
                    undoStack.removeLast();
                }
                redoStack.clear();
            } catch (BlueprintException e) {
                GloryForge.LOGGER.warn("Failed to push undo snapshot: {}", e.getMessage());
            }
        }

        private void doUndo() {
            if (undoStack.isEmpty()) {
                setStatus("没有可撤销的操作", false);
                return;
            }
            String snap = undoStack.pollFirst();
            Blueprint cur = currentBlueprint();
            if (cur != null) {
                try {
                    redoStack.addFirst(BlueprintIO.toJsonString(cur));
                } catch (BlueprintException ignored) {
                }
            }
            PacketDistributor.sendToServer(new C2SBlueprintOpPayload("restore_snapshot", obj("snapshot", snap).toString()));
        }

        private void doRedo() {
            if (redoStack.isEmpty()) {
                setStatus("没有可重做的操作", false);
                return;
            }
            String snap = redoStack.pollFirst();
            Blueprint cur = currentBlueprint();
            if (cur != null) {
                try {
                    undoStack.addFirst(BlueprintIO.toJsonString(cur));
                } catch (BlueprintException ignored) {
                }
            }
            PacketDistributor.sendToServer(new C2SBlueprintOpPayload("restore_snapshot", obj("snapshot", snap).toString()));
        }

        private static String localizeNoticeDetail(String detail) {
            if (detail == null || detail.isEmpty()) {
                return "";
            }
            String d = detail.trim();
            try {
                return com.morrow.glorymod.blueprint.BlueprintIssueText.codeName(
                        com.morrow.glorymod.blueprint.BlueprintError.valueOf(d));
            } catch (IllegalArgumentException ignored) {
            }
            if (d.startsWith("unknown_weapon_type:")) {
                return "未知武器类型 " + d.substring("unknown_weapon_type:".length());
            }
            if (d.startsWith("missing=")) {
                // 服务端缺料明细：missing=命名空间:物品,需要,持有;...（由客户端按本地语言显示物品名）
                List<String> parts = new ArrayList<>();
                for (String seg : d.substring("missing=".length()).split(";")) {
                    String[] f = seg.split(",");
                    if (f.length < 3) continue;
                    ResourceLocation id = ResourceLocation.tryParse(f[0]);
                    if (id == null) continue;
                    var it = BuiltInRegistries.ITEM.get(id);
                    String nm = it != null && it != Items.AIR
                            ? Component.translatable(it.getDescriptionId()).getString() : f[0];
                    try {
                        int need = Integer.parseInt(f[1].trim());
                        int have = Integer.parseInt(f[2].trim());
                        parts.add(nm + " 需要 " + need + "（持有 " + have + "，缺 " + Math.max(0, need - have) + "）");
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (!parts.isEmpty()) return String.join("；", parts);
            }
            return switch (d) {
                case "size_limit" -> "蓝图文件过大";
                case "too_many_parts" -> "部件数量过多";
                case "invalid_json" -> "JSON 格式错误";
                case "invalid_library_json" -> "本地蓝图文件无效";
                case "base64" -> "Base64 数据无效";
                case "snapshot" -> "快照数据无效";
                case "rename_part" -> "重命名部件失败";
                case "not_design_table" -> "拓本只能在蓝图绘制台进行";
                case "not_weapon" -> "主手没有可拓本的武器";
                case "no_mesh_data" -> "这把武器没有内嵌 3D 模型数据";
                case "no_parts" -> "这把武器没有部件数据";
                case "missing_mesh" -> "缺少部件网格数据";
                case "invalid_mesh" -> "部件网格数据无效";
                case "invalid_part" -> "部件数据无效";
                case "too_large" -> "蓝图超过体积上限";
                case "invalid_blueprint" -> "生成的蓝图未通过校验";
                case "unknown_base" -> "剑胚不存在或不适用于该武器类型";
                default -> d;
            };
        }

        private void showNotice(S2CNoticePayload payload) {
            String base = Component.translatable(payload.messageKey()).getString();
            String detail = localizeNoticeDetail(payload.detail());
            String text = detail.isEmpty() ? base : base + "（" + detail + "）";
            if (activeGame == GameKind.MAZE && ("glory_forge.msg.maze_failed".equals(payload.messageKey())
                    || "glory_forge.msg.maze_expired".equals(payload.messageKey()))) {
                closeModal();
            } else if (activeGame == GameKind.POLISH
                    && "glory_forge.msg.polish_expired".equals(payload.messageKey())) {
                closeModal();
            }
            if (payload.error() && Minecraft.getInstance().screen instanceof CraftScreen) {
                // 失败提示必须可见：工艺叠层会遮住底部状态栏，出错时先关闭叠层再显示原因（docs/60 M4 修正）
                Minecraft.getInstance().popGuiLayer();
            }
            setStatus((payload.error() ? "! " : "+ ") + text, payload.error());
            recordCraftLog(text, payload.error());
            if (payload.error() && "glory_forge.msg.not_enough_items".equals(payload.messageKey()) && !refineMode) {
                // 缺料必须有醒目交代：关闭锤击/工艺叠层，并弹出缺料清单（只有提示音+底部小字容易被玩家忽略）
                if (Minecraft.getInstance().screen instanceof CraftScreen) {
                    Minecraft.getInstance().popGuiLayer();
                }
                List<MissingMaterial> missing = missingMaterials(workbench == null ? null : workbench.session());
                if (!missing.isEmpty()) {
                    openShortageDialog(missing);
                }
            }
            if (refineMode) {
                lastRefineStackSig = "";
                refreshRefineAll();
            } else {
                refreshInspector(workbench.session(), currentBlueprint());
            }
        }

        private void setStatus(String text, boolean error) {
            // 状态栏只展示正文，不显示程序式 "+ " / "! " 前缀
            String clean = text == null ? "" : text;
            if (clean.startsWith("! ") || clean.startsWith("+ ")) {
                clean = clean.substring(2);
            }
            statusLabel.setText(Component.literal(clean));
            statusLabel.textStyle(t -> t.textColor(error ? 0xFFB5452F : 0xFF4E3D28));
            statusLabel.setOverflowVisible(false);
        }

        // ------------------------------------------------------------------ 蓝图 I/O 对话框

        private File blueprintDir() {
            File dir = new File(Minecraft.getInstance().gameDirectory, "blueprints");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            return dir;
        }

        /** 从游戏内打开蓝图文件夹（游戏目录下 blueprints/，与蓝图库自动保存、选择蓝图列表和导入导出目录一致）。 */
        private void openBlueprintFolder() {
            File dir = blueprintDir();
            String path = dir.getAbsolutePath();
            boolean ok = false;
            try {
                if (java.awt.Desktop.isDesktopSupported()
                        && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                    java.awt.Desktop.getDesktop().open(dir);
                    ok = true;
                }
            } catch (Throwable ignored) {
            }
            if (!ok) {
                try {
                    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
                    ProcessBuilder pb;
                    if (os.contains("win")) {
                        pb = new ProcessBuilder("explorer.exe", path);
                    } else if (os.contains("mac")) {
                        pb = new ProcessBuilder("open", path);
                    } else {
                        pb = new ProcessBuilder("xdg-open", path);
                    }
                    pb.start();
                    ok = true;
                } catch (Throwable ignored) {
                }
            }
            if (ok) {
                setStatus("+ 已打开蓝图文件夹：" + path, false);
            } else {
                setStatus("! 无法打开文件夹，请手动访问：" + path, true);
            }
        }

        /** docs/60 M1：把主手成品 3D 武器拓本成蓝图（消耗武器，不返还；蓝图记录模型/部件/材料/形态/握姿）。 */
        private void openLithographDialog() {
            var player = Minecraft.getInstance().player;
            ItemStack hand = player == null ? ItemStack.EMPTY : player.getMainHandItem();
            String name = hand.isEmpty() ? "" : hand.getHoverName().getString();
            var wm = hand.get(ModDataComponents.WEAPON_MESHES.get());
            var prog = hand.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            boolean valid = !hand.isEmpty() && hand.getItem() == com.morrow.glorymod.registry.ModItems.MODULAR_WEAPON.get()
                    && wm != null && !wm.meshes().isEmpty() && prog != null && !prog.parts().isEmpty();
            FittedDialog d = baseDialog("武器拓本", 300f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            if (valid) {
                int fillCount = 0;
                for (PartState p : prog.parts()) {
                    fillCount += p.fills() == null ? 0 : p.fills().size();
                }
                box.addChildren(
                        fixedLabel("主手武器：" + name, 12f, COL_TEXT),
                        wrapLabel("部件 " + prog.parts().size() + " 个 · 内嵌网格 " + wm.meshes().size()
                                + " 份 · 材料填充 " + fillCount + " 条", COL_DIM),
                        wrapLabel("拓本会把模型、部件、材料/体积、形态与握姿写入蓝图。", COL_DIM),
                        wrapLabel("此武器会被消耗且不返还；打磨/铭文/宝石需在成品上重新精修。", 0xFFFF9A8C));
            } else {
                box.addChildren(
                        wrapLabel("主手需持有一把带 3D 模型数据的成品武器（战利品橙武或银武）。", 0xFFFF9A8C),
                        fixedLabel("当前主手：" + (name.isEmpty() ? "空手" : name), 12f, COL_DIM));
            }
            d.addContent(box);
            d.setBodyHeight(valid ? 92f : 46f);
            if (valid) {
                addDialogButtons(d, "拓本", () -> {
                    PacketDistributor.sendToServer(new C2SBlueprintOpPayload("lithograph_weapon", "{}"));
                    setStatus("正在拓本…", false);
                    return true;
                });
            } else {
                addSingleCloseButton(d, "关闭");
            }
            d.show(root);
        }

        /** docs/60 M6：扫描 glory_import/ 的 .obj 列表并选择导入（替换当前选中部件网格）。 */
        private void openImportModelDialog() {
            if (selectedId == null || workbench == null || workbench.session().part(selectedId) == null) {
                setStatus("! 请先在 3D 视图或左栏选中要导入模型的部件", true);
                return;
            }
            java.nio.file.Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("glory_import");
            List<java.nio.file.Path> objs = new ArrayList<>();
            try {
                Files.createDirectories(dir);
                try (var stream = Files.list(dir)) {
                    stream.filter(java.nio.file.Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".obj"))
                            .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                            .forEach(objs::add);
                }
            } catch (Throwable t) {
                setStatus("! 无法读取 glory_import 目录：" + t.getMessage(), true);
                return;
            }
            FittedDialog d = baseDialog("导入模型 · OBJ", 420f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(wrapLabel("目录：" + dir.toString(), COL_DIM));
            float targetLen = floatOr(importLengthField, 0.6f);
            box.addChild(wrapLabel("当前部件：" + selectedId + " · 目标最长边 " + fmtF(targetLen)
                    + " m；同名 .png 自动内嵌为贴图（外观：" + (importTintFromMaterial ? "自带贴图 + 材料色调" : "仅自带贴图（换材不变色）")
                    + "；超限会自动缩放）。", COL_DIM));
            int shown = 0;
            for (java.nio.file.Path obj : objs) {
                if (shown >= 12) {
                    box.addChild(wrapLabel("… 还有 " + (objs.size() - shown) + " 个文件，请精简目录或用「刷新」查看", COL_DIM));
                    break;
                }
                String fn = obj.getFileName().toString();
                String base = fn.substring(0, fn.length() - 4);
                boolean hasPng = Files.isRegularFile(obj.resolveSibling(base + ".png"));
                String label = fn.length() > 34 ? fn.substring(0, 31) + "..." : fn;
                Button btn = flexButton(label + (hasPng ? "  [贴图]" : ""), 10f, () -> {
                    d.close();
                    importObjFile(obj, floatOr(importLengthField, 0.6f), importTintFromMaterial);
                });
                btn.layout(l -> l.height(20f).minWidth(0f).flexShrink(0f));
                box.addChild(btn);
                shown++;
            }
            if (objs.isEmpty()) {
                box.addChild(wrapLabel("glory_import/ 中暂无 .obj 文件：把模型与同名 .png 放进去后重新打开此窗口。", COL_DIM));
            }
            UIElement btnRow = row(22f, 4f);
            btnRow.addChildren(flexButton("刷新", 60f, () -> {
                d.close();
                openImportModelDialog();
            }), flexButton(importTintFromMaterial ? "外观：贴图+材料色" : "外观：仅贴图", 118f, () -> {
                importTintFromMaterial = !importTintFromMaterial;
                d.close();
                openImportModelDialog();
            }));
            box.addChild(btnRow);
            d.addContent(box);
            d.setBodyHeight(96f + Math.max(1, shown) * 22f + (objs.size() > 12 ? 16f : 0f));
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void importObjFile(java.nio.file.Path objFile, float targetLength, boolean tintFromMaterial) {
            try {
                if (objFile == null || !Files.isRegularFile(objFile)) {
                    setStatus("! 找不到模型文件", true);
                    return;
                }
                String fn = objFile.getFileName().toString();
                String base = fn.toLowerCase(Locale.ROOT).endsWith(".obj") ? fn.substring(0, fn.length() - 4) : fn;
                long size = Files.size(objFile);
                if (size > ObjImporter.MAX_OBJ_CHARS) {
                    setStatus("! OBJ 文件过大（上限 " + (ObjImporter.MAX_OBJ_CHARS / 1024) + " KB），请减面后重试", true);
                    return;
                }
                String objText = Files.readString(objFile, java.nio.charset.StandardCharsets.UTF_8);
                byte[] png = null;
                java.nio.file.Path pngPath = objFile.resolveSibling(base + ".png");
                if (Files.isRegularFile(pngPath)) {
                    png = ObjImporter.fitPng(Files.readAllBytes(pngPath));
                    if (png != null && png.length > PartMeshData.MAX_TEXTURE_BYTES) {
                        setStatus("! PNG 贴图压缩后仍超过 64KB，请降到 256px 以内", true);
                        return;
                    }
                }
                ObjImporter.Result check = ObjImporter.importMesh(objText, png, targetLength, tintFromMaterial);
                if (!check.ok()) {
                    setStatus("! 导入失败：" + importErrorText(check.error()), true);
                    return;
                }
                String b64 = png == null ? "" : java.util.Base64.getEncoder().encodeToString(png);
                sendOp("import_mesh", obj("partId", selectedId, "obj", objText, "pngBase64", b64,
                        "targetLength", targetLength, "tintFromMaterial", tintFromMaterial), true);
                setStatus("+ 已提交导入：" + fn + (png != null ? "（含内嵌贴图）" : "（无贴图，按材料染色）"), false);
            } catch (Throwable t) {
                setStatus("! 读取模型失败：" + t.getMessage(), true);
            }
        }

        private static String importErrorText(String code) {
            if (code == null) {
                return "未知错误";
            }
            return switch (code) {
                case "empty_obj" -> "OBJ 内容为空或没有可用的面";
                case "obj_too_large" -> "OBJ 文件过大";
                case "bad_vertex", "bad_uv", "bad_face_index", "bad_uv_index" -> "OBJ 顶点/UV/面索引格式错误";
                case "face_too_few_vertices" -> "面顶点数不足 3";
                case "too_many_vertices" -> "顶点数超过上限 " + PartMeshData.MAX_VERTICES;
                case "too_many_faces" -> "面数超过上限 " + PartMeshData.MAX_FACES;
                case "degenerate_mesh" -> "模型退化（没有有效面积的面）";
                case "texture_not_png" -> "贴图不是有效 PNG";
                case "texture_too_large" -> "PNG 超过 64KB";
                case "texture_dimensions" -> "PNG 尺寸超过 256×256";
                case "texture_invalid" -> "PNG 头信息无效";
                case "mesh_too_large" -> "模型尺寸超出范围";
                case "invalid_mesh" -> "生成的网格未通过校验";
                default -> code;
            };
        }

        private void openNewBlueprintDialog() {
            FittedDialog d = baseDialog("新建蓝图", 260f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            TextField nameField = field("我的图纸", false);
            nameField.layout(l -> l.widthPercent(100).height(20f).flexShrink(0f));
            ResourceLocation curType = weaponTypeBar != null && weaponTypeBar.getValue() != null
                    ? weaponTypeBar.getValue() : workbench.session().weaponType();
            box.addChildren(fixedLabel("名称", 13f, COL_DIM), nameField);
            d.addContent(box);
            d.setBodyHeight(40f);
            addDialogButtons(d, "创建", () -> {
                String name = nameField.getText().trim();
                ResourceLocation wt = weaponTypeBar != null && weaponTypeBar.getValue() != null
                        ? weaponTypeBar.getValue() : workbench.session().weaponType();
                if (name.isEmpty() || wt == null) {
                    setStatus("! 请填写图纸名称并在左侧选好武器类型", true);
                    return false;
                }
                undoStack.clear();
                redoStack.clear();
                PacketDistributor.sendToServer(new C2SBlueprintOpPayload("create",
                        obj("name", name, "weaponType", wt.toString()).toString()));
                setStatus("已新建蓝图：" + weaponTypeLabel(wt), false);
                return true;
            });
            d.show(root);
        }

        /** docs/60 M2（修订）：组装阶段选择本次锻造的剑胚（写入会话，不写入蓝图；同一蓝图可换不同剑胚）。 */
        private void openBaseDialog() {
            WorkbenchSession ws = workbench == null ? null : workbench.session();
            if (ws == null) {
                return;
            }
            ResourceLocation type = ws.weaponType();
            List<Map.Entry<ResourceLocation, com.morrow.glorymod.config.data.WeaponBaseDef>> bases =
                    com.morrow.glorymod.blueprint.WeaponBaseRules.availableFor(type);
            var curBase = com.morrow.glorymod.blueprint.WeaponBaseRules.resolveSelected(ws.baseId(), type);
            FittedDialog d = baseDialog("选择剑胚", 340f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(fixedLabel("当前：" + (curBase == null ? "无（不使用剑胚）" : curBase.displayName()), 12f, COL_TEXT));
            box.addChild(wrapLabel("剑胚只在锻造结算时生效：底料计入属性并正常消耗材料，另带工艺系数；不写入蓝图，同一蓝图可换不同剑胚反复锻造。", COL_DIM));

            java.util.function.BiConsumer<String, String> addOption = (label, baseId) -> {
                Button btn = new Button();
                styleContainedButton(btn, 8.5f);
                btn.setText(Component.literal(label));
                btn.layout(l -> {
                    l.widthPercent(100);
                    l.height(19f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                btn.setOnClick(e -> {
                    sendOp("set_base", obj("baseId", baseId), false);
                    d.close();
                });
                box.addChild(btn);
            };
            addOption.accept((curBase == null ? "✓ " : "") + "无剑胚（无底料 / 无工艺加成）", "");
            for (var e : bases) {
                var def = e.getValue();
                double eff = com.morrow.glorymod.blueprint.WeaponBaseRules.clampEfficiency(def.efficiency());
                int baseMb = 0;
                for (var f : def.baseFills()) {
                    if (f != null && f.volumeMb() > 0) baseMb += f.volumeMb();
                }
                int extra = com.morrow.glorymod.blueprint.WeaponBaseRules.clampExtraBudget(def.extraBudgetMb());
                String label = (curBase == def ? "✓ " : "") + def.displayName()
                        + "  工艺+" + Math.round((eff - 1.0) * 100) + "%"
                        + "  底料" + baseMb + "mb"
                        + "  额外预算" + extra + "mb";
                addOption.accept(label, e.getKey().toString());
            }
            if (bases.isEmpty()) {
                box.addChild(wrapLabel("当前武器类型暂无可用剑胚（可在数据包 glory/weapon_bases 添加）。", COL_DIM));
            }
            d.addContent(box);
            d.setBodyHeight(64f + (bases.size() + 1) * 22f + (bases.isEmpty() ? 20f : 0f));
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void openRenameBlueprintDialog() {
            Blueprint bp = currentBlueprint();
            String initial = bp != null ? bp.manifest().name() : "蓝图";
            Dialog d = Dialog.stringEditorDialog("重命名蓝图", initial, s -> !s.isBlank() && s.length() <= 64, name -> {
                sendOp("rename_blueprint", obj("name", name.trim()), true);
            });
            fitDialogToScreen(d);
            d.style(s -> s.zIndex(300));
            d.show(root);
        }

        /** 新建部件自动分配槽位：优先当前武器类型的空余核心槽位，其次其它合法槽位（不再在表单中手动设定槽位）。 */
        private String pickDefaultNewPartSlot(WorkbenchSession ws) {
            com.morrow.glorymod.config.data.WeaponTypeDef wt = ws != null
                    ? com.morrow.glorymod.config.data.GloryData.weaponType(ws.weaponType()) : null;
            java.util.LinkedHashSet<String> order = new java.util.LinkedHashSet<>();
            if (wt != null) {
                order.addAll(wt.effectiveCoreSlots());
                // 第二个部件优先握柄（浮空基准/手持锚点），再分配其余槽位（刀鞘排最后，避免默认新建自动成鞘）
                order.add("grip");
                order.addAll(wt.effectiveSlots());
            }
            if (order.isEmpty()) {
                order.addAll(List.of("blade", "grip"));
            }
            Set<String> used = new HashSet<>();
            if (ws != null) {
                for (PartState ps : ws.parts()) {
                    if (ps.slot() != null) used.add(ps.slot());
                }
            }
            for (String sl : order) {
                if (!used.contains(sl) && BlueprintEdits.isValidSlot(sl)
                        && BlueprintEdits.findTemplateForSlot(sl) != null) {
                    return sl;
                }
            }
            for (String sl : order) {
                if (BlueprintEdits.isValidSlot(sl) && BlueprintEdits.findTemplateForSlot(sl) != null) {
                    return sl;
                }
            }
            return "blade";
        }

        /** 新建部件可选槽位：按当前武器类型顺序（核心→握柄→其余），排除已被占用的核心槽位与无模板的槽位。 */
        private List<String> slotsForNewPart(WorkbenchSession ws) {
            com.morrow.glorymod.config.data.WeaponTypeDef wt = ws != null
                    ? com.morrow.glorymod.config.data.GloryData.weaponType(ws.weaponType()) : null;
            java.util.LinkedHashSet<String> order = new java.util.LinkedHashSet<>();
            if (wt != null) {
                order.addAll(wt.effectiveCoreSlots());
                order.add("grip");
                order.addAll(wt.effectiveSlots());
            } else {
                order.addAll(List.of("blade", "grip"));
            }
            Set<String> core = new HashSet<>();
            if (wt != null) {
                core.addAll(wt.effectiveCoreSlots());
            }
            Set<String> occupiedCore = new HashSet<>();
            if (ws != null) {
                for (PartState ps : ws.parts()) {
                    if (ps.slot() != null && core.contains(ps.slot())) {
                        occupiedCore.add(ps.slot());
                    }
                }
            }
            List<String> out = new ArrayList<>();
            for (String sl : order) {
                if (!BlueprintEdits.isValidSlot(sl) || BlueprintEdits.findTemplateForSlot(sl) == null) {
                    continue;
                }
                if (core.contains(sl) && occupiedCore.contains(sl)) {
                    continue; // 核心槽位只允许一个部件，已占用则不可再选
                }
                out.add(sl);
            }
            if (out.isEmpty()) {
                out.add(pickDefaultNewPartSlot(ws));
            }
            return out;
        }

        private void openAddPartDialog(String presetParent) {
            openAddPartDialog(presetParent, null);
        }

        private void openAddPartDialog(String presetParent, String presetSlot) {
            FittedDialog d = baseDialog(presetParent != null ? "新建子部件" : "新建部件", 320f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            String suggestedId = uniquePartId("part");
            TextField idField = field(suggestedId, false);
            idField.layout(l -> l.widthPercent(100).height(19f).flexShrink(0f).marginVertical(1f));

            // ---------------- 槽位选择（默认自动选当前武器类型的首个空闲槽位） ----------------
            WorkbenchSession addWs = workbench.session();
            List<String> slotOpts = new ArrayList<>(slotsForNewPart(addWs));
            String defaultSlot = pickDefaultNewPartSlot(addWs);
            String initialSlot = presetSlot != null && slotOpts.contains(presetSlot) ? presetSlot
                    : (slotOpts.contains(defaultSlot) ? defaultSlot : slotOpts.get(0));
            final boolean[] slotOpen = {false};
            final Runnable[] refresh = new Runnable[1];
            InlineDropdown<String> slotSel = new InlineDropdown<>(slotOpts, initialSlot,
                    sl -> Component.literal(sl == null ? "" : (slotLabel(sl).equals(sl) ? sl : slotLabel(sl) + "  " + sl)),
                    null,
                    openNow -> {
                        slotOpen[0] = openNow;
                        if (refresh[0] != null) {
                            refresh[0].run();
                        }
                    });
            slotSel.root.layout(l -> l.widthPercent(100f));
            Label slotSelectLabel = fixedLabel("槽位", 13f, COL_DIM);
            UIElement slotBlock = column(2f);
            slotBlock.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            slotBlock.addChildren(slotSelectLabel, slotSel.root);

            // ---------------- 形状选择（类似 Blockbench 基础几何体） ----------------
            final PartShape[] curShape = {PartShape.CUBE};
            final boolean[] shapeOpen = {false};
            InlineDropdown<PartShape> shapeSel = new InlineDropdown<>(List.of(PartShape.values()), PartShape.CUBE,
                    sh -> Component.literal(sh == null ? "" : sh.label()),
                    sh -> {
                        curShape[0] = sh;
                        if (refresh[0] != null) {
                            refresh[0].run();
                        }
                    },
                    openNow -> {
                        shapeOpen[0] = openNow;
                        if (refresh[0] != null) {
                            refresh[0].run();
                        }
                    });
            shapeSel.root.layout(l -> l.widthPercent(100f));
            Label shapeLabel = fixedLabel("形状", 13f, COL_DIM);
            UIElement shapeBlock = column(2f);
            shapeBlock.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            shapeBlock.addChildren(shapeLabel, shapeSel.root);

            // ---------------- 方形：初始体积（仅方形显示） ----------------
            TextField budgetF = field("288", false);
            budgetF.setNumbersOnlyInt(1, BlueprintEdits.MAX_BUDGET_MB);
            budgetF.layout(l -> l.width(96f).height(19f).flexShrink(0f).marginVertical(1f).marginHorizontal(2f));
            flexibleWidth(budgetF, 96f);
            UIElement budgetRow = row(22f, 4f);
            budgetRow.layout(l -> l.widthPercent(100f).height(22f).minWidth(0f).flexShrink(0f));
            budgetRow.addChildren(budgetF,
                    compactButton("144", 34f, () -> budgetF.setText("144", false)),
                    compactButton("288", 34f, () -> budgetF.setText("288", false)),
                    compactButton("432", 34f, () -> budgetF.setText("432", false)),
                    compactButton("576", 40f, () -> budgetF.setText("576", false)));
            Label budgetLabel = fixedLabel("初始体积 mb", 13f, COL_DIM);
            UIElement budgetBlock = column(2f);
            budgetBlock.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            budgetBlock.addChildren(budgetLabel, budgetRow);

            // ---------------- 尺寸（方形 / 斜角方形 / 棱锥 / 平面） ----------------
            TextField wF = shapeFloatField(PartShapeParams.DEFAULT_SIZE);
            TextField hF = shapeFloatField(PartShapeParams.DEFAULT_SIZE);
            TextField dF = shapeFloatField(PartShapeParams.DEFAULT_SIZE);
            UIElement sizeRow = row(22f, 4f);
            sizeRow.layout(l -> l.widthPercent(100f).height(22f).minWidth(0f).flexShrink(0f));
            sizeRow.addChildren(wF, hF, dF);
            Label sizeLabel = fixedLabel("尺寸 X / Y / Z", 13f, COL_DIM);
            UIElement sizeBlock = column(2f);
            sizeBlock.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            sizeBlock.addChildren(sizeLabel, sizeRow);

            // ---------------- 半径 / 高度 / 厚度 / 段数 / 斜角 ----------------
            TextField radiusF = shapeFloatField(PartShapeParams.DEFAULT_RADIUS);
            TextField heightF = shapeFloatField(PartShapeParams.DEFAULT_HEIGHT);
            TextField thickF = shapeFloatField(PartShapeParams.DEFAULT_THICKNESS);
            TextField bevelF = shapeFloatField(PartShapeParams.DEFAULT_BEVEL);
            TextField segF = field(String.valueOf(PartShapeParams.DEFAULT_SEGMENTS), false);
            segF.setNumbersOnlyInt(PartShapeParams.MIN_SEGMENTS, PartShapeParams.MAX_SEGMENTS);
            segF.layout(l -> l.height(19f).marginVertical(1f).marginHorizontal(2f));
            flexibleWidth(segF, 64f);
            UIElement radiusRow = singleFieldRow(radiusF);
            UIElement heightRow = singleFieldRow(heightF);
            UIElement thickRow = singleFieldRow(thickF);
            UIElement segRow = singleFieldRow(segF);
            UIElement bevelRow = singleFieldRow(bevelF);
            UIElement radiusBlock = labeledBlock("半径", radiusRow);
            UIElement heightBlock = labeledBlock("高度", heightRow);
            UIElement thickBlock = labeledBlock("厚度", thickRow);
            UIElement segBlock = labeledBlock("段数（3 ~ " + PartShapeParams.MAX_SEGMENTS + "）", segRow);
            UIElement bevelBlock = labeledBlock("斜角尺寸", bevelRow);
            final Label[] shapeHintRef = new Label[1];
            shapeHintRef[0] = fixedLabel("体积预算将按生成几何自动计算", 12f, COL_DIM);

            final boolean[] magicChecked = {false};
            Button magicToggle = new Button();
            styleContainedButton(magicToggle, 8.5f);
            magicToggle.layout(l -> l.widthPercent(100f).height(21f).minWidth(0f).flexShrink(0f));
            updateCheckButton(magicToggle, "魔法部件", false);
            magicToggle.setOnClick(e -> {
                magicChecked[0] = !magicChecked[0];
                updateCheckButton(magicToggle, "魔法部件", magicChecked[0]);
            });

            List<String> parentOpts = new ArrayList<>();
            parentOpts.add("");
            for (PartState p : workbench.session().parts()) {
                parentOpts.add(p.partId());
            }
            String initialParent = presetParent != null ? presetParent : "";
            final boolean[] parentOpen = {false};

            InlineDropdown<String> parentSel = new InlineDropdown<>(parentOpts, initialParent,
                    s -> Component.literal(s == null || s.isEmpty() ? "(根级)" : s), null,
                    openNow -> {
                        parentOpen[0] = openNow;
                        if (refresh[0] != null) {
                            refresh[0].run();
                        }
                    });

            box.addChildren(
                    fixedLabel("部件 ID", 13f, COL_DIM), idField,
                    slotBlock,
                    shapeBlock,
                    budgetBlock, sizeBlock,
                    radiusBlock, heightBlock, thickBlock, segBlock, bevelBlock,
                    shapeHintRef[0],
                    magicToggle,
                    fixedLabel("父级", 13f, COL_DIM), parentSel.root);
            d.addContent(box);

            refresh[0] = () -> {
                PartShape sh = curShape[0] == null ? PartShape.CUBE : curShape[0];
                boolean cube = sh == PartShape.CUBE;
                boolean boxLike = cube || sh == PartShape.BEVELED_CUBE || sh == PartShape.PYRAMID || sh == PartShape.PLANE;
                boolean solidOfRev = sh == PartShape.CIRCLE || sh == PartShape.CYLINDER || sh == PartShape.TUBE
                        || sh == PartShape.CONE || sh == PartShape.SPHERE || sh == PartShape.TORUS;
                budgetBlock.setDisplay(cube);
                sizeBlock.setDisplay(boxLike);
                wF.setDisplay(boxLike);
                hF.setDisplay(cube || sh == PartShape.BEVELED_CUBE || sh == PartShape.PYRAMID);
                dF.setDisplay(boxLike);
                sizeLabel.setText(Component.literal(switch (sh) {
                    case PYRAMID -> "底宽 X / 高 Y / 底深 Z";
                    case PLANE -> "宽 X / 深 Z";
                    default -> "尺寸 X / Y / Z";
                }));
                radiusBlock.setDisplay(solidOfRev);
                heightBlock.setDisplay(sh == PartShape.CYLINDER || sh == PartShape.TUBE || sh == PartShape.CONE);
                thickBlock.setDisplay(sh == PartShape.PLANE || sh == PartShape.CIRCLE || sh == PartShape.TUBE || sh == PartShape.TORUS);
                segBlock.setDisplay(solidOfRev);
                bevelBlock.setDisplay(sh == PartShape.BEVELED_CUBE);
                shapeHintRef[0].setDisplay(!cube);
                int blocks = 0;
                if (cube) blocks++;
                if (boxLike) blocks++;
                if (solidOfRev) blocks++;
                if (sh == PartShape.CYLINDER || sh == PartShape.TUBE || sh == PartShape.CONE) blocks++;
                if (sh == PartShape.PLANE || sh == PartShape.CIRCLE || sh == PartShape.TUBE || sh == PartShape.TORUS) blocks++;
                if (solidOfRev) blocks++;
                if (sh == PartShape.BEVELED_CUBE) blocks++;
                float h = 188f + 39f * blocks + (cube ? 0f : 18f);
                if (shapeOpen[0]) {
                    h += inlineOptionsHeight(PartShape.values().length);
                }
                if (slotOpen[0]) {
                    h += inlineOptionsHeight(slotOpts.size());
                }
                if (parentOpen[0]) {
                    h += inlineOptionsHeight(parentOpts.size());
                }
                d.setBodyHeight(h);
            };
            refresh[0].run();

            addDialogButtons(d, "创建", () -> {
                String id = idField.getText().trim();
                // 使用弹窗中选择的槽位（默认自动选首个空闲槽位）；模板按槽位自动匹配
                String slot = slotSel.getValue() != null ? slotSel.getValue() : pickDefaultNewPartSlot(workbench.session());
                ResourceLocation tpl = BlueprintEdits.findTemplateForSlot(slot);
                PartShape shape = curShape[0] == null ? PartShape.CUBE : curShape[0];
                boolean cube = shape == PartShape.CUBE;
                Integer budget = parseIntSafe(budgetF.getText());
                String parent = parentSel.getValue() != null ? parentSel.getValue() : "";
                if (!BlueprintEdits.isValidPartId(id) || !BlueprintEdits.isValidSlot(slot) || tpl == null
                        || (cube && (budget == null || budget <= 0 || budget > BlueprintEdits.MAX_BUDGET_MB))) {
                    setStatus(cube
                            ? "! 部件 ID / 体积不合法（初始体积需为 1 ~ " + BlueprintEdits.MAX_BUDGET_MB + " mb）"
                            : "! 部件 ID 不合法", true);
                    return false;
                }
                if (coreSlotListForCurrent().contains(slot)) {
                    for (PartState other : workbench.session().parts()) {
                        if (slot.equals(other.slot())) {
                            setStatus("! 核心槽位只允许一个部件（其余请作为子部件使用其他槽位）", true);
                            return false;
                        }
                    }
                }
                JsonObject args = obj("partId", id, "slot", slot, "template", tpl.toString(),
                        "allowFloating", magicChecked[0], "shape", shape.id(),
                        "radius", floatOr(radiusF, PartShapeParams.DEFAULT_RADIUS),
                        "height", floatOr(heightF, PartShapeParams.DEFAULT_HEIGHT),
                        "thickness", floatOr(thickF, PartShapeParams.DEFAULT_THICKNESS),
                        "segments", parseIntSafe(segF.getText()) == null
                                ? PartShapeParams.DEFAULT_SEGMENTS : parseIntSafe(segF.getText()),
                        "bevel", floatOr(bevelF, PartShapeParams.DEFAULT_BEVEL));
                if (cube) {
                    args.addProperty("budgetMb", budget);
                }
                JsonArray sizeArr = new JsonArray();
                sizeArr.add(floatOr(wF, PartShapeParams.DEFAULT_SIZE));
                sizeArr.add(floatOr(hF, PartShapeParams.DEFAULT_SIZE));
                sizeArr.add(floatOr(dF, PartShapeParams.DEFAULT_SIZE));
                args.add("size", sizeArr);
                if (!parent.isEmpty()) {
                    args.addProperty("parent", parent);
                    args.addProperty("connectTo", parent);
                }
                sendOp("add_part", args, true);
                selectPartAfterServer = id;
                return true;
            });
            d.show(root);
        }

        private static TextField shapeFloatField(float initial) {
            TextField tf = field(String.format(Locale.ROOT, "%.3f", initial), false);
            tf.setNumbersOnlyFloat(0.001f, 8f);
            tf.layout(l -> l.height(19f).marginVertical(1f).marginHorizontal(2f));
            flexibleWidth(tf, 64f);
            return tf;
        }

        private static UIElement singleFieldRow(TextField tf) {
            UIElement r = row(22f, 4f);
            r.layout(l -> l.widthPercent(100f).height(22f).minWidth(0f).flexShrink(0f));
            r.addChild(tf);
            return r;
        }

        private static UIElement labeledBlock(String title, UIElement content) {
            UIElement b = column(2f);
            b.layout(l -> l.widthPercent(100f).minWidth(0f).flexShrink(0f));
            b.addChildren(fixedLabel(title, 13f, COL_DIM), content);
            return b;
        }

        private String selectPartAfterServer;

        /** 把当前选中部件存为蓝图内自定义模板（docs/54-C），可随后用「模板复制」批量生成实例。 */
        private void saveSelectedTemplate() {
            if (selectedId == null) {
                setStatus("请先选中要存为模板的部件", true);
                return;
            }
            sendOp("save_part_template", obj("partId", selectedId), true);
            setStatus("已存为模板：" + selectedId, false);
        }

        /** 模板复制弹窗：列出当前蓝图的部件模板，支持按 ×1 / ×2 / ×3 / ×5 批量复制或删除模板。 */
        private void openTemplateCopyDialog() {
            Blueprint bp = currentBlueprint();
            List<PartTemplateRef> templates = bp == null ? List.of() : bp.manifest().partTemplates();
            if (templates.isEmpty()) {
                setStatus("还没有模板：先在部件树选中部件并点击「存为模板」", true);
                return;
            }
            FittedDialog d = baseDialog("模板复制", 300f);
            UIElement box = column(4f);
            box.layout(l -> l.flexShrink(0f));
            box.addChild(wrapLabel("复制品沿用模板的几何与材料，打磨 / 铭文 / 宝石为空；锻造时统一结算材料", COL_DIM));
            for (PartTemplateRef tpl : templates) {
                String disp = tpl.name() == null || tpl.name().isBlank() ? tpl.templateId() : tpl.name();
                if (disp.length() > 8) {
                    disp = disp.substring(0, 8) + "…";
                }
                UIElement line = row(22f, 3f);
                line.layout(l -> l.widthPercent(100f).height(22f).minWidth(0f).flexShrink(0f));
                Label nm = fixedLabel(disp, 12f, COL_TEXT);
                nm.layout(l -> l.flex(1f).minWidth(0f));
                line.addChild(nm);
                List<String> coreSlots = coreSlotListForCurrent();
                for (int n : new int[]{1, 2, 3, 5}) {
                    line.addChild(compactButton("×" + n, 24f, () -> {
                        if (coreSlots.contains(tpl.slot())) {
                            setStatus("核心槽位只允许一个部件，不能复制该模板", true);
                            return;
                        }
                        Blueprint cur = currentBlueprint();
                        int room = BlueprintEdits.MAX_PARTS - (cur == null ? 0 : cur.parts().size());
                        if (room < 1) {
                            setStatus("部件数量已达上限", true);
                            return;
                        }
                        int cnt = Math.min(n, room);
                        sendOp("copy_part_template", obj("templateId", tpl.templateId(), "count", cnt), true);
                        d.close();
                        setStatus("已按模板复制 " + cnt + " 个部件：" + (tpl.name().isBlank() ? tpl.templateId() : tpl.name()), false);
                    }));
                }
                Button del = compactButton("删", 22f, () -> {
                    sendOp("remove_part_template", obj("templateId", tpl.templateId()), true);
                    d.close();
                    setStatus("已删除模板：" + (tpl.name().isBlank() ? tpl.templateId() : tpl.name()), false);
                });
                styleDangerButton(del, 8f);
                line.addChild(del);
                box.addChild(line);
            }
            d.addContent(box);
            d.setBodyHeight(Math.min(280f, 30f + templates.size() * 24f));
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void openRenamePartDialog() {
            if (selectedId == null) {
                setStatus("! 请先选中要重命名的部件", true);
                return;
            }
            String oldId = selectedId;
            Dialog d = Dialog.stringEditorDialog("重命名部件：" + oldId, oldId, s -> BlueprintEdits.isValidPartId(s), newId -> {
                String clean = newId.trim();
                if (clean.equals(oldId)) {
                    return;
                }
                sendOp("rename_part", obj("oldId", oldId, "newId", clean), true);
            });
            fitDialogToScreen(d);
            d.style(s -> s.zIndex(300));
            d.show(root);
        }

        private void openImportDialog() {
            Dialog fd = Dialog.showFileDialog("导入蓝图", blueprintDir(), true, null,
                    Dialog.suffixFilter(".gfblueprint"), Dialog.FileFeature.NONE, file -> {
                        if (file == null || !file.isFile()) {
                            return;
                        }
                        try {
                            byte[] bytes = Files.readAllBytes(file.toPath());
                            if (bytes.length == 0 || bytes.length > BlueprintIO.MAX_ZIP_BYTES) {
                                setStatus("! 文件大小不合法（" + bytes.length + " 字节）", true);
                                return;
                            }
                            // 客户端预校验给出明确错误；服务端 importZip 会再次严格校验
                            BlueprintIO.read(bytes);
                            undoStack.clear();
                            redoStack.clear();
                            PacketDistributor.sendToServer(new C2SImportBlueprintPayload(bytes));
                            setStatus("正在导入 " + file.getName() + "...", false);
                        } catch (Exception e) {
                            setStatus("! 导入被拒绝：" + e.getMessage(), true);
                        }
                    });
            fitDialogToScreen(fd);
            fd.style(s -> s.zIndex(300));
            fd.show(root);
        }

        private void openExportDialog() {
            WorkbenchSession ws = workbench.session();
            Blueprint bp = currentBlueprint();
            if (bp == null) {
                setStatus("! 没有可导出的蓝图（请先新建或编辑蓝图）", true);
                return;
            }
            Blueprint exportBp = BlueprintEdits.syncBlueprintFromParts(bp, ws.parts());
            BlueprintValidator.Result r = BlueprintValidator.validate(exportBp);
            long errors = r.issues().stream().filter(i -> i.severity() == BlueprintValidator.Severity.ERROR).count();
            if (errors > 0) {
                openDiagnosticsDialog();
                setStatus("! 请先修复 " + errors + " 个校验错误再导出", true);
                return;
            }
            String baseName = bp.manifest().id().getPath().replaceAll("[^A-Za-z0-9_.-]", "_");
            File defaultFile = new File(blueprintDir(), baseName + ".gfblueprint");
            Dialog fd = Dialog.showFileDialog("导出蓝图", blueprintDir(), false, defaultFile,
                    Dialog.suffixFilter(".gfblueprint"), Dialog.FileFeature.NONE, file -> {
                        if (file == null) {
                            return;
                        }
                        File target = file.getName().endsWith(".gfblueprint") ? file
                                : new File(file.getParentFile(), file.getName() + ".gfblueprint");
                        try {
                            if (target.getParentFile() != null) {
                                target.getParentFile().mkdirs();
                            }
                            byte[] bytes = BlueprintIO.write(exportBp);
                            Files.write(target.toPath(), bytes);
                            setStatus(Component.translatable("glory_forge.msg.bp_exported").getString()
                                    + " " + target.getAbsolutePath(), false);
                        } catch (Exception e) {
                            setStatus(Component.translatable("glory_forge.msg.bp_export_failed").getString()
                                    + " " + e.getMessage(), true);
                        }
                    });
            fitDialogToScreen(fd);
            fd.style(s -> s.zIndex(300));
            fd.show(root);
        }

        private void openDiagnosticsDialog() {
            WorkbenchSession ws = workbench.session();
            Blueprint bp = currentBlueprint();
            boolean design = stationMode == 0;
            FittedDialog d = baseDialog(design ? "蓝图检查" : "组装检查", 390f);
            UIElement box = column(4f);
            box.layout(l -> l.widthPercent(100).minWidth(0f));

            BlueprintValidator.Result r = bp != null ? BlueprintValidator.validate(bp) : null;
            box.addChild(fixedLabel(r == null ? "草稿模式" : "蓝图校验  " + (r.ok() ? "通过" : "未通过")
                            + (r.issues().isEmpty() ? "" : "  ·  " + r.issues().size() + " 条"),
                    15f, r == null ? COL_DIM : (r.ok() ? COL_OK : COL_WARN)));

            if (r != null) {
                int shown = 0;
                for (BlueprintValidator.Issue issue : r.issues()) {
                    if (shown++ >= 24) {
                        box.addChild(fixedLabel("其余问题已省略", 13f, COL_DIM));
                        break;
                    }
                    Label l = fixedLabel((issue.severity() == BlueprintValidator.Severity.ERROR ? "错误" : "警告")
                                    + "  " + com.morrow.glorymod.blueprint.BlueprintIssueText.format(issue), 14f,
                            issue.severity() == BlueprintValidator.Severity.ERROR ? COL_DANGER : COL_WARN);
                    l.textStyle(t -> t.fontSize(8.5f));
                    box.addChild(l);
                }
            }
            if (!design) {
                box.addChild(fixedLabel("组装规则", 14f, COL_ACCENT));
                try {
                    double ovThresh = 0.15d;
                    try {
                        ovThresh = GloryConfig.ASSEMBLY_OVERLAP_THRESHOLD.get();
                    } catch (Throwable ignored) {
                    }
                    double flTol = 0.05d;
                    try {
                        flTol = GloryConfig.FORM_FLOATING_TOLERANCE.get();
                    } catch (Throwable ignored) {
                    }
                    var val = com.morrow.glorymod.assembly.AssemblyRules.validate(ws.parts(), ws.requiredSlots(),
                            ovThresh, flTol);
                    if (val.ok()) {
                        box.addChild(fixedLabel("通过", 14f, COL_OK));
                    } else {
                        box.addChild(wrapLabel("未通过：" + translateAssemblyErrors(val.errors()), COL_WARN));
                    }
                } catch (Throwable t) {
                    box.addChild(fixedLabel("暂不可用", 13f, COL_DIM));
                }
            }
            if (!lastProblems.isEmpty()) {
                List<Map.Entry<String, List<String>>> redEntries = new ArrayList<>();
                List<Map.Entry<String, List<String>>> yellowEntries = new ArrayList<>();
                for (var e : lastProblems.entrySet()) {
                    List<String> codes = displayProblemCodes(e.getValue());
                    if (codes.isEmpty()) continue;
                    if (PartProblemAnalyzer.hasRedIssue(codes)) redEntries.add(Map.entry(e.getKey(), codes));
                    else if (PartProblemAnalyzer.hasYellowIssue(codes)) yellowEntries.add(Map.entry(e.getKey(), codes));
                }
                if (!redEntries.isEmpty()) {
                    box.addChild(fixedLabel("红框  ·  " + redEntries.size(), 14f, COL_DANGER));
                    for (var e : redEntries) {
                        String txt = problemReasonText(e.getValue());
                        box.addChild(wrapLabel("• " + e.getKey() + "  " + txt, 0xFFFFBCB0));
                    }
                }
                if (!yellowEntries.isEmpty()) {
                    box.addChild(fixedLabel("黄框  ·  " + yellowEntries.size(), 14f, COL_WARN));
                    for (var e : yellowEntries) {
                        box.addChild(wrapLabel("• " + e.getKey() + "  " + problemReasonText(e.getValue()), 0xFFFFD9A0));
                    }
                }
            }
            box.layout(l -> l.widthPercent(100).minWidth(0f));
            d.addContent(box);
            int lines = 1;
            if (r != null) {
                lines += Math.min(r.issues().size(), 24);
                if (r.issues().size() > 24) lines++;
            }
            if (!design) lines += 2;
            int redN = 0, yellowN = 0;
            for (List<String> cs : lastProblems.values()) {
                List<String> codes = displayProblemCodes(cs);
                if (codes.isEmpty()) continue;
                if (PartProblemAnalyzer.hasRedIssue(codes)) redN++;
                else if (PartProblemAnalyzer.hasYellowIssue(codes)) yellowN++;
            }
            if (redN > 0) lines += 1 + redN;
            if (yellowN > 0) lines += 1 + yellowN;
            d.setBodyHeight(Math.min(250f, lines * 17f + 12f));
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        // ------------------------------------------------------------------ 编辑弹窗 helper

        private float screenLogicalW() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null) {
                return mc.screen.width;
            }
            ModularUI mui = root.getModularUI();
            if (mui != null && mui.getScreenWidth() > 0) {
                return mui.getScreenWidth();
            }
            return root.getSizeWidth() > 0 ? root.getSizeWidth() : 480f;
        }

        private float screenLogicalH() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null) {
                return mc.screen.height;
            }
            ModularUI mui = root.getModularUI();
            if (mui != null && mui.getScreenHeight() > 0) {
                return mui.getScreenHeight();
            }
            return root.getSizeHeight() > 0 ? root.getSizeHeight() : 270f;
        }

        private FittedDialog baseDialog(String title, float width) {
            float w = Math.min(width, screenLogicalW() - 20f);
            float maxH = Math.max(110f, Math.min(root.getSizeHeight() > 0 ? root.getSizeHeight() : screenLogicalH(),
                    screenLogicalH()) - 16f);
            FittedDialog fd = new FittedDialog(w, maxH);
            Dialog d = fd.setTitle(title).setAutoClose(false).setClickOutsideClose(false);
            d.style(s -> s.zIndex(300));
            // 弹窗标题统一为暖金色（与主界面金色标题/暗棕标题栏一致）
            for (UIElement ch : d.titleBar.getChildren()) {
                if (ch instanceof Label titleLbl) {
                    titleLbl.textStyle(t -> t.textColor(COL_GOLD).fontSize(9f));
                }
            }
            return fd;
        }

        /** 内置 Dialog（改名/文件选择等）限制在屏幕内，不放大原本较小的弹窗。 */
        private void fitDialogToScreen(Dialog d) {
            float maxW = Math.max(120f, screenLogicalW() - 16f);
            float maxH = Math.max(100f, screenLogicalH() - 16f);
            d.overlay.layout(l -> {
                l.maxWidth(maxW);
                l.maxHeight(maxH);
                l.minHeight(0f);
            });
            d.titleBar.layout(l -> l.flexShrink(0f));
            d.contentContainer.layout(l -> {
                l.minHeight(0f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            d.buttonContainer.layout(l -> l.flexShrink(0f));
        }

        /** 内容放进可滚动容器、宽高受屏幕限制的 Dialog：小屏/高 GUI 缩放下标题与确定按钮始终可见且不重叠。 */
        private static final class FittedDialog extends Dialog {
            private final ScrollerView bodyScroller = new ScrollerView();
            private final float maxBodyH;

            FittedDialog(float width, float maxHeight) {
                super();
                maxBodyH = Math.max(50f, maxHeight - 64f);
                overlay.layout(l -> {
                    l.width(width);
                    l.maxWidth(width);
                    l.maxHeight(maxHeight);
                    l.minHeight(0f);
                    l.flexDirection(FlexDirection.COLUMN);
                    l.alignItems(AlignItems.STRETCH);
                });
                titleBar.layout(l -> {
                    l.widthPercent(100);
                    l.flexShrink(0f);
                });
                contentContainer.layout(l -> {
                    l.widthPercent(100);
                    l.minHeight(0f);
                    l.minWidth(0f);
                    l.flexShrink(1f);
                    l.paddingAll(3f);
                    l.gapAll(0f);
                    l.alignItems(AlignItems.STRETCH);
                    l.justifyContent(AlignContent.FLEX_START);
                });
                buttonContainer.layout(l -> {
                    l.widthPercent(100);
                    l.flexShrink(0f);
                    l.gapColumn(6f);
                    l.paddingAll(2f);
                });
                bodyScroller.layout(l -> {
                    l.widthPercent(100);
                    l.height(80f);
                    l.minHeight(20f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                bodyScroller.viewContainer(vc -> vc.layout(l -> {
                    l.flexDirection(FlexDirection.COLUMN);
                    l.widthPercent(100);
                    l.minWidth(0f);
                    l.alignItems(AlignItems.STRETCH);
                    l.gapRow(0f);
                }));
                // 去掉 viewPort 自带的浅色边框贴图与 5px 内边距，避免出现“弹窗里再套一层灰框”的视觉错位
                bodyScroller.viewPort.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
                bodyScroller.viewPort.layout(l -> l.paddingAll(1f));
                themeScroller(bodyScroller);
                contentContainer.addChild(bodyScroller);
                overlay.style(s -> s.backgroundTexture(rect(0xFF241B13)).overlay(new ColorBorderTexture(2, COL_LINE)));
                titleBar.style(s -> s.backgroundTexture(rect(0xFF33261A)));
                contentContainer.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
                buttonContainer.style(s -> s.backgroundTexture(rect(COL_PANEL)));
            }

            void setBodyHeight(float preferredContentHeight) {
                float h = Math.max(20f, Math.min(maxBodyH, preferredContentHeight + 4f));
                bodyScroller.layout(l -> l.height(h));
            }

            @Override
            public FittedDialog addContent(UIElement content) {
                content.layout(l -> {
                    l.widthPercent(100);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                // 防止子标签（flexShrink=0）与输入框/行（默认 flexShrink=1）在高度受限时互相压缩重叠
                for (UIElement child : content.getChildren()) {
                    child.layout(l -> l.flexShrink(0f));
                }
                bodyScroller.addScrollViewChild(content);
                return this;
            }
        }

        /**
         * 顶栏武器类型下拉（自绘纵向按钮弹窗）：不用 LDLib2 Selector 的内部 Label（其 HOVER_ROLL 文本测量会把中文折成两行重叠）。
         * 弹窗挂在 root 下 zIndex=500、显式 COLUMN 布局，每行一个固定高 20 宽 100% 的中文按钮，点击外部或选项即关闭。
         */
        private final class TypeBarDropdown {
            final Button bar = new Button();
            private final List<ResourceLocation> types = new ArrayList<>();
            private ResourceLocation value;
            UIElement popup;

            TypeBarDropdown() {
                styleContainedButton(bar, 8.5f);
                bar.layout(l -> {
                    l.width(78f);
                    l.height(19f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                bar.setOnClick(e -> toggle());
                // 捕获阶段监听根节点 MOUSE_DOWN：点击弹窗与顶栏按钮之外的位置时收起弹窗（基于事件 target，零屏幕坐标换算）
                root.addEventListener(com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents.MOUSE_DOWN, e -> {
                    if (!isOpen()) {
                        return;
                    }
                    Object target = e.target;
                    if (target instanceof UIElement te) {
                        if (te == bar || bar.isAncestorOf(te) || te == popup || popup.isAncestorOf(te)) {
                            return;
                        }
                    }
                    closePopup();
                }, true);
                updateBarText();
            }

            void setCandidates(List<ResourceLocation> list) {
                types.clear();
                if (list != null) {
                    types.addAll(list);
                }
            }

            void setValue(ResourceLocation v, boolean notify) {
                this.value = v;
                updateBarText();
            }

            ResourceLocation getValue() {
                return value;
            }

            boolean isOpen() {
                return popup != null && popup.getParent() != null;
            }

            void toggle() {
                if (isOpen()) {
                    closePopup();
                } else {
                    openPopup();
                }
            }

            void openPopup() {
                if (isOpen()) {
                    return;
                }
                float listH = Math.min(Math.max(1, types.size()) * 24f, 140f) + 2f;
                final UIElement p = new UIElement();
                p.layout(l -> {
                    l.positionType(TaffyPosition.ABSOLUTE);
                    l.flexDirection(FlexDirection.COLUMN);
                    l.width(116f);
                    l.paddingAll(4f);
                    l.minWidth(0f);
                });
                stylePanel(p, COL_CARD, COL_LINE);
                p.style(st -> st.zIndex(500));
                p.stopInteractionEventsPropagation();
                // 武器类型较多时用限高滚动列表，避免下拉超出屏幕显示不全
                ScrollerView list = new ScrollerView();
                list.layout(l -> {
                    l.widthPercent(100f);
                    l.height(listH);
                    l.minWidth(0f);
                    l.minHeight(0f);
                    l.flexShrink(0f);
                });
                list.viewContainer(vc -> vc.layout(l -> {
                    l.flexDirection(FlexDirection.COLUMN);
                    l.widthPercent(100f);
                    l.minWidth(0f);
                    l.gapRow(2f);
                }));
                list.viewPort.style(st -> st.backgroundTexture(new ColorRectTexture(0x00000000)));
                list.viewPort.layout(l -> l.paddingAll(1f));
                themeScroller(list);
                for (ResourceLocation rl : types) {
                    Button b = new Button();
                    if (rl != null && rl.equals(value)) {
                        stylePrimaryButton(b, 9f);
                    } else {
                        styleContainedButton(b, 9f);
                    }
                    b.setText(weaponTypeLabel(rl));
                    b.layout(l -> {
                        l.widthPercent(100f);
                        l.height(22f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    b.setOnClick(e -> {
                        closePopup();
                        setValue(rl, true);
                        if (!syncingWeaponSelector && rl != null) {
                            sendOp("set_primary_weapon", obj("weaponType", rl.toString()), true);
                        }
                    });
                    list.addScrollViewChild(b);
                }
                p.addChild(list);
                float bottom = bar.getPositionY() + bar.getSizeHeight();
                Vector2f pos = root.worldToLocalLayoutOffset(bar.localToWorld(new Vector2f(bar.getPositionX(), bottom)));
                float popupH = listH + 8f;
                float left = Math.max(0f, Math.min(pos.x, root.getSizeWidth() - 120f));
                float top = Math.max(0f, Math.min(pos.y, Math.max(0f, root.getSizeHeight() - popupH - 2f)));
                p.layout(l -> {
                    l.left(left);
                    l.top(top);
                });
                this.popup = p;
                root.addChild(p);
                updateBarText();
            }

            void closePopup() {
                if (popup != null && popup.getParent() != null) {
                    popup.getParent().removeChild(popup);
                }
                popup = null;
                updateBarText();
            }

            private void updateBarText() {
                bar.setText(weaponTypeLabel(value) + (isOpen() ? " ▲" : " ▼"));
            }
        }

        private static final float INLINE_DROPDOWN_MAX_LIST_H = 108f;

        private static float inlineDropdownListHeight(int candidateCount) {
            int rows = Math.max(1, (candidateCount + 1) / 2);
            return Math.min(rows * 28f - 4f, INLINE_DROPDOWN_MAX_LIST_H);
        }

        private static float inlineOptionsHeight(int candidateCount) {
            return inlineDropdownListHeight(candidateCount) + 10f;
        }

        /**
         * 对话框内联下拉选择器：选项以双列按钮网格直接展开在弹窗自身布局流中（挂在 Dialog 节点树内），
         * 不使用 LDLib2 Selector 挂根节点 zIndex=1 的浮层（后者会被 zIndex=300 对话框遮挡、关闭弹窗后残留或错位）。
         * 展开时一次性展示全部候选（中文名），点击选项立即收起并回填，不依赖屏幕绝对坐标。
         */
        private static final class InlineDropdown<T> {
            final UIElement root = new UIElement();
            final Button bar = new Button();
            final UIElement optionsBox = column(2f);
            private ScrollerView optionsScroll;
            private final List<T> candidates;
            private final java.util.function.Function<T, Component> labeler;
            private final java.util.function.Consumer<T> onChange;
            private final java.util.function.Consumer<Boolean> onToggle;
            private T value;
            private boolean open;

            InlineDropdown(List<T> candidates, T initial,
                           java.util.function.Function<T, Component> labeler,
                           java.util.function.Consumer<T> onChange,
                           java.util.function.Consumer<Boolean> onToggle) {
                this.candidates = new ArrayList<>(candidates);
                this.value = initial;
                this.labeler = labeler;
                this.onChange = onChange;
                this.onToggle = onToggle;

                root.layout(l -> {
                    l.flexDirection(FlexDirection.COLUMN);
                    l.widthPercent(100);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                    l.gapRow(2f);
                });
                styleContainedButton(bar, 8.5f);
                bar.layout(l -> {
                    l.widthPercent(100);
                    l.height(20f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                bar.setOnClick(e -> setOpen(!open));

                optionsBox.layout(l -> {
                    l.widthPercent(100);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                    l.paddingAll(3f);
                });
                stylePanel(optionsBox, COL_CARD, COL_LINE);
                // 限高滚动列表：武器类型/槽位/父级候选较多时显示不全可在列表内滑动
                optionsScroll = new ScrollerView();
                optionsScroll.layout(l -> {
                    l.widthPercent(100f);
                    l.height(inlineDropdownListHeight(this.candidates.size()));
                    l.minWidth(0f);
                    l.minHeight(0f);
                    l.flexShrink(0f);
                });
                optionsScroll.viewContainer(vc -> vc.layout(l -> {
                    l.flexDirection(FlexDirection.COLUMN);
                    l.widthPercent(100f);
                    l.minWidth(0f);
                    l.gapRow(3f);
                }));
                optionsScroll.viewPort.style(st -> st.backgroundTexture(new ColorRectTexture(0x00000000)));
                optionsScroll.viewPort.layout(l -> l.paddingAll(1f));
                themeScroller(optionsScroll);
                optionsBox.addChild(optionsScroll);
                rebuildOptions();
                optionsBox.setDisplay(false);
                root.addChildren(bar, optionsBox);
                updateBarText();
            }

            private void rebuildOptions() {
                optionsScroll.clearAllScrollViewChildren();
                optionsScroll.layout(l -> l.height(inlineDropdownListHeight(this.candidates.size())));
                for (int i = 0; i < this.candidates.size(); i += 2) {
                    UIElement rowEl = row(24f, 4f);
                    rowEl.layout(l -> {
                        l.widthPercent(100);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    rowEl.addChild(makeOptionButton(this.candidates.get(i)));
                    if (i + 1 < this.candidates.size()) {
                        rowEl.addChild(makeOptionButton(this.candidates.get(i + 1)));
                    }
                    optionsScroll.addScrollViewChild(rowEl);
                }
            }

            /** 动态替换候选项（父级候选随选中部件变化），保留当前值并重建内联按钮网格。 */
            void setCandidates(List<T> newCandidates) {
                this.candidates.clear();
                if (newCandidates != null) {
                    this.candidates.addAll(newCandidates);
                }
                rebuildOptions();
                updateBarText();
            }

            private Button makeOptionButton(T candidate) {
                Button b = new Button();
                styleContainedButton(b, 8f);
                b.setText(labelText(candidate));
                b.layout(l -> {
                    l.widthPercent(48.5f);
                    l.flexGrow(0f);
                    l.flexShrink(0f);
                    l.height(20f);
                    l.minWidth(0f);
                });
                b.setOnClick(e -> {
                    setValue(candidate, true);
                    setOpen(false);
                });
                return b;
            }

            private String labelText(T candidate) {
                Component c = labeler.apply(candidate);
                return c != null ? c.getString() : String.valueOf(candidate);
            }

            T getValue() {
                return value;
            }

            void setValue(T v, boolean notify) {
                this.value = v;
                updateBarText();
                if (notify && onChange != null) {
                    onChange.accept(v);
                }
            }

            void setOpen(boolean openNow) {
                if (this.open == openNow) {
                    return;
                }
                this.open = openNow;
                optionsBox.setDisplay(openNow);
                updateBarText();
                if (onToggle != null) {
                    onToggle.accept(openNow);
                }
            }

            private void updateBarText() {
                bar.setText(labelText(value) + (open ? "  ▲" : "  ▼"));
            }
        }

        private void addDialogButtons(Dialog d, String confirmText, java.util.function.Supplier<Boolean> onConfirm) {
            Button ok = new Button();
            styleContainedButton(ok, 9f);
            ok.setText(confirmText);
            ok.layout(l -> {
                l.width(90f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            ok.setOnClick(e -> {
                if (Boolean.TRUE.equals(onConfirm.get())) {
                    d.close();
                }
            });
            Button cancel = new Button();
            styleContainedButton(cancel, 9f);
            cancel.setText("取消");
            cancel.layout(l -> {
                l.width(80f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            cancel.setOnClick(e -> d.close());
            d.addButton(ok);
            d.addButton(cancel);
        }

        /** 仅加一个关闭按钮（用于检查详情等信息弹窗，避免“关闭/取消”重复）。 */
        private void addSingleCloseButton(Dialog d, String closeText) {
            Button ok = new Button();
            styleContainedButton(ok, 9f);
            ok.setText(closeText);
            ok.layout(l -> {
                l.width(100f);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            ok.setOnClick(e -> d.close());
            d.addButton(ok);
        }

        // ------------------------------------------------------------------ 控件构造 helper

        private UIElement pageContainer() {
            UIElement page = new UIElement();
            page.layout(l -> {
                l.widthPercent(100);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            return page;
        }

        private ScrollerView pageScroller(UIElement page) {
            ScrollerView sc = new ScrollerView();
            sc.layout(l -> {
                l.widthPercent(100);
                l.heightPercent(100);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            sc.viewContainer(vc -> vc.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.widthPercent(100);
                l.minWidth(0f);
                l.alignItems(AlignItems.STRETCH);
                l.gapRow(2f);
            }));
            sc.viewPort.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
            sc.viewPort.layout(l -> l.paddingAll(2f));
            themeScroller(sc);
            page.addChild(sc);
            return sc;
        }

        private Tab tab(String name) {
            Tab t = new Tab();
            editorTabButtons.add(t);
            t.setText(Component.literal(name));
            t.textStyle(s -> {
                s.fontSize(8.5f);
                s.textColor(COL_TEXT);
            });
            t.style(st -> st.overlay(new ColorBorderTexture(1, 0xFF7A5328)));
            t.setOnTabSelected(() -> {
                t.textStyle(s2 -> s2.textColor(0xFFFFF4DE));
                t.style(st -> st.overlay(new ColorBorderTexture(1, 0xFFFFD98A)));
                if (pageTitleLabel != null) {
                    pageTitleLabel.setText(Component.literal("当前页面  " + name));
                }
            });
            t.setOnTabUnselected(() -> {
                t.textStyle(s2 -> s2.textColor(COL_TEXT));
                t.style(st -> st.overlay(new ColorBorderTexture(1, 0xFF7A5328)));
            });
            t.tabStyle(ts -> ts
                    .baseTexture(tint(Sprites.TAB_DARK, 0xFF2E2318))
                    .hoverTexture(tint(Sprites.TAB_WHITE, 0xFF4C3824))
                    .selectedTexture(tint(Sprites.TAB, 0xFFC27E32)));
            t.layout(l -> {
                l.height(19f);
                l.width(46f);
                l.minWidth(24f);
                l.flexShrink(1f);
            });
            return t;
        }

        private static UIElement row(float height, float gap) {
            UIElement r = new UIElement();
            r.layout(l -> {
                l.widthPercent(100);
                l.height(height);
                l.flexShrink(0f);
                l.flexDirection(FlexDirection.ROW);
                l.alignItems(AlignItems.CENTER);
                l.gapColumn(gap);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            return r;
        }

        private static UIElement column(float gap) {
            UIElement c = new UIElement();
            c.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(gap);
                l.minWidth(0f);
            });
            return c;
        }

        private static java.util.function.Consumer<com.lowdragmc.lowdraglib2.gui.ui.style.LayoutStyle> w(float width) {
            return l -> l.width(width);
        }

        /**
         * LDLib2 Button 默认给内部 text 设了 adaptiveWidth(true)，文字盒永远等于文本宽度，
         * 容器变窄时居中文字会溢出按钮背景两侧。这里关掉 adaptiveWidth 并用 TextWrap.HIDE
         * （按内容宽度折行后只取第一行，行宽恒 <= 内容宽度）保证文字严格限制在按钮框内。
         */
        private static IGuiTexture tint(IGuiTexture sprite, int color) {
            IGuiTexture copy = sprite.copy();
            copy.setColor(color);
            return copy;
        }

        private static ColorRectTexture rect(int argb) {
            return new ColorRectTexture(argb);
        }

        private static ColorBorderTexture outline(int argb) {
            return new ColorBorderTexture(1, argb);
        }

        private static void stylePanel(UIElement el, int bg, int border) {
            el.style(s -> s.backgroundTexture(rect(bg)).overlay(outline(border)));
        }

        /** 统一滚动条主题：深棕轨道 + 铜金滑块（替代 LDLib2 默认浅灰贴图）。 */
        private static void themeScroller(ScrollerView sc) {
            if (sc == null) return;
            styleScrollerBar(sc.verticalScroller);
            styleScrollerBar(sc.horizontalScroller);
        }

        private static void styleScrollerBar(com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller scroller) {
            if (scroller == null) return;
            scroller.scrollContainer.style(st -> st
                    .backgroundTexture(rect(0xFF1E1610))
                    .overlay(new ColorBorderTexture(1, 0xFF6B4A26)));
            scroller.scrollBar.buttonStyle(st -> st
                    .baseTexture(rect(0xFF9A6B2F))
                    .hoverTexture(rect(0xFFC08A3E))
                    .pressedTexture(rect(0xFFE0A84C)));
            scroller.scrollBar.style(st -> st.overlay(new ColorBorderTexture(1, 0xFFE5B563)));
        }

        /** 统一 SceneEditor 顶栏（投影切换按钮）、左侧 Gizmo 工具栏与 3D 场景底色（暖米色）主题。 */
        private void themeEditorChrome() {
            if (editor.scene != null) {
                editor.scene.style(st -> st
                        .backgroundTexture(rect(0xFFD6CBB3))
                        .overlay(new ColorBorderTexture(1, 0xFF9A6E32)));
            }
            if (editor.topBar != null) {
                for (UIElement ch : List.copyOf(editor.topBar.getChildren())) {
                    editor.topBar.removeChild(ch);
                }
                editor.topBar.layout(l -> {
                    l.widthPercent(100);
                    l.height(16f);
                    l.flexShrink(0f);
                    l.minWidth(0f);
                    l.flexDirection(FlexDirection.ROW);
                    l.alignItems(AlignItems.CENTER);
                    l.gapColumn(4f);
                    l.paddingHorizontal(2f);
                });
                editor.topBar.style(st -> st
                        .backgroundTexture(rect(COL_PANEL))
                        .overlay(new ColorBorderTexture(1, COL_LINE)));
                Button projBtn = new Button();
                styleContainedButton(projBtn, 8f);
                projBtn.layout(l -> {
                    l.width(46f);
                    l.height(14f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                updateProjectionButton(projBtn);
                updateToolbarButtonLook(projBtn);
                projBtn.setOnClick(e -> {
                    editor.scene.useOrtho(!editor.scene.isUseOrtho());
                    updateProjectionButton(projBtn);
                });
                editor.topBar.addChild(projBtn);
                if (stationMode == 0 && !refineMode) {
                    // 撤销/重做移入“透视”同一行，尺寸与边框保持与透视按钮统一（46×14，同一按钮主题）
                    Button undoBtn = new Button();
                    styleContainedButton(undoBtn, 8f);
                    undoBtn.setText(Component.literal("撤销"));
                    undoBtn.layout(l -> {
                        l.width(46f);
                        l.height(14f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    updateToolbarButtonLook(undoBtn);
                    undoBtn.setOnClick(e -> doUndo());
                    Button redoBtn = new Button();
                    styleContainedButton(redoBtn, 8f);
                    redoBtn.setText(Component.literal("重做"));
                    redoBtn.layout(l -> {
                        l.width(46f);
                        l.height(14f);
                        l.minWidth(0f);
                        l.flexShrink(0f);
                    });
                    updateToolbarButtonLook(redoBtn);
                    redoBtn.setOnClick(e -> doRedo());
                    editor.topBar.addChildren(undoBtn, redoBtn);
                }
            }
            if (editor.gizmoBar != null) {
                editor.gizmoBar.style(st -> st
                        .backgroundTexture(rect(COL_PANEL))
                        .overlay(new ColorBorderTexture(1, COL_LINE)));
                com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture[] icons = {
                        com.lowdragmc.lowdraglib2.gui.texture.Icons.TRANSFORM_TRANSLATE,
                        com.lowdragmc.lowdraglib2.gui.texture.Icons.TRANSFORM_ROTATE,
                        com.lowdragmc.lowdraglib2.gui.texture.Icons.TRANSFORM_SCALE
                };
                int gizmoIdx = 0;
                for (UIElement ch : editor.gizmoBar.getChildren()) {
                    if (ch instanceof Toggle t) {
                        IGuiTexture rawIcon = icons[Math.min(gizmoIdx, icons.length - 1)];
                        gizmoIdx++;
                        IGuiTexture idleIcon = tint(rawIcon, 0xFFE8D5AE);
                        IGuiTexture activeIcon = tint(rawIcon, 0xFFFFF4DE);
                        t.toggleStyle(ts -> ts
                                .baseTexture(rect(0xFF2A2017))
                                .hoverTexture(rect(0xFF45331F))
                                .unmarkTexture(idleIcon)
                                .markTexture(IGuiTexture.group(rect(0xFFA8682A), activeIcon)));
                        t.markIcon(mi -> mi.style(st -> st.backgroundTexture(idleIcon)));
                        t.style(st -> st.overlay(new ColorBorderTexture(1, 0xFF7A5328)));
                    }
                }
            }
        }

        /** 场景顶栏按钮（透视/撤销/重做）统一尺寸与边框：14px 高无外边距，完整落在 16px 顶栏内。 */
        private static void updateToolbarButtonLook(Button btn) {
            btn.layout(l -> l.marginVertical(0f).marginHorizontal(0f).height(14f));
        }

        private void updateProjectionButton(Button projBtn) {
            boolean ortho = editor.scene.isUseOrtho();
            projBtn.setText(Component.literal(ortho ? "正交" : "透视"));
        }

        private static void applyButtonTheme(Button button, int base, int hover, int pressed) {
            button.buttonStyle(st -> st
                    .baseTexture(tint(Sprites.RECT_RD, base))
                    .hoverTexture(tint(Sprites.RECT_RD_LIGHT, hover))
                    .pressedTexture(tint(Sprites.RECT_RD_DARK, pressed)));
        }

        private static void styleContainedButton(Button button, float fontSize) {
            applyButtonTheme(button, COL_BTN, COL_BTN_HOVER, COL_BTN_PRESSED);
            button.text.textStyle(t -> {
                t.fontSize(fontSize);
                t.textColor(COL_TEXT);
                t.adaptiveWidth(false);
                t.textWrap(TextWrap.HIDE);
            });
            button.text.layout(l -> {
                l.flexGrow(1f);
                l.flexShrink(1f);
                l.minWidth(0f);
                l.marginHorizontal(0f);
            });
            button.setOverflowVisible(false);
            button.layout(l -> l.minWidth(0f));
            button.style(st -> st.overlay(new ColorBorderTexture(1, COL_BTN_LINE)));
        }

        /** 主操作按钮（铜金高亮）：新建 / 组装 / 确认等关键动作。 */
        private static void stylePrimaryButton(Button button, float fontSize) {
            styleContainedButton(button, fontSize);
            applyButtonTheme(button, COL_PRIMARY, COL_PRIMARY_HOVER, COL_PRIMARY_PRESSED);
            button.text.textStyle(t -> t.textColor(0xFFFFF4DE));
            button.style(st -> st.overlay(new ColorBorderTexture(1, COL_BTN_LINE_LIT)));
        }

        /** 危险操作按钮（暖红铜描边）。 */
        private static void styleDangerButton(Button button, float fontSize) {
            styleContainedButton(button, fontSize);
            applyButtonTheme(button, 0xFF8E3A30, 0xFFAA4A3E, 0xFF6E2B24);
            button.text.textStyle(t -> t.textColor(0xFFFFE4DA));
            button.style(st -> st.overlay(new ColorBorderTexture(1, 0xFFC96A5A)));
        }

        /** “魔法部件”勾选按钮：未勾选为普通按钮；点击后前面出现 ✓ 且按钮底色加深。 */
        private static void updateCheckButton(Button b, String text, boolean checked) {
            b.setText(Component.literal((checked ? "✓ " : "    ") + text));
            b.textStyle(t -> {
                t.textColor(checked ? 0xFFFFF4DE : COL_TEXT);
                t.textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.LEFT);
            });
            b.text.layout(l -> l.marginLeft(7f));
            if (checked) {
                applyButtonTheme(b, COL_SELECTED_LIT, 0xFFC48C42, COL_SELECTED_HOVER);
                b.style(st -> st.background(rect(COL_SELECTED_BG)).overlay(new ColorBorderTexture(1, 0xFFFFD98A)));
            } else {
                applyButtonTheme(b, COL_BTN, COL_BTN_HOVER, COL_BTN_PRESSED);
                b.style(st -> st.overlay(new ColorBorderTexture(1, COL_LINE)));
            }
        }

        private Button actionButton(String text, Runnable action) {
            return actionButton(text, false, action);
        }

        private Button actionButton(String text, boolean primary, Runnable action) {
            Button button = new Button();
            if (primary) {
                stylePrimaryButton(button, 8.5f);
            } else {
                styleContainedButton(button, 8.5f);
            }
            button.setText(Component.literal(text));
            button.layout(l -> {
                l.widthPercent(100);
                l.height(20f);
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            button.setOnClick(event -> action.run());
            return button;
        }

        private Button compactButton(String text, float width, Runnable action) {
            return compactButton(text, width, false, action);
        }

        private Button compactButton(String text, float width, boolean primary, Runnable action) {
            Button button = new Button();
            if (primary) {
                stylePrimaryButton(button, 8f);
            } else {
                styleContainedButton(button, 8f);
            }
            button.setText(Component.literal(text));
            button.layout(l -> {
                l.width(width);
                l.height(19f);
                l.minWidth(0f);
                l.flexShrink(0f);
                l.marginVertical(1f);
                l.marginHorizontal(1f);
            });
            button.setOnClick(event -> action.run());
            return button;
        }

        /** 可随容器伸缩的紧凑按钮（用于按钮组行，避免窄屏下按钮组整体溢出）。 */
        private Button flexButton(String text, float baseWidth, Runnable action) {
            Button button = compactButton(text, baseWidth, action);
            button.layout(l -> {
                l.flexGrow(1f);
                l.flexShrink(1f);
                l.minWidth(0f);
            });
            return button;
        }

        /** 让输入框在一行内占据标签/按钮之外的剩余宽度，宽度不足时可收缩到 0 而不挤出整行。 */
        private static void flexibleWidth(UIElement el, float baseWidth) {
            el.layout(l -> {
                l.width(baseWidth);
                l.flexGrow(1f);
                l.flexShrink(1f);
                l.minWidth(0f);
            });
        }

        private static Label sectionTitle(String text) {
            Label l = fixedLabel(text, 13f, COL_ACCENT);
            l.textStyle(t -> t.fontSize(8.5f));
            l.layout(lay -> {
                lay.widthPercent(100);
                lay.height(13f);
                lay.minWidth(0f);
                lay.flexShrink(0f);
                lay.marginTop(3f);
            });
            return l;
        }

        /** 固定高度的单行标签：minWidth(0) 防止 Taffy min-width:auto 把盒子撑出父容器，HIDE 保证首行宽不超过内容宽。 */
        private static Label fixedLabel(String text, float height, int color) {
            Label label = new Label();
            label.setText(Component.literal(text));
            label.textStyle(t -> {
                t.textColor(color);
                t.fontSize(8.5f);
                t.adaptiveWidth(false);
                t.textWrap(TextWrap.HIDE);
            });
            label.setOverflowVisible(false);
            label.layout(l -> {
                l.widthPercent(100);
                l.height(height);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            return label;
        }

        /** 可自动折行并按行数调整高度的提示标签（放在弹窗滚动主体内，长说明不会横向溢出或被单行截断）。 */
        private static Label wrapLabel(String text, int color) {
            Label label = fixedLabel(text, 12f, color);
            label.textStyle(t -> {
                t.textWrap(TextWrap.WRAP);
                t.adaptiveHeight(true);
                t.lineSpacing(2.5f);
            });
            label.layout(l -> {
                l.heightAuto();
                l.minHeight(14f);
                l.flexShrink(0f);
                l.paddingVertical(1f);
            });
            return label;
        }

        private static TextField field(String initial, boolean responder) {
            TextField tf = new TextField();
            tf.setText(initial == null ? "" : initial, false);
            tf.textFieldStyle(s -> s.fontSize(8.5f).focusOverlay(outline(COL_ACCENT)));
            tf.style(s -> s.backgroundTexture(rect(COL_INPUT)).overlay(outline(COL_LINE)));
            tf.layout(l -> {
                l.height(19f);
                l.widthPercent(100);
                l.minWidth(0f);
            });
            return tf;
        }

        private static TextField field(String initial, String placeholder, boolean responder) {
            TextField tf = field(initial, responder);
            if (placeholder != null && !placeholder.isEmpty()) {
                tf.textFieldStyle(s -> s.placeholder(Component.literal(placeholder)));
            }
            return tf;
        }

        private static TextField floatField(float initial, float width) {
            TextField tf = field(String.format(Locale.ROOT, "%.3f", initial), false);
            tf.setNumbersOnlyFloat(-16f, 16f);
            tf.layout(l -> l.width(width));
            return tf;
        }

        private static float floatOr(TextField tf, float fallback) {
            try {
                return Float.parseFloat(tf.getText().trim());
            } catch (Exception e) {
                return fallback;
            }
        }

        private static Integer parseIntSafe(String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (Exception e) {
                return null;
            }
        }

        private static List<Integer> parseIntList(String text) {
            if (text == null) {
                return null;
            }
            String[] parts = text.split(",");
            if (parts.length < 3 || parts.length > 8) {
                return null;
            }
            List<Integer> out = new ArrayList<>();
            for (String p : parts) {
                Integer v = parseIntSafe(p);
                if (v == null) {
                    return null;
                }
                out.add(v);
            }
            return out;
        }

        private static JsonObject obj(Object... kv) {
            JsonObject o = new JsonObject();
            for (int i = 0; i + 1 < kv.length; i += 2) {
                String k = String.valueOf(kv[i]);
                Object v = kv[i + 1];
                if (v instanceof String s) {
                    o.addProperty(k, s);
                } else if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
                    o.addProperty(k, (Number) v);
                } else if (v instanceof Float || v instanceof Double) {
                    o.addProperty(k, (Number) v);
                } else if (v instanceof Boolean b) {
                    o.addProperty(k, b);
                } else if (v instanceof JsonArray arr) {
                    o.add(k, arr);
                } else if (v instanceof JsonObject jo) {
                    o.add(k, jo);
                }
            }
            return o;
        }

        private boolean requireFace() {
            if (selectedId == null || selectedFace < 0) {
                setStatus("! 请先在 3D 网格上点击一个面", true);
                return false;
            }
            return true;
        }

        private PartState selectedPart() {
            return selectedId == null || workbench == null ? null : workbench.session().part(selectedId);
        }

        private static boolean partSlotRequired(WorkbenchSession ws, PartState part, String slotFieldText) {
            String s = slotFieldText.isEmpty() ? part.slot() : slotFieldText;
            return ws.requiredSlots().contains(s);
        }

        private static List<String> portsOf(Blueprint bp, PartState part) {
            if (bp != null) {
                Optional<BlueprintPart> bpp = bp.partById(part.partId());
                if (bpp.isPresent()) {
                    List<String> out = new ArrayList<>();
                    for (BlueprintPort p : bpp.get().ports()) {
                        out.add(p.id());
                    }
                    if (!out.isEmpty()) {
                        return out;
                    }
                }
            }
            PartTemplateDef tpl = GloryData.partTemplate(part.templateId());
            return tpl != null ? tpl.ports() : List.of();
        }

        private ResourceLocation resolveUvAtlasTexture(PartState part, PartMeshData mesh) {
            if (mesh != null) {
                String atlas = mesh.activeUv().atlas();
                if (atlas != null && !atlas.isBlank()) {
                    ResourceLocation rl = ResourceLocation.tryParse(atlas);
                    if (rl != null && Minecraft.getInstance().getResourceManager().getResource(rl).isPresent()) {
                        return rl;
                    }
                }
            }
            return PartMaterialResolver.forEditor(part, mesh != null ? mesh : PartMeshData.cube(0.2f, 0.2f, 0.2f, ""))
                    .values().stream().findFirst()
                    .map(PartMaterialResolver.PartLook::texture).orElse(PartMaterialResolver.FALLBACK_TEXTURE);
        }

        private void syncUvFieldsFromUv(PartMeshData.UvFace uv, boolean fromCanvas) {
            if (uv == null) {
                return;
            }
            if (!u0Field.isFocused()) {
                u0Field.setText(String.format(Locale.ROOT, "%.4f", uv.u0()), false);
            }
            if (!v0Field.isFocused()) {
                v0Field.setText(String.format(Locale.ROOT, "%.4f", uv.v0()), false);
            }
            if (!u1Field.isFocused()) {
                u1Field.setText(String.format(Locale.ROOT, "%.4f", uv.u1()), false);
            }
            if (!v1Field.isFocused()) {
                v1Field.setText(String.format(Locale.ROOT, "%.4f", uv.v1()), false);
            }
            if (!uvRotField.isFocused()) {
                uvRotField.setText(String.valueOf(uv.rot()), false);
            }
            if (selectedId != null) {
                PartMeshData m = currentMesh(selectedId);
                if (m != null && !uvAtlasField.isFocused()) {
                    uvAtlasField.setText(m.activeUv().atlas(), false);
                }
            }
        }

        private void updateUvInfoLabel(PartMeshData.UvFace uv) {
            if (uv != null) {
                uvInfoLabel.setText(Component.literal(String.format(Locale.ROOT,
                        "face #%d  uv=[%.2f,%.2f..%.2f,%.2f] rot=%d",
                        selectedFace, uv.u0(), uv.v0(), uv.u1(), uv.v1(), uv.rot())));
            }
        }

        private String uniquePartId(String base) {
            Set<String> existing = new HashSet<>();
            for (PartState p : workbench.session().parts()) {
                existing.add(p.partId());
            }
            for (int i = 1; i < 200; i++) {
                String candidate = base + "_" + i;
                if (!existing.contains(candidate)) {
                    return candidate;
                }
            }
            return base + "_x";
        }

        private static List<ResourceLocation> sortedWeaponTypes() {
            List<ResourceLocation> types = new ArrayList<>(GloryData.weaponTypes().keySet());
            types.sort(Comparator.comparing(ResourceLocation::toString));
            if (types.isEmpty()) {
                types.add(WorkbenchSession.DEFAULT_WEAPON_TYPE);
            }
            return types;
        }

        private static Component weaponTypeComponent(ResourceLocation rl) {
            return Component.translatableWithFallback("weapon_type."
                    + (rl == null ? "glory_forge" : rl.getNamespace()) + "."
                    + (rl == null ? "" : rl.getPath()), shortId(rl));
        }

        private static String weaponTypeLabel(ResourceLocation rl) {
            return weaponTypeComponent(rl).getString();
        }

        private static String materialDisplayLabel(MaterialDef def, ResourceLocation id) {
            String fallback = def.displayName() == null || def.displayName().isBlank()
                    ? (id != null ? id.getPath() : "材料") : def.displayName();
            if (id == null) {
                return fallback;
            }
            return Component.translatableWithFallback("material." + id.getNamespace() + "." + id.getPath(), fallback).getString();
        }

        private static String attrDisplayLabel(String key) {
            return switch (key) {
                case "attack" -> "攻击";
                case "attackSpeed" -> "攻速";
                case "durability" -> "耐久";
                case "weight" -> "重量";
                case "reach" -> "攻击距离";
                default -> key;
            };
        }

        private static String translateAssemblyErrors(List<com.morrow.glorymod.assembly.AssemblyRules.Error> errors) {
            List<String> names = new ArrayList<>();
            for (var err : errors) {
                names.add(switch (err) {
                    case NO_PARTS -> "没有部件";
                    case REQUIRED_SLOT_MISSING -> "缺少必需槽位";
                    case DISCONNECTED -> "非魔法部件连接图未连通";
                    case FLOATING -> "存在物理浮空/未与主体接触的部件（黄框）";
                    case OVERLAP_TOO_HIGH -> "部件重叠超过阈值";
                    case MISSING_MATERIAL -> "存在未填充材料的部件";
                });
            }
            return String.join("、", names);
        }

        private static String shortId(ResourceLocation rl) {
            return rl == null ? "-" : rl.getPath();
        }

        private static String joinLimit(List<String> list, int max) {
            StringBuilder sb = new StringBuilder();
            int n = Math.min(list.size(), max);
            for (int i = 0; i < n; i++) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(list.get(i));
            }
            if (list.size() > max) {
                sb.append("...");
            }
            return sb.toString();
        }

        private record PartLinkView(String port, String to, String toPort) {
        }

        private boolean previewAttempted;
        private boolean previewFramed;

        /**
         * 打开界面后的默认取景：按场景内全部部件的实际世界包围盒求中心与半径，
         * 让模型始终居中且完整可见（修复成品/蓝图部件摆在锚点上方 1~1.5 格时整把武器落在视野外），
         * 并把相机略微上调（默认俯视 25° → 32°）。只做一次，之后保留玩家自己的旋转/缩放。
         */
        private void framePreviewIfNeeded() {
            if (previewFramed || objects.isEmpty()) {
                return;
            }
            float cw = editor.scene.getContentWidth(), ch = editor.scene.getContentHeight();
            if (cw <= 2f || ch <= 2f) {
                return;
            }
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            boolean any = false;
            Vector3f tmp = new Vector3f();
            for (PartSceneObject obj : objects.values()) {
                float[] b = obj.localBounds();
                if (b == null || b.length < 6) {
                    continue;
                }
                Matrix4f world = obj.transform().localToWorldMatrix();
                for (int i = 0; i < 8; i++) {
                    tmp.set((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]);
                    world.transformPosition(tmp);
                    minX = Math.min(minX, tmp.x); maxX = Math.max(maxX, tmp.x);
                    minY = Math.min(minY, tmp.y); maxY = Math.max(maxY, tmp.y);
                    minZ = Math.min(minZ, tmp.z); maxZ = Math.max(maxZ, tmp.z);
                }
                any = true;
            }
            if (!any) {
                return;
            }
            Vector3f center = new Vector3f((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f);
            float hx = (maxX - minX) * 0.5f, hy = (maxY - minY) * 0.5f, hz = (maxZ - minZ) * 0.5f;
            float radius = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
            radius = Math.max(radius, 0.05f);
            float aspect = Math.max(0.35f, cw / ch);
            // 场景使用透视相机（竖直 FOV 60°，相机距中心 = zoom），可见半高 = zoom·tan(30°)、半宽 = 半高·aspect
            float tanHalf = (float) Math.tan(Math.toRadians(30.0));
            float need = Math.max(radius / tanHalf, radius / (tanHalf * aspect));
            float zoom = clamp(need * 1.16f, 0.6f, 64f);
            editor.scene.setCenter(center);
            editor.scene.setCameraYawAndPitch(-135f, 32f);
            editor.scene.setZoom(zoom);
            previewFramed = true;
        }

        /** 只预览编辑器的部件，不再为预览复制、更新或异步缓存玩家周围的方块。 */
        private void ensurePreview(List<PartState> parts) {
            if (previewAttempted || parts.isEmpty()) return;
            previewAttempted = true;
            try {
                // LDLib2 的 Scene 只有在渲染核心非空时才会调用世界渲染回调（部件网格挂在该回调上）；
                // 绘制台登记锚点周围 3×3×3 作为摆放参考；锻造台组装与精修页面只登记空气方块，不渲染地面/周边方块。
                editor.scene.createScene(player.level()).setTickWorld(false).useCacheBuffer();
                editor.scene.setRenderedCore(stationMode == 0 ? previewCore(anchor) : previewAirCore(anchor));
                editor.scene.setCenter(new Vector3f(anchor));
                editor.scene.setZoom(1.6f);
                editor.scene.setActive(true);
            } catch (RuntimeException | LinkageError failure) {
                // 本次打开不再重试，保留部件列表和表单供玩家操作。
                GloryForge.LOGGER.error("[工作台] 三维预览初始化失败，页面类型 {}", stationMode, failure);
                editor.scene.setDisplay(false);
                editor.addChild(wrapLabel(Component.translatable("bench.glory_forge.preview_error").getString(), 0xFF742D19));
            }
        }

        /** 组装/精修预览的无地面核心：从锚点向上找一个空气方块（只满足 Scene 需要非空渲染核心，不显示任何方块）。 */
        private List<net.minecraft.core.BlockPos> previewAirCore(Vector3f anchor) {
            net.minecraft.core.BlockPos origin = net.minecraft.core.BlockPos.containing(anchor.x, anchor.y, anchor.z);
            for (int dy = 0; dy <= 8; dy++) {
                net.minecraft.core.BlockPos p = origin.above(dy);
                if (player != null && player.level().getBlockState(p).isAir()) {
                    return List.of(p);
                }
            }
            return List.of(origin.above(8));
        }

        /** 绘制台预览场景的最小渲染核心（锚点所在方块及相邻 26 格）。 */
        private static List<net.minecraft.core.BlockPos> previewCore(Vector3f anchor) {
            net.minecraft.core.BlockPos origin = net.minecraft.core.BlockPos.containing(anchor.x, anchor.y, anchor.z);
            List<net.minecraft.core.BlockPos> core = new ArrayList<>(27);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        core.add(origin.offset(dx, dy, dz));
                    }
                }
            }
            return core;
        }

        // ------------------------------------------------------------------ 独立小游戏弹窗（保留 M4-M7）

        /** 关闭当前弹窗（恢复工作台可交互）；只移除根容器上的遮罩子节点，不触碰工作台本体。 */
        private void closeModal() {
            if (modalOverlay != null) {
                root.removeChild(modalOverlay);
            }
            clearModalStateOnly();
        }

        private void clearModalStateOnly() {
            modalOverlay = null;
            activeGame = GameKind.NONE;
            maze = null;
            mazeMoves = null;
            mazeGrid = null;
            mazeHint = null;
            mazeCellTextures.clear();
            mazeSubmitted = false;
            mazeHeldDirs.clear();
            mazeHoldStartMs = 0L;
            mazeLastStepMs = 0L;
            polishSubmitted = false;
            polishHint = null;
        }

        /** 用户主动关闭弹窗（右上角 ×、取消按钮、ESC、点击遮罩外）：通知服务端取消挑战，立即释放互斥状态。 */
        private void dismissModal(boolean notifyServer) {
            if (modalOverlay == null) {
                return;
            }
            boolean hadChallenge = activeGame != GameKind.NONE
                    || (workbench != null && workbench.session().phase() == WorkbenchSession.Phase.MAZE);
            if (notifyServer && hadChallenge) {
                int attempt = activeGame == GameKind.MAZE ? mazeAttemptId
                        : (activeGame == GameKind.POLISH ? polishAttemptId : 0);
                PacketDistributor.sendToServer(new C2SCancelChallengePayload(attempt));
            }
            closeModal();
            if (notifyServer && hadChallenge) {
                setStatus("已取消当前挑战，可继续编辑", false);
            }
        }

        private void onKeyDown(UIEvent e) {
            if (e.keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (modalOverlay != null && !hasOpenDialog()) {
                    dismissModal(true);
                    e.stopPropagation();
                }
                return;
            }
            if (activeGame != GameKind.MAZE || maze == null || mazeSubmitted || modalOverlay == null || hasOpenDialog()) {
                return;
            }
            int dir = mazeDirForKey(e.keyCode);
            if (dir >= 0) {
                long now = System.currentTimeMillis();
                if (now - mazeLastStepMs >= 100L) {
                    mazeLastStepMs = now;
                    mazeHoldStartMs = now;
                    moveMaze(dir);
                }
                e.stopPropagation();
            }
        }

        /** 按住 WASD / 方向键时的连续移动：初始延迟 200ms 后每 100ms 走一格，松开对应按键立即停止。 */
        private void tickMazeHeldMovement() {
            if (mazeHeldDirs.isEmpty() || activeGame != GameKind.MAZE || maze == null || mazeSubmitted
                    || modalOverlay == null || hasOpenDialog()) {
                return;
            }
            int dir = mazeHeldDirs.get(mazeHeldDirs.size() - 1);
            long now = System.currentTimeMillis();
            if (now - mazeHoldStartMs >= 200L && now - mazeLastStepMs >= 100L) {
                mazeLastStepMs = now;
                moveMaze(dir);
            }
        }

        private boolean hasOpenDialog() {
            for (UIElement child : root.getChildren()) {
                if (child instanceof Dialog) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 打开独立居中弹窗：全 UI 半透明黑遮罩（拦截底层点击）+ 居中固定尺寸小窗。
         * 顶部标题栏固定带右上角 × 关闭按钮（不随主体滚动隐藏）；返回小窗主体容器。
         */
        private float lastModalW = 300f;
        private float lastModalH = 250f;

        private UIElement openModal(String title, float width, float height) {
            return openModal(title, width, height, 0xB0000000, Sprites.BORDER);
        }

        private UIElement openModal(String title, float width, float height, int overlayColor, IGuiTexture windowBackground) {
            closeModal();

            float rootW = root.getSizeWidth() > 10f ? root.getSizeWidth() : Math.min(width + 20f, screenLogicalW());
            float rootH = root.getSizeHeight() > 10f ? root.getSizeHeight() : Math.min(height + 20f, screenLogicalH());
            float winW = Math.max(120f, Math.min(width, rootW - 12f));
            float winH = Math.max(100f, Math.min(height, rootH - 12f));
            lastModalW = winW;
            lastModalH = winH;

            modalOverlay = new UIElement();
            modalOverlay.layout(l -> {
                l.positionType(TaffyPosition.ABSOLUTE);
                l.left(0f);
                l.top(0f);
                l.widthPercent(100);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.alignItems(AlignItems.CENTER);
                l.justifyContent(AlignContent.CENTER);
            });
            modalOverlay.style(s -> s.backgroundTexture(new ColorRectTexture(overlayColor)).zIndex(100));

            UIElement window = new UIElement();
            window.layout(l -> {
                l.width(winW);
                l.height(winH);
                l.maxWidth(rootW - 6f);
                l.maxHeight(rootH - 6f);
                l.minWidth(0f);
                l.minHeight(0f);
                l.flexDirection(FlexDirection.COLUMN);
                l.alignItems(AlignItems.CENTER);
                l.gapRow(4f);
                l.paddingAll(8f);
            });
            window.style(s -> s.backgroundTexture(rect(0xFF2B2118)).overlay(new ColorBorderTexture(2, 0xFFB0803C)));
            UIElement header = row(22f, 4f);
            header.layout(l -> {
                l.widthPercent(100);
                l.flexShrink(0f);
            });
            Label titleLabel = fixedLabel(title, 15f, COL_GOLD);
            titleLabel.textStyle(t -> {
                t.fontSize(9f);
                t.textColor(COL_GOLD);
            });
            titleLabel.layout(l -> {
                l.widthAuto();
                l.flexGrow(1f);
                l.flexShrink(1f);
                l.minWidth(0f);
            });
            Button closeBtn = compactButton("×", 20f, () -> dismissModal(true));
            closeBtn.layout(l -> {
                l.width(22f);
                l.flexGrow(0f);
                l.flexShrink(0f);
            });
            header.addChildren(titleLabel, closeBtn);
            window.addChild(header);

            // 主体放进滚动容器并返回其内容容器：调用方继续 addChild 到返回值即可，超高内容自动滚动而不溢出窗口
            ScrollerView body = new ScrollerView();
            body.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            body.viewContainer(vc -> vc.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.alignItems(AlignItems.CENTER);
                l.widthPercent(100);
                l.minWidth(0f);
                l.gapRow(4f);
            }));
            // viewPort 默认自带不透明 Sprites.BORDER，改为全透明让窗口底板（含半透明底板）直接透出来
            body.viewPort.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
            themeScroller(body);
            window.addChild(body);
            modalOverlay.addChild(window);
            root.addChild(modalOverlay);
            return body.viewContainer;
        }

        // ------------------------------------------------------------------ 迷宫小游戏

        void beginMaze(S2CMazeStartPayload payload) {
            // 半透明遮罩与半透明弹窗底板：透过迷宫地面可以直接看到背后的工作台与场景
            UIElement window = openModal("迷宫挑战", 300f, 285f, 0x40000000, Sprites.BORDER.copy().setColor(0x8CFFFFFF));
            activeGame = GameKind.MAZE;

            this.maze = MazeGenerator.generate(payload.seed(), payload.faces(), payload.mazeParams());
            this.mazeMoves = new java.io.ByteArrayOutputStream();
            this.mazeCell = maze.start();
            this.mazeCollisions = 0;
            this.mazeAttemptId = payload.attemptId();
            this.mazeSubmitted = false;
            this.mazeHeldDirs.clear();

            Label tip = wrapLabel("WASD 或方向键移动（支持按住连走），也可点击按钮；走到金色终点", 0xFFF2E6CC);
            window.addChild(tip);

            int w = 2 * maze.cols() + 1;
            int h = 2 * maze.rows() + 1;
            mazeGridWidth = w;
            float maxGridW = Math.max(80f, Math.min(260f, lastModalW - 32f));
            float maxGridH = Math.max(60f, Math.min(180f, lastModalH - 112f));
            float cell = Math.max(1.5f, Math.min(12f, Math.min(maxGridW / w, maxGridH / h)));

            mazeGrid = new UIElement();
            mazeGrid.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.alignItems(AlignItems.CENTER);
            });
            for (int ry = 0; ry < h; ry++) {
                UIElement row = new UIElement();
                row.layout(l -> {
                    l.flexDirection(FlexDirection.ROW);
                    l.height(cell);
                });
                for (int rx = 0; rx < w; rx++) {
                    ColorRectTexture texture = new ColorRectTexture(0xFF2A2118);
                    UIElement el = new UIElement();
                    el.layout(l -> {
                        l.width(cell);
                        l.height(cell);
                    });
                    el.style(s -> s.backgroundTexture(texture));
                    row.addChild(el);
                    mazeCellTextures.add(texture);
                }
                mazeGrid.addChild(row);
            }
            window.addChild(mazeGrid);

            UIElement controls = new UIElement();
            controls.layout(l -> {
                l.flexDirection(FlexDirection.ROW);
                l.gapColumn(4f);
            });
            controls.layout(l -> l.widthPercent(100).minWidth(0f));
            controls.addChildren(
                    mazeButton("上", 0),
                    mazeButton("右", 1),
                    mazeButton("下", 2),
                    mazeButton("左", 3));
            window.addChild(controls);

            UIElement actionRow = row(22f, 6f);
            actionRow.layout(l -> l.widthPercent(100).minWidth(0f));
            actionRow.addChildren(
                    flexButton("重走迷宫", 100f, this::resetMazeAttempt),
                    flexButton("取消挑战", 90f, () -> dismissModal(true)));
            window.addChild(actionRow);

            mazeHint = fixedLabel("", 11f, 0xFFF2E6CC);
            window.addChild(mazeHint);

            refreshMazeColors();
            updateMazeHint();
            setStatus("迷宫挑战已开始：请到达金色格子", false);
        }

        /** 重置本次迷宫尝试的位置、步数与碰撞计数（同一 attemptId，无需重新向服务器申请）。 */
        private void resetMazeAttempt() {
            if (maze == null || mazeMoves == null) {
                return;
            }
            mazeCell = maze.start();
            mazeMoves.reset();
            mazeCollisions = 0;
            mazeSubmitted = false;
            refreshMazeColors();
            updateMazeHint();
        }

        private Button mazeButton(String text, int dir) {
            Button button = new Button();
            styleContainedButton(button, 8.5f);
            button.setText(Component.literal(text));
            button.layout(l -> {
                l.width(50f);
                l.height(18f);
                l.flexShrink(1f);
                l.minWidth(24f);
            });
            button.setOnClick(event -> moveMaze(dir));
            return button;
        }

        private boolean isMazeFloor(int rx, int ry) {
            boolean oddX = (rx & 1) == 1;
            boolean oddY = (ry & 1) == 1;
            if (oddX && oddY) {
                return true;
            }
            if (oddX) {
                int cx = rx / 2;
                int cy = ry / 2 - 1;
                if (cx < 0 || cx >= maze.cols() || cy < 0 || cy >= maze.rows()) {
                    return false;
                }
                return maze.canMove(cy * maze.cols() + cx, 2);
            }
            if (oddY) {
                int cy = ry / 2;
                int cx = rx / 2 - 1;
                if (cx < 0 || cx >= maze.cols() || cy < 0 || cy >= maze.rows()) {
                    return false;
                }
                return maze.canMove(cy * maze.cols() + cx, 1);
            }
            return false;
        }

        private void refreshMazeColors() {
            if (maze == null || mazeCellTextures.isEmpty()) {
                return;
            }
            int w = 2 * maze.cols() + 1;
            int h = 2 * maze.rows() + 1;
            int playerRx = 2 * (mazeCell % maze.cols()) + 1;
            int playerRy = 2 * (mazeCell / maze.cols()) + 1;
            int goalRx = 2 * (maze.goal() % maze.cols()) + 1;
            int goalRy = 2 * (maze.goal() / maze.cols()) + 1;
            for (int ry = 0; ry < h; ry++) {
                for (int rx = 0; rx < w; rx++) {
                    int color;
                    if (rx == playerRx && ry == playerRy) {
                        color = 0xFF5B9FC7;
                    } else if (rx == goalRx && ry == goalRy) {
                        color = 0xFFE0A84C;
                    } else {
                        // 可行走地面半透明（alpha ~0.33），墙体保持较深实色以清晰区分通道
                        color = isMazeFloor(rx, ry) ? 0x66B7A57F : 0xD92A2118;
                    }
                    int index = ry * mazeGridWidth + rx;
                    if (index < mazeCellTextures.size()) {
                        mazeCellTextures.get(index).setColor(color);
                    }
                }
            }
        }

        private void updateMazeHint() {
            if (mazeHint == null) {
                return;
            }
            float quality = QualityMath.quality(mazeCollisions, 0.05f, 0.25f);
            mazeHint.setText(Component.literal(String.format(Locale.ROOT,
                    "碰撞：%d 次   步数：%d   预计品质：%.2f", mazeCollisions, mazeMoves.size(), quality)));
        }

        private void moveMaze(int dir) {
            if (activeGame != GameKind.MAZE || maze == null || mazeMoves == null || mazeSubmitted) {
                return;
            }
            mazeMoves.write(dir);
            if (maze.canMove(mazeCell, dir)) {
                mazeCell = maze.neighbor(mazeCell, dir);
            } else {
                mazeCollisions++;
            }
            refreshMazeColors();
            updateMazeHint();
            if (mazeCell == maze.goal()) {
                mazeSubmitted = true;
                mazeHint.setText(Component.literal("已到达终点，服务端校验中…"));
                PacketDistributor.sendToServer(new C2SMazeSubmitPayload(mazeAttemptId, mazeMoves.toByteArray(), mazeCollisions));
            }
        }

        void finishMaze(S2CMazeResultPayload payload) {
            if (activeGame == GameKind.MAZE) {
                closeModal();
            }
            String msg = Component.translatable(payload.messageKey()).getString();
            if (payload.ok()) {
                msg = msg + String.format(Locale.ROOT, "  品质=%.2f  碰撞=%d", payload.quality(), payload.collisions());
            }
            setStatus((payload.ok() ? "+ " : "! ") + msg, !payload.ok());
        }

        // ------------------------------------------------------------------ 打磨九宫格

        void beginPolish(S2CPolishStartPayload payload) {
            int[] numbers = payload.numbers();
            if (numbers.length != PolishGrid.CELLS) {
                return;
            }
            UIElement window = openModal("打磨九宫格", 260f, 210f);
            activeGame = GameKind.POLISH;

            this.polishNumbers = numbers.clone();
            this.polishAttemptId = payload.attemptId();
            this.polishOrder = new byte[PolishGrid.CELLS];
            this.polishNextIndex = 0;
            this.polishSubmitted = false;
            this.polishStartMillis = System.currentTimeMillis();

            Label tip = wrapLabel(String.format(Locale.ROOT, "按 1-9 顺序点击（≤%dms 品质 %.1f，≤%dms 品质 %.1f，其余 %.1f）",
                    payload.fullThresholdMs(), payload.qualityFull(),
                    payload.goodThresholdMs(), payload.qualityGood(),
                    payload.qualityPoor()), 0xFFBFAE8C);
            window.addChild(tip);

            float polishCellW = Math.max(28f, Math.min(56f, (lastModalW - 60f) / 3f));
            float polishGap = Math.max(2f, Math.min(6f, (lastModalW - 30f - 3 * polishCellW) / 2f));
            final float cellW = polishCellW;
            final float gap = polishGap;
            UIElement grid = new UIElement();
            grid.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.alignItems(AlignItems.CENTER);
                l.gapRow(gap);
            });
            for (int row = 0; row < 3; row++) {
                UIElement rowEl = new UIElement();
                rowEl.layout(l -> {
                    l.flexDirection(FlexDirection.ROW);
                    l.gapColumn(gap);
                });
                for (int col = 0; col < 3; col++) {
                    int cell = row * 3 + col;
                    Button cellButton = new Button();
                    styleContainedButton(cellButton, 9f);
                    cellButton.setText(Component.literal(String.valueOf(polishNumbers[cell])));
                    cellButton.layout(l -> {
                        l.width(cellW);
                        l.height(Math.min(26f, cellW * 0.5f));
                        l.minWidth(0f);
                    });
                    cellButton.setOnClick(event -> clickPolish(cell));
                    polishButtons[cell] = cellButton;
                    rowEl.addChild(cellButton);
                }
                grid.addChild(rowEl);
            }
            window.addChild(grid);

            polishHint = fixedLabel("下一个：1", 11f, 0xFFF2E6CC);
            window.addChild(polishHint);
            window.addChild(actionButton("取消挑战", () -> dismissModal(true)));
        }

        private void clickPolish(int cell) {
            if (activeGame != GameKind.POLISH || polishSubmitted) {
                return;
            }
            int expected = polishNextIndex + 1;
            if (polishNumbers[cell] != expected) {
                polishHint.setText(Component.literal("顺序错误，下一个：" + expected));
                return;
            }
            polishOrder[polishNextIndex] = (byte) cell;
            polishNextIndex++;
            if (polishNextIndex < PolishGrid.CELLS) {
                polishHint.setText(Component.literal("下一个：" + (polishNextIndex + 1)));
                return;
            }
            polishSubmitted = true;
            int elapsedMs = (int) Math.min(Integer.MAX_VALUE,
                    Math.max(0L, System.currentTimeMillis() - polishStartMillis));
            polishHint.setText(Component.literal("服务端校验中…"));
            PacketDistributor.sendToServer(new C2SSubmitPolishPayload(polishAttemptId, polishOrder, elapsedMs));
        }

        void finishPolish(S2CPolishResultPayload payload) {
            if (activeGame == GameKind.POLISH) {
                closeModal();
            }
            refreshInspector(workbench.session(), currentBlueprint());
        }

        // ------------------------------------------------------------------ 部件替换（M5）

        private void openReplaceModal() {
            String id = selectedId != null ? selectedId : WorkbenchSession.DEMO_PART_ID;
            PartState part = workbench.session().part(id);
            if (part == null) {
                return;
            }
            UIElement window = openModal("替换材料：" + part.partId(), 380f, 250f);
            activeGame = GameKind.NONE;

            Label warn1 = wrapLabel("选择要更换的材料，锻造时消耗。", 0xFFFF9A8C);
            Label warn2 = wrapLabel("更换后该部件的打磨、宝石与铭文将会清除。", 0xFFFF9A8C);
            window.addChild(warn1);
            window.addChild(warn2);

            Label tip = wrapLabel(String.format(Locale.ROOT,
                    "模板与预算 %d mb 不变，需要以下材料：", part.budgetMb()), 0xFFBFAE8C);
            window.addChild(tip);

            List<Map.Entry<ResourceLocation, MaterialDef>> materials = new ArrayList<>(GloryData.materials().entrySet());
            materials.sort((a, b) -> a.getKey().toString().compareTo(b.getKey().toString()));
            int candidates = 0;
            for (Map.Entry<ResourceLocation, MaterialDef> entry : materials) {
                MaterialDef def = entry.getValue();
                String name = materialDisplayLabel(def, entry.getKey());
                String preferredForm = null;
                if (part.fills().size() == 1 && entry.getKey().equals(part.fills().get(0).materialId())) {
                    preferredForm = part.fills().get(0).form();
                }
                // 每个材料只展示按标签规则（金属阈值 / 木材原木 / 魔法独立 / 其他）当前生效的一种形态与向上取整数量
                com.morrow.glorymod.material.MaterialCostRules.CostQuote quote =
                        com.morrow.glorymod.material.MaterialCostRules.quoteForVolume(def, preferredForm, part.budgetMb()).orElse(null);
                if (quote == null) {
                    continue;
                }
                if (part.fills().size() == 1) {
                    MaterialFill only = part.fills().get(0);
                    if (only.materialId().equals(entry.getKey())
                            && quote.form().equals(only.form())
                            && only.volumeMb() == quote.volumeMb()) {
                        continue;
                    }
                }
                net.minecraft.world.item.Item qItem = BuiltInRegistries.ITEM.get(quote.itemId());
                String itemName = qItem != null ? qItem.getDefaultInstance().getHoverName().getString() : name;
                String label = String.format(Locale.ROOT, "%s ×%d（%dmb）", itemName, quote.units(), quote.volumeMb());
                Button button = new Button();
                styleContainedButton(button, 8.5f);
                button.setText(Component.literal(label));
                button.layout(l -> {
                    l.widthPercent(100);
                    l.height(18f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                button.setOnClick(event -> {
                    closeModal();
                    PacketDistributor.sendToServer(new C2SRequestReplacePayload(
                            part.partId(), entry.getKey(), quote.form()));
                });
                window.addChild(button);
                candidates++;
            }
            if (candidates == 0) {
                window.addChild(fixedLabel("当前预算下没有其它可用材料", 11f, 0xFFF2E6CC));
            }
            Button cancel = new Button();
            styleContainedButton(cancel, 8.5f);
            cancel.setText(Component.literal("取消"));
            cancel.layout(l -> {
                l.width(80f);
                l.height(18f);
                l.minWidth(0f);
            });
            cancel.setOnClick(event -> closeModal());
            window.addChild(cancel);
        }

        void finishReplace(S2CReplaceResultPayload payload) {
            if (activeGame == GameKind.MAZE) {
                closeModal();
            }
            if (!payload.ok()) {
                refreshInspector(workbench.session(), currentBlueprint());
                return; // 失败原因随后由 notice 显示在状态栏
            }
            PartState replaced = workbench.session().part(payload.partId());
            PartSceneObject obj = objects.get(payload.partId());
            if (replaced != null && obj != null) {
                obj.refresh(replaced, currentMesh(payload.partId()));
            }
            refreshInspector(workbench.session(), currentBlueprint());
            showReplaceResult(payload);
        }

        private void showReplaceResult(S2CReplaceResultPayload payload) {
            List<AttrDiff> diffs = payload.diffs();
            int lines = Math.max(1, diffs.size());
            float height = Math.min(260f, 95f + lines * 12f + 22f);
            UIElement window = openModal("替换结果", 380f, height);
            activeGame = GameKind.NONE;

            window.addChild(fixedLabel(String.format(Locale.ROOT,
                    "部件：%s  品质：%.2f  打磨重置：%s",
                    payload.partId(), payload.quality(), payload.polishReset() ? "是" : "否"), 11f, 0xFFF2E6CC));
            Label warn = fixedLabel("材料已选好。", 11f, 0xFFFF9A8C);
            window.addChild(warn);

            if (diffs.isEmpty()) {
                window.addChild(fixedLabel("属性无变化", 11f, 0xFFF2E6CC));
            } else {
                for (AttrDiff d : diffs) {
                    window.addChild(fixedLabel(String.format(Locale.ROOT,
                            "%s：%.3f → %.3f（%+.3f）", attrDisplayLabel(d.attribute()), d.before(), d.after(), d.delta()), 11f, 0xFFF2E6CC));
                }
            }
            window.addChild(actionButton("关闭", this::closeModal));
        }

        // ------------------------------------------------------------------ 成品武器精修模式（手持成品右键工作台）

        private void buildRefineLayout() {
            addTitleBanner("淬鋒礪器", "title_anvil.png", 1180, 273);
            UIElement bar = new UIElement();
            topBar = bar;
            bar.layout(l -> {
                l.widthPercent(100);
                l.height(22f);
                l.flexDirection(FlexDirection.ROW);
                l.alignItems(AlignItems.CENTER);
                l.gapColumn(5f);
                l.flexShrink(0f);
                l.minWidth(0f);
            });
            refineWeaponLabel = fixedLabel("银武", 16f, COL_ACCENT);
            refineWeaponLabel.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.flexShrink(1f);
                l.minWidth(0f);
            });
            bar.addChild(refineWeaponLabel);
            bar.addChild(compactButton("说明", 34f, this::openRefineHelpDialog));
            bar.addChild(compactButton("记录", 34f, this::openCraftLogDialog));
            bar.addChild(compactButton("关闭", 44f, () -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.player.closeContainer();
                }
            }));
            root.addChild(bar);

            UIElement body = new UIElement();
            body.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.flexDirection(FlexDirection.ROW);
                l.gapColumn(5f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            root.addChild(body);

            // 左栏：成品武器部件列表（只选部件用于打磨/镶嵌，不能改外形）
            UIElement left = new UIElement();
            leftPanel = left;
            left.layout(l -> {
                l.width(172f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(3f);
                l.paddingAll(4f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            stylePanel(left, COL_PANEL, COL_LINE);
            left.style(s -> s.overlay(new ColorBorderTexture(2, 0xFFB0803C)));
            body.addChild(left);
            Label refineLeftTitle = fixedLabel("部件", 13f, COL_ACCENT);
            refineLeftTitle.textStyle(t -> t.fontSize(9f));
            left.addChild(refineLeftTitle);
            ScrollerView ps = new ScrollerView();
            ps.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minHeight(0f);
                l.minWidth(0f);
            });
            ps.viewContainer(vc -> vc.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.widthPercent(100);
                l.gapRow(2f);
            }));
            ps.viewPort.style(s -> s.backgroundTexture(new ColorRectTexture(0x00000000)));
            ps.viewPort.layout(l -> l.paddingAll(1f));
            themeScroller(ps);
            refinePartsContainer = ps.viewContainer;
            left.addChild(ps);

            // 中栏：只读 3D 预览（绝不挂 Gizmo）
            UIElement center = new UIElement();
            centerPanel = center;
            center.layout(l -> {
                l.flex(1f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(4f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            body.addChild(center);
            editor.layout(l -> {
                l.flexDirection(FlexDirection.COLUMN);
                l.widthPercent(100);
                l.flex(1f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            editor.topBar.layout(l -> {
                l.widthPercent(100);
                l.height(16f);
                l.flexShrink(0f);
                l.minWidth(0f);
            });
            editor.scene.layout(l -> {
                l.widthPercent(100);
                l.flex(1f);
                l.minWidth(0f);
                l.minHeight(0f);
            });
            editor.scene.setActive(false);
            center.addChild(editor);
            // 3D 预览下方：槽位直达条（打磨 / 灵纹槽 / 嵌灵位），点击直接进入对应编辑页
            refineSlotBar = row(20f, 4f);
            refineSlotBar.layout(l -> {
                l.widthPercent(100f);
                l.height(20f);
                l.flexShrink(0f);
                l.minWidth(0f);
                l.gapColumn(4f);
            });
            refineSlotPolish = slotChip("打磨 · -", () -> CraftScreen.open("polish", selectedId, ""));
            refineSlotRune = slotChip("灵纹槽 · -", () -> CraftScreen.open("rune", selectedId, ""));
            refineSlotGem = slotChip("嵌灵位 · -", () -> {
                if (selectedId == null) {
                    setStatus("! 请先选择要镶嵌宝石的部件", true);
                    return;
                }
                CraftScreen.open("gem", selectedId, defaultGemId());
            });
            refineSlotBar.addChildren(refineSlotPolish, refineSlotRune, refineSlotGem);
            center.addChild(refineSlotBar);
            stripGizmoSpaceButton();
            themeEditorChrome();
            editor.setTransformGizmoTarget(null);
            editor.disableTransformGizmo();

            // 右栏：结果预览 + 加工入口 + 选中部件 / 已镶嵌 / 题字
            UIElement right = new UIElement();
            rightPanel = right;
            right.layout(l -> {
                l.width(272f);
                l.heightPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.paddingAll(4f);
                l.minWidth(0f);
                l.minHeight(0f);
                l.flexShrink(1f);
            });
            stylePanel(right, COL_PANEL, COL_LINE);
            right.style(s -> s.overlay(new ColorBorderTexture(2, 0xFFB0803C)));
            body.addChild(right);
            ScrollerView rs = pageScroller(right);
            UIElement box = rs.viewContainer;
            box.layout(l -> l.gapRow(3f));

            // 1) 成品预览：按「进攻 / 生存 / 机动」分组显示当前属性 + 最近一次加工变化
            UIElement rResult = new UIElement();
            rResult.layout(l -> {
                l.widthPercent(100f);
                l.paddingAll(4f);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(2f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            stylePanel(rResult, COL_CARD, COL_LINE);
            rResult.addChild(fixedLabel("成品预览", 13f, COL_ACCENT));
            refineStatsBox = column(2f);
            refineStatsBox.layout(l -> {
                l.widthPercent(100f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            rResult.addChild(refineStatsBox);
            refineDeltaLabel = wrapLabel("", COL_OK);
            refineDeltaLabel.setDisplay(false);
            rResult.addChild(refineDeltaLabel);
            box.addChild(rResult);

            // 2) 选中部件详情（完整度 / 打磨 / 铭文 / 光效 / 材料）
            UIElement rInfo = new UIElement();
            rInfo.layout(l -> {
                l.widthPercent(100f);
                l.paddingAll(4f);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(2f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            stylePanel(rInfo, COL_CARD, COL_LINE);
            refineSelPartLabel = fixedLabel("选中部件 -", 14f, COL_TEXT);
            rInfo.addChild(refineSelPartLabel);
            refinePolishLabel = wrapLabel("未打磨", COL_DIM);
            rInfo.addChild(refinePolishLabel);
            box.addChild(rInfo);

            // 3) 加工入口：主操作（打磨 / 铭文 / 宝石 / 换材）+ 光效与修复
            box.addChild(sectionTitle("加工入口"));
            UIElement rowA = row(22f, 4f);
            rowA.addChildren(
                    flexButton("打磨 · 去疵", 100f, () -> CraftScreen.open("polish", selectedId, "")),
                    flexButton("铭文 · 灵纹槽", 100f, () -> CraftScreen.open("rune", selectedId, "")));
            box.addChild(rowA);
            UIElement rowB = row(22f, 4f);
            rowB.addChildren(
                    flexButton("宝石 · 嵌灵位", 100f, () -> {
                        if (selectedId == null) {
                            setStatus("! 请先选择要镶嵌宝石的部件", true);
                            return;
                        }
                        CraftScreen.open("gem", selectedId, defaultGemId());
                    }),
                    flexButton("更换部件材料", 100f, () -> openReplacePicker(selectedId)));
            box.addChild(rowB);
            UIElement rowC = row(22f, 4f);
            rowC.addChildren(
                    flexButton("改形 · 外形微调", 100f, () -> CraftScreen.open("reshape", selectedId, "")),
                    flexButton("修复 · 查看用料", 100f, () -> CraftScreen.open("repair", selectedId, "")));
            box.addChild(rowC);
            UIElement rowD = row(22f, 4f);
            rowD.addChildren(
                    flexButton("切换铭文光效", 100f, () -> CraftScreen.toggle("glow", selectedId)),
                    flexButton("切换宝石光效", 100f, () -> CraftScreen.toggle("sparkle", selectedId)));
            box.addChild(rowD);

            box.addChild(sectionTitle("宝石"));
            refineGemCapLabel = fixedLabel("宝石孔 - / -", 13f, COL_DIM);
            box.addChild(refineGemCapLabel);
            refineGemListContainer = new UIElement();
            refineGemListContainer.layout(l -> {
                l.widthPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(2f);
            });
            box.addChild(refineGemListContainer);

            box.addChild(sectionTitle("武器题字（无附魔效果）"));
            refineInsLabel = fixedLabel("铭文  -", 13f, COL_GOLD);
            box.addChild(refineInsLabel);
            inscriptionField = field("", "输入铭文", false);
            ItemStack curStack = workStack();
            String curIns = curStack.get(ModDataComponents.WEAPON_INSCRIPTION.get());
            if (curIns != null) {
                inscriptionField.setText(curIns, false);
            }
            box.addChild(inscriptionField);
            UIElement insRow = row(22f, 4f);
            refineInsRow = insRow;
            insRow.layout(l -> l.minWidth(0f));
            insRow.addChildren(
                    flexButton("刻写", 68f, () -> sendRefine("inscribe", "", C2SRefineWeaponPayload.NIL_ITEM,
                            -1, inscriptionField.getText())),
                    flexButton("清除", 68f, () -> sendRefine("inscribe", "", C2SRefineWeaponPayload.NIL_ITEM, -1, "")));
            box.addChild(insRow);
            if(staged()){inscriptionField.setDisplay(false);insRow.setDisplay(false);refineInsLabel.setText(Component.literal("取走武器后可题字"));}

            buildRefineBottomBar();
            setStatus("精修模式", false);
        }

        /** 精修页底部固定结算条：第一行状态/结果提示，第二行属性摘要 + 品质 + 主操作「完成并取走」。 */
        private void buildRefineBottomBar() {
            UIElement bar = new UIElement();
            bar.layout(l -> {
                l.widthPercent(100);
                l.height(40f);
                l.flexShrink(0f);
                l.minWidth(0f);
                l.minHeight(0f);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(2f);
                l.paddingHorizontal(2f);
            });
            statusLabel = fixedLabel("精修模式", 15f, 0xFF4E3D28);
            statusLabel.layout(l -> {
                l.widthPercent(100);
                l.height(15f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            bar.addChild(statusLabel);
            UIElement line = row(20f, 6f);
            refineBottomSummary = fixedLabel("攻击 - · 攻速 - · 重量 - · 耐久 -", 15f, 0xFF4E3D28);
            refineBottomSummary.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            hashLabel = fixedLabel("", 15f, 0xFF4E3D28);
            hashLabel.layout(l -> {
                l.width(58f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            refineTakeButton = compactButton("完成并取走", 84f, true, CraftScreen::take);
            refineTakeButton.setDisplay(false);
            line.addChildren(refineBottomSummary, hashLabel, refineTakeButton);
            bar.addChild(line);
            root.addChild(bar);
        }

        private Button slotChip(String text, Runnable action) {
            Button b = compactButton(text, 96f, action);
            b.layout(l -> {
                l.flexGrow(1f);
                l.flexShrink(1f);
                l.minWidth(0f);
            });
            return b;
        }

        private static UIElement statRow(String tag, String text, int color) {
            UIElement r = new UIElement();
            r.layout(l -> {
                l.widthPercent(100);
                l.minWidth(0f);
                l.flexDirection(FlexDirection.ROW);
                l.alignItems(AlignItems.FLEX_START);
                l.gapColumn(4f);
                l.flexShrink(0f);
            });
            Label t = fixedLabel(tag, 12f, COL_ACCENT);
            t.textStyle(ts -> ts.fontSize(8f));
            t.layout(l -> {
                l.width(26f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            Label v = wrapLabel(text, color);
            v.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.minWidth(0f);
                l.flexShrink(1f);
            });
            r.addChildren(t, v);
            return r;
        }

        private static String fmtNum(double v, int decimals) {
            return String.format(Locale.ROOT, "%." + decimals + "f", v);
        }

        private static String fmtSigned(double v) {
            if (Math.abs(v - Math.rint(v)) < 1e-6) {
                return String.format(Locale.ROOT, "%+.0f", v);
            }
            return String.format(Locale.ROOT, "%+.2f", v);
        }

        /** 属性变化是否属于「变好」（重量越低越好，其余越高越好）。 */
        private static boolean diffIsGood(AttrDiff d) {
            if ("weight".equals(d.attribute())) {
                return d.delta() <= 0;
            }
            return d.delta() >= 0;
        }

        private void openRefineHelpDialog() {
            FittedDialog d = baseDialog("精修说明", 400f);
            UIElement box = column(3f);
            box.layout(l -> l.widthPercent(100f).minWidth(0f));
            box.addChild(fixedLabel("流程", 14f, COL_ACCENT));
            box.addChild(fixedLabel("· 左侧选部件；成品预览按 进攻 / 生存 / 机动 显示属性与最近变化。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 加工入口：打磨·去疵 / 铭文·灵纹槽 / 宝石·嵌灵位 / 更换部件材料 / 改形·外形微调。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 改形为同拓扑微调（长/宽/厚 75%~125%、锥度），铭文/宝石不会错位，放大按体积补料。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 更换材料、镶嵌宝石前可先预览消耗与属性变化。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 中间预览下方「打磨 / 灵纹槽 / 嵌灵位」可直接点击进入编辑页。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 切换铭文/宝石光效只改变显示，不影响属性；修复可查看用料清单。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 台面有成品时右下出现「完成并取走」；取走后界面保留可继续精修。", 14f, COL_TEXT));
            box.addChild(fixedLabel("· 结果与失败原因显示在底部状态栏；右上「记录」查看最近操作。", 14f, COL_DIM));
            d.addContent(box);
            d.setBodyHeight(128f);
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void openCraftLogDialog() {
            FittedDialog d = baseDialog("工艺记录", 360f);
            UIElement box = column(3f);
            box.layout(l -> l.widthPercent(100f).minWidth(0f));
            List<CraftLogEntry> entries = new ArrayList<>();
            synchronized (CRAFT_LOG) {
                entries.addAll(CRAFT_LOG);
            }
            if (entries.isEmpty()) {
                box.addChild(fixedLabel("暂无工艺记录", 14f, COL_DIM));
            } else {
                int shown = 0;
                for (int i = entries.size() - 1; i >= 0 && shown < 10; i--, shown++) {
                    CraftLogEntry e = entries.get(i);
                    String time = String.format(Locale.ROOT, "%tT", new java.util.Date(e.time()));
                    box.addChild(wrapLabel(time + "  " + e.text(), e.error() ? COL_DANGER : COL_TEXT));
                }
            }
            d.addContent(box);
            int lines = Math.min(Math.max(1, entries.size()), 10);
            d.setBodyHeight(Math.min(200f, Math.max(36f, 18f + lines * 16f)));
            addSingleCloseButton(d, "关闭");
            d.show(root);
        }

        private void sendRefine(String action, String partId, ResourceLocation itemId, int index, String text) {
            PacketDistributor.sendToServer(new C2SRefineWeaponPayload(action, partId, itemId, index, text));
        }

        private void selectRefinePart(String partId) {
            selectedId = partId;
            selectedFace = -1;
            refreshRefineAll();
        }

        private String refineStackSignature(ItemStack stack) {
            AssemblyProgress prog = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            var ws = stack.get(ModDataComponents.WEAPON_STATS.get());
            String ins = stack.get(ModDataComponents.WEAPON_INSCRIPTION.get());
            var meshes = stack.get(ModDataComponents.WEAPON_MESHES.get());
            return (staged() ? "staged" : "held") + ":"
                    + (prog != null ? prog.revision() + ":" + prog.parts().hashCode() : "noprog") + ":"
                    + (ins == null ? "" : ins) + ":" + stack.getDamageValue() + ":"
                    + (meshes != null ? meshes.hashCode() : 0) + ":"
                    + (ws != null ? ws.hashCode() : 0) + ":" + (selectedId == null ? "" : selectedId);
        }

        private void refreshRefineAll() {
            if (!refineMode || root == null) {
                return;
            }
            ItemStack stack = workStack();
            if (!(stack.getItem() instanceof ModularWeaponItem)) {
                return;
            }
            lastRefineStackSig = refineStackSignature(stack);
            AssemblyProgress prog = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            List<PartState> parts = prog != null ? prog.parts() : List.of();
            ensurePreview(parts);

            Set<String> alive = new HashSet<>();
            for (PartState p : parts) {
                alive.add(p.partId());
            }
            for (String id : new ArrayList<>(objects.keySet())) {
                if (!alive.contains(id)) {
                    editor.removeSceneObject(objects.remove(id));
                }
            }
            for (PartState part : parts) {
                PartMeshData mesh = resolveRefineMesh(stack, part);
                PartSceneObject obj = objects.get(part.partId());
                if (obj == null) {
                    obj = new PartSceneObject(part, mesh);
                    obj.setPickListener(this::onPartPicked);
                    editor.addSceneObject(obj);
                    objects.put(part.partId(), obj);
                } else {
                    obj.refresh(part, mesh);
                }
                applyTransform(obj, part.transform()); // 外形锁定：始终以物品组件中的变换渲染
                obj.setSelected(part.partId().equals(selectedId));
                obj.setSelectedFace(-1);
                obj.setErrorHighlight(false);
            }
            if (selectedId == null || !alive.contains(selectedId)) {
                selectedId = parts.isEmpty() ? null : parts.get(0).partId();
            }
            for (PartSceneObject o : objects.values()) {
                o.setSelected(o.partId().equals(selectedId));
            }
            if (handArmObj != null && handArmObj.getScene() != null) {
                editor.removeSceneObject(handArmObj);
            }
            editor.setTransformGizmoTarget(null);

            refineWeaponLabel.setText(Component.literal(stack.getHoverName().getString()
                    + (prog != null ? "  ·  " + weaponTypeLabel(prog.weaponType()) : "")));
            var stats = stack.get(ModDataComponents.WEAPON_STATS.get());
            if (hashLabel != null && stats != null) {
                hashLabel.setText(Component.literal(String.format(Locale.ROOT, "品质 %.2f", stats.quality())));
            }

            // 左栏部件按钮
            clearChildrenOf(refinePartsContainer);
            for (PartState p : parts) {
                StringBuilder sb = new StringBuilder(p.partId()).append("  [").append(p.slot()).append(']');
                Button b = new Button();
                styleContainedButton(b, 8.5f);
                boolean pSel = p.partId().equals(selectedId);
                if (pSel) {
                    applyButtonTheme(b, COL_SELECTED_HOVER, COL_SELECTED_LIT, COL_SELECTED_PRESSED);
                    b.style(s2 -> s2.background(rect(COL_SELECTED_BG)).overlay(new ColorBorderTexture(2, 0xFFFFC978)));
                }
                b.setText(Component.literal(sb.toString()));
                b.layout(l -> {
                    l.widthPercent(100);
                    l.height(20f);
                    l.minWidth(0f);
                    l.flexShrink(0f);
                });
                b.textStyle(t -> t.textColor(pSel ? 0xFFFFF4DE : COL_TEXT));
                String pid = p.partId();
                b.setOnClick(e -> selectRefinePart(pid));
                refinePartsContainer.addChild(b);
            }

            // 选中部件详情
            PartState sel = null;
            for (PartState p : parts) {
                if (p.partId().equals(selectedId)) {
                    sel = p;
                    break;
                }
            }
            refineSelPartLabel.setText(Component.literal(sel != null
                    ? "选中  " + sel.partId() + "  ·  槽位 " + sel.slot() : "未选择部件"));
            if (sel == null) {
                refinePolishLabel.setText(Component.literal("未选择部件"));
                refinePolishLabel.textStyle(t -> t.textColor(COL_DIM));
            } else if (sel.polish() != null) {
                refinePolishLabel.setText(Component.literal(polishSummary(sel)));
                final boolean polishDone = sel.polished();
                refinePolishLabel.textStyle(t -> t.textColor(polishDone ? COL_OK : COL_WARN));
            } else {
                refinePolishLabel.setText(Component.literal(polishSummary(sel)));
                refinePolishLabel.textStyle(t -> t.textColor(COL_DIM));
            }

            if(sel!=null){var f=sel.finish();String runeTxt=(f.hasRune(0)?(f.rune().isBlank()?"铭文":f.rune())+" · "+f.level()+"级":"无")+(f.hasRune(1)?" / "+(f.rune2().isBlank()?"铭文":f.rune2())+" · "+f.level2()+"级":"");refinePolishLabel.setText(Component.literal("完整度 "+Math.round(f.integrity()*100)+"% · "+polishSummary(sel)+"\n铭文："+runeTxt+"\n光效：铭文"+(f.glow()?"开":"关")+" · 宝石"+(f.sparkle()?"开":"关")+"\n按住 Shift 查看材料详情"+materialDetails(sel)));}
            // 宝石：只显示已镶嵌宝石信息（镶嵌在独立子页面「宝石镶嵌」中选类型与放置）
            int maxGems = 2;
            try {
                maxGems = GloryConfig.GEM_MAX_PER_PART.get();
            } catch (Throwable ignored) {
            }
            List<GemItemView> socketed = new ArrayList<>();
            if (sel != null) {
                for (int i = 0; i < sel.gems().size(); i++) {
                    socketed.add(new GemItemView(i, sel.gems().get(i).itemId(), sel.gems().get(i).label(), sel.gems().get(i).attributes()));
                }
            }
            refineGemCapLabel.setText(Component.literal("已镶嵌 " + socketed.size() + " / " + maxGems));
            clearChildrenOf(refineGemListContainer);
            if (socketed.isEmpty()) {
                refineGemListContainer.addChild(fixedLabel("尚未镶嵌宝石", 12f, COL_DIM));
            }
            for (GemItemView gv : socketed) {
                UIElement r = row(22f, 4f);
                r.layout(l -> l.minWidth(0f));
                Label l = fixedLabel("槽 " + (gv.index + 1) + " · " + gv.label + "  " + formatAttrMap(gv.attrs), 13f, COL_ACCENT);
                l.textStyle(t -> t.textWrap(TextWrap.WRAP));
                l.layout(x -> {
                    x.flex(1f);
                    x.widthAuto();
                    x.minWidth(0f);
                    x.flexShrink(1f);
                });
                r.addChild(l);
                refineGemListContainer.addChild(r);
            }

            String ins = stack.get(ModDataComponents.WEAPON_INSCRIPTION.get());
            boolean stagedNow = staged();
            // 「完成并取走」只在台面有成品时出现；取走后界面留在精修页（台面已空 → 题字可用）
            if (refineTakeButton != null) {
                refineTakeButton.setDisplay(stagedNow);
            }
            if (stagedNow) {
                refineInsLabel.setText(Component.literal("取走武器后可题字"));
                if (inscriptionField != null) inscriptionField.setDisplay(false);
                if (refineInsRow != null) refineInsRow.setDisplay(false);
            } else {
                refineInsLabel.setText(Component.literal("铭文  " + (ins == null || ins.isEmpty() ? "-" : "「" + ins + "」")));
                if (inscriptionField != null) inscriptionField.setDisplay(true);
                if (refineInsRow != null) refineInsRow.setDisplay(true);
            }
            if (inscriptionField != null && !inscriptionField.isFocused()) {
                String curIns = stack.get(ModDataComponents.WEAPON_INSCRIPTION.get());
                String want = curIns == null ? "" : curIns;
                if (!want.equals(inscriptionField.getText())) {
                    inscriptionField.setText(want, false);
                }
            }

            // ---- 成品预览：属性分组 + 最近加工变化 + 底部摘要 + 槽位直达条 ----
            var statsNow = stack.get(ModDataComponents.WEAPON_STATS.get());
            AssemblyProgress progNow = stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());
            int revNow = progNow != null ? progNow.revision() : -1;
            Map<String, Double> curAttrs = statsNow != null ? statsNow.attributes() : Map.of();
            if (prevRefineRevision >= 0 && revNow != prevRefineRevision) {
                if (prevRefineAttrs != null && !prevRefineAttrs.equals(curAttrs)) {
                    lastRefineDiffs = com.morrow.glorymod.replace.ReplaceDiff.diff(prevRefineAttrs, curAttrs).stream()
                            .filter(d -> Math.abs(d.delta()) > 1e-6).toList();
                } else {
                    lastRefineDiffs = List.of();
                }
            } else if (prevRefineRevision < 0) {
                lastRefineDiffs = List.of();
            }
            prevRefineRevision = revNow;
            prevRefineAttrs = curAttrs.isEmpty() ? null : new LinkedHashMap<>(curAttrs);

            if (refineStatsBox != null) {
                clearChildrenOf(refineStatsBox);
                if (statsNow == null) {
                    refineStatsBox.addChild(fixedLabel("暂无属性数据", 12f, COL_DIM));
                } else {
                    var shown = com.morrow.glorymod.craft.Care.scaled(stack, statsNow);
                    var sp = com.morrow.glorymod.material.StatFormulas.params();
                    double atk = shown.attribute("attack", 0.0);
                    double spd = com.morrow.glorymod.material.StatFormulas.panelAttackSpeed(shown.attribute("attackSpeed", 0.0), sp);
                    double dur = shown.attribute("durability", 0.0);
                    double weight = shown.attribute("weight", 0.0);
                    double reach = shown.attribute("reach", Double.NaN);
                    String atkLine = "攻击 " + fmtNum(atk, 2) + " · 攻速 " + fmtNum(spd, 2)
                            + (Double.isNaN(reach) ? "" : " · 攻击距离 " + fmtNum(
                                    com.morrow.glorymod.weapon.WeaponReach.effectiveReach(reach), 1) + " 格");
                    String survLine = "耐久 " + fmtNum(dur, 0);
                    String mobLine = "重量 " + fmtNum(weight, 2) + " kg";
                    refineStatsBox.addChild(statRow("进攻", atkLine, COL_TEXT));
                    refineStatsBox.addChild(statRow("生存", survLine, COL_TEXT));
                    refineStatsBox.addChild(statRow("机动", mobLine, COL_TEXT));
                    if (refineBottomSummary != null) {
                        refineBottomSummary.setText(Component.literal("攻击 " + fmtNum(atk, 2) + " · 攻速 " + fmtNum(spd, 2)
                                + " · 重量 " + fmtNum(weight, 2) + " kg · 耐久 " + fmtNum(dur, 0)));
                    }
                }
            }
            if (refineDeltaLabel != null) {
                if (lastRefineDiffs.isEmpty()) {
                    refineDeltaLabel.setDisplay(false);
                    refineDeltaLabel.setText(Component.literal(""));
                } else {
                    StringBuilder dsb = new StringBuilder("最近变化：");
                    boolean anyBad = false;
                    for (AttrDiff d : lastRefineDiffs) {
                        if (dsb.length() > 5) dsb.append(" · ");
                        dsb.append(attrDisplayLabel(d.attribute())).append(' ').append(fmtSigned(d.delta()));
                        if (Math.abs(d.delta()) > 1e-6 && !diffIsGood(d)) anyBad = true;
                    }
                    refineDeltaLabel.setText(Component.literal(dsb.toString()));
                    final int dcol = anyBad ? COL_WARN : COL_OK;
                    refineDeltaLabel.textStyle(t -> t.textColor(dcol));
                    refineDeltaLabel.setDisplay(true);
                }
            }
            if (refineSlotPolish != null) {
                if (sel == null) {
                    refineSlotPolish.setText(Component.literal("打磨 · -"));
                    refineSlotRune.setText(Component.literal("灵纹槽 · -"));
                    refineSlotGem.setText(Component.literal("嵌灵位 · -"));
                } else {
                    String polishTxt = "打磨 · " + polishShort(sel);
                    refineSlotPolish.setText(Component.literal(polishTxt));
                    var fin = sel.finish();
                    int runeCap = com.morrow.glorymod.part.RuneTuning.runeSlots(sel);
                    int runeCount = fin.runeCount();
                    refineSlotRune.setText(Component.literal("灵纹槽 · " + runeCount + "/" + runeCap));
                    refineSlotGem.setText(Component.literal("嵌灵位 · " + sel.gems().size() + "/" + gemSlotCap(sel)));
                }
            }
            editor.setTransformGizmoTarget(null);
        }

        private record GemItemView(int index, ResourceLocation itemId, String label, Map<String, Double> attrs) {
        }

        private static String polishTierText(int tier) {
            return switch (tier) {
                case 1 -> "差";
                case 2 -> "良";
                case 3 -> "优";
                default -> "无";
            };
        }

        /** 打磨状态摘要（docs/54-A：瑕疵/抛光 + 四方向加成）。 */
        private static String polishSummary(PartState p) {
            var ps = p.polish();
            int total = com.morrow.glorymod.polish.Blemishes.total(p);
            int cleared = total <= 0 ? 0 : Math.min(total, ps == null ? 0 : ps.cleared());
            String head;
            if (ps == null) {
                head = "未打磨" + (total > 0 ? "（瑕疵 " + cleared + "/" + total + "）" : "");
                return head;
            }
            head = (total > 0 && cleared >= total ? "已抛光" : "打磨中")
                    + (total > 0 ? " · 瑕疵 " + cleared + "/" + total : "");
            return head + " · 锋锐 +" + com.morrow.glorymod.polish.PolishState.pct(ps.edge())
                    + " 致密 +" + com.morrow.glorymod.polish.PolishState.pct(ps.dense())
                    + " 迅捷 +" + com.morrow.glorymod.polish.PolishState.pct(ps.swift())
                    + " 轻化 +" + com.morrow.glorymod.polish.PolishState.pct(ps.lightness());
        }

        private static String polishShort(PartState p) {
            var ps = p.polish();
            int total = com.morrow.glorymod.polish.Blemishes.total(p);
            int cleared = total <= 0 ? 0 : Math.min(total, ps == null ? 0 : ps.cleared());
            if (ps == null) {
                return total > 0 ? "瑕疵 " + cleared + "/" + total : "未打磨";
            }
            float best = Math.max(Math.max(ps.edge(), ps.dense()), Math.max(ps.swift(), ps.lightness()));
            return (total > 0 && cleared >= total ? "已抛光" : "瑕疵 " + cleared + "/" + total)
                    + " · 最高 +" + com.morrow.glorymod.polish.PolishState.pct(best);
        }

        private PartMeshData resolveRefineMesh(ItemStack stack, PartState part) {
            WeaponMeshes wm = stack.get(ModDataComponents.WEAPON_MESHES.get());
            if (wm == null) {
                return null;
            }
            String json = wm.meshes().get(part.meshId());
            if (json == null) {
                json = wm.meshes().get("meshes/" + part.partId() + ".json");
            }
            if (json == null) {
                return null;
            }
            if (refineMeshCache.containsKey(json)) {
                return refineMeshCache.get(json);
            }
            PartMeshData res = null;
            try {
                res = MeshJson.fromJson(com.google.gson.JsonParser.parseString(json).getAsJsonObject()).orElse(null);
            } catch (Throwable ignored) {
            }
            refineMeshCache.put(json, res);
            return res;
        }

        /** 宝石镶嵌子页默认选中的宝石：优先持有数量最多的类型，否则回落目录第一项/钻石。 */
        private String defaultGemId() {
            try {
                var defs = GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get());
                ResourceLocation best = null;
                int bestCount = -1;
                for (ResourceLocation gid : defs.keySet()) {
                    net.minecraft.world.item.Item it = BuiltInRegistries.ITEM.get(gid);
                    int c = it == null ? 0 : clientCountItem(it);
                    if (c > bestCount) {
                        bestCount = c;
                        best = gid;
                    }
                }
                if (best != null) {
                    return best.toString();
                }
            } catch (Throwable ignored) {
            }
            return "minecraft:diamond";
        }

        /** 客户端镜像服务端宝石槽位上限：取部件各材料 gemSlots 最小值，缺省为配置上限。 */
        private static int gemSlotCap(PartState part) {
            int cap = 2;
            try {
                cap = GloryConfig.GEM_MAX_PER_PART.get();
            } catch (Throwable ignored) {
            }
            if (part == null) {
                return cap;
            }
            int min = Integer.MAX_VALUE;
            for (MaterialFill f : part.fills()) {
                MaterialDef m = GloryData.material(f.materialId());
                if (m != null && m.gemSlots() >= 0) {
                    min = Math.min(min, m.gemSlots());
                }
            }
            return min == Integer.MAX_VALUE ? cap : min;
        }

        /** 创造模式：不校验也不消耗材料（与 AssemblyService/CraftServer 一致）。 */
        private static boolean creativePlayer() {
            var p = net.minecraft.client.Minecraft.getInstance().player;
            return p != null && p.isCreative();
        }

        private int clientCountItem(net.minecraft.world.item.Item item) {
            int total = 0;
            for (ItemStack st : player.getInventory().items) {
                if (!st.isEmpty() && st.is(item)) {
                    total += st.getCount();
                }
            }
            for (ItemStack st : player.getInventory().offhand) {
                if (!st.isEmpty() && st.is(item)) {
                    total += st.getCount();
                }
            }
            return total;
        }

        private static String formatAttrMap(Map<String, Double> attrs) {
            StringBuilder sb = new StringBuilder();
            List<Map.Entry<String, Double>> ordered = new ArrayList<>(attrs.entrySet());
            List<String> pref = List.of("attack", "attackSpeed", "durability", "weight");
            ordered.sort((a, b) -> {
                int ia = pref.indexOf(a.getKey()), ib = pref.indexOf(b.getKey());
                if (ia < 0) ia = 99;
                if (ib < 0) ib = 99;
                return ia != ib ? Integer.compare(ia, ib) : a.getKey().compareTo(b.getKey());
            });
            for (Map.Entry<String, Double> e : ordered) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                String num = String.format(Locale.ROOT, "%.2f", e.getValue());
                while (num.contains(".") && num.endsWith("0")) {
                    num = num.substring(0, num.length() - 1);
                }
                if (num.endsWith(".")) {
                    num = num.substring(0, num.length() - 1);
                }
                if (!num.startsWith("-")) {
                    num = "+" + num;
                }
                sb.append(attrDisplayLabel(e.getKey())).append(num);
            }
            return sb.toString();
        }

        // ------------------------------------------------------------------ 形态变换动画编辑

        private void buildAnimEditorPanel(UIElement parentBox) {
            animEditorPanel = new UIElement();
            animEditorPanel.layout(l -> {
                l.widthPercent(100);
                l.flexDirection(FlexDirection.COLUMN);
                l.gapRow(4f);
                l.paddingAll(6f);
                l.minWidth(0f);
                l.flexShrink(0f);
            });
            stylePanel(animEditorPanel, COL_CARD, COL_LINE);
            animEditorPanel.setDisplay(false);

            animHeaderLabel = fixedLabel("切换动画编辑", 14f, COL_GOLD);
            animEditorPanel.addChild(animHeaderLabel);
            animDirtyLabel = fixedLabel("", 13f, COL_WARN);
            animEditorPanel.addChild(animDirtyLabel);

            UIElement durRow = row(22f, 4f);
            animDurField = field("14", false);
            flexibleWidth(animDurField, 52f);
            durRow.addChildren(fixedLabel("时长", 16f, COL_DIM).layout(w(26f)), animDurField,
                    compactButton("设定", 40f, () -> {
                        Integer d = parseIntSafe(animDurField.getText());
                        if (d == null || d < 1 || d > 200) {
                            setStatus("! 动画时长应为 1~200 tick", true);
                            return;
                        }
                        animDraft = FormAnimSupport.withDurationTicks(animDraft, d, animDraftFormId);
                        animDirtyLabel.setText(Component.literal("* 未保存"));
                        seekAnimTo(Math.min(animPreviewTick, d));
                        setStatus("+ 动画时长已改为 " + d + " tick（保存后生效到蓝图）", false);
                    }));
            animEditorPanel.addChild(durRow);

            UIElement commitRow = row(22f, 4f);
            animCommitField = field("7", false);
            flexibleWidth(animCommitField, 48f);
            commitRow.addChildren(fixedLabel("提交", 16f, COL_DIM).layout(w(26f)), animCommitField,
                    compactButton("设定", 40f, () -> {
                        Integer c = parseIntSafe(animCommitField.getText());
                        if (c == null || animDraft == null || c < 0 || c > FormAnimSupport.durationTicks(animDraft)) {
                            setStatus("! 提交帧应在 0~动画时长之间", true);
                            return;
                        }
                        animDraft = FormAnimSupport.withCommitTick(animDraft, c, animDraftFormId);
                        animDirtyLabel.setText(Component.literal("* 未保存"));
                        setStatus("+ commit_form 提交帧已设为 " + c + " tick", false);
                    }));
            animEditorPanel.addChild(commitRow);

            UIElement playRow = row(22f, 5f);
            playRow.layout(l -> l.minWidth(0f));
            animPlayButton = flexButton("播放动画", 72f, this::toggleAnimPlayback);
            playRow.addChildren(animPlayButton, flexButton("回起点", 52f, () -> seekAnimTo(0)));
            animEditorPanel.addChild(playRow);

            UIElement scrubRow = row(23f, 4f);
            scrubRow.layout(l -> l.minWidth(0f));
            animTickField = field("0", false);
            flexibleWidth(animTickField, 34f);
            animTickField.layout(l -> l.height(18f).marginVertical(1f).marginHorizontal(1f));
            scrubRow.addChildren(fixedLabel("帧", 16f, COL_DIM).layout(w(14f)), animTickField,
                    compactButton("定位", 38f, () -> {
                        Integer t = parseIntSafe(animTickField.getText());
                        if (t != null) {
                            seekAnimTo(t);
                        }
                    }),
                    compactButton("-", 26f, () -> seekAnimTo(animPreviewTick - 1)),
                    compactButton("+", 26f, () -> seekAnimTo(animPreviewTick + 1)));
            animEditorPanel.addChild(scrubRow);

            animTargetLabel = fixedLabel("目标部件 -", 13f, COL_ACCENT);
            animEditorPanel.addChild(animTargetLabel);

            UIElement posRow = row(22f, 4f);
            axField = animNumField(-16f, 16f);
            ayField = animNumField(-16f, 16f);
            azField = animNumField(-16f, 16f);
            posRow.addChildren(fixedLabel("位置", 16f, COL_DIM).layout(w(24f)), axField, ayField, azField);
            animEditorPanel.addChild(posRow);

            UIElement rotRow = row(22f, 4f);
            arxField = animNumField(-360f, 360f);
            aryField = animNumField(-360f, 360f);
            arzField = animNumField(-360f, 360f);
            rotRow.addChildren(fixedLabel("旋转", 16f, COL_DIM).layout(w(24f)), arxField, aryField, arzField);
            animEditorPanel.addChild(rotRow);

            // 魔法部件允许缩放：仅在选中魔法部件时显示缩放数值行；非魔法部件仍锁定基础姿态缩放
            animScaleRow = row(22f, 4f);
            asxField = animNumField(0.05f, 16f);
            asyField = animNumField(0.05f, 16f);
            aszField = animNumField(0.05f, 16f);
            animScaleRow.addChildren(fixedLabel("缩放", 16f, COL_DIM).layout(w(24f)), asxField, asyField, aszField);
            animScaleRow.setDisplay(false);
            animEditorPanel.addChild(animScaleRow);
            animEditorPanel.addChild(actionButton("写为关键帧", true, this::writeAnimKeyFromFields));
            UIElement keyBtnRow = row(22f, 5f);
            keyBtnRow.layout(l -> l.minWidth(0f));
            keyBtnRow.addChildren(
                    flexButton("删除本帧", 70f, () -> {
                        if (animDraft != null && selectedId != null) {
                            animDraft = FormAnimSupport.removeKeyAtTick(animDraft, selectedId, animPreviewTick);
                            animDraftDirty = true;
                            animDirtyLabel.setText(Component.literal("* 未保存"));
                            applyAnimDraftTransforms();
                            setStatus("+ 已删除当前 tick 附近的关键帧", false);
                        }
                    }),
                    flexButton("重置本件", 70f, () -> {
                        PartState ps = selectedPart();
                        if (animDraft != null && ps != null) {
                            animDraft = FormAnimSupport.resetTrackToBase(animDraft, selectedId, ps.transform());
                            animDraftDirty = true;
                            animDirtyLabel.setText(Component.literal("* 未保存"));
                            applyAnimDraftTransforms();
                            syncAnimFieldsFromSelected();
                            setStatus("+ 已将该部件轨道重置为基础姿态", false);
                        }
                    }));
            animEditorPanel.addChild(keyBtnRow);
            animEditorPanel.addChild(actionButton("保存切换动画", true, this::saveAnimDraftToServer));

            parentBox.addChild(animEditorPanel);
        }

        private static TextField animNumField(float min, float max) {
            TextField tf = field("0", false);
            tf.setNumbersOnlyFloat(min, max);
            tf.layout(l -> {
                l.flex(1f);
                l.widthAuto();
                l.minWidth(0f);
                l.height(18f);
                l.marginVertical(1f);
                l.marginHorizontal(1f);
            });
            return tf;
        }

        private void enterAnimEdit(int formIndex) {
            WorkbenchSession ws = workbench.session();
            Blueprint bp = ws.blueprint().orElse(null);
            if (bp == null || formIndex <= 0 || formIndex >= bp.manifest().forms().size()) {
                setStatus("! 请选择第二个及以后的形态编辑切换动画（形态 0 使用当前基础姿态）", true);
                return;
            }
            BlueprintFormRef ref = bp.manifest().forms().get(formIndex);
            exitHandPoseMode();
            animEditFormIndex = formIndex;
            previewFormIndex = -1;
            previewTargetMap = Map.of();
            animDraftFormId = ref.formId().toString();
            var animJson = ref.switchAnimation().map(bp.animations()::get).orElse(null);
            if (animJson != null) {
                animDraft = animJson.deepCopy();
            } else {
                animDraft = FormAnimSupport.baseEmptyAnim(14);
                for (PartState ps : ws.parts()) {
                    animDraft = FormAnimSupport.upsertKey(animDraft, ps.partId(), 0, ps.transform());
                    animDraft = FormAnimSupport.upsertKey(animDraft, ps.partId(), 14, ps.transform());
                }
            }
            // 载入旧草稿时净化：非魔法部件缩放锁基础姿态，魔法部件保留关键帧缩放
            Map<String, TransformData> baseTfMap = new LinkedHashMap<>();
            java.util.Set<String> magicPartIds = new HashSet<>();
            for (PartState ps : ws.parts()) {
                baseTfMap.put(ps.partId(), ps.transform());
                if (ps.allowFloating()) {
                    magicPartIds.add(ps.partId());
                }
            }
            JsonObject cleanedDraft = FormAnimSupport.sanitize(animDraft, baseTfMap, animDraftFormId, magicPartIds);
            if (cleanedDraft != null) {
                animDraft = cleanedDraft;
            }
            animDraftDirty = false;
            animPlaying = false;
            animPlayPos = 0f;
            animPreviewTick = 0;
            animEditorPanel.setDisplay(true);
            animHeaderLabel.setText(Component.literal("编辑切换动画：" + ref.formId().getPath()
                    + " → " + weaponTypeLabel(ref.weaponType())));
            animDirtyLabel.setText(Component.literal("未保存"));
            animDurField.setText(String.valueOf(FormAnimSupport.durationTicks(animDraft)), false);
            animCommitField.setText(String.valueOf(FormAnimSupport.commitTick(animDraft)), false);
            animPlayButton.setText("播放动画");
            refreshAll(ws, false);
            applyAnimDraftTransforms();
            syncAnimFieldsFromSelected();
            refreshFormsHighlightSoon();
            setStatus("+ 正在编辑 " + ref.formId().getPath() + " 的切换动画", false);
        }

        private void stopAnimEditOnly() {
            animEditFormIndex = -1;
            animDraft = null;
            animPlaying = false;
            animDraftDirty = false;
            animPlayPos = 0f;
            animPreviewTick = 0;
            if (animEditorPanel != null) {
                animEditorPanel.setDisplay(false);
            }
        }

        private void exitPreviewAndAnimEdit() {
            previewFormIndex = -1;
            previewTargetMap = Map.of();
            stopAnimEditOnly();
            applyLiveTransforms(workbench.session());
            refreshFormsHighlightSoon();
        }

        /** 变形动画仅允许位移与旋转：把采样/目标变换的缩放替换为该部件基础姿态缩放（非魔法部件）。 */
        private static TransformData withoutAnimScale(TransformData tf, TransformData base) {
            return new TransformData(tf.px(), tf.py(), tf.pz(), tf.qx(), tf.qy(), tf.qz(), tf.qw(),
                    base.sx(), base.sy(), base.sz());
        }

        /** 魔法部件动画允许缩放：保留采样/目标缩放；非魔法部件仍锁定基础姿态缩放。 */
        private static TransformData constrainAnimScale(TransformData tf, PartState part) {
            if (part != null && part.allowFloating()) {
                return tf;
            }
            return withoutAnimScale(tf, part != null ? part.transform() : TransformData.IDENTITY);
        }

        private TransformData transformForCurrentMode(WorkbenchSession ws, PartState part) {
            if (animEditFormIndex >= 0 && animDraft != null) {
                return constrainAnimScale(FormAnimSupport.sample(animDraft, part.partId(), part.transform(), animPlayPos), part);
            }
            if (previewFormIndex >= 0 && previewTargetMap != null) {
                TransformData t = previewTargetMap.getOrDefault(part.partId(), part.transform());
                return constrainAnimScale(t, part);
            }
            return part.transform();
        }

        private void applyAnimDraftTransforms() {
            if (animEditFormIndex < 0 || animDraft == null) {
                return;
            }
            WorkbenchSession ws = workbench.session();
            boolean dragging = editor.getTransformGizmo().isDragging();
            for (PartState p : ws.parts()) {
                PartSceneObject obj = objects.get(p.partId());
                if (obj != null && !(dragging && p.partId().equals(selectedId))) {
                    applyTransform(obj, constrainAnimScale(
                            FormAnimSupport.sample(animDraft, p.partId(), p.transform(), animPlayPos), p));
                }
            }
            if (!dragging) {
                updateGizmoTarget();
            }
        }

        private void onAnimGizmoPose(PartSceneObject obj) {
            if (animDraft == null || selectedId == null) {
                return;
            }
            PartState basePart = selectedPart();
            TransformData tf = readTransform(obj);
            if (basePart != null && !basePart.allowFloating()) {
                tf = withoutAnimScale(tf, basePart.transform());
                // 非魔法部件拖动中如意外改到 localScale，立即复位为基础缩放，3D 画面也不出现缩放
                obj.transform().localScale(new Vector3f(basePart.transform().sx(), basePart.transform().sy(), basePart.transform().sz()));
            }
            if (!TransformData.isValid(tf)) {
                return;
            }
            int tick = Math.max(0, Math.round(animPlayPos));
            animPreviewTick = tick;
            animDraft = FormAnimSupport.upsertKey(animDraft, selectedId, tick, tf);
            animDraftDirty = true;
            animDirtyLabel.setText(Component.literal("* 有未保存的关键帧修改（记得点保存）"));
            if (animTickField != null && !animTickField.isFocused()) {
                animTickField.setText(String.valueOf(tick), false);
            }
            syncAnimFieldsFromTransform(tf);
        }

        private void syncAnimFieldsFromSelected() {
            if (animDraft == null || selectedId == null) {
                return;
            }
            PartState ps = selectedPart();
            TransformData base = ps != null ? ps.transform() : TransformData.IDENTITY;
            TransformData tf = FormAnimSupport.sample(animDraft, selectedId, base, animPreviewTick);
            if (animTargetLabel != null) {
                animTargetLabel.setText(Component.literal("目标部件：" + selectedId + "  当前帧：" + animPreviewTick));
            }
            syncAnimFieldsFromTransform(tf);
        }

        private void syncAnimFieldsFromTransform(TransformData tf) {
            syncingAnimFields = true;
            axField.setText(fmtF(tf.px()), false);
            ayField.setText(fmtF(tf.py()), false);
            azField.setText(fmtF(tf.pz()), false);
            float[] e = FormAnimSupport.quaternionToEulerDegrees(tf);
            arxField.setText(fmtF(e[0]), false);
            aryField.setText(fmtF(e[1]), false);
            arzField.setText(fmtF(e[2]), false);
            asxField.setText(fmtF(tf.sx()), false);
            asyField.setText(fmtF(tf.sy()), false);
            aszField.setText(fmtF(tf.sz()), false);
            syncingAnimFields = false;
            if (animTargetLabel != null && selectedId != null) {
                animTargetLabel.setText(Component.literal("目标部件：" + selectedId + "  当前帧：" + animPreviewTick));
            }
        }

        private static String fmtF(float v) {
            String s = String.format(Locale.ROOT, "%.2f", v);
            while (s.contains(".") && s.endsWith("0")) {
                s = s.substring(0, s.length() - 1);
            }
            return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
        }

        private void writeAnimKeyFromFields() {
            if (animEditFormIndex < 0 || animDraft == null || selectedId == null) {
                return;
            }
            int dur = FormAnimSupport.durationTicks(animDraft);
            int tick = Math.max(0, Math.min(dur, animPreviewTick));
            float px = floatOr(axField, 0f), py = floatOr(ayField, 0f), pz = floatOr(azField, 0f);
            float rx = floatOr(arxField, 0f), ry = floatOr(aryField, 0f), rz = floatOr(arzField, 0f);
            PartState bpPart = selectedPart();
            boolean magicScale = bpPart != null && bpPart.allowFloating();
            float sx = magicScale ? floatOr(asxField, bpPart.transform().sx()) : (bpPart != null ? bpPart.transform().sx() : 1f);
            float sy = magicScale ? floatOr(asyField, bpPart.transform().sy()) : (bpPart != null ? bpPart.transform().sy() : 1f);
            float sz = magicScale ? floatOr(aszField, bpPart.transform().sz()) : (bpPart != null ? bpPart.transform().sz() : 1f);
            TransformData t = FormAnimSupport.fromEulerDegrees(px, py, pz, rx, ry, rz, sx, sy, sz);
            if (!TransformData.isValid(t)) {
                setStatus("! 关键帧数值不合法", true);
                return;
            }
            animDraft = FormAnimSupport.upsertKey(animDraft, selectedId, tick, t);
            animDraftDirty = true;
            animDirtyLabel.setText(Component.literal("* 有未保存的关键帧修改（记得点保存）"));
            applyAnimDraftTransforms();
            syncAnimFieldsFromTransform(t);
            setStatus("+ 已写入 " + selectedId + " 在 tick " + tick + " 的关键帧", false);
        }

        private void seekAnimTo(int tick) {
            if (animDraft == null) {
                return;
            }
            int dur = FormAnimSupport.durationTicks(animDraft);
            int t = Math.max(0, Math.min(dur, tick));
            animPlaying = false;
            if (animPlayButton != null) {
                animPlayButton.setText("播放动画");
            }
            animPreviewTick = t;
            animPlayPos = t;
            if (animTickField != null && !animTickField.isFocused()) {
                animTickField.setText(String.valueOf(t), false);
            }
            applyAnimDraftTransforms();
            syncAnimFieldsFromSelected();
        }

        private void toggleAnimPlayback() {
            if (animDraft == null) {
                return;
            }
            if (animPlaying) {
                animPlaying = false;
                animPlayButton.setText("播放动画");
            } else {
                float dur = FormAnimSupport.durationTicks(animDraft);
                if (animPlayPos >= dur - 1e-3f) {
                    animPlayPos = 0f;
                }
                lastAnimPlayMs = System.currentTimeMillis();
                animPlaying = true;
                animPlayButton.setText("暂停播放");
            }
        }

        private void tickAnimPlayback() {
            if (animEditFormIndex < 0 || animDraft == null || !animPlaying) {
                return;
            }
            long now = System.currentTimeMillis();
            float dtTicks = (now - lastAnimPlayMs) / 50f;
            lastAnimPlayMs = now;
            animPlayPos += dtTicks;
            float dur = FormAnimSupport.durationTicks(animDraft);
            if (animPlayPos >= dur) {
                animPlayPos = dur;
                animPlaying = false;
                if (animPlayButton != null) {
                    animPlayButton.setText("播放动画");
                }
            }
            animPreviewTick = Math.round(animPlayPos);
            applyAnimDraftTransforms();
            if (animTickField != null && !animTickField.isFocused()) {
                animTickField.setText(String.valueOf(animPreviewTick), false);
            }
            if (axField != null && !axField.isFocused() && !arxField.isFocused()) {
                PartState ps = selectedPart();
                TransformData base = ps != null ? ps.transform() : TransformData.IDENTITY;
                syncAnimFieldsFromTransform(FormAnimSupport.sample(animDraft, selectedId, base, animPlayPos));
            }
        }

        private void saveAnimDraftToServer() {
            if (animEditFormIndex < 0 || animDraft == null || animDraftFormId.isEmpty()) {
                return;
            }
            sendOp("set_form_animation", obj("formId", animDraftFormId, "anim", animDraft), true);
            animDraftDirty = false;
            formsListKey = "";
            animDirtyLabel.setText(Component.literal("已提交保存，等待服务端回同步…"));
            setStatus("+ 已提交保存切换动画到蓝图（可撤销）", false);
        }

        // ------------------------------------------------------------------ 消耗预览与问题说明

        private void updateCostPreview(WorkbenchSession ws) {
            try {
                Map<ResourceLocation, Integer> cost = MaterialCostCalculator.compute(effectivePartsFor(ws), GloryData::material);
                if (cost.isEmpty()) {
                    costPreviewLabel.setText(Component.literal("所需材料  未设定"));
                    costPreviewLabel.textStyle(t -> t.textColor(COL_DIM));
                    return;
                }
                List<String> partsTxt = new ArrayList<>();
                boolean enough = true;
                for (Map.Entry<ResourceLocation, Integer> e : cost.entrySet()) {
                    var item = BuiltInRegistries.ITEM.get(e.getKey());
                    String name = item != null && item != Items.AIR
                            ? Component.translatable(item.getDescriptionId()).getString() : e.getKey().getPath();
                    int have = creativePlayer() ? Integer.MAX_VALUE : clientCountItem(item);
                    if (have < e.getValue()) {
                        enough = false;
                    }
                    partsTxt.add(name + "×" + e.getValue() + (have < e.getValue() ? "(缺" + (e.getValue() - have) + ")" : ""));
                }
                costPreviewLabel.setText(Component.literal("所需材料  " + String.join("、", partsTxt)));
                final boolean enoughFinal = enough;
                costPreviewLabel.textStyle(t -> t.textColor(enoughFinal ? COL_OK : COL_DANGER));
            } catch (Throwable t) {
                costPreviewLabel.setText(Component.literal("所需材料  -"));
                costPreviewLabel.textStyle(ts -> ts.textColor(COL_DIM));
            }
        }

        private static String problemReasonText(List<String> codes) {
            List<String> out = new ArrayList<>();
            for (String c : codes) {
                out.add(switch (c) {
                    case PartProblemAnalyzer.OVERLAP -> "重叠超过阈值";
                    case PartProblemAnalyzer.DISCONNECTED -> "未与主连通体相连";
                    case PartProblemAnalyzer.BLUEPRINT -> "蓝图结构/变换错误";
                    case PartProblemAnalyzer.NO_MATERIAL -> "未填充材料（无法成型）";
                    case PartProblemAnalyzer.FLOATING -> "物理浮空/未与其他非魔法部件接触";
                    default -> c;
                });
            }
            return String.join("、", out);
        }

        private static void clearChildrenOf(UIElement c) {
            for (UIElement child : List.copyOf(c.getChildren())) {
                c.removeChild(child);
            }
        }
    }
}
