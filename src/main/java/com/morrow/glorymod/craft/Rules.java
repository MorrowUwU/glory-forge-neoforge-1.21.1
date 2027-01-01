package com.morrow.glorymod.craft;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.neoforged.fml.loading.FMLPaths;

/** 工艺配置；挑战使用开局时服务器下发的快照。 */
public final class Rules {
    public static class Format { public static final Gson JSON = new GsonBuilder().setPrettyPrinting().create(); }
    private static class Local { static final Rules VALUE = load(); }
    public static Rules get(){return Local.VALUE;}
    private static Rules load(){
        Path path=FMLPaths.CONFIGDIR.get().resolve("glory_craft.json");
        Rules defaults=new Rules();
        try {
            if(!Files.exists(path)) Files.writeString(path,Format.JSON.toJson(defaults));
            Rules r=Format.JSON.fromJson(Files.readString(path),Rules.class);
            if(r!=null){
                // 旧配置文件缺少新字段时回填默认值（Gson 直接分配对象，缺失字段为 0）
                Rules d=defaults;
                if(!(r.polishQualitySigma>0)) r.polishQualitySigma=d.polishQualitySigma;
                if(!(r.polishQualityMean>0)) r.polishQualityMean=d.polishQualityMean;
                if(!(r.polishQualityMin>0)) r.polishQualityMin=d.polishQualityMin;
                if(!(r.polishPowderMeanBonus>0)) r.polishPowderMeanBonus=d.polishPowderMeanBonus;
                if(r.polishPowder==null||r.polishPowder.isBlank()) r.polishPowder=d.polishPowder;
                if(r.runePortalPairs==null||r.runePortalPairs.length!=3) r.runePortalPairs=d.runePortalPairs;
                if(r.runePortalOptional==null||r.runePortalOptional.length!=3) r.runePortalOptional=d.runePortalOptional;
                if(r.runePortalLock==null||r.runePortalLock.length!=3) r.runePortalLock=d.runePortalLock;
                if(r.runePortalDecoy==null||r.runePortalDecoy.length!=3) r.runePortalDecoy=d.runePortalDecoy;
                if(r.runePortalMinSkip<=0) r.runePortalMinSkip=d.runePortalMinSkip;
                if(r.runePortalMaxSkip<r.runePortalMinSkip) r.runePortalMaxSkip=d.runePortalMaxSkip;
                if(r.runeMazeBase<=0) r.runeMazeBase=d.runeMazeBase;
                if(r.runeMazeStep<0) r.runeMazeStep=d.runeMazeStep;
                if(r.runeEyesBase<=0) r.runeEyesBase=d.runeEyesBase;
                if(r.runeEyesStep<0) r.runeEyesStep=d.runeEyesStep;
                if(!(r.sheathWeightFactor>=0.05f&&r.sheathWeightFactor<=2f)) r.sheathWeightFactor=d.sheathWeightFactor;
            }
            if(r!=null && r.caps.length==3 && r.caps[0]>0 && r.caps[0]<=r.caps[1] && r.caps[1]<1 && r.caps[2]==1 && r.runes.length>0 && r.runes.length<=16 && r.periodMs>500 && r.complexityPerHit>0 && r.partsPerHit>0 && r.maxBaseHits>=2 && r.complexityPeriodMs>=0 && r.complexityWindowFactor>=0 && r.overchargePerHit>=0 && r.maxExtraGroups>=1 && r.maxQuality>=1 && r.good>=r.perfect && r.perfect>0 && r.decayAt>0 && r.polishMs>0 && r.mazeMs>0 && r.retryCap>0 && r.polishSlots>0 && r.durabilityLock>=1 && r.switchCost>=0 && r.mazeFacesStep>0 && r.facesPerLevel>0 && r.minPeriodMs>0 && r.extraHits>0 && r.minimumIntegrity>=0 && r.minimumIntegrity<=1 && r.guarantee<r.floor && r.polishGain>=0 && r.polishImproveScale>=0 && r.polishMax>0 && r.polishCost!=null && r.polishChargePerDurability>=0 && r.polishChargePerHit>=0
                && r.polishQualitySigma>0 && r.polishQualityMin>0 && r.polishQualityMin<=1 && r.polishQualityMean>=r.polishQualityMin && r.polishQualityMean<=1
                && r.polishPowderMeanBonus>=0 && r.polishPowder!=null && r.runeSlack>=0 && r.runeObstacleBase>=0 && r.runeObstacleStep>=0 && r.runeBraidBase>=0 && r.runeBraidBase<=1 && r.runeBraidStep>=-1 && r.runeBraidStep<=1 && r.runePathMin>0 && r.runePathMax>=r.runePathMin && r.slotLevels!=null
                && r.runePortalPairs!=null && r.runePortalPairs.length==3 && Arrays.stream(r.runePortalPairs).allMatch(n->n>=0&&n<=2)
                && r.runePortalOptional!=null && r.runePortalOptional.length==3 && r.runePortalLock!=null && r.runePortalLock.length==3 && r.runePortalDecoy!=null && r.runePortalDecoy.length==3
                && r.runePortalMinSkip>=1 && r.runePortalMaxSkip>=r.runePortalMinSkip && r.runePortalMaxSkip<=24
                && r.runeMazeBase>=5 && r.runeMazeStep>=0 && r.runeMazeBase+2*r.runeMazeStep<=19 && r.runeEyesBase>=1 && r.runeEyesStep>=0 && r.runeEyesBase+2*r.runeEyesStep<=9
                && Arrays.stream(r.runes).allMatch(n->n!=null&&n.name!=null&&n.template!=null&&n.cost!=null&&n.effect!=null&&n.amount>=0&&n.level>0&&n.weight>=0&&n.weight<=1))return r;
        } catch(Exception ex){com.morrow.glorymod.GloryForge.LOGGER.warn("工艺配置读取失败",ex);}
        return defaults;
    }
    public float[] caps={.7f,.9f,1};
    public float guarantee=.2f, floor=.25f, masterQuality=1, expertQuality=.85f;
    /** extra 目前用烈焰棒占位，后续换成昂贵材料只改此配置；追加锤每组额外消耗 1 个并追加 extraHits 锤。 */
    public String master="minecraft:nether_star", expert="minecraft:diamond", extra="minecraft:blaze_rod";
    /** 基础锤数 = clamp(baseHits + ceil(C_eff/complexityPerHit) + ceil((部件数+额外填充组)/partsPerHit), 2, maxBaseHits)。 */
    public int baseHits=2, complexityPerHit=4, partsPerHit=3, maxBaseHits=16;
    /** 追加锤：每组 1 个道具追加 extraHits 锤，最多 maxExtraGroups 组；每锤完美 +overchargePerHit 品质，总品质上限 maxQuality。 */
    public int extraHits=2, maxExtraGroups=2;
    public float overchargePerHit=0.25f, maxQuality=1.5f;
    /** 复杂度对摆锤周期（毫秒 × C_eff）与判定窗口（分母 + C_eff × 系数）的影响。 */
    public int complexityPeriodMs=16;
    public float complexityWindowFactor=0.02f;
    public int periodMs=2450;
    public int minHitMs=180, minStepMs=25, minPointMs=40, toleranceMs=110, narrowMs=95, minPeriodMs=1150;
    public int periodPerTier=260, periodPerLevel=45, facesPerLevel=12, mazeFacesStep=4;
    public float windowPerTier=.22f,minimumIntegrity=.1f;
    public boolean defaultRuneGlow=true,defaultGemGlow=true;
    public int mazeMinMs=12000;
    public Map<String,Integer> slotLevels=new LinkedHashMap<>(Map.ofEntries(Map.entry("blade",2),Map.entry("head",2),Map.entry("axe_head",2),Map.entry("pickaxe_head",2),Map.entry("shovel_head",2),Map.entry("hoe_head",2),Map.entry("mace_head",2),Map.entry("trident_head",2),Map.entry("shear_blade",2),Map.entry("bow_limb",2),Map.entry("crossbow_body",2),Map.entry("handle",1),Map.entry("grip",1),Map.entry("guard",1),Map.entry("pommel",1)));
    public float perfect=.19f, good=.44f, goodScore=.65f, missScore=.05f, hardnessFactor=.06f;
    public int mazeRows=3, mazeMs=950, previewMs=900, polishMs=650, polishSlots=2;
    public float wallPenalty=.08f, slowPenalty=.45f, retryCap=.9f, polishBonus=.25f, trapCost=.12f, reward=.06f;
    /** 一笔刻符（docs/59）：步数容差 = 标准步数 × runeSlack，超出部分才按 slowPenalty 扣品质；障格比例 = base + 难度 × step。 */
    public float runeSlack=.15f, runeObstacleBase=.30f, runeObstacleStep=.06f;
    /** 灵纹迷宫（docs/59 v2）：死胡同编织比例 = runeBraidBase + 难度 × runeBraidStep（0.45/0.35/0.25，越大回路越多越好走）；最短解目标长度 = [runePathMin, runePathMax] × n 步。 */
    public float runeBraidBase=.45f, runeBraidStep=-.10f, runePathMin=2.0f, runePathMax=2.8f;
    /** 灵纹迷宫棋盘尺寸与符眼数（docs/69 起可调）：n = runeMazeBase + 难度 × runeMazeStep（默认 9/11/13），符眼 = runeEyesBase + 难度 × runeEyesStep（默认 3/4/5）。 */
    public int runeMazeBase=9, runeMazeStep=2, runeEyesBase=3, runeEyesStep=1;
    /** 灵纹迷宫传送阵（docs/67）：按难度 [普通,困难,极限]
     *  - runePortalPairs：传送阵对数（普通 1 / 困难 1 / 极限 2）；
     *  - runePortalOptional：该难度传送阵放在见证路径之外作「可选捷径」，par 仍按不传送计（普通）；
     *  - runePortalLock：符眼全部点亮后传送阵才激活（极限）；
     *  - runePortalDecoy：第二对为单向诱饵 A→B，不在见证路径上（极限）；
     *  - runePortalMinSkip / runePortalMaxSkip：必需的传送至少/至多跳过多少步（必经难度）。 */
    public int[] runePortalPairs={1,1,2};
    public boolean[] runePortalOptional={true,false,false};
    public boolean[] runePortalLock={false,false,true};
    public boolean[] runePortalDecoy={false,false,true};
    public int runePortalMinSkip=4, runePortalMaxSkip=12;
    /** 打磨（docs/54-A）：每次打磨按品质与剩余空间累积方向加成；单方向上限 polishMax（0.25=+25%）。 */
    public float polishGain=0.12f, polishMax=0.25f;
    /** 提升打磨（首次清理之后）的方向加成倍率（品质仍为随机正态分布）。 */
    public float polishImproveScale=0.4f;
    /** 打磨品质随机（docs/54 打磨第二版）：正态分布 N(mean, sigma) 截断到 [min, 1]；抛光粉把均值上调 powderMeanBonus（提高落在高品质区间的概率）。 */
    public float polishQualityMean=0.55f, polishQualitySigma=0.18f, polishQualityMin=0.35f, polishPowderMeanBonus=0.20f;
    /** 可选打磨道具：每次打磨最多消耗 1 个，提升品质均值。 */
    public String polishPowder="glory_forge:polish_powder";
    /** 每次打磨消耗的磨料（空字符串=不消耗）。 */
    public String polishCost="minecraft:flint";
    public int polishCostAmount=1;
    /** 打磨度积累（docs/54-A2-v3）：每损失 1 点耐久（按 当前最大耐久 归一）× 系数；每次近战命中 +系数；满 1.0 可提升打磨。 */
    public float polishChargePerDurability=1.0f, polishChargePerHit=0.025f;
    /** 刀鞘/剑鞘部件重量倍率（docs/60 M4）：纯外观件按较轻重量计入总重，避免拖累攻速。 */
    public float sheathWeightFactor=0.35f;
    public boolean trap=true, bonus=true, replaceGem=true, destroyOld=true;
    public float decayAt=.5f, minPower=.1f, integrityExponent=1;
    public int switchCost=5, durabilityLock=1;
    public record Rune(String name,String template,String cost,int amount,String effect,int level,float weight,float threshold){}
    public Rune[] runes={
        new Rune("裂锋","glory_forge:edge_plate","minecraft:lapis_lazuli",3,"minecraft:sharpness",5,0,.2f),
        new Rune("恒钢","glory_forge:steel_plate","minecraft:lapis_lazuli",2,"minecraft:unbreaking",3,0,.2f),
        new Rune("疾掘","glory_forge:dig_plate","minecraft:lapis_lazuli",3,"minecraft:efficiency",5,0,.2f),
        new Rune("风羽","glory_forge:wind_plate","minecraft:amethyst_shard",2,"",2,.45f,.2f)};
}
