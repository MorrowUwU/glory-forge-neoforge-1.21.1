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
    /** 旧配置字段迁移：字段缺失或仍等于旧默认值时采用新默认，否则保留玩家自定义值。 */
    private static float migrate(JsonObject obj,String key,float oldDef,float newDef,float current){
        if(!obj.has(key)) return newDef;
        return Math.abs(current-oldDef)<1e-9f?newDef:current;
    }
    private static Rules load(){
        Path path=FMLPaths.CONFIGDIR.get().resolve("glory_craft.json");
        Rules defaults=new Rules();
        try {
            if(!Files.exists(path)) Files.writeString(path,Format.JSON.toJson(defaults));
            String raw=Files.readString(path);
            Rules r=Format.JSON.fromJson(raw,Rules.class);
            if(r!=null){
                // 旧配置文件缺少新字段时回填默认值（Gson 直接分配对象，缺失字段为 0）
                Rules d=defaults;
                // v0 旧配置迁移（docs/70）：没有 configVersion 字段的配置，灵纹迷宫相关数值若缺失或仍是旧默认值，
                // 升级到新的默认值；玩家自己改过的值保持不动。数值字段缺失时会被 Gson 读成 0，旧逻辑会把它当合法值。
                JsonObject obj=null;
                try { obj=JsonParser.parseString(raw).getAsJsonObject(); } catch(RuntimeException ignored){}
                try {
                    if(obj!=null && !obj.has("configVersion")){
                        r.wallPenalty=migrate(obj,"wallPenalty",.08f,.12f,r.wallPenalty);
                        r.slowPenalty=migrate(obj,"slowPenalty",.45f,.60f,r.slowPenalty);
                        r.runeSlack=migrate(obj,"runeSlack",.15f,.05f,r.runeSlack);
                        r.runeBraidBase=migrate(obj,"runeBraidBase",.45f,.15f,r.runeBraidBase);
                        r.runeBraidStep=migrate(obj,"runeBraidStep",-.10f,-.05f,r.runeBraidStep);
                        r.configVersion=1;
                    }
                } catch(RuntimeException ignored){}
                if(r.configVersion<=0) r.configVersion=1;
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
                if(r.runeNumberNextOnly==null||r.runeNumberNextOnly.length!=3) r.runeNumberNextOnly=d.runeNumberNextOnly;
                if(r.runeUndos==null||r.runeUndos.length!=3) r.runeUndos=d.runeUndos;
                if(r.runeFogRadius==null||r.runeFogRadius.length!=3) r.runeFogRadius=d.runeFogRadius;
                if(r.runeIceCount==null||r.runeIceCount.length!=3) r.runeIceCount=d.runeIceCount;
                if(r.runeFreeEyeOrder==null||r.runeFreeEyeOrder.length!=3) r.runeFreeEyeOrder=d.runeFreeEyeOrder;
                if(r.runeGateCount==null||r.runeGateCount.length!=3) r.runeGateCount=d.runeGateCount;
                if(r.runeAffixEnabled==null||r.runeAffixEnabled.length!=3) r.runeAffixEnabled=d.runeAffixEnabled;
                if(r.runeAffixPool==null) r.runeAffixPool=d.runeAffixPool;
                if(!(r.sheathWeightFactor>=0.05f&&r.sheathWeightFactor<=2f)) r.sheathWeightFactor=d.sheathWeightFactor;
                // v1→v2（docs/72）：普通难度传送阵默认从「路外可选」改为「主路线必经」；仍等于旧默认 {true,false,false} 时升级，自定义过的不动
                if(r.configVersion<2){
                    if(r.runePortalOptional!=null&&r.runePortalOptional.length==3
                            &&r.runePortalOptional[0]&&!r.runePortalOptional[1]&&!r.runePortalOptional[2])
                        r.runePortalOptional=new boolean[]{false,false,false};
                    r.configVersion=2;
                }
                // v2→v3（docs/74 v4「可擦改的一笔刻符」）：编织调回中高让路线有得选、封印只在极限、诱饵默认关、极限单传送对、
                // 词缀池去掉 no_undo（回刀已免费不限次）。字段仍等于 v2 默认值的自动升级，玩家改过的不动。
                if(r.configVersion<3){
                    if(obj!=null){
                        r.runeBraidBase=migrate(obj,"runeBraidBase",.15f,.35f,r.runeBraidBase);
                        r.runeBraidStep=migrate(obj,"runeBraidStep",-.05f,.10f,r.runeBraidStep);
                        if(Arrays.equals(r.runeGateCount,new int[]{1,2,3})) r.runeGateCount=new int[]{0,0,2};
                        if(Arrays.equals(r.runePortalDecoy,new boolean[]{false,false,true})) r.runePortalDecoy=new boolean[]{false,false,false};
                        if(Arrays.equals(r.runePortalPairs,new int[]{1,1,2})) r.runePortalPairs=new int[]{1,1,1};
                        if("no_undo,free_order,ice,portal_lock,tight_steps".equals(r.runeAffixPool))
                            r.runeAffixPool="mist,free_order,ice,portal_lock,tight_steps";
                    }
                    r.configVersion=3;
                }
                // v3→v4（docs/75）：去掉普通/困难两档，只保留单一「11×11 · 永久迷雾 · 逐个显现符眼」模式；随机词缀整体取消
                // （迷雾改为固定规则、步数零容忍退役）。字段仍等于 v3 默认值的自动升级，玩家改过的不动。
                if(r.configVersion<4){
                    if(obj!=null){
                        if(r.runeMazeBase==9&&r.runeMazeStep==2){r.runeMazeBase=11;r.runeMazeStep=0;}
                        if(r.runeEyesBase==3&&r.runeEyesStep==1){r.runeEyesBase=5;r.runeEyesStep=0;}
                        r.runeBraidBase=migrate(obj,"runeBraidBase",.35f,.55f,r.runeBraidBase);
                        r.runeBraidStep=migrate(obj,"runeBraidStep",.10f,0f,r.runeBraidStep);
                        if(Arrays.equals(r.runeFreeEyeOrder,new boolean[]{false,false,true})) r.runeFreeEyeOrder=new boolean[]{false,false,false};
                        if(Arrays.equals(r.runeFogRadius,new int[]{0,0,0})) r.runeFogRadius=new int[]{1,1,1};
                        if(Arrays.equals(r.runeIceCount,new int[]{0,1,2})) r.runeIceCount=new int[]{2,2,2};
                        if(Arrays.equals(r.runeGateCount,new int[]{0,0,2})) r.runeGateCount=new int[]{2,2,2};
                        if(Arrays.equals(r.runePortalLock,new boolean[]{false,false,true})) r.runePortalLock=new boolean[]{true,true,true};
                        if(Arrays.equals(r.runeAffixEnabled,new boolean[]{false,false,true})) r.runeAffixEnabled=new boolean[]{false,false,false};
                        if("mist,free_order,ice,portal_lock,tight_steps".equals(r.runeAffixPool)) r.runeAffixPool="free_order,ice,portal_lock";
                    }
                    r.configVersion=4;
                }
                // v4→v5（docs/77）：生成算法 v4「铺满棋盘」给路线更长的预算（runePathMax 2.8→3.0，11×11 上限 33 步）
                if(r.configVersion<5){
                    if(obj!=null) r.runePathMax=migrate(obj,"runePathMax",2.8f,3.0f,r.runePathMax);
                    r.configVersion=5;
                }
            }
            if(r!=null && r.caps.length==3 && r.caps[0]>0 && r.caps[0]<=r.caps[1] && r.caps[1]<1 && r.caps[2]==1 && r.runes.length>0 && r.runes.length<=16 && r.periodMs>500 && r.complexityPerHit>0 && r.partsPerHit>0 && r.maxBaseHits>=2 && r.complexityPeriodMs>=0 && r.complexityWindowFactor>=0 && r.overchargePerHit>=0 && r.maxExtraGroups>=1 && r.maxQuality>=1 && r.good>=r.perfect && r.perfect>0 && r.decayAt>0 && r.polishMs>0 && r.mazeMs>0 && r.retryCap>0 && r.polishSlots>0 && r.durabilityLock>=1 && r.switchCost>=0 && r.mazeFacesStep>0 && r.facesPerLevel>0 && r.minPeriodMs>0 && r.extraHits>0 && r.minimumIntegrity>=0 && r.minimumIntegrity<=1 && r.guarantee<r.floor && r.polishGain>=0 && r.polishImproveScale>=0 && r.polishMax>0 && r.polishCost!=null && r.polishChargePerDurability>=0 && r.polishChargePerHit>=0
                && r.polishQualitySigma>0 && r.polishQualityMin>0 && r.polishQualityMin<=1 && r.polishQualityMean>=r.polishQualityMin && r.polishQualityMean<=1
                && r.polishPowderMeanBonus>=0 && r.polishPowder!=null && r.runeSlack>=0 && r.runeObstacleBase>=0 && r.runeObstacleStep>=0 && r.runeBraidBase>=0 && r.runeBraidBase<=1 && r.runeBraidStep>=-1 && r.runeBraidStep<=1 && r.runePathMin>0 && r.runePathMax>=r.runePathMin && r.slotLevels!=null
                && r.runePortalPairs!=null && r.runePortalPairs.length==3 && Arrays.stream(r.runePortalPairs).allMatch(n->n>=0&&n<=2)
                && r.runePortalOptional!=null && r.runePortalOptional.length==3 && r.runePortalLock!=null && r.runePortalLock.length==3 && r.runePortalDecoy!=null && r.runePortalDecoy.length==3
                && r.runePortalMinSkip>=1 && r.runePortalMaxSkip>=r.runePortalMinSkip && r.runePortalMaxSkip<=24
                && r.runeMazeBase>=5 && r.runeMazeStep>=0 && r.runeMazeBase+2*r.runeMazeStep<=19 && r.runeEyesBase>=1 && r.runeEyesStep>=0 && r.runeEyesBase+2*r.runeEyesStep<=9
                && r.runeNumberNextOnly!=null && r.runeNumberNextOnly.length==3
                && r.runeUndos!=null && r.runeUndos.length==3 && Arrays.stream(r.runeUndos).allMatch(n->n>=-1&&n<=9)
                && r.runeFogRadius!=null && r.runeFogRadius.length==3 && Arrays.stream(r.runeFogRadius).allMatch(n->n>=0&&n<=4)
                && r.runeIceCount!=null && r.runeIceCount.length==3 && Arrays.stream(r.runeIceCount).allMatch(n->n>=0&&n<=24)
                && r.runeFreeEyeOrder!=null && r.runeFreeEyeOrder.length==3
                && r.runeGateCount!=null && r.runeGateCount.length==3 && Arrays.stream(r.runeGateCount).allMatch(n->n>=0&&n<=24)
                && r.runeAffixEnabled!=null && r.runeAffixEnabled.length==3 && r.runeAffixPool!=null
                && Arrays.stream(r.runes).allMatch(n->n!=null&&n.name!=null&&n.template!=null&&n.cost!=null&&n.effect!=null&&n.amount>=0&&n.level>0&&n.weight>=0&&n.weight<=1))return r;
        } catch(Exception ex){com.morrow.glorymod.GloryForge.LOGGER.warn("工艺配置读取失败",ex);}
        return defaults;
    }
    /** 配置版本：0/缺失=旧版配置（load 时做默认值迁移）；1=docs/70；2=docs/72 起；3=docs/74 v4；4=docs/75 单档 11×11 永久迷雾；5=docs/77 生成算法 v4（铺满棋盘，runePathMax 3.0）。 */
    public int configVersion=5;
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
    public float wallPenalty=.12f, slowPenalty=.60f, retryCap=.9f, polishBonus=.25f, trapCost=.12f, reward=.06f;
    /** 一笔刻符（docs/59）：步数容差 = 标准步数 × runeSlack，超出部分才按 slowPenalty 扣品质；障格比例 = base + 难度 × step。 */
    public float runeSlack=.05f, runeObstacleBase=.30f, runeObstacleStep=.06f;
    /** 灵纹迷宫（docs/59 v2 / docs/74 v4 / docs/75 单档 / docs/77 生成算法 v4）：单档 11×11，死胡同编织比例 = runeBraidBase + 难度 × runeBraidStep
     *  （默认 0.55/0，回路多、路线有得选）；最短解目标长度 = [runePathMin, runePathMax] × n 步（默认 2.0~3.0：留足预算走一条绕遍棋盘的长路线）。 */
    public float runeBraidBase=.55f, runeBraidStep=0f, runePathMin=2.0f, runePathMax=3.0f;
    /** 灵纹迷宫棋盘尺寸与符眼数（docs/69 起可调；docs/75 起默认单档）：n = runeMazeBase + 难度 × runeMazeStep（默认 11×11），
     *  符眼 = runeEyesBase + 难度 × runeEyesStep（默认 5）；三个难度槽位默认取同一组值。 */
    public int runeMazeBase=11, runeMazeStep=0, runeEyesBase=5, runeEyesStep=0;
    /** 灵纹迷宫加难小巧思（docs/70；docs/74/75 调整），均按难度 [普通,困难,极限]（docs/75 起三个槽位默认同值＝单一模式）：
     *  - runeNumberNextOnly：true 时顺序模式只画「已点亮 + 下一个」符眼（未轮到的完全不画，逐个显现，docs/75）；false 则未轮到的画暗点；
     *  - runeUndos：已退役（v4 起退一步/重刻免费不限次）；字段保留只为兼容旧配置与旧存档；
     *  - runeFogRadius：迷雾视野半径（0=全图可见；docs/75 起默认每档 1 格）：走过/照亮的格子永久显示（explored 位图），退一步/重刻都不清除；
     *  - runeIceCount：冰面滑行格数量，进入后沿方向滑到不能再滑（docs/75 起默认每档 2 格）；
     *  - runeFreeEyeOrder：符眼顺序不限，点全所有符眼才放行出口（docs/75 起默认关闭＝按 1→2→… 逐个点亮/显现）；
     *  - runeGateCount：封印格数量（docs/75 起默认每档 2 个，需求 1 与 3 个符眼）；
     *  - runeAffixEnabled：是否每局随机抽 1 条词缀（docs/75 起默认全关；随机词缀整套取消，迷雾改为固定规则）；
     *  - runeAffixPool：词缀池（逗号分隔：free_order 符眼乱序 / ice 冰面+1 / portal_lock 传送阵锁定；mist 在迷雾固定开启时跳过，
     *    no_undo、tight_steps 已退役，残留也跳过），与当前难度已有规则重复的词缀会被自动跳过。 */
    public boolean[] runeNumberNextOnly={true,true,true};
    public int[] runeUndos={3,2,1};
    public int[] runeFogRadius={1,1,1};
    public int[] runeIceCount={2,2,2};
    public boolean[] runeFreeEyeOrder={false,false,false};
    public int[] runeGateCount={2,2,2};
    public boolean[] runeAffixEnabled={false,false,false};
    public String runeAffixPool="free_order,ice,portal_lock";
    /** 灵纹迷宫传送阵（docs/67，v4 默认见 docs/74，docs/75 单档）：按难度 [普通,困难,极限]
     *  - runePortalPairs：传送阵对数（1/1/1）；
     *  - runePortalOptional：该难度传送阵放在见证路线之外作「可选捷径」，par 仍按不传送计（默认关闭）；
     *  - runePortalLock：开启传送阵锁定（docs/75 起默认每档开启）；docs/78 起单档铺点模式下每局随机门槛 0~符眼数，0=开局即可用；
     *  - runePortalDecoy：第二对为单向诱饵 A→B，不在见证路线上（默认关）；
     *  - runePortalMinSkip / runePortalMaxSkip：最优路线经过传送阵时至少/至多跳过多少步。 */
    public int[] runePortalPairs={1,1,1};
    /** docs/72 生成算法 v2：普通难度不再把传送阵放在路外当「可选捷径」；可选模式仅保留给自定义配置。 */
    public boolean[] runePortalOptional={false,false,false};
    public boolean[] runePortalLock={true,true,true};
    public boolean[] runePortalDecoy={false,false,false};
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
