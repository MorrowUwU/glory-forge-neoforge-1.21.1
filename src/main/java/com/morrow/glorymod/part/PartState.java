package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.morrow.glorymod.polish.PolishState;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** 运行时部件状态。config 为部件扩展配置（纯色预览、材料白/黑名单过滤）。 */
public record PartState(
        String partId,
        String slot,
        ResourceLocation templateId,
        String meshId,
        int budgetMb,
        List<MaterialFill> fills,
        List<PartLink> links,
        TransformData transform,
        boolean allowFloating,
        PolishState polish,
        List<Float> meshSize,
        List<GemInlay> gems,
        PartConfig config, Finish finish
) {
    public PartState(String partId,String slot,ResourceLocation templateId,String meshId,int budgetMb,List<MaterialFill> fills,List<PartLink> links,TransformData transform,boolean allowFloating,PolishState polish,List<Float> meshSize,List<GemInlay> gems,PartConfig config){
        this(partId,slot,templateId,meshId,budgetMb,fills,links,transform,allowFloating,polish,meshSize,gems,config,Finish.NEW);
    }
    public PartState withFinish(Finish value){return new PartState(partId,slot,templateId,meshId,budgetMb,fills,links,transform,allowFloating,polish,meshSize,gems,config,value);}
    public int uses(){return finish == null ? 0 : finish.uses();}

    /** 完整度带来的能力倍率（完整度^integrityExponent）；未打磨/打磨中只受完整度影响。 */
    public double integrityPower(){
        var r = com.morrow.glorymod.craft.Rules.get();
        double integrity = finish == null ? 1.0 : finish.integrity();
        return Math.pow(integrity, r.integrityExponent);
    }

    /** 打磨方向对单属性材料贡献的乘数（1+方向加成）；未打磨返回 1。 */
    public double polishFactor(String attr){
        if(polish == null) return 1.0;
        return switch(attr == null ? "" : attr){
            case "attack" -> 1.0 + polish.edge();
            case "durability" -> 1.0 + polish.dense();
            case "attackSpeed" -> 1.0 + polish.swift();
            default -> 1.0 + (polish.edge() + polish.dense() + polish.swift()) / 3.0;
        };
    }

    /** 打磨轻化方向对重量的乘数（1−轻化加成）。 */
    public double weightPolishFactor(){
        return polish == null ? 1.0 : Math.max(0.0, 1.0 - polish.lightness());
    }

    /**
     * 某属性的能力倍率 = 完整度^exp × 该方向打磨乘数（docs/54-A）。
     * 重量只走轻化方向（不受完整度影响）；耐久不随完整度下降（修复不再越修越脆，最大耐久保持稳定）。
     */
    public double power(String attr){
        String a = attr == null ? "" : attr;
        if ("weight".equals(a)) return weightPolishFactor();
        double integ = "durability".equals(a) ? 1.0 : integrityPower();
        return integ * polishFactor(a);
    }

    /** 兼容旧调用：默认按攻击方向。 */
    public double power(){
        return power("attack");
    }

    public static double powerOf(Finish finish, PolishState polishState, String attr) {
        var r = com.morrow.glorymod.craft.Rules.get();
        String a = attr == null ? "attack" : attr;
        double base = "durability".equals(a) ? 1.0
                : (finish == null ? 1.0 : Math.pow(finish.integrity(), r.integrityExponent));
        if (polishState == null) {
            return base;
        }
        double f = switch(a){
            case "attack" -> 1.0 + polishState.edge();
            case "durability" -> 1.0 + polishState.dense();
            case "attackSpeed" -> 1.0 + polishState.swift();
            default -> 1.0 + (polishState.edge() + polishState.dense() + polishState.swift()) / 3.0;
        };
        return base * f;
    }

    public static double powerOf(Finish finish, PolishState polishState) {
        return powerOf(finish, polishState, "attack");
    }

    public PartState(String partId, String slot, ResourceLocation templateId, String meshId, int budgetMb,
                     List<MaterialFill> fills, List<PartLink> links, TransformData transform, boolean allowFloating) {
        this(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, null, List.of(), List.of(), PartConfig.DEFAULT);
    }

    public PartState(String partId, String slot, ResourceLocation templateId, String meshId, int budgetMb,
                     List<MaterialFill> fills, List<PartLink> links, TransformData transform, boolean allowFloating,
                     PolishState polish) {
        this(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, List.of(), List.of(), PartConfig.DEFAULT);
    }

    public PartState(String partId, String slot, ResourceLocation templateId, String meshId, int budgetMb,
                     List<MaterialFill> fills, List<PartLink> links, TransformData transform, boolean allowFloating,
                     PolishState polish, List<Float> meshSize) {
        this(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, List.of(), PartConfig.DEFAULT);
    }

    /** 兼容 12 参数构造器（默认 config）。 */
    public PartState(String partId, String slot, ResourceLocation templateId, String meshId, int budgetMb,
                     List<MaterialFill> fills, List<PartLink> links, TransformData transform, boolean allowFloating,
                     PolishState polish, List<Float> meshSize, List<GemInlay> gems) {
        this(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, gems, PartConfig.DEFAULT);
    }

    public PartState {
        meshSize = meshSize == null ? List.of() : List.copyOf(meshSize);
        gems = gems == null ? List.of() : List.copyOf(gems);
        config = config == null ? PartConfig.DEFAULT : config;
    }

    public static final Codec<PartState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("partId").forGetter(PartState::partId),
            Codec.STRING.fieldOf("slot").forGetter(PartState::slot),
            ResourceLocation.CODEC.fieldOf("template").forGetter(PartState::templateId),
            Codec.STRING.optionalFieldOf("meshId", "cube").forGetter(PartState::meshId),
            Codec.INT.optionalFieldOf("budgetMb", 1000).forGetter(PartState::budgetMb),
            MaterialFill.CODEC.listOf().optionalFieldOf("fills", List.of()).forGetter(PartState::fills),
            PartLink.CODEC.listOf().optionalFieldOf("links", List.of()).forGetter(PartState::links),
            TransformData.CODEC.optionalFieldOf("transform", TransformData.IDENTITY).forGetter(PartState::transform),
            Codec.BOOL.optionalFieldOf("allowFloating", false).forGetter(PartState::allowFloating),
            PolishState.CODEC.optionalFieldOf("polish").forGetter(p -> Optional.ofNullable(p.polish())),
            Codec.FLOAT.listOf().optionalFieldOf("meshSize", List.of()).forGetter(PartState::meshSize),
            GemInlay.CODEC.listOf().optionalFieldOf("gems", List.of()).forGetter(PartState::gems),
            PartConfig.CODEC.optionalFieldOf("config", PartConfig.DEFAULT).forGetter(PartState::config),
            Finish.CODEC.optionalFieldOf("finish",Finish.NEW).forGetter(PartState::finish)
    ).apply(instance, (partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, gems, config, finish) ->
            new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating,
                    polish.orElse(null), meshSize, gems, config, finish)));

    public PartState withTransform(TransformData newTransform) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, newTransform, allowFloating, polish, meshSize, gems, config, finish);
    }

    public PartState withBudgetMb(int newBudgetMb) {
        int safe = Math.max(1, Math.min(100_000, newBudgetMb));
        return new PartState(partId, slot, templateId, meshId, safe, fills, links, transform, allowFloating, polish, meshSize, gems, config, finish);
    }

    public PartState withFills(List<MaterialFill> newFills) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, newFills, links, transform, allowFloating, polish, meshSize, gems, config, finish);
    }

    public PartState withPolish(PolishState newPolish) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, newPolish, meshSize, gems, config, finish);
    }

    public PartState withGems(List<GemInlay> newGems) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, newGems, config, finish);
    }

    public PartState withMeshSize(List<Float> newMeshSize) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, newMeshSize, gems, config, finish);
    }

    public PartState withPartId(String newPartId) {
        return new PartState(newPartId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, gems, config, finish);
    }

    public PartState withConfig(PartConfig newConfig) {
        return new PartState(partId, slot, templateId, meshId, budgetMb, fills, links, transform, allowFloating, polish, meshSize, gems, newConfig, finish);
    }

    /** 已抛光（瑕疵全部消除）；打磨中 polish 非空但 polished=false。 */
    public boolean polished() {
        return polish != null && polish.polished();
    }

    public int filledMb() {
        int sum = 0;
        for (MaterialFill fill : fills) {
            sum += fill.volumeMb();
        }
        return sum;
    }

    public int remainingMb() {
        return Math.max(0, budgetMb - filledMb());
    }
}
