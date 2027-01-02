package com.morrow.glorymod.craft;

import com.morrow.glorymod.assembly.*;
import com.morrow.glorymod.blueprint.BlueprintService;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.config.data.*;
import com.morrow.glorymod.craft.CraftPacket.*;
import com.morrow.glorymod.geometry.MeshJson;
import com.morrow.glorymod.geometry.MeshOps;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.material.*;
import com.morrow.glorymod.net.NetGuards;
import com.morrow.glorymod.part.*;
import com.morrow.glorymod.polish.PolishState;
import com.morrow.glorymod.refine.*;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.weapon.*;
import com.morrow.glorymod.workbench.*;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;

@net.neoforged.fml.common.EventBusSubscriber(modid = "glory_forge")
public final class CraftServer {
    /** 延迟到下一服务端 tick 再重开的工作台界面（先让台面成品同步到客户端，重开的界面才会直接落在精修页）。 */
    private record PendingReopen(ServerPlayer player, WeaponWorkbenchBlockEntity bench, float score) {}
    private static final java.util.Deque<PendingReopen> PENDING_REOPEN = new java.util.ArrayDeque<>();
    private record PendingPolishView(ServerPlayer player, WeaponWorkbenchBlockEntity bench, String part, String msg) {}
    private static final java.util.Deque<PendingPolishView> PENDING_POLISH = new java.util.ArrayDeque<>();
    private static void schedulePolishView(ServerPlayer p, WeaponWorkbenchBlockEntity be, String part, String msg) {
        PENDING_POLISH.addLast(new PendingPolishView(p, be, part, msg));
    }
    private static void scheduleReopen(ServerPlayer player, WeaponWorkbenchBlockEntity bench, float score) {
        PENDING_REOPEN.addLast(new PendingReopen(player, bench, score));
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (PENDING_REOPEN.isEmpty()) return;
        var it = PENDING_REOPEN.iterator();
        while (it.hasNext()) {
            var r = it.next(); it.remove();
            var p = r.player();
            if (p.isRemoved() || p.getServer() != event.getServer()) continue;
            var be = r.bench();
            if (be.isRemoved() || be.getLevel() == null || p.level() != be.getLevel()) continue;
            be.prepareForOpen(p);
            try { com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType.openUI(p, be.getBlockPos()); }
            catch (RuntimeException | LinkageError failure) { com.morrow.glorymod.GloryForge.LOGGER.warn("[工作台] 锻造完成后重开界面失败：{}", failure.toString()); }
            // 结果提示显示在重开的界面底部状态栏里（此时界面已是工作台本体）
            sendView(p, "锻造成型 · 品质 " + fmt(r.score()) + "，可继续加工或取走武器");
        }
        var pit = PENDING_POLISH.iterator();
        while (pit.hasNext()) {
            var r = pit.next(); pit.remove();
            var p = r.player();
            if (p.isRemoved() || p.getServer() != event.getServer()) continue;
            if (r.bench() != null && (r.bench().isRemoved() || r.bench().getLevel() == null || p.level() != r.bench().getLevel())) continue;
            // 打磨完成后留在打磨页面：重开为编辑页并把结果提示显示在页面内（docs/54 第五轮）
            CraftPacket.send(p, new View("polish", r.part(), "", R, null, r.msg(), 0, 0, List.of(), "", -1, .5f, .5f));
        }
    }
    private static void sendView(ServerPlayer p, String msg) {
        CraftPacket.send(p, new View("", "", "", null, null, msg, 0, 0, List.of(), "", -1, .5f, .5f));
    }
    private record Save(UUID owner,int revision,Trial trial){}
    private static final Map<ServerPlayer,Save> anvils=new WeakHashMap<>();
    private static final Map<ServerPlayer,Clock> clocks=new WeakHashMap<>();
    private record Clock(int menu,long seed,long start){}
    private static final Rules R=Rules.get();
    private final ServerPlayer player;
    private final WeaponWorkbenchBlockEntity bench;
    private final ItemStack stack;
    private final AssemblyProgress progress;
    private final Map<Item,Integer> bill=new LinkedHashMap<>();
    private CraftServer(ServerPlayer p,WeaponWorkbenchBlockEntity be){player=p;bench=be;stack=be!=null&&!be.workpiece().isEmpty()?be.workpiece():p.getMainHandItem();progress=stack.get(ModDataComponents.ASSEMBLY_PROGRESS.get());}
    private boolean ready(){return progress!=null && stack.getItem() instanceof ModularWeaponItem && stack.has(ModDataComponents.WEAPON_STATS.get()) && (bench==null||bench.accessible(player));}
    private void take(){
        if(bench==null||bench.workpiece().isEmpty()||!bench.accessible(player))return;
        if(player.getInventory().getFreeSlot()<0){result("请先腾出一个背包空位");return;}
        var weapon=bench.workpiece();store(null);bench.setWorkpiece(ItemStack.EMPTY,null);
        // 取走时直接与当前选中的快捷栏格交换，保证主手一定是这把武器：界面留在精修页继续可用（台面已空 → 题字解锁）
        int sel=player.getInventory().selected;
        var prev=player.getInventory().getItem(sel);
        player.getInventory().setItem(sel,weapon);
        if(!prev.isEmpty())player.getInventory().placeItemBackInInventory(prev);
        for(int i=0;i<player.getInventory().getContainerSize();i++)player.connection.send(new ClientboundContainerSetSlotPacket(-2,0,i,player.getInventory().getItem(i).copy()));
        result("组装完成 · 武器已放入背包");
    }
    private static long now(){return System.nanoTime()/1000000;}
    private Save load(){
        if(bench==null)return anvils.get(player);
        try{return Rules.Format.JSON.fromJson(bench.craftSave,Save.class);}catch(RuntimeException ex){return null;}
    }
    private void store(Save s){if(bench!=null)bench.saveCraft(s==null?"":Rules.Format.JSON.toJson(s));else anvils.put(player,s);}
    private int revision(boolean forge){return forge?bench.session().revision():Objects.hash(progress.blueprintId(),progress.revision(),progress.parts());}
    private void result(String msg){sendView(player,msg);}
    private static Item item(String name){var id=ResourceLocation.tryParse(name);return id==null?Items.AIR:BuiltInRegistries.ITEM.get(id);}
    private void cost(String id,int n){if(n>0)bill.merge(item(id),n,Integer::sum);}
    private boolean enough(){
        if(player!=null&&player.isCreative())return true;
        List<String> missing=new ArrayList<>();
        for(var e:bill.entrySet()){
            Item it=e.getKey();int need=e.getValue();
            int have=(it==null||it==Items.AIR)?0:AssemblyService.countItem(player,it);
            if(it==null||it==Items.AIR||need<1||have<need){
                String name=(it==null||it==Items.AIR)?"未知材料":Component.translatable(it.getDescriptionId()).getString();
                missing.add(name+" ×"+need+"（持有 "+have+"，缺 "+Math.max(0,need-have)+"）");
            }
        }
        if(!missing.isEmpty()){result("! 材料不足："+String.join("、",missing));return false;}
        return true;
    }
    private PartState part(String id){return progress==null?null:progress.parts().stream().filter(p->p.partId().equals(id)).findFirst().orElse(null);}
    private static int slots(PartState part){return part.fills().stream().map(f->GloryData.material(f.materialId())).filter(Objects::nonNull).mapToInt(MaterialDef::gemSlots).filter(v->v>=0).min().orElse(GloryConfig.GEM_MAX_PER_PART.get());}
    /** 部件网格的 {顶点数, 面数}；缺省按标准方块 8 顶点 6 面。 */
    private int[] meshCounts(PartState p,boolean forge){
        if(forge){var bp=bench.session().blueprint().orElse(null);if(bp!=null){var j=bp.meshes().getOrDefault(p.meshId(),bp.meshes().get("meshes/"+p.partId()+".json"));if(j!=null)return MeshJson.fromJson(j).map(m->new int[]{m.vertices().size(),m.faces().size()}).orElse(new int[]{8,6});}}
        else {var wm=stack.get(ModDataComponents.WEAPON_MESHES.get());if(wm!=null){String json=wm.meshes().getOrDefault(p.meshId(),wm.meshes().get("meshes/"+p.partId()+".json"));if(json!=null)try{return MeshJson.fromJson(com.google.gson.JsonParser.parseString(json).getAsJsonObject()).map(m->new int[]{m.vertices().size(),m.faces().size()}).orElse(new int[]{8,6});}catch(RuntimeException ignored){}}}
        return new int[]{8,6};
    }
    private int faces(PartState p,boolean forge){return meshCounts(p,forge)[1];}
    private Complexity.Info weaponComplexity(List<PartState> parts,boolean forge){
        List<Complexity.Part> list=new ArrayList<>();
        for(PartState p:parts){int[] vf=meshCounts(p,forge);list.add(new Complexity.Part(vf[0],vf[1],p.fills().size()));}
        // docs/54-D：蓝图声明的额外形态（不含主形态）各折算一个虚拟变形机构计入复杂度与基础锤数
        int extraForms=0;
        if(forge && bench!=null){
            var bp=bench.session().blueprint().orElse(null);
            if(bp!=null) extraForms=Math.max(0,bp.manifest().forms().size()-1);
        }
        return Complexity.info(list,extraForms,R.baseHits,R.complexityPerHit,R.partsPerHit,R.maxBaseHits);
    }
    private static String fmtComplexity(double c){return String.format(Locale.ROOT,"%.1f",c);}
    public static void open(ServerPlayer p,WeaponWorkbenchBlockEntity be,String kind,String part,String item){new CraftServer(p,be).show(kind,part,item);}
    private void show(String kind,String id,String name){
        if(!Set.of("forge","rune","gem","polish","repair","replace","glow","sparkle","reshape").contains(kind))return;
        boolean forge=kind.equals("forge");PartState part=part(id);
        if(forge?(bench==null||progress!=null||BlueprintService.isDesignTable(bench)):(!ready()||part==null)){result("请先选择部件或检查主手武器");return;}
        List<String> info=new ArrayList<>();
        if(forge){
            var ci=weaponComplexity(bench.session().parts(),true);
            info.add("部件 "+ci.parts()+(ci.extraForms()>0?"  ·  形态 +"+ci.extraForms():"")
                    +"  ·  复杂度 "+fmtComplexity(ci.complexity())+"  ·  基础 "+ci.baseHits()+" 锤");
            for (var gc : com.morrow.glorymod.material.MaterialGradeRules.evaluateAll(
                    bench.session().blueprint().orElse(null), bench.session().parts())) {
                if (gc.penalized()) {
                    info.add("品级不足 · " + gc.partId() + " 需 " + gc.requiredGrade() + " 品材料（当前 "
                            + gc.actualGrade() + " 品）：品质与完整度上限 −"
                            + Math.round((1f - gc.factor()) * 100f) + "%");
                }
            }
        }else{
            for(var f:part.fills()){var def=GloryData.material(f.materialId());if(def!=null)info.addAll(Care.details(def));}
            if(kind.equals("repair")){var quote=Care.repair(stack,progress.parts());if(quote.isEmpty()){result("耐久已满或材料数据不完整");return;}
                float ratio=Care.repairRatio(stack);float loss=Care.previewLoss(progress.parts(),ratio);
                info.addFirst("修复后完整度约 -"+String.format(Locale.ROOT,"%.1f%%",loss*100f)+"（按修复比例；最大耐久不变，攻击等随完整度下降）");
                info.addFirst("缺口 "+stack.getDamageValue()+"  ·  "+quote);}
            if(kind.equals("replace")){info.clear();for(var e:GloryData.materials().entrySet())if(PartMaterialRules.allowsMaterial(part,GloryData.partTemplate(part.templateId()),e.getKey(),e.getValue()))for(String form:e.getValue().items().keySet())MaterialCostRules.quoteForVolume(e.getValue(),form,part.budgetMb()).ifPresent(q->info.add(e.getKey()+"|"+form+"|"+e.getValue().displayName()+" · "+q.itemId().getPath()+" ×"+q.units()));}
            if(kind.equals("reshape")){info.addFirst("同拓扑改形：长(Y)/宽(X)/厚(Z) 75%~125%，锥度 -50%~50%；铭文与宝石按面+位置跟随，不会错位；放大按体积补料，缩小不退料");}
            if(kind.equals("gem")){var def=GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get()).get(ResourceLocation.tryParse(name));if(def==null)return;info.addFirst(WeaponRefineService.gemLabel(def.itemId())+" "+def.attributes());}
        }
        Save s=load();Trial resume=null;
        // 宝石镶嵌改为「嵌灵解纹」小游戏（docs/79）：旧版本没有 gemCode 的 gem 存档不恢复，避免卡在空盘面
        // 符文/解纹完成后会停留在完成界面等玩家点「完成」，退出再进仍可恢复完成界面
        boolean doneResumable=kind.equals("rune")||kind.equals("gem");
        if(s!=null && s.owner.equals(player.getUUID()) && s.trial.kind.equals(kind) && s.trial.part.equals(id) && s.revision==revision(forge) && (!s.trial.done||doneResumable)
                && (!kind.equals("rune") || (s.trial.cols>0 && s.trial.grid!=null && s.trial.grid.length==s.trial.cols*s.trial.cols && s.trial.walls!=null && s.trial.walls.length==s.trial.cols*s.trial.cols && s.trial.trail!=null && s.trial.trail.length>=s.trial.cols*s.trial.cols
                && (s.trial.portals==null || (s.trial.portals.length%2==0 && s.trial.portals.length<=8))))
                && (!kind.equals("gem") || (s.trial.gemCode!=null && s.trial.gemLen>0 && s.trial.gemCode.length==s.trial.gemLen && s.trial.gemGuess!=null && s.trial.gemGuess.length==s.trial.gemLen))){resume=s.trial;clock(resume);
            if(resume.portals==null)resume.portals=new int[0];
            if(resume.portalOneWay==null)resume.portalOneWay=new boolean[0];
        }
        String viewArt="";int viewFace=-1;float viewU=.5f,viewV=.5f;
        if(kind.equals("rune") && part!=null && resume==null){var f=part.finish();viewArt=f.runeArt();viewFace=f.runeFace();viewU=f.runeU();viewV=f.runeV();}
        CraftPacket.send(player,new View(kind,id,name,R,resume,"",forge?0:faces(part,false),forge?0:slots(part),info.stream().limit(64).toList(),viewArt,viewFace,viewU,viewV));
    }
    private void clock(Trial t){clocks.put(player,new Clock(player.containerMenu.containerId,t.seed,now()-t.time));}
    public static void handle(ServerPlayer p,Request q){
        var be=NetGuards.workbench(p);
        if(be==null && (!(p.containerMenu instanceof com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu m)||!(m.uiHolder instanceof com.lowdragmc.lowdraglib2.gui.factory.PlayerUIMenuType.PlayerUIHolder)||!NetGuards.refineAllowed(p)))return;
        if(be!=null && (BlueprintService.isDesignTable(be)||!be.accessible(p)))return;
        CraftServer c=new CraftServer(p,be);
        switch(q.op()){
            case "take" -> c.take();
            case "open" -> c.show(q.kind(),q.part(),q.item());
            case "start" -> c.start(q);
            case "key" -> c.key(q);
            case "finish" -> c.finish(q);
            case "skip" -> c.skip(q);
            case "cancel" -> {Save s=c.load();if(s!=null&&s.owner.equals(p.getUUID())&&s.trial.seed==q.seed())c.store(null);}
        }
    }
    private boolean gem(Trial t){
        var id=ResourceLocation.tryParse(t.item);if(id==null)return false;
        var def=GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get()).get(id);
        if(def==null){result("请先选择宝石");return false;}
        cost(t.item,1);return true;
    }
    private boolean rune(Trial t){
        if(t.slot<0||t.slot>=R.runes.length)return false;
        var rune=R.runes[t.slot];Item template=item(rune.template());
        if(!player.isCreative()&&(template==Items.AIR||AssemblyService.countItem(player,template)<1)){result("缺少"+rune.name()+"模板（只需持有）");return false;}
        cost(rune.cost(),rune.amount());return true;
    }
    // ------------------------------------------------------------------ 篆铭笔 / 玄砂墨

    private static int runeBaseLevel(Rules.Rune rune,float q){
        return q<rune.threshold()?0:Math.max(1,(int)Math.floor(q*rune.level()));
    }

    private int plannedRuneLevel(Trial t,int mode){
        Rules.Rune rune=R.runes[t.slot];
        float q=mode==1?R.guarantee:mode==2?R.expertQuality:mode==3?R.masterQuality:R.caps[Math.max(0,Math.min(2,t.difficulty))];
        return runeBaseLevel(rune,q);
    }

    private static int penGrade(ItemStack s){
        if(s==null||s.isEmpty())return -1;
        var key=BuiltInRegistries.ITEM.getKey(s.getItem());
        return key==null?-1:RuneTuning.penGradeByPath(key.getPath());
    }

    private static int inkGrade(ItemStack s){
        if(s==null||s.isEmpty())return -1;
        var key=BuiltInRegistries.ITEM.getKey(s.getItem());
        return key==null?-1:RuneTuning.inkGradeByPath(key.getPath());
    }

    /** 找品级最高且剩余耐久足够本次绘制的篆铭笔（主背包优先，其次副手）。 */
    private ItemStack findBestPen(int cost){
        ItemStack best=null;int bestGrade=-1;
        for(ItemStack st:player.getInventory().items){
            int g=penGrade(st);if(g<0)continue;
            if(st.getMaxDamage()<=0||st.getDamageValue()+cost>st.getMaxDamage())continue;
            if(g>bestGrade){best=st;bestGrade=g;}
        }
        for(ItemStack st:player.getInventory().offhand){
            int g=penGrade(st);if(g<0)continue;
            if(st.getMaxDamage()<=0||st.getDamageValue()+cost>st.getMaxDamage())continue;
            if(g>bestGrade){best=st;bestGrade=g;}
        }
        return best;
    }

    /** 找品级不低于 minGrade 且品级最低的玄砂墨（尽量节省高级墨）。 */
    private ItemStack findInk(int minGrade){
        ItemStack best=null;int bestGrade=99;
        for(ItemStack st:player.getInventory().items){
            int g=inkGrade(st);if(g<minGrade)continue;
            if(g<bestGrade){best=st;bestGrade=g;}
        }
        for(ItemStack st:player.getInventory().offhand){
            int g=inkGrade(st);if(g<minGrade)continue;
            if(g<bestGrade){best=st;bestGrade=g;}
        }
        return best;
    }

    /** 预检绘制条件：返回 null 表示满足；否则返回提示文本。 */
    private String checkRuneTools(int effectiveLevel){
        int lvl=Math.max(1,effectiveLevel);
        int reqInk=RuneTuning.inkGradeForLevel(lvl);
        int penCost=RuneTuning.penDurabilityCost(lvl);
        if(findBestPen(penCost)==null)return "缺少可用的篆铭笔（需剩余耐久 ≥"+penCost+"）";
        if(findInk(reqInk)==null)return "缺少铭文墨：需要 "+RuneTuning.inkDisplayName(reqInk)+"（或更高品级）×1";
        return null;
    }

    private void consumeRuneTools(ItemStack pen,int cost,ItemStack ink){
        ink.shrink(1);
        int next=pen.getDamageValue()+cost;
        if(next>=pen.getMaxDamage())pen.shrink(1);
        else pen.setDamageValue(next);
    }

    private void start(Request q){
        String kind=q.kind();boolean forge=kind.equals("forge");PartState part=part(q.part());
        boolean gemKind=kind.equals("gem");
        // 宝石镶嵌无小游戏：忽略挑战模式/难度字段，确认放置后直接结算
        if(!gemKind && (q.mode()<0||q.mode()>4||q.difficulty()<0||q.difficulty()>2||q.point()<0))return;
        if(forge?(bench==null||progress!=null):(!ready()||part==null)){result("请先选择部件或检查主手武器");return;}
        if(kind.equals("reshape")){
            // docs/60 M3：改动即结算（无小游戏）——校验幅度 → 重建网格 → 缩放 fills → 补料 → 重算属性与攻击距离
            if(!PartReshape.valid(q.sx(),q.sy(),q.sz(),q.taper())){result("改形幅度无效：长/宽/厚需在 75%~125%，锥度 -50%~50%，且至少调整一项");return;}
            Trial rt=new Trial("reshape",q.part(),"",0,0,0,player.getRandom().nextLong(),1,1,false,R);
            rt.sx=q.sx();rt.sy=q.sy();rt.sz=q.sz();rt.taper=q.taper();
            apply(rt,1f);
            return;
        }
        String runeArt="";int runeFace=0;float runeU=.5f,runeV=.5f;
        if(kind.equals("rune")||gemKind){
            // 与铭文一致的放置校验：目标面必须存在，面内归一化坐标 u/v 必须在 [0,1]
            runeFace=q.face();runeU=q.u();runeV=q.v();
            int faceCount=faces(part,false);
            if(runeFace<0||runeFace>=faceCount||!(runeU>=0f&&runeU<=1f)||!(runeV>=0f&&runeV<=1f)){
                result(gemKind?"宝石位置无效":"纹饰位置无效");return;
            }
            if(kind.equals("rune")){
                String clean=RunePattern.sanitize(q.art());
                if(clean==null){result("纹饰数据无效");return;}
                runeArt=clean;
            }else{
                var gid=ResourceLocation.tryParse(q.item());
                if(gid==null||GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get()).get(gid)==null){result("请先选择宝石");return;}
                if(q.slot()<0||q.slot()>part.gems().size()||q.slot()>=slots(part)){result("没有可用宝石槽");return;}
                if(q.slot()<part.gems().size()&&!R.replaceGem){result("该宝石槽不可替换");return;}
                // 嵌灵解纹（docs/79）：先不扣宝石，进入 4 位灵纹推断试炼；完成后在 key 里校验并结算，失败则不消耗
                Trial gemTrial=new Trial(kind,q.part(),q.item(),0,0,q.slot(),player.getRandom().nextLong(),1,1,false,R);
                gemTrial.face=runeFace;gemTrial.u=runeU;gemTrial.v=runeV;
                float sz=q.size()>0f?q.size():1f;
                gemTrial.size=GemInlay.clampSize(sz);
                if(q.model()!=null&&!q.model().isBlank())gemTrial.model=GemStyleCatalog.normalizeModel(q.model());
                if(!gem(gemTrial)||!enough())return;
                store(new Save(player.getUUID(),revision(false),gemTrial));
                clock(gemTrial);
                CraftPacket.send(player,new View(kind,gemTrial.part,gemTrial.item,R,gemTrial,"",faces(part,false),slots(part),List.of(),"",-1,.5f,.5f));
                return;
            }
        }
        int runeSlot=0;
        if(kind.equals("rune")){
            runeSlot=q.point()==1?1:0;
            if(runeSlot==1 && RuneTuning.runeSlots(part)<2){result("该部件没有第二个铭文槽（需金部件）");return;}
        }
        List<PartState> parts=forge?bench.session().parts():List.of(part);
        int faces=parts.stream().mapToInt(p->faces(p,forge)).sum();
        int level=parts.stream().mapToInt(p->R.slotLevels.getOrDefault(p.slot(),1)+p.fills().stream().map(f->GloryData.material(f.materialId())).filter(Objects::nonNull).mapToInt(MaterialDef::hardness).max().orElse(0)).max().orElse(1);
        if(kind.equals("rune") && q.slot()>=0 && q.slot()<R.runes.length)level+=R.runes[q.slot()].level()+faces/R.facesPerLevel;
        Complexity.Info ci=forge?weaponComplexity(parts,true):new Complexity.Info(0.0,parts.size(),0,R.baseHits,0);
        int extraGroups=0;
        if(q.mode()==4){
            if(!forge){result("只有锻造可以追加锤");return;}
            extraGroups=Math.clamp(q.extraGroups()<=0?1:q.extraGroups(),1,R.maxExtraGroups);
            cost(R.extra,extraGroups);
        }
        Trial t=new Trial(kind,q.part(),q.item(),q.difficulty(),kind.equals("rune")?runeSlot:kind.equals("polish")?Math.clamp(q.point(),0,3):q.point(),q.slot(),player.getRandom().nextLong(),ci.baseHits(),extraGroups,ci.complexity(),Math.clamp(level,0,16),extraGroups>0,R);
        if(kind.equals("rune")){t.art=runeArt;t.face=runeFace;t.u=runeU;t.v=runeV;
            float sz=q.size()>0f?q.size():1f;
            t.size=Finish.clampRuneSize(sz);
        }
        if(!Set.of("forge","polish","rune").contains(kind)){if(q.mode()==0)apply(t,0);return;}
        if(kind.equals("polish")){
            // docs/54-A2-v3：首次清理瑕疵免费；之后（已抛光）需打磨度满 100% 才可再次打磨提升
            int faceCount=faces(part,false);
            int total=com.morrow.glorymod.polish.Blemishes.total(part);
            int cleared=part.polish()==null?0:Math.min(total,part.polish().cleared());
            boolean cleanup=cleared<total;
            if(!cleanup && !player.isCreative() && !com.morrow.glorymod.polish.PolishCharge.full(stack)){
                result("打磨度未满 100%（当前 "+Math.round(com.morrow.glorymod.polish.PolishCharge.get(stack)*100)+"%）：用这把武器造成伤害或消耗耐久积累打磨度");return;
            }
            int[] kinds;
            if(cleanup){
                var all=com.morrow.glorymod.polish.Blemishes.spots(part,faceCount);
                int n=Math.max(0,total-cleared); kinds=new int[n];
                for(int i=0;i<n && cleared+i<all.size();i++) kinds[i]=all.get(cleared+i).kind();
            }else{
                // 提升打磨不再有修瑕疵步骤，直接从抛光油开始（只消耗对应工具材料与打磨度）
                kinds=new int[0];
            }
            // 抛光粉（可选）：每次打磨最多 1 个，提升随机品质均值；在 bill 中记录并在结算时统一扣除
            int powder=q.extraGroups()>0?1:0;
            if(powder>0){
                String powderId=R.polishPowder==null||R.polishPowder.isBlank()?"glory_forge:polish_powder":R.polishPowder;
                cost(powderId,powder);
            }
            t.initPolish(cleanup?0:1,kinds,powder);
            if(q.mode()>=1 && q.mode()<=3){result("打磨需要完成工序交互");return;}
        }
        if(kind.equals("rune")&&!rune(t))return;
        if(q.mode()==2)cost(R.expert,1);if(q.mode()==3)cost(R.master,1);
        if(!enough())return;
        if(kind.equals("rune")&&!player.isCreative()){
            int effective=plannedRuneLevel(t,q.mode())+RuneTuning.extraRuneLevels(parts);
            String err=checkRuneTools(effective);
            if(err!=null){result(err);return;}
        }
        if(q.mode()>=1 && q.mode()<=3){apply(t,q.mode()==1?R.guarantee:q.mode()==2?R.expertQuality:R.masterQuality);return;}
        Runnable begin=()->{store(new Save(player.getUUID(),revision(forge),t));clock(t);CraftPacket.send(player,new View(kind,t.part,t.item,R,t,"",forge?0:faces(part,false),forge?0:slots(part),List.of(),"",-1,.5f,.5f));};
        if(forge)AssemblyService.forge(player,bench,-1,bill,begin);else begin.run();
    }
    private void key(Request q){
        Save s=load();Clock clock=clocks.get(player);
        if(s==null||clock==null||clock.menu!=player.containerMenu.containerId||!s.owner.equals(player.getUUID())||clock.seed!=q.seed()||s.trial.seed!=q.seed()){result("工艺进度已变，请重新打开");return;}
        Trial t=s.trial;boolean forge=t.kind.equals("forge");
        if((forge?bench==null:!ready())||s.revision!=revision(forge)){result("部件已变化，请重新开始");return;}
        boolean polishNow=t.kind.equals("polish");
        int tool=Math.max(0,Math.min(4,q.tool()));
        Item toolItem=null;
        if(polishNow && !player.isCreative()){
            toolItem=item(com.morrow.glorymod.polish.PolishTools.ITEMS[tool]);
            if(toolItem==Items.AIR || AssemblyService.countItem(player,toolItem)<1){
                result("缺少 "+com.morrow.glorymod.polish.PolishTools.toolName(tool));return;
            }
        }
        long elapsed=now()-clock.start;
        long lag=Math.clamp(player.connection.latency(),0,1200);
        long drift=elapsed-q.ms();
        boolean ok = polishNow ? t.acceptPolish(tool,q.spot(),q.ms(),R) : t.accept(q.key(),q.ms(),R);
        if(drift < -R.toleranceMs || drift>lag+R.toleranceMs+100 || !ok){
            result("操作时间或顺序无效，请重新打开");return;
        }
        if(polishNow && toolItem!=null && t.lastStepValid) AssemblyService.consumeItem(player,toolItem,1);
        if(!t.done){store(s);return;}
        if(t.kind.equals("gem") && t.failed){
            // 旧版次数用尽失败兼容：不扣宝石、不写成品，回到宝石编辑页
            store(null);
            PartState pp=part(t.part);
            CraftPacket.send(player,new View("gem",t.part,t.item,R,null,"解纹失败 · 宝石未消耗，可重新挑战",pp==null?0:faces(pp,false),pp==null?0:slots(pp),List.of(),"",-1,.5f,.5f));
            return;
        }
        if(t.kind.equals("rune") || t.kind.equals("gem")){
            // docs/80：收笔/解纹完成后不立刻退出，保留存档并回发完成态 View，等玩家点「完成」发 finish 再结算
            store(s);
            PartState pp=part(t.part);
            CraftPacket.send(player,new View(t.kind,t.part,t.item,R,t,"",pp==null?0:faces(pp,false),pp==null?0:slots(pp),List.of(),"",-1,.5f,.5f));
            return;
        }
        store(null);
        if(t.extra)cost(R.extra,t.extraGroups);if(t.kind.equals("rune")&&!rune(t))return;if(t.kind.equals("gem")&&!gem(t))return;
        apply(t,t.quality(R));
    }
    /** 符文/解纹完成界面的「完成」确认（docs/80）：此时才真正扣材料与写入成品，避免成功瞬间界面立刻消失。 */
    private void finish(Request q){
        Save s=load();
        if(s==null||!s.owner.equals(player.getUUID())||s.trial.seed!=q.seed()||!s.trial.done
                ||!(s.trial.kind.equals("rune")||s.trial.kind.equals("gem"))||s.trial.failed){result("没有待结算的试炼");return;}
        Trial t=s.trial;
        if(!ready()||s.revision!=revision(false)){result("部件已变化，请重新开始");return;}
        if(t.extra)cost(R.extra,t.extraGroups);
        if(t.kind.equals("rune")&&!rune(t))return;
        if(t.kind.equals("gem")&&!gem(t))return;
        if(!enough())return;
        store(null);
        apply(t,t.quality(R));
    }
    /** 嵌灵解纹「跳过」（docs/79）：不推理直接按 90% 契合镶嵌，仍消耗 1 颗宝石；失败/校验不过时保留存档与宝石。 */
    private void skip(Request q){
        Save s=load();
        if(s==null||!s.owner.equals(player.getUUID())||s.trial.seed!=q.seed()||!s.trial.kind.equals("gem")||s.trial.done){result("当前没有可跳过的解纹");return;}
        if(!ready()||s.revision!=revision(false)){result("部件已变化，请重新开始");return;}
        Trial t=s.trial; t.gemSkipped=true;
        if(!gem(t)||!enough())return;
        store(null);
        apply(t,Trial.GEM_SKIP_SCALE);
    }
    private void apply(Trial t,float quality){
        float q=Math.clamp(quality,0f,Math.max(1f,R.maxQuality));
        if(t.kind.equals("forge")){
            float score=q;AssemblyService.forge(player,bench,q,bill,()->{
                store(null);
                if(bench==null){result("锻造成型 · 品质 "+fmt(score)+"，可继续加工或取走武器");return;}
                bench.prepareForOpen(player);
                // 延后到下一服务端 tick 再重开工作台界面：台面成品先同步到客户端，客户端重建界面时才能直接进入精修页；
                // 同时 AssemblyService 紧接着发出的通用「组装成功」通知在工艺叠层还开着时到达，不会覆盖界面内的结果提示。
                scheduleReopen(player,bench,score);
            });return;
        }
        PartState p=part(t.part);if(p==null)return;Finish f=p.finish();PartState changed=p;Item refund=null;
        List<PartState> parts=new ArrayList<>(progress.parts());
        String resultOverride=null;
        WeaponMeshes pendingMeshes=null;
        switch(t.kind){
            case "rune" -> {
                if(t.slot<0||t.slot>=R.runes.length)return;
                int runeSlot=t.point==1?1:0;
                if(runeSlot==1 && RuneTuning.runeSlots(p)<2){result("该部件没有第二个铭文槽（需金部件）");return;}
                Rules.Rune rune=R.runes[t.slot];
                int level=runeBaseLevel(rune,q);
                int extra=RuneTuning.extraRuneLevels(parts);
                int effective=level+extra;
                int inkGrade=RuneTuning.inkGradeForLevel(Math.max(1,effective));
                int penCost=RuneTuning.penDurabilityCost(Math.max(1,effective));
                ItemStack pen=findBestPen(penCost),ink=findInk(inkGrade);
                int penGrade;float chance;
                if(player.isCreative()){
                    // 创造模式测试：不要求也不消耗笔墨，绘制必定成功
                    penGrade=RuneTuning.PEN_MAX_DAMAGE.length-1;
                    chance=1f;
                }else{
                    if(pen==null){result("缺少可用的篆铭笔（需剩余耐久 ≥"+penCost+"）");return;}
                    if(ink==null){result("缺少铭文墨：需要 "+RuneTuning.inkDisplayName(inkGrade)+"（或更高品级）×1");return;}
                    penGrade=penGrade(pen);
                    consumeRuneTools(pen,penCost,ink);
                    chance=RuneTuning.successChance(penGrade,inkGrade);
                }
                if(player.getRandom().nextFloat()>=chance){
                    float loss=RuneTuning.FAILURE_INTEGRITY_LOSS;
                    float newIntegrity=Math.max(R.minimumIntegrity,f.integrity()-loss);
                    changed=p.withFinish(f.update(newIntegrity,p.uses(),f.glow(),f.sparkle()));
                    resultOverride="铭文绘制失败！篆铭笔与"+RuneTuning.inkDisplayName(inkGrade)+"已消耗，部件完整度 -"+Math.round(loss*100)+"%（成功率 "+Math.round(chance*100)+"%）";
                }else{
                    String art=RunePattern.sanitize(t.art);if(art==null)art="";
                    changed=p.withFinish(f.withRuneAt(runeSlot,rune.name(),rune.effect(),level,level==0?0:q*rune.weight(),q,art,t.face,t.u,t.v,Finish.clampRuneSize(t.size)));
                    resultOverride="铭文镌刻成功 · "+rune.name()+" "+effective+" 级"+(extra>0?"（含金纹增幅 +"+extra+"）":"");
                }
            }
            case "polish" -> {
                // docs/54-A2-v3：首次清理免费并清空全部瑕疵；后续「打磨提升」消耗打磨度并给出方向加成；
                // 方向（0..3）按剩余空间递减累积加成，上限 Rules.polishMax。
                PolishState old = p.polish();
                int dir = Math.max(0, Math.min(3, t.point));
                float cur = old == null ? 0f : old.bonus(dir);
                // 打磨品质为随机正态分布（首次清理与提升打磨都有）；提升打磨方向加成按 polishImproveScale 调低
                float gainQ = q;
                float gainPerFull = R.polishGain * (t.polishMode == 1 ? Math.max(0f, R.polishImproveScale) : 1f);
                PolishState next = com.morrow.glorymod.polish.PolishRules.apply(p, old, dir, gainQ, gainPerFull, R.polishMax);
                if (t.polishMode == 0) {
                    int total = Math.max(1, com.morrow.glorymod.polish.Blemishes.total(p));
                    next = new PolishState(next.edge(), next.dense(), next.swift(), next.lightness(),
                            next.sessions(), total, total, true);
                } else {
                    com.morrow.glorymod.polish.PolishCharge.set(stack, 0f);
                }
                float gainBonus = next.bonus(dir) - cur;
                changed = p.withPolish(next).withFinish(f.update(f.integrity(), f.uses() + 1, f.glow(), f.sparkle()));
                resultOverride = (t.polishMode == 0 ? "首次打磨完成 · 已抛光" : "打磨完成")
                        + " · " + PolishState.DIR_NAMES[dir] + " +" + String.format(Locale.ROOT, "%.1f%%", gainBonus * 100f)
                        + " · 品质 " + String.format(Locale.ROOT, "%.2f", q)
                        + (t.polishMode == 1 ? " · 打磨度已清零" : "");
            }
            case "gem" -> {
                var id=ResourceLocation.tryParse(t.item);if(id==null)return;
                var def=GemCatalog.activeDefinitions(GloryConfig.GEM_DEFINITIONS.get()).get(id);if(def==null)return;
                var gems=new ArrayList<>(p.gems());
                if(t.slot<0||t.slot>gems.size()||t.slot>=slots(p)){result("没有可用宝石槽");return;}
                int faceCount=faces(p,false);
                if(t.face<0||t.face>=faceCount||!(t.u>=0f&&t.u<=1f)||!(t.v>=0f&&t.v<=1f)){result("宝石位置无效");return;}
                var style=GemStyleCatalog.resolve(id);
                // 玩家在编辑页选择的形状（为空则用该类型默认样式）；保存宝石类型、模型、纹理与放置位置（face/u/v）
                String shape=(t.model==null||t.model.isBlank())?style.model():GemStyleCatalog.normalizeModel(t.model);
                // docs/79 改版：q 即契合度（0 提示解出 100%，每提示一次 -3%，跳过 90%），直接作为宝石属性倍率
                double scale=Math.max(0.0,Math.min(1.0,q));
                Map<String,Double> scaled=new LinkedHashMap<>();
                for(var e:def.attributes().entrySet())scaled.put(e.getKey(),Math.round(e.getValue()*scale*10000.0)/10000.0);
                var gem=new GemInlay(id,WeaponRefineService.gemLabel(id),scaled,-1,shape,style.texture().toString(),t.face,t.u,t.v,GemInlay.clampSize(t.size));
                if(t.slot<gems.size()){if(!R.replaceGem)return;var old=gems.set(t.slot,gem);if(!R.destroyOld)refund=item(old.itemId().toString());}else gems.add(gem);
                changed=p.withGems(gems).withFinish(f.update(f.integrity(),p.uses(),f.glow(),p.gems().isEmpty()?R.defaultGemGlow:f.sparkle()));
                resultOverride=(t.gemSkipped?"已跳过解纹":"镶嵌完成")+" · 契合度 "+Math.round(scale*100)+"%";
            }
            case "glow","sparkle" -> changed=p.withFinish(f.update(f.integrity(),p.uses(),t.kind.equals("glow")?!f.glow():f.glow(),t.kind.equals("sparkle")?!f.sparkle():f.sparkle()));
            case "repair" -> {
                var quote=Care.repair(stack,parts);if(quote.isEmpty())return;quote.forEach((id,n)->cost(id.toString(),n));
                float ratio=Care.repairRatio(stack);
                parts.replaceAll(pp->Care.worn(pp,ratio));
            }
            case "replace" -> {
                var pair=t.item.split("\\|");if(pair.length!=2)return;var id=ResourceLocation.tryParse(pair[0]);if(id==null)return;
                var def=GloryData.material(id);if(def==null||!PartMaterialRules.allowsMaterial(p,GloryData.partTemplate(p.templateId()),id,def))return;
                var quote=MaterialCostRules.quoteForVolume(def,pair[1],p.budgetMb()).orElse(null);if(quote==null)return;
                // 更换材料不继承任何加工：打磨记录/次数、宝石镶嵌、铭文（双槽）与光效状态全部清空
                changed=p.withFills(List.of(new MaterialFill(id,quote.volumeMb(),null,quote.form())))
                        .withPolish(null).withGems(List.of()).withFinish(Finish.NEW);
                cost(quote.itemId().toString(),quote.units());
                resultOverride="更换材料完成 · 打磨/宝石/铭文已清除";
            }
            case "reshape" -> {
                // docs/60 M3：同拓扑改形只挪顶点（顶点数/面索引不变），铭文/宝石/瑕疵按面索引+面内 uv 自动跟随
                WeaponMeshes wm=stack.get(ModDataComponents.WEAPON_MESHES.get());
                String meshKey=null,meshJson=null;
                if(wm!=null){
                    if(wm.meshes().containsKey(p.meshId()))meshKey=p.meshId();
                    String alt="meshes/"+p.partId()+".json";
                    if(meshKey==null&&wm.meshes().containsKey(alt))meshKey=alt;
                    if(meshKey!=null)meshJson=wm.meshes().get(meshKey);
                }
                PartMeshData oldMesh=null;
                if(meshJson!=null){
                    try{oldMesh=MeshJson.fromJson(com.google.gson.JsonParser.parseString(meshJson).getAsJsonObject()).orElse(null);}catch(RuntimeException ignored){}
                }
                if(oldMesh==null){result("缺少部件网格数据，无法改形");return;}
                PartMeshData newMesh=MeshOps.reshape(oldMesh,t.sx,t.sy,t.sz,t.taper).orElse(null);
                if(newMesh==null){result("改形失败：超出可变形范围");return;}
                double oldVol=MeshOps.volume(oldMesh),newVol=MeshOps.volume(newMesh);
                double ratio=oldVol>1e-9?newVol/oldVol:1.0;
                List<MaterialFill> newFills=PartReshape.scaleFills(p.fills(),ratio);
                int newBudget=PartReshape.newBudget(p.budgetMb(),newFills,com.morrow.glorymod.blueprint.BlueprintEdits.MAX_BUDGET_MB);
                if(newBudget<0){result("改形后体积超出部件预算上限");return;}
                Map<String,String> meshes=new LinkedHashMap<>(wm.meshes());
                meshes.put(meshKey,MeshJson.toJson(p.meshId(),newMesh).toString());
                pendingMeshes=new WeaponMeshes(Map.copyOf(meshes),wm.materialLooks(),wm.handAnchorPartId(),wm.handPoseOffset());
                List<PartReshape.Need> needs=PartReshape.extraNeeds(p.fills(),newFills);
                for(PartReshape.Need need:needs)cost(need.item().toString(),need.units());
                changed=p.withFills(newFills).withBudgetMb(newBudget)
                        .withMeshSize(PartReshape.scaleMeshSize(p.meshSize(),t.sx,t.sy,t.sz));
                StringBuilder sb=new StringBuilder("改形完成 · 长×").append(fmt(t.sy)).append(" 宽×").append(fmt(t.sx))
                        .append(" 厚×").append(fmt(t.sz));
                if(Math.abs(t.taper)>1e-4f)sb.append(" 锥度").append(t.taper>0?"+":"").append(fmt(t.taper));
                if(!needs.isEmpty()){
                    List<String> costTxt=new ArrayList<>();
                    for(PartReshape.Need need:needs){Item it=item(need.item().toString());costTxt.add((it==Items.AIR?need.item().toString():Component.translatable(it.getDescriptionId()).getString())+" ×"+need.units());}
                    sb.append(player.isCreative()?" · 补料(创造免) ":" · 补料 ").append(String.join("、",costTxt));
                }
                resultOverride=sb.toString();
            }
            default -> {return;}
        }
        if(!enough())return;
        if(pendingMeshes!=null)stack.set(ModDataComponents.WEAPON_MESHES.get(),pendingMeshes);
        if(!t.kind.equals("repair"))parts.set(parts.indexOf(p),changed);
        boolean broken=Care.broken(stack);
        if(!WeaponRefineService.commitParts(player,stack,parts))return;
        if(t.kind.equals("repair"))stack.setDamageValue(0);else if(broken)stack.setDamageValue(stack.getMaxDamage()-R.durabilityLock);
        if(t.kind.equals("replace")){
            WeaponMeshes mesh=stack.get(ModDataComponents.WEAPON_MESHES.get());
            if(mesh!=null){
                Map<String,WeaponMeshes.MaterialLook> looks=new LinkedHashMap<>();
                for(PartState part:parts)for(MaterialFill fill:part.fills()){
                    var mat=GloryData.material(fill.materialId());
                    if(mat!=null && mat.textureOrNull()!=null)looks.put(fill.materialId().toString(),new WeaponMeshes.MaterialLook(mat.textureOrNull().toString(),mat.tint()));
                }
                stack.set(ModDataComponents.WEAPON_MESHES.get(),new WeaponMeshes(mesh.meshes(),Map.copyOf(looks),mesh.handAnchorPartId(),mesh.handPoseOffset()));
            }
        }
        bill.forEach((i,n)->AssemblyService.consumeItem(player,i,n));
        if(refund!=null)player.getInventory().placeItemBackInInventory(new ItemStack(refund));
        for(int i=0;i<player.getInventory().getContainerSize();i++)player.connection.send(new ClientboundContainerSetSlotPacket(-2,0,i,player.getInventory().getItem(i).copy()));
        store(null);if(bench!=null && stack==bench.workpiece())bench.setWorkpiece(stack,player);
        if(t.kind.equals("polish")){
            // 不自动退出页面：下一 tick 发送打磨编辑页 View（附带结果提示，客户端页面内展示）
            schedulePolishView(player,bench,t.part,resultOverride!=null?resultOverride:"打磨完成");
            return;
        }
        result(resultOverride!=null?resultOverride:t.kind.equals("gem")?"镶嵌完成":"加工完成"+(q>0?" · 品质 "+fmt(q):""));
    }
    private static String fmt(float q){return String.format(Locale.ROOT,"%.2f",q);}
}
