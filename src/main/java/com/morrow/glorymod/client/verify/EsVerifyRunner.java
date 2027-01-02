package com.morrow.glorymod.client.verify;

import com.lowdragmc.entitystudio.runtime.entity.ESEntityRuntime;
import com.lowdragmc.entitystudio.runtime.entity.ESMount;
import com.lowdragmc.entitystudio.runtime.entity.ESMountFlags;
import com.lowdragmc.entitystudio.runtime.entity.ESMounts;
import com.lowdragmc.entitystudio.runtime.prefab.PrefabInstance;
import com.morrow.glorymod.GloryForge;
import com.morrow.glorymod.blueprint.Blueprint;
import com.morrow.glorymod.blueprint.BlueprintEdits;
import com.morrow.glorymod.blueprint.BlueprintStowed;
import com.morrow.glorymod.client.render.WeaponRenderProbe;
import com.morrow.glorymod.config.data.GloryData;
import com.morrow.glorymod.material.AttributeResolver;
import com.morrow.glorymod.net.payload.C2SRequestSheathPayload;
import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.MaterialFill;
import com.morrow.glorymod.part.PartConfig;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.TransformData;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.ModularWeaponItem;
import com.morrow.glorymod.weapon.SheathSocket;
import com.morrow.glorymod.weapon.SheathState;
import com.morrow.glorymod.weapon.WeaponFactory;
import com.morrow.glorymod.workbench.WorkbenchSession;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * EntityStudio（ES）最小验证自动探针（docs/design/68）。
 *
 * <p>仅在开发客户端带 {@code -Dglory.esverify=true} 启动时由 {@code GloryForgeClient} 反射安装，
 * 正常游戏与发布 jar 不包含此类（build.gradle 的 jar 排除 verify 包）。脚本 {@code tools/es_verify.py}
 * 负责准备测试世界、启动本入口、收集报告与截图。</p>
 *
 * <p>执行的 5 步：</p>
 * <ol>
 *   <li>环境与 ES 加载检查（es / photon / kilagraph / minebox3d / ldlib2 版本）</li>
 *   <li>挂载 ES 内置玩家模型 {@code es:player}（命令 + 树构建检查 + 第三人称截图）</li>
 *   <li>手持测试打刀：ES 模型下 BEWLR 手持渲染是否被调用、出鞘时腰间空鞘是否渲染</li>
 *   <li>收刀（C2S 包）→ 第一人称主手隐藏 → 攻击自动拔刀（AttackEntityEvent）</li>
 *   <li>卸载 ES 模型并确认恢复原版手持 / 腰挂渲染，写出总结报告</li>
 * </ol>
 */
public final class EsVerifyRunner {

    private static final String SHOT_PREFIX = "esverify_";
    private static final List<String> MANUAL_ITEMS = List.of(
            "编辑器内制作 Montage：/es editor → Player prefab / AnimBlueprint / Montage 需人工或后续资产制作，本脚本不生成 ES 资产。",
            "多人同步：本脚本只运行单客户端；跨客户端 Montage 同步需另开第二个客户端在同一局域网/服务器验证。",
            "截图目检：探针只确认渲染路径被调用；武器模型比例、握持/挂腰位置、贴图是否正确请打开 build/es-verify/screenshots/ 下截图确认。",
            "第一人称专属拔/收刀动作：当前第一人称仅隐藏/显示手部武器，完整手部动画需后续 ES 动画蓝图实现。"
    );

    private EsVerifyRunner() {
    }

    private record Outcome(boolean pass, String detail, boolean abort) {
        static Outcome ok(String detail) {
            return new Outcome(true, detail, false);
        }

        static Outcome fail(String detail) {
            return new Outcome(false, detail, false);
        }

        static Outcome abort(String detail) {
            return new Outcome(false, detail, true);
        }
    }

    private static final class StepDef {
        final int group;
        final String id;
        final String name;
        final int waitTicks;
        final Runnable action;
        final java.util.function.Supplier<Outcome> check;

        StepDef(int group, String id, String name, int waitTicks, Runnable action,
                java.util.function.Supplier<Outcome> check) {
            this.group = group;
            this.id = id;
            this.name = name;
            this.waitTicks = waitTicks;
            this.action = action;
            this.check = check;
        }
    }

    private static final List<StepDef> STEPS = new ArrayList<>();
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static final List<String> SHOTS = new ArrayList<>();
    private static final Map<String, String> ENV = new LinkedHashMap<>();

    private static boolean installed;
    private static boolean started;
    private static boolean finished;
    private static int stepIndex = -1;
    private static int waitTicks;
    private static int finishTicks = -1;
    private static boolean abortRest;

    private static boolean katanaReady;
    private static String katanaDetail = "";
    private static String autoDrawDetail = "";
    private static volatile int mountCountBefore;
    private static volatile int probeRpPost;
    private static volatile int probeRlPre;
    private static volatile int probeRlCanceled;

    private static final Map<Integer, String> GROUP_TITLES = new LinkedHashMap<>();

    static {
        GROUP_TITLES.put(1, "1. 环境与加载检查");
        GROUP_TITLES.put(2, "2. 挂载 ES 玩家模型（es:player）");
        GROUP_TITLES.put(3, "3. 手持打刀 BEWLR 渲染探测");
        GROUP_TITLES.put(4, "4. 收刀 / 第一人称隐藏 / 攻击自动拔刀");
        GROUP_TITLES.put(5, "5. 卸载 ES 模型并确认恢复");
        GROUP_TITLES.put(6, "6. 刀鞘 Socket 与 renderStowed 一致性（左腰/右腰/背后/大偏移）");
    }

