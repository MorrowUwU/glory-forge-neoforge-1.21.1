package com.morrow.glorymod.workbench;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** 服务端只发方块事件，客户端用同一条轨迹驱动工具与粒子。动画不参与物品结算。 */
public final class BenchEffects {
    static final int EVENT = 73;
    public static final int WORK = 1, DONE = 2, FAIL = 3;
    public static final int DURATION = 18;
    private static final int STRIKE = 9;
    private static final DustParticleOptions INK = new DustParticleOptions(new Vector3f(.08f, .77f, 1f), .55f);
    private static final DustParticleOptions EMBER = new DustParticleOptions(new Vector3f(1f, .38f, .035f), .78f);

    private BenchEffects() {}

    public static void signal(WeaponWorkbenchBlockEntity be, int action) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide || be.isRemoved()) return;
        long now = level.getGameTime();
        if (action == WORK && now < be.nextBenchWork) return;
        be.nextBenchWork = now + DURATION;
        level.blockEvent(be.getBlockPos(), be.getBlockState().getBlock(), EVENT, action);
    }

    static void start(WeaponWorkbenchBlockEntity be, int action) {
        Level level = be.getLevel();
        if (level == null || !level.isClientSide) return;
        boolean drawing = be.getBlockState().getBlock() instanceof BlueprintTableBlock;
        be.effectAction = action;
        be.effectTick = action == FAIL ? DURATION : 0;
        if (action == FAIL) {
            sound(be, drawing ? SoundEvents.DISPENSER_FAIL : SoundEvents.SHIELD_BLOCK, .48f, .72f);
        } else {
            sound(be, drawing ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.GRINDSTONE_USE, .42f, 1.24f);
        }
    }

    private static void sound(WeaponWorkbenchBlockEntity be, SoundEvent event, float volume, float pitch) {
        var p = be.getBlockPos();
        be.getLevel().playLocalSound(p.getX() + .5, p.getY() + 1, p.getZ() + .5,
                event, SoundSource.BLOCKS, volume, pitch, false);
    }

    /** 以方块中心为水平原点，返回北向工具尖端的坐标，单位为格。 */
    public static Vec3 tip(boolean drawing, float age) {
        double t = Math.clamp(age / DURATION, 0f, 1f);
        if (!drawing) {
            double lift = Math.min(1, Math.abs(age - STRIKE) / 8.0);
            return new Vec3((-3.5 + t * 3) / 16, 1 + .39 * Math.sin(lift * Math.PI / 2), 0);
        }
        // 绘图板绕 (8,10.95,2) 倾斜 -22.5 度，笔尖沿纸面斜线划过。
        double along = 1.55 + 5.9 * t;
        double angle = Math.PI / 8;
        double y = 10.95 + .72 * Math.cos(angle) + along * Math.sin(angle);
        double z = 2 - .72 * Math.sin(angle) + along * Math.cos(angle);
        double x = 11 - 7 * t + .48 * Math.sin(4 * Math.PI * t);
        return new Vec3((x - 8) / 16, y / 16, (z - 8) / 16);
    }

    public static float rotation(Direction facing) {
        return switch (facing) {
            case EAST -> -90f;
            case SOUTH -> 180f;
            case WEST -> 90f;
            default -> 0f;
        };
    }

    static void tick(WeaponWorkbenchBlockEntity be) {
        if (be.effectTick >= DURATION) return;
        Level level = be.getLevel();
        int age = ++be.effectTick;
        boolean drawing = be.getBlockState().getBlock() instanceof BlueprintTableBlock;
        if (drawing || age == STRIKE) {
            float angle = rotation(be.getBlockState().getValue(WeaponWorkbenchBlock.FACING));
            Vec3 p = tip(drawing, age).yRot((float) Math.toRadians(angle)).add(Vec3.atBottomCenterOf(be.getBlockPos()));
            if (drawing) {
                level.addParticle(INK, p.x, p.y + .025, p.z, 0, .003, 0);
            } else {
                sound(be, SoundEvents.ANVIL_LAND, .32f, 1.42f);
                int sparks = 3 + level.random.nextInt(3);
                for (int i = 0; i < sparks; i++) {
                    double a = i * 2 * Math.PI / sparks + level.random.nextDouble() * .75;
                    double dx = Math.cos(a), dz = Math.sin(a);
                    level.addParticle(EMBER, p.x + .12 * dx, p.y + .09, p.z + .12 * dz,
                            dx * .32, .36 + level.random.nextDouble() * .4, dz * .32);
                }
            }
        }
        if (age == DURATION && be.effectAction == DONE) {
            sound(be, drawing ? SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT : SoundEvents.SMITHING_TABLE_USE, .68f, 1.15f);
        }
    }
}
