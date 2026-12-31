package com.morrow.glorymod.craft;

import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.*;
import com.morrow.glorymod.part.*;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;

@EventBusSubscriber(modid="glory_forge")
public final class Care {
    public static boolean broken(ItemStack s){return s.getItem() instanceof ModularWeaponItem && s.getMaxDamage()>0 && s.getMaxDamage()-s.getDamageValue()<=Rules.get().durabilityLock;}
    @SubscribeEvent public static void attack(AttackEntityEvent e){if(broken(e.getEntity().getMainHandItem())){e.setCanceled(true);e.getEntity().displayClientMessage(net.minecraft.network.chat.Component.literal("武器已损坏"),true);}}
    @SubscribeEvent public static void anvil(AnvilUpdateEvent e){if(e.getLeft().getItem() instanceof ModularWeaponItem || e.getRight().getItem() instanceof ModularWeaponItem)e.setCanceled(true);}
    public static double factor(ItemStack s){
        var r=Rules.get();double max=s.getMaxDamage(),left=max-s.getDamageValue();
        if(max<=0||left>=max*r.decayAt)return 1;
        return r.minPower+(1-r.minPower)*Math.max(0,left-r.durabilityLock)/Math.max(.001,max*r.decayAt-r.durabilityLock);
    }
    /**
     * 切换形态后的耐久损伤：按比例把旧耐久的损伤折算到新耐久上限，加切换消耗；
     * 同时保证原本未损坏的武器不会因目标形态耐久上限更低而被直接判成损坏（损坏与修复以整把武器计，修一次全形态生效）。
     */
    public static int switchDamage(int priorDamage,int oldMax,int newMax,int switchCost){
        return switchDamage(priorDamage,oldMax,newMax,switchCost,Rules.get().durabilityLock);
    }
    /** 纯函数版本（供单测使用）：lock 为损坏锁定值。 */
    public static int switchDamage(int priorDamage,int oldMax,int newMax,int switchCost,int lock){
        int oldCap=Math.max(1,oldMax),newCap=Math.max(1,newMax),safeLock=Math.max(1,lock);
        int carried=(int)Math.round(Math.max(0,priorDamage)*(double)newCap/oldCap);
        int kept=Math.min(newCap-1,carried+Math.max(0,switchCost));
        int safeCeiling=Math.max(0,newCap-safeLock-1);
        return Math.min(kept,safeCeiling);
    }
    /**
     * 换材/改动最大耐久时的损伤折算：按比例继承，并保持原本是否损坏的状态。
     * 原本未损坏的武器不会被新上限直接判成损坏；已损坏的武器也不会因换材被顺带修好。
     */
    public static int resizeDamage(int priorDamage,int oldMax,int newMax){
        return resizeDamage(priorDamage,oldMax,newMax,Rules.get().durabilityLock);
    }
    /** 纯函数版本（供单测使用）：lock 为损坏锁定值。 */
    public static int resizeDamage(int priorDamage,int oldMax,int newMax,int lock){
        int oldCap=Math.max(1,oldMax),newCap=Math.max(1,newMax),safeLock=Math.max(0,lock);
        int damage=Math.max(0,priorDamage);
        boolean wasBroken=oldCap-damage<=safeLock;
        int carried=(int)Math.round(damage*(double)newCap/oldCap);
        if(wasBroken){
            return Math.max(0,newCap-safeLock);
        }
        int safeCeiling=Math.max(0,newCap-safeLock-1);
        return Math.min(Math.max(0,carried),safeCeiling);
    }
    public static WeaponStats scaled(ItemStack s,WeaponStats stats){
        double k=factor(s);if(k>=1)return stats;
        Map<String,Double> attrs=new LinkedHashMap<>(stats.attributes());
        attrs.replaceAll((id,value)->switch(id){case "durability","weight"->value;case "attackSpeed"->(4+value)*k-4;default->value*k;});
        return new WeaponStats(Map.copyOf(attrs),stats.abilities(),stats.weaponType(),stats.quality());
    }
    public static void refresh(ItemStack stack){var progress=stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());var stats=stack.get(ModDataComponents.WEAPON_STATS.get());if(progress!=null&&stats!=null)WeaponToolComponents.applyAll(stack,stats,progress.parts());}
    /** 修复料：按各材料对整把武器耐久的贡献占比（体积 × 耐久值）分摊丢失耐久，避免小材料按全额重复计费。 */
    public static Map<ResourceLocation,Integer> repair(ItemStack stack,List<PartState> parts){
        Map<ResourceLocation,Integer> costs=new LinkedHashMap<>();
        int lost=stack.getDamageValue();
        if(lost<=0||parts==null||parts.isEmpty())return costs;
        Map<ResourceLocation,Double> weights=new LinkedHashMap<>();
        for(var part:parts)for(var fill:part.fills()){
            MaterialDef mat=GloryData.material(fill.materialId());if(mat==null)return Map.of();
            if(fill.volumeMb()<=0)continue;
            weights.merge(fill.materialId(),fill.volumeMb()*Math.max(0.001,durValue(mat)),Double::sum);
        }
        double total=weights.values().stream().mapToDouble(Double::doubleValue).sum();
        if(total<=0)return Map.of();
        for(var e:weights.entrySet()){
            MaterialDef mat=GloryData.material(e.getKey());
            double share=e.getValue()/total;
            int units=Math.max(1,(int)Math.ceil((double)lost*share/Math.max(1,mat.repairDurability())));
            costs.merge(mat.repairItem(),units,Integer::sum);
        }
        return costs;
    }
    private static double durValue(MaterialDef mat){
        if(mat.attributeBasis()!=null&&mat.attributeBasis().enabled()){Double d=mat.attributeBasis().values().get("durability");return d!=null&&d>0?d:1.0;}
        Double d=mat.attributes().get("durability");return d!=null&&d>0?d:1.0;
    }
    /** 当前损伤占最大耐久比例（修复完整度损失按该比例缩放）。 */
    public static float repairRatio(ItemStack stack){int max=stack.getMaxDamage();return max<=0?0f:Math.max(0f,Math.min(1f,(float)stack.getDamageValue()/max));}
    /** 本次修复预计的平均完整度下降（用于修复确认提示）。 */
    public static float previewLoss(List<PartState> parts,float ratio){
        if(parts==null||parts.isEmpty()||ratio<=0)return 0f;
        double sum=0;int n=0;
        for(var p:parts){
            float loss=0;
            for(var fill:p.fills()){MaterialDef m=GloryData.material(fill.materialId());if(m!=null)loss+=m.integrityLoss()*fill.volumeMb()/Math.max(1,p.filledMb());}
            sum+=loss*ratio;n++;
        }
        return n==0?0f:(float)(sum/n);
    }
    /** 兼容旧调用：按整条耐久损失（比例 1.0）扣完整度。 */
    public static PartState worn(PartState p){return worn(p,1f);}
    /** 修复完整度损失：材料加权 integrityLoss × 修复比例（修多少扣多少，小修小损）。 */
    public static PartState worn(PartState p,float ratio){
        var f=p.finish();float loss=0;for(var fill:p.fills())loss+=GloryData.material(fill.materialId()).integrityLoss()*fill.volumeMb()/Math.max(1,p.filledMb());
        loss*=Math.max(0f,Math.min(1f,ratio));
        return p.withFinish(f.update(Math.max(Rules.get().minimumIntegrity,f.integrity()-loss),p.uses(),f.glow(),f.sparkle()));
    }
    public static List<String> details(MaterialDef m){
        return List.of(m.displayName()+" · 单位体积 "+m.volumes()+" mB · 硬度 "+m.hardness(),
            "属性 "+(m.attributeBasis().enabled()?m.attributeBasis().values():m.attributes())+" · 密度 "+m.density(),
            "特殊加成 "+m.specialBonuses()+" · 浮空 "+(m.allowFloating()?"允许":"禁止"),
            "每个 "+m.repairItem().getPath()+" 修复 "+m.repairDurability()+" 点 · 每修复一次完整度 -"+Math.round(100*m.integrityLoss())+"% · 完整度影响部件属性");
    }
}