    private static final float CUSTOM_DX = 0.25f;
    private static final float CUSTOM_DY = -0.15f;
    private static final float CUSTOM_DZ = -0.30f;
    private static final float CUSTOM_ROT_Z_DEG = 35f;

    private record SocketSample(String label, Vector3f grip, Vector3f axis, float scale, float span,
                                float pull, String anchor) {
    }

    private static final List<SocketSample> SOCKET_SAMPLES = new ArrayList<>();

    // ------------------------------------------------------------------ 安装

    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        buildSteps();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> tick());
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Post event) -> {
            if (mc().player != null && event.getEntity() == mc().player) {
                probeRpPost++;
            }
        });
        // receiveCancelled=true：ES 会取消原版玩家模型渲染（RenderLivingEvent.Pre），这里要能看到取消标记
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderLivingEvent.Pre.class,
                EsVerifyRunner::onLivingPre);
        GloryForge.LOGGER.info("[es-verify] runner installed (5-step EntityStudio verification)");
    }

    private static void onLivingPre(RenderLivingEvent.Pre event) {
        if (mc().player != null && event.getEntity() == mc().player) {
            probeRlPre++;
            if (event.isCanceled()) {
                probeRlCanceled++;
            }
        }
    }

    // ------------------------------------------------------------------ 步骤定义

    private static void add(int group, String id, String name, int waitTicks, Runnable action,
                            java.util.function.Supplier<Outcome> check) {
        STEPS.add(new StepDef(group, id, name, waitTicks, action, check));
    }

    private static void buildSteps() {
        // ---- 1. 环境与 ES 加载 ----
        add(1, "1_env", "ES 与依赖加载（版本）", 0, () -> {
        }, () -> {
            ENV.clear();
            for (String modId : List.of("es", "photon", "kilagraph", "minebox3d", "ldlib2", "geckolib")) {
                ENV.put(modId, modVersion(modId));
            }
            String summary = envSummary();
            if (!ModList.get().isLoaded("es")) {
                return Outcome.abort("EntityStudio (es) 未加载：" + summary);
            }
            return Outcome.ok(summary);
        });

        // ---- 2. 挂载 es:player ----
        add(2, "2_mount", "挂载 ES 内置玩家模型 es:player", 60, () -> {
            Minecraft client = mc();
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            client.options.hideGui = true;
            // 拉近视野，让第三人称截图里的角色/武器更清晰（退出后由脚本还原 options.txt）
            client.options.fov().set(38);
            srv(() -> {
                ServerPlayer sp = serverPlayer();
                if (sp == null) {
                    return;
                }
                ServerLevel level = sp.serverLevel();
                // 在 (0,150,0) 搭一个干净石台并清空上方，避免测试世界原地形干扰截图
                for (int dx = -5; dx <= 5; dx++) {
                    for (int dz = -5; dz <= 5; dz++) {
                        level.setBlockAndUpdate(new BlockPos(dx, 150, dz), Blocks.STONE.defaultBlockState());
                        for (int dy = 151; dy <= 155; dy++) {
                            level.setBlockAndUpdate(new BlockPos(dx, dy, dz), Blocks.AIR.defaultBlockState());
                        }
                    }
                }
                level.setDayTime(6000L);
                sp.getInventory().clearContent();
                sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                sp.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                sp.teleportTo(0.5, 151.0, 0.5);
                sp.connection.teleport(0.5, 151.0, 0.5, 0f, 0f, Set.of());
                sp.setDeltaMovement(0, 0, 0);
                sp.setYRot(0f);
                sp.setYHeadRot(0f);
                sp.setYBodyRot(0f);
                mountCountBefore = ESMounts.of(sp).mounts().size();
                CommandSourceStack src = server().createCommandSourceStack().withEntity(sp).withPermission(4);
                server().getCommands().performPrefixedCommand(src, "es mount @s body es:player");
            });
        }, () -> {
            ServerPlayer sp = serverPlayer();
            if (sp == null) {
                return Outcome.fail("找不到服务端玩家");
            }
            ESMounts mounts = ESMounts.of(sp);
            ESMount mount = mounts.find(ESMount.BODY);
            if (mount == null) {
                return Outcome.fail("body 挂载未生效；已有挂载=" + mounts.mounts());
            }
            PrefabInstance tree = ESEntityRuntime.instance(sp, ESMount.BODY);
            boolean prefabOk = mount.prefab() != null && "es:player".equals(mount.prefab().toString());
            boolean treeOk = tree != null;
            shot("01_mounted_third_person_back.png");
            String detail = "prefab=" + mount.prefab()
                    + " flags=" + ESMountFlags.describe(mount.flags())
                    + " tree=" + (treeOk ? "built" : "null")
                    + "（挂载前已有 " + mountCountBefore + " 个 mount）"
                    + "; renderPlayerPost=" + probeRpPost
                    + " renderLivingPre=" + probeRlPre
                    + " esCanceled=" + probeRlCanceled;
            if (!prefabOk) {
                return Outcome.fail("body 的 prefab 不是 es:player：" + detail);
            }
            if (!treeOk) {
                return Outcome.fail("ES 玩家 prefab 树未构建：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 3. 手持打刀（出鞘）渲染探测 ----
        add(3, "3_equip_katana", "装备测试打刀并探测 BEWLR / 空鞘挂腰", 35, () -> {
            Minecraft client = mc();
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            WeaponRenderProbe.ENABLED = true;
            WeaponRenderProbe.reset();
            probeRpPost = 0;
            probeRlPre = 0;
            probeRlCanceled = 0;
            srv(() -> {
                ServerPlayer sp = serverPlayer();
                if (sp == null) {
                    return;
                }
                ItemStack katana = buildVerifyKatana();
                katanaReady = !katana.isEmpty();
                if (katanaReady) {
                    sp.setItemInHand(InteractionHand.MAIN_HAND, katana);
                    sp.inventoryMenu.broadcastChanges();
                    sp.getInventory().setChanged();
                }
            });
        }, () -> {
            ServerPlayer sp = serverPlayer();
            if (sp == null) {
                return Outcome.fail("找不到服务端玩家");
            }
            ItemStack main = sp.getMainHandItem();
            boolean weapon = main.getItem() instanceof ModularWeaponItem;
            boolean sheathWeapon = weapon && SheathState.requiresSheath(main);
            boolean drawn = sheathWeapon && SheathState.isDrawn(main);
            int bemlrHand = WeaponRenderProbe.bewlrNonGui();
            int stowedOnly = WeaponRenderProbe.stowedSheathOnly();
            shot("02_drawn_third_person_back.png");
            String detail = "katana={" + katanaDetail + "}"
                    + "; mainHand=" + (weapon ? "modular_weapon" : main)
                    + " requiresSheath=" + sheathWeapon
                    + " drawn=" + drawn
                    + "; probe{" + WeaponRenderProbe.snapshot() + "}"
                    + "; rpPost=" + probeRpPost + " rlPre=" + probeRlPre + " rlCanceled=" + probeRlCanceled;
            if (!weapon || !sheathWeapon) {
                return Outcome.fail("测试打刀未成功创建/装备：" + detail);
            }
            if (bemlrHand <= 0) {
                return Outcome.fail("ES 模型下未调用本模组 BEWLR 手持渲染（ES 可能未绘制手持物品）：" + detail);
            }
            if (stowedOnly <= 0) {
                return Outcome.fail("出鞘时腰间空鞘渲染未触发（StowedWeaponRenderer 在 ES 模型下未生效）：" + detail);
            }
            if (WeaponRenderProbe.esStowedAttached() <= 0) {
                return Outcome.fail("ES 模型下腰间挂载未绑定到 ES 骨架骨骼（仍用原版 PlayerModel.body，侧移会偏移）：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 3b. 出鞘正面截图 ----
        add(3, "3b_drawn_front", "出鞘正面截图（便于目检手持/挂腰位置）", 16, () -> {
            mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            WeaponRenderProbe.reset();
        }, () -> {
            int bemlrHand = WeaponRenderProbe.bewlrNonGui();
            int stowedOnly = WeaponRenderProbe.stowedSheathOnly();
            shot("02b_drawn_third_person_front.png");
            String detail = "probe{" + WeaponRenderProbe.snapshot() + "}";
            if (bemlrHand <= 0) {
                return Outcome.fail("正面视角未调用 BEWLR 手持渲染：" + detail);
            }
            if (stowedOnly <= 0) {
                return Outcome.fail("正面视角腰间空鞘渲染未触发：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 4a. C2S 收刀 ----
        add(4, "4a_sheathe_packet", "客户端收刀请求（C2SRequestSheathPayload）", 15, () -> {
            PacketDistributor.sendToServer(new C2SRequestSheathPayload(false));
        }, () -> {
            ServerPlayer sp = serverPlayer();
            ItemStack main = sp == null ? ItemStack.EMPTY : sp.getMainHandItem();
            boolean drawn = SheathState.isDrawn(main);
            if (drawn) {
                return Outcome.fail("发送收刀请求后仍为出鞘（drawn=true）");
            }
            return Outcome.ok("收刀成功：WEAPON_DRAWN=false");
        });

        // ---- 4b. 入鞘第一人称 ----
        add(4, "4b_sheathed_first_person", "入鞘第一人称：主手隐藏 + 不绘制武器", 25, () -> {
            // 原版 hideGui=true 时不会调用第一人称手部渲染（renderItemInHand 被跳过），必须显示手部才能验证
            mc().options.hideGui = false;
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            WeaponRenderProbe.reset();
            probeRpPost = 0;
            probeRlPre = 0;
            probeRlCanceled = 0;
        }, () -> {
            int canceled = WeaponRenderProbe.firstPersonCanceled();
            int anyBewlr = WeaponRenderProbe.bewlrNonGui();
            int fpBewlr = WeaponRenderProbe.bewlrCount(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
            shot("03_sheathed_first_person.png");
            String detail = "probe{" + WeaponRenderProbe.snapshot() + "}";
            if (canceled <= 0) {
                return Outcome.fail("入鞘第一人称未取消主手 RenderHandEvent（手部仍会抬起）：" + detail);
            }
            if (anyBewlr > 0 || fpBewlr > 0) {
                return Outcome.fail("入鞘第一人称仍绘制了武器：fpBewlr=" + fpBewlr + " " + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 4c. 入鞘第三人称 ----
        add(4, "4c_sheathed_third_person", "入鞘第三人称：腰间整把带鞘 + 手部隐藏", 28, () -> {
            mc().options.hideGui = true;
            mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            WeaponRenderProbe.reset();
        }, () -> {
            int full = WeaponRenderProbe.stowedFull();
            int anyBewlr = WeaponRenderProbe.bewlrNonGui();
            shot("04_sheathed_third_person_back.png");
            String detail = "probe{" + WeaponRenderProbe.snapshot() + "}";
            if (full <= 0) {
                return Outcome.fail("入鞘时腰间整把带鞘渲染未触发：" + detail);
            }
            if (anyBewlr > 0) {
                return Outcome.fail("入鞘时手部仍绘制了武器（应隐藏）：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 4c2. 入鞘正面 ----
        add(4, "4c2_sheathed_front", "入鞘正面截图（腰间整把带鞘）", 16, () -> {
            mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            WeaponRenderProbe.reset();
        }, () -> {
            int full = WeaponRenderProbe.stowedFull();
            int anyBewlr = WeaponRenderProbe.bewlrNonGui();
            shot("04b_sheathed_third_person_front.png");
            String detail = "probe{" + WeaponRenderProbe.snapshot() + "}";
            if (full <= 0) {
                return Outcome.fail("入鞘正面腰间整把带鞘渲染未触发：" + detail);
            }
            if (anyBewlr > 0) {
                return Outcome.fail("入鞘正面手部仍绘制了武器：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 4c3. 侧着走（strafe）时腰间挂载应跟随 ES 骨架 ----
        add(4, "4c3_strafe_stowed", "入鞘侧移：腰间挂载跟随 ES 骨架（hips/chest）不偏移", 14, () -> {
            mc().options.hideGui = true;
            mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            WeaponRenderProbe.reset();
            mc().options.keyLeft.setDown(true);
        }, () -> {
            mc().options.keyLeft.setDown(false);
            int full = WeaponRenderProbe.stowedFull();
            int esAttached = WeaponRenderProbe.esStowedAttached();
            shot("04c_sheathed_strafe_left.png");
            String detail = "probe{" + WeaponRenderProbe.snapshot() + "}";
            if (full <= 0) {
                return Outcome.fail("侧移时腰间带鞘整把未渲染：" + detail);
            }
            if (esAttached <= 0) {
                return Outcome.fail("侧移时腰间挂载未绑定到 ES 骨架：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 4d. 攻击自动拔刀 ----
        add(4, "4d_attack_auto_draw", "攻击自动拔刀（AttackEntityEvent）+ 空鞘挂腰", 20, () -> {
            mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            WeaponRenderProbe.reset();
            srv(() -> {
                ServerPlayer sp = serverPlayer();
                if (sp == null) {
                    return;
                }
                ServerLevel level = sp.serverLevel();
                ArmorStand target = new ArmorStand(level, sp.getX(), sp.getY(), sp.getZ() + 1.5);
                target.setNoGravity(true);
                level.addFreshEntity(target);
                boolean before = SheathState.isDrawn(sp.getMainHandItem());
                sp.attack(target);
                autoDrawDetail = "beforeDrawn=" + before + " targetEntityId=" + target.getId();
            });
        }, () -> {
            ServerPlayer sp = serverPlayer();
            ItemStack main = sp == null ? ItemStack.EMPTY : sp.getMainHandItem();
            boolean drawn = SheathState.isDrawn(main);
            int stowedOnly = WeaponRenderProbe.stowedSheathOnly();
            int anyBewlr = WeaponRenderProbe.bewlrNonGui();
            shot("05_autodrawn_third_person_back.png");
            String detail = autoDrawDetail + "; afterDrawn=" + drawn
                    + "; probe{" + WeaponRenderProbe.snapshot() + "}";
            if (!drawn) {
                return Outcome.fail("攻击后未自动拔刀：" + detail);
            }
            if (stowedOnly <= 0) {
                return Outcome.fail("自动拔刀后腰间空鞘渲染未触发：" + detail);
            }
            if (anyBewlr <= 0) {
                return Outcome.fail("自动拔刀后手持刀身渲染未触发：" + detail);
            }
            return Outcome.ok(detail);
        });

        // ---- 5. 卸载并确认恢复 ----
        add(5, "5_unmount", "卸载 ES 模型并确认恢复原版渲染", 30, () -> {
            mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            WeaponRenderProbe.reset();
            probeRpPost = 0;
            probeRlPre = 0;
            probeRlCanceled = 0;
            srv(() -> {
                ServerPlayer sp = serverPlayer();
                if (sp == null) {
                    return;
                }
                CommandSourceStack src = server().createCommandSourceStack().withEntity(sp).withPermission(4);
                server().getCommands().performPrefixedCommand(src, "es unmount @s body");
            });
        }, () -> {
            ServerPlayer sp = serverPlayer();
            if (sp == null) {
                return Outcome.fail("找不到服务端玩家");
            }
            ESMount mount = ESMounts.of(sp).find(ESMount.BODY);
            int anyBewlr = WeaponRenderProbe.bewlrNonGui();
            int stowedOnly = WeaponRenderProbe.stowedSheathOnly();
            shot("06_unmounted_third_person_back.png");
            String detail = "bodyMount=" + (mount == null ? "removed" : String.valueOf(mount.prefab()))
                    + "; probe{" + WeaponRenderProbe.snapshot() + "}"
                    + "; rpPost=" + probeRpPost + " rlPre=" + probeRlPre + " rlCanceled=" + probeRlCanceled;
            if (mount != null) {
                return Outcome.fail("卸载后 body 挂载仍存在：" + detail);
            }
            if (anyBewlr <= 0) {
                return Outcome.fail("卸载后原版手持 BEWLR 未渲染：" + detail);
            }
            if (stowedOnly <= 0) {
                return Outcome.fail("卸载后腰间空鞘渲染未触发：" + detail);
            }
            return Outcome.ok(detail);
        });
        // ---- 6. 刀鞘 Socket 与 renderStowed 一致性（docs/69 第 2 步）----
        add(6, "6a_socket_left", "左腰：Socket 与 renderStowed 实际姿态一致", 22, () -> {
            mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc().options.hideGui = true;
            SOCKET_SAMPLES.clear();
            WeaponRenderProbe.reset();
            setStowedOnServer(new BlueprintStowed(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY));
        }, () -> socketCheck("left", new BlueprintStowed(BlueprintStowed.WAIST_LEFT, TransformData.IDENTITY)));

        add(6, "6b_socket_right", "右腰：Socket 与 renderStowed 实际姿态一致", 22, () -> {
            WeaponRenderProbe.reset();
            setStowedOnServer(new BlueprintStowed(BlueprintStowed.WAIST_RIGHT, TransformData.IDENTITY));
        }, () -> socketCheck("right", new BlueprintStowed(BlueprintStowed.WAIST_RIGHT, TransformData.IDENTITY)));

        add(6, "6c_socket_back", "背后：Socket 与 renderStowed 实际姿态一致", 22, () -> {
            WeaponRenderProbe.reset();
            setStowedOnServer(new BlueprintStowed(BlueprintStowed.BACK, TransformData.IDENTITY));
        }, () -> socketCheck("back", new BlueprintStowed(BlueprintStowed.BACK, TransformData.IDENTITY)));

        BlueprintStowed customStowed = new BlueprintStowed(BlueprintStowed.WAIST_LEFT, customStowedTransform());
        add(6, "6d_socket_custom", "大偏移 + 旋转：Socket 与 renderStowed 实际姿态一致", 22, () -> {
            WeaponRenderProbe.reset();
            setStowedOnServer(customStowed);
        }, () -> socketCheck("custom", customStowed));

        add(6, "6e_socket_geometry", "多挂点几何关系（左右/背后/平移旋转）交叉校验", 0, () -> {
        }, EsVerifyRunner::socketGeometryCheck);

    }

    private static TransformData customStowedTransform() {
        Quaternionf q = new Quaternionf().rotationZ((float) Math.toRadians(CUSTOM_ROT_Z_DEG));
        return new TransformData(CUSTOM_DX, CUSTOM_DY, CUSTOM_DZ, q.x, q.y, q.z, q.w, 1f, 1f, 1f);
    }

    private static void setStowedOnServer(BlueprintStowed stowed) {
        srv(() -> {
            ServerPlayer sp = serverPlayer();
            if (sp == null) {
                return;
            }
            ItemStack main = sp.getMainHandItem();
            if (main.isEmpty()) {
                return;
            }
            main.set(ModDataComponents.WEAPON_STOWED.get(), stowed);
            sp.inventoryMenu.broadcastChanges();
            if (sp.containerMenu != sp.inventoryMenu) {
                sp.containerMenu.broadcastChanges();
            }
        });
    }

    /** 比较 SheathSocket 计算结果与 renderStowed 实际捕获的姿态/握点/刀轴，并记录样本供交叉校验。 */
    private static Outcome socketCheck(String label, BlueprintStowed expected) {
        Minecraft client = mc();
        if (client.player == null) {
            return Outcome.fail("无客户端玩家");
        }
        ItemStack stack = client.player.getMainHandItem();
        BlueprintStowed actual = SheathState.stowedOrDefault(stack);
        if (actual == null) {
            return Outcome.fail("主手武器未同步到入鞘配置：empty=" + stack.isEmpty() + " item=" + stack.getItem()
                    + " hasStowed=" + stack.has(ModDataComponents.WEAPON_STOWED.get())
                    + " requiresSheath=" + SheathState.requiresSheath(stack));
        }
        if (!expected.anchor().equals(actual.anchor()) || !sameTransform(expected.transform(), actual.transform())) {
            return Outcome.fail("客户端入鞘配置尚未同步为预期值：anchor=" + actual.anchor()
                    + " pos=(" + actual.transform().px() + "," + actual.transform().py() + "," + actual.transform().pz() + ")");
        }
        SheathSocket.Placement socket = SheathSocket.of(stack);
        if (socket == null) {
            return Outcome.fail("SheathSocket.of(clientStack) 返回 null");
        }
        long seq = WeaponRenderProbe.stowedCaptureSeq();
        Matrix4f capturedPose = WeaponRenderProbe.capturedStowedPose();
        Vector3f capturedGrip = WeaponRenderProbe.capturedStowedGripPoseSpace();
        Vector3f capturedAxis = WeaponRenderProbe.capturedStowedAxis();
        if (seq <= 0 || capturedPose == null || capturedGrip == null || capturedAxis == null) {
            return Outcome.fail("renderStowed 未触发（需要第三人称且主手为已出鞘打刀）");
        }
        float poseDiff = maxAbsDiff(capturedPose, socket.poseMatrix());
        float[] ao = SheathSocket.anchorOffset(actual.anchor());
        Vector3f expectedGripInPoseSpace = new Vector3f(socket.gripPos()).sub(ao[0], ao[1], ao[2]);
        float gripDiff = capturedGrip.distance(expectedGripInPoseSpace);
        float axisDot = capturedAxis.dot(socket.bladeAxis());
        SOCKET_SAMPLES.add(new SocketSample(label, new Vector3f(socket.gripPos()), new Vector3f(socket.bladeAxis()),
                socket.uniformScale(), socket.span(), socket.pullDistance(), actual.anchor()));
        String detail = String.format(Locale.ROOT,
                "anchor=%s poseDiff=%.5f gripDiff=%.5f axisDot=%.5f span=%.4f scale=%.4f pull=%.4f "
                        + "grip=(%.3f,%.3f,%.3f) axis=(%.3f,%.3f,%.3f) captureSeq=%d",
                actual.anchor(), poseDiff, gripDiff, axisDot, socket.span(), socket.uniformScale(),
                socket.pullDistance(), socket.gripPos().x, socket.gripPos().y, socket.gripPos().z,
                socket.bladeAxis().x, socket.bladeAxis().y, socket.bladeAxis().z, seq);
        if (poseDiff > 2e-3f) {
            return Outcome.fail("Socket pose 矩阵与 renderStowed 实际姿态不一致：" + detail);
        }
        if (gripDiff > 2e-3f) {
            return Outcome.fail("Socket 握点与 renderStowed 锚点映射不一致：" + detail);
        }
        if (axisDot < 0.999f) {
            return Outcome.fail("Socket 刀轴与 renderStowed 实际朝向不一致：" + detail);
        }
        if (!(socket.pullDistance() > 0.05f)) {
            return Outcome.fail("拔刀行程异常：" + detail);
        }
        return Outcome.ok(detail);
    }

    /** 交叉校验 4 组挂点样本：锚点差值、stowed 平移/旋转对握点与刀轴的变换、归一化跨度一致。 */
    private static Outcome socketGeometryCheck() {
        if (SOCKET_SAMPLES.size() < 4) {
            return Outcome.fail("Socket 样本不足：" + SOCKET_SAMPLES.size() + "/4");
        }
        SocketSample left = null, right = null, back = null, custom = null;
        for (SocketSample s : SOCKET_SAMPLES) {
            switch (s.label()) {
                case "left" -> left = s;
                case "right" -> right = s;
                case "back" -> back = s;
                case "custom" -> custom = s;
                default -> {
                }
            }
        }
        if (left == null || right == null || back == null || custom == null) {
            return Outcome.fail("缺少挂点样本：" + SOCKET_SAMPLES);
        }
        float maxScaleDiff = 0f, maxSpanDiff = 0f;
        for (SocketSample s : SOCKET_SAMPLES) {
            maxScaleDiff = Math.max(maxScaleDiff, Math.abs(s.scale() - left.scale()));
            maxSpanDiff = Math.max(maxSpanDiff, Math.abs(s.span() - left.span()));
        }
        Vector3f dLR = new Vector3f(right.grip()).sub(left.grip());
        Vector3f dLB = new Vector3f(back.grip()).sub(left.grip());
        float dLRx = dLR.x + 0.60f;
        float dLBx = dLB.x + 0.30f, dLBy = dLB.y + 0.20f, dLBz = dLB.z - 0.18f;

        Quaternionf q = new Quaternionf().rotationZ((float) Math.toRadians(CUSTOM_ROT_Z_DEG));
        Vector3f expectedCustomAxis = new Vector3f(left.axis()).rotate(q);
        float[] ao = SheathSocket.anchorOffset(BlueprintStowed.WAIST_LEFT);
        Vector3f leftRel = new Vector3f(left.grip()).sub(ao[0], ao[1], ao[2]);
        Vector3f expectedCustomRel = new Vector3f(leftRel).rotate(q)
                .add(CUSTOM_DX, CUSTOM_DY, CUSTOM_DZ);
        Vector3f actualCustomRel = new Vector3f(custom.grip()).sub(ao[0], ao[1], ao[2]);
        float customGripErr = expectedCustomRel.distance(actualCustomRel);
        float customAxisDot = expectedCustomAxis.dot(custom.axis());

        String detail = String.format(Locale.ROOT,
                "dLR=(%.4f,%.4f,%.4f) dLB=(%.4f,%.4f,%.4f) customGripErr=%.5f customAxisDot=%.5f "
                        + "scaleDiff=%.6f spanDiff=%.6f pulls=(%.3f,%.3f,%.3f,%.3f)",
                dLR.x, dLR.y, dLR.z, dLB.x, dLB.y, dLB.z, customGripErr, customAxisDot,
                maxScaleDiff, maxSpanDiff, left.pull(), right.pull(), back.pull(), custom.pull());
        if (Math.abs(dLRx) > 2e-3f || Math.abs(dLR.y) > 2e-3f || Math.abs(dLR.z) > 2e-3f) {
            return Outcome.fail("右腰与左腰握点差应为 (-0.60, 0, 0)：" + detail);
        }
        if (Math.abs(dLBx) > 2e-3f || Math.abs(dLBy) > 2e-3f || Math.abs(dLBz) > 2e-3f) {
            return Outcome.fail("背后与左腰握点差应为 (-0.30, -0.20, +0.18)：" + detail);
        }
        if (customGripErr > 3e-3f) {
            return Outcome.fail("大偏移/旋转后的握点与预期变换不符：" + detail);
        }
        if (customAxisDot < 0.999f) {
            return Outcome.fail("大偏移/旋转后的刀轴与预期不符：" + detail);
        }
        if (maxScaleDiff > 1e-5f || maxSpanDiff > 1e-4f) {
            return Outcome.fail("stowed 配置不应改变归一化缩放/跨度：" + detail);
        }
        return Outcome.ok(detail);
    }

    private static boolean sameTransform(TransformData a, TransformData b) {
        if (a == null || b == null) {
            return a == b;
        }
        return Math.abs(a.px() - b.px()) < 1e-3f && Math.abs(a.py() - b.py()) < 1e-3f
                && Math.abs(a.pz() - b.pz()) < 1e-3f
                && Math.abs(Math.abs(a.qx() * b.qx() + a.qy() * b.qy() + a.qz() * b.qz() + a.qw() * b.qw()) - 1f) < 2e-3f;
    }

    private static float maxAbsDiff(Matrix4f a, Matrix4f b) {
        float[] fa = a.get(new float[16]);
        float[] fb = b.get(new float[16]);
        float max = 0f;
        for (int i = 0; i < 16; i++) {
            max = Math.max(max, Math.abs(fa[i] - fb[i]));
        }
        return max;
    }

    // ------------------------------------------------------------------ 状态机

    private static void tick() {
        Minecraft client = mc();
        if (!installed) {
            return;
        }
        if (finished) {
            if (finishTicks > 0) {
                finishTicks--;
            } else if (finishTicks == 0) {
                finishTicks = -1;
                GloryForge.LOGGER.info("[es-verify] stopping client");
                client.stop();
            }
            return;
        }
        if (client.player == null || client.level == null || client.getSingleplayerServer() == null) {
            return;
        }
        if (!started) {
            if (client.player.tickCount < 30) {
                return;
            }
            started = true;
            stepIndex = 0;
            startStep(STEPS.get(0));
            return;
        }
        StepDef current = STEPS.get(stepIndex);
        if (waitTicks > 0) {
            waitTicks--;
            return;
        }
        Outcome outcome;
        try {
            outcome = current.check.get();
        } catch (Throwable failure) {
            GloryForge.LOGGER.warn("[es-verify] check {} threw", current.id, failure);
            outcome = Outcome.fail("检查异常：" + failure);
        }
        recordResult(current, outcome.pass() ? "PASS" : "FAIL", outcome.detail());
        GloryForge.LOGGER.info("[es-verify] [{}] {} :: {}", outcome.pass() ? "PASS" : "FAIL", current.name,
                outcome.detail());
        if (outcome.abort()) {
            abortRest = true;
        }
        int nextIndex = stepIndex + 1;
        if (abortRest || nextIndex >= STEPS.size()) {
            finish();
            return;
        }
        stepIndex = nextIndex;
        startStep(STEPS.get(stepIndex));
    }

    private static void startStep(StepDef step) {
        waitTicks = step.waitTicks;
        try {
            step.action.run();
        } catch (Throwable failure) {
            GloryForge.LOGGER.warn("[es-verify] action {} threw", step.id, failure);
        }
    }

    private static void recordResult(StepDef step, String status, String detail) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("group", step.group);
        row.put("id", step.id);
        row.put("name", step.name);
        row.put("status", status);
        row.put("detail", detail == null ? "" : detail);
        RESULTS.add(row);
    }

    private static void finish() {
        if (finished) {
            return;
        }
        finished = true;
        for (int i = stepIndex + 1; i < STEPS.size(); i++) {
            StepDef skipped = STEPS.get(i);
            recordResult(skipped, "SKIP", abortRest ? "前序步骤失败，跳过" : "未执行");
        }
        writeReport();
        finishTicks = 30;
        GloryForge.LOGGER.info("[es-verify] report written, quitting");
    }

    // ------------------------------------------------------------------ 服务端辅助

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static MinecraftServer server() {
        return mc().getSingleplayerServer();
    }

    private static void srv(Runnable runnable) {
        MinecraftServer server = server();
        if (server != null) {
            server.execute(runnable);
        }
    }

    private static ServerPlayer serverPlayer() {
        MinecraftServer server = server();
        Minecraft client = mc();
        if (server == null || client.player == null) {
            return null;
        }
        return server.getPlayerList().getPlayer(client.player.getUUID());
    }

    private static String modVersion(String modId) {
        try {
            var modList = ModList.get();
            if (modList == null) {
                return "unknown";
            }
            return modList.getMods().stream()
                    .filter(info -> modId.equals(info.getModId()))
                    .map(info -> String.valueOf(info.getVersion()))
                    .findFirst()
                    .orElse("NOT_LOADED");
        } catch (Throwable failure) {
            return "ERROR(" + failure.getClass().getSimpleName() + ")";
        }
    }

    private static String envSummary() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : ENV.entrySet()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    /** 在内存中按打刀类型生成一把测试用打刀（不落盘蓝图库，不改配置）。 */
    private static ItemStack buildVerifyKatana() {
        try {
            ResourceLocation type = ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "uchigatana");
            if (GloryData.weaponType(type) == null) {
                katanaDetail = "缺少武器类型 glory_forge:uchigatana";
                return ItemStack.EMPTY;
            }
            ResourceLocation bpId = ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "es_verify_katana");
            Blueprint bp = BlueprintEdits.createStarter(bpId, "ES Verify Katana", type);
            List<PartState> parts = BlueprintEdits.toPartStates(bp, List.of());
            if (parts.isEmpty()) {
                katanaDetail = "createStarter 未生成部件";
                return ItemStack.EMPTY;
            }
            ResourceLocation iron = ResourceLocation.fromNamespaceAndPath(GloryForge.MODID, "iron");
            List<PartState> filled = new ArrayList<>();
            for (PartState p : parts) {
                int volume = Math.max(1, Math.min(Math.max(1, p.budgetMb()), 288));
                List<MaterialFill> fills = List.of(new MaterialFill(iron, volume, null, "ingot"));
                filled.add(new PartState(p.partId(), p.slot(), p.templateId(), p.meshId(), p.budgetMb(), fills,
                        p.links(), p.transform(), p.allowFloating(), null, List.of(), List.of(), PartConfig.DEFAULT,
                        Finish.NEW));
            }
            AttributeResolver.Result resolved = AttributeResolver.resolve(filled, type, 1f);
            if (!resolved.ok()) {
                katanaDetail = "属性结算失败：" + resolved.errors();
                return ItemStack.EMPTY;
            }
            String anchor = WorkbenchSession.defaultHandAnchorId(filled);
            ItemStack stack = WeaponFactory.create(resolved.stats(), filled, Optional.of(bpId), 0, Optional.of(bp),
                    anchor, TransformData.IDENTITY);
            if (stack.isEmpty()) {
                katanaDetail = "WeaponFactory.create 返回空物品";
                return stack;
            }
            StringBuilder ids = new StringBuilder();
            for (PartState p : filled) {
                if (ids.length() > 0) {
                    ids.append(',');
                }
                ids.append(p.partId()).append(':').append(p.slot());
            }
            katanaDetail = "ok parts=" + ids + " anchor=" + anchor + " sheath=" + SheathState.requiresSheath(stack);
            return stack;
        } catch (Throwable failure) {
            GloryForge.LOGGER.warn("[es-verify] buildVerifyKatana failed", failure);
            katanaDetail = "异常：" + failure;
            return ItemStack.EMPTY;
        }
    }

    private static void shot(String fileName) {
        try {
            Screenshot.grab(mc().gameDirectory, SHOT_PREFIX + fileName, mc().getMainRenderTarget(), component -> {
            });
            SHOTS.add(SHOT_PREFIX + fileName);
        } catch (Throwable failure) {
            GloryForge.LOGGER.warn("[es-verify] screenshot {} failed: {}", fileName, failure.toString());
        }
    }

    // ------------------------------------------------------------------ 报告

    private static void writeReport() {
        try {
            String configuredOut = System.getProperty("glory.esverify.out", "");
            File gameDir = mc().gameDirectory.getAbsoluteFile();
            File outDir = configuredOut.isBlank()
                    ? new File(gameDir, "es-verify-output")
                    : new File(configuredOut);
            if (!outDir.exists() && !outDir.mkdirs()) {
                GloryForge.LOGGER.warn("[es-verify] cannot create report dir {}", outDir);
            }
            String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            int pass = 0;
            int fail = 0;
            for (Map<String, Object> row : RESULTS) {
                if ("PASS".equals(row.get("status"))) {
                    pass++;
                } else if ("FAIL".equals(row.get("status"))) {
                    fail++;
                }
            }
            String markdown = buildMarkdown(time, pass, fail);
            String json = buildJson(time, pass, fail);
            Files.writeString(new File(outDir, "report.md").toPath(), markdown, StandardCharsets.UTF_8);
            Files.writeString(new File(outDir, "report.json").toPath(), json, StandardCharsets.UTF_8);
        } catch (Throwable failure) {
            GloryForge.LOGGER.error("[es-verify] failed to write report", failure);
        }
    }

    private static String buildMarkdown(String time, int pass, int fail) {
        StringBuilder md = new StringBuilder();
        md.append("# EntityStudio 最小验证自动报告\n\n");
        md.append("- 时间：").append(time).append('\n');
        md.append("- 触发方式：`tools/es_verify.py` → `runEsVerify`（系统属性 `glory.esverify=true`）\n");
        md.append("- 探针：`EsVerifyRunner` + `WeaponRenderProbe`（仅开发环境生效）\n");
        md.append("- 结果：**").append(pass).append(" 通过 / ").append(fail).append(" 失败 / ")
                .append(RESULTS.size() - pass - fail).append(" 跳过**\n\n");
        md.append("## 依赖版本\n\n");
        for (Map.Entry<String, String> entry : ENV.entrySet()) {
            md.append("- ").append(entry.getKey()).append("：`").append(entry.getValue()).append("`\n");
        }
        md.append("\n## 步骤结果\n\n");
        int lastGroup = -1;
        for (Map<String, Object> row : RESULTS) {
            int group = ((Number) row.get("group")).intValue();
            if (group != lastGroup) {
                lastGroup = group;
                md.append("### ").append(GROUP_TITLES.getOrDefault(group, "步骤 " + group)).append("\n\n");
            }
            md.append("- **[").append(row.get("status")).append("]** ")
                    .append(row.get("name")).append(" (`").append(row.get("id")).append("`)\n");
            md.append("  - ").append(String.valueOf(row.get("detail")).replace("\n", "\n    ")).append('\n');
        }
        md.append("\n## 截图（`build/es-verify/screenshots/`）\n\n");
        if (SHOTS.isEmpty()) {
            md.append("- 无\n");
        } else {
            for (String shot : SHOTS) {
                md.append("- `").append(shot).append("`\n");
            }
        }
        md.append("\n## 需人工确认 / 未自动覆盖\n\n");
        for (String item : MANUAL_ITEMS) {
            md.append("- ").append(item).append('\n');
        }
        return md.toString();
    }

    private static String buildJson(String time, int pass, int fail) {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"timestamp\": \"").append(jsonEscape(time)).append("\",\n");
        json.append("  \"pass\": ").append(pass).append(",\n");
        json.append("  \"fail\": ").append(fail).append(",\n");
        json.append("  \"env\": {");
        boolean first = true;
        for (Map.Entry<String, String> entry : ENV.entrySet()) {
            if (!first) {
                json.append(", ");
            }
            first = false;
            json.append('"').append(jsonEscape(entry.getKey())).append("\": \"")
                    .append(jsonEscape(entry.getValue())).append('"');
        }
        json.append("},\n");
        json.append("  \"steps\": [\n");
        for (int i = 0; i < RESULTS.size(); i++) {
            Map<String, Object> row = RESULTS.get(i);
            json.append("    {\"group\": ").append(row.get("group"))
                    .append(", \"id\": \"").append(jsonEscape(String.valueOf(row.get("id"))))
                    .append("\", \"name\": \"").append(jsonEscape(String.valueOf(row.get("name"))))
                    .append("\", \"status\": \"").append(jsonEscape(String.valueOf(row.get("status"))))
                    .append("\", \"detail\": \"").append(jsonEscape(String.valueOf(row.get("detail"))))
                    .append("\"}");
            if (i + 1 < RESULTS.size()) {
                json.append(',');
            }
            json.append('\n');
        }
        json.append("  ],\n");
        json.append("  \"screenshots\": [");
        for (int i = 0; i < SHOTS.size(); i++) {
            if (i > 0) {
                json.append(", ");
            }
            json.append('"').append(jsonEscape(SHOTS.get(i))).append('"');
        }
        json.append("],\n");
        json.append("  \"manual\": [");
        for (int i = 0; i < MANUAL_ITEMS.size(); i++) {
            if (i > 0) {
                json.append(", ");
            }
            json.append('"').append(jsonEscape(MANUAL_ITEMS.get(i))).append('"');
        }
        json.append("]\n");
        json.append("}\n");
        return json.toString();
    }

    private static String jsonEscape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
