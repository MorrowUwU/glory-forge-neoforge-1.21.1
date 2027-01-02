package com.morrow.glorymod.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.morrow.glorymod.client.render.PartMeshRenderer;
import com.morrow.glorymod.craft.*;
import com.morrow.glorymod.craft.CraftPacket.*;
import com.morrow.glorymod.config.GloryConfig;
import com.morrow.glorymod.geometry.BakedPartMesh;
import com.morrow.glorymod.geometry.PartMeshData;
import com.morrow.glorymod.part.GemInlay;
import com.morrow.glorymod.part.GemStyle;
import com.morrow.glorymod.part.GemStyleCatalog;
import com.morrow.glorymod.part.Finish;
import com.morrow.glorymod.part.PartState;
import com.morrow.glorymod.part.RunePattern;
import com.morrow.glorymod.part.RuneTuning;
import com.morrow.glorymod.polish.Blemishes;
import com.morrow.glorymod.polish.PolishCharge;
import com.morrow.glorymod.polish.PolishState;
import com.morrow.glorymod.polish.PolishTools;
import com.morrow.glorymod.geometry.FaceBasis;
import com.morrow.glorymod.refine.GemCatalog;
import com.morrow.glorymod.refine.WeaponRefineService;
import com.morrow.glorymod.registry.ModDataComponents;
import com.morrow.glorymod.replace.AttrDiff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/**
 * 叠在工作台上的独立工艺操作层（不关闭原容器）。
 * 视觉沿用复古铜金主题（docs/21）；铭文（rune）页为「16×16 自定义纹饰绘制 + 部件三维拖动定位」。
 */
public final class CraftScreen extends Screen {
    private final View v;
    private final Rules r;
    private final Trial t;
    private final long start;
    /** 灵纹迷宫只保留单一模式（docs/75：11×11 · 永久迷雾 · 逐个显现符眼），统一按最高档读取规则与品质上限（1.00）。 */
    private static final int RUNE_TIER=2;
    private int difficulty,point=12,slot,x,y,scroll,bw=300;
    private int extraGroups = 0;                                // 锻造追加锤组数（每组额外道具 +extraHits 锤）
    private PartState part;
    private String item;
    private final List<Hit> hits=new ArrayList<>();
    private record Hit(int x,int y,int w,int h,Runnable action){boolean contains(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}}

    // ---- 与 ClientWorkbenchUI 一致的复古铜金配色（docs/21） ----
    private static final int GOLD=0xFFFFD98A;
    private static final int WHITE=0xFFF2E6CC;
    private static final int ACCENT=0xFFE0A84C;
    private static final int DIM=0xFFBFAE8C;
    private static final int PANEL=0xFF241B13;
    private static final int TITLE_BG=0xFF33261A;
    private static final int FRAME=0xFF8B5E2A;
    private static final int LINE=0xFF9A6E32;
    private static final int INPUT=0xFF1F1811;
    private static final int BTN=0xFF5A4430;
    private static final int BTN_HOVER=0xFF73583B;
    private static final int BTN_LINE=0xFFB0803C;
    private static final int BTN_LIT=0xFFF0BC68;
    private static final int OK=0xFFA6D17D;
    private static final int DANGER_DEEP=0xFF5E2A24;
    private static final int DANGER=0xFFE8776A;
    private static final int CELL=0xFF4A3826;
    private static final int CELL_HOVER=0xFF6B5233;
    /** 灵纹迷宫传送阵（docs/67）：激活亮色 / 已用或单向出口端暗色 / 亮底字母 / 传送光弧。 */
    private static final int PORTAL=0xFF4FA8CC;
    private static final int PORTAL_DIM=0xFF3A474D;
    private static final int PORTAL_INK=0xFF14242C;
    private static final int PORTAL_FX=0xFF8FE3FF;
    /** 灵纹迷宫冰面格（docs/70）：未刻/已滑过。 */
    private static final int ICE_FLOOR=0xFF2B4A5E;
    private static final int ICE_USED=0xFF3F6A82;
    private static final int ICE_EDGE=0xFF8FD0F0;
    /** 灵纹迷宫封印格（docs/71）：未解封的暗红底/边线，解封后暗铜底。 */
    private static final int GATE_CLOSED=0xFF4A2338;
    private static final int GATE_OPEN=0xFF3A2C22;
    private static final int GATE_EDGE=0xFFC06A8A;
    /** 打磨九宫格 9 步对应的离散工序（docs/54-A2：粗磨→琢孔→拉线→整平→抛光）。 */
    private static final String[] POLISH_STEPS={"粗磨","粗磨","琢孔","琢孔","拉线","拉线","整平","整平","抛光"};
    /** 嵌灵解纹（docs/79）：5 种灵纹符号的颜色（赤/金/翠/青/紫）与名称。 */
    private static final int[] CIPHER_COL={0xFFE8776A,0xFFFFD98A,0xFFA6D17D,0xFF4FA8CC,0xFFB58CE0};
    private static final String[] CIPHER_NAME={"赤","金","翠","青","紫"};
    private static final int CIPHER_SILVER=0xFFC9C2B4;

    // ---- 打磨编辑状态（docs/54-A） ----
    private int polishDir = 0;                                  // 当前选择的打磨方向（PolishState.DIR_*）
    private int polishTool = 0;                                 // 当前选中的打磨工序工具（PolishTools 索引）
    private boolean usePowder = false;                          // 本次打磨是否投入抛光粉（提升随机品质均值）
    private String notice = "";                                 // 打磨/解纹完成后在页面内显示的结果提示
    private int gemScroll = 0;                                  // 解纹历史滚轮偏移（0=显示最新 5 条）
    private boolean gemSkipSent = false;                        // 跳过请求已发出，防双击
    private boolean finishSent = false;                          // 完成结算请求已发出，防双击
    private static Quaternionf savedPolishRot = null;           // 进入/退出打磨试炼时保持预览视角
    private static float savedPolishZoom = 1f;
    private boolean foamDragging = false;
    private double foamLastX, foamLastY;
    private List<float[]> foamPoints;
    private byte[] foamState;
    private int foamMeshKey = -1;
    private int foamPhase = -1;

    // ---- 铭文自定义纹饰编辑状态 ----
    private static final int GRID_PX = 8;                       // 16×16 画布每格像素
    private static final int PREVIEW_SIZE = 150;                // 三维预览框边长
    private final int[] art = new int[RunePattern.CELLS];
    private int brush = 1;                                      // 0=橡皮，1..15=RunePattern.PALETTE 索引
    private int face = 0;
    private float posU = 0.5f, posV = 0.5f;
    private float runeSize = 1f, gemSize = 1f;                  // 玩家可调的铭文/宝石大小倍率（0.4~倍数）
    private int runeSlot = 0;                                   // 当前编辑的铭文槽（0=普通槽，1=金部件第二槽）
    private java.util.List<PartState> allParts = java.util.List.of(); // 当前成品全部部件（金纹增幅/槽位计算用）
    private String model = "";                                  // 玩家可选的宝石形状（GemStyleCatalog.SHAPES 中的模型名）
    private boolean draggingArt = false, draggingSticker = false, rotatingPreview = false;
    private int lastCell = -1;
    private int heldLastMs = -1;                                // 铭文刻符上次真正走步的时刻
    private int heldBlockedDir = -1;                            // 连走顶到墙/非法格的方向：松手或换向前不再连发（避免刻歪刷屏）
    private int runeMaskPrev = -1;                              // 上一次 tick 轮询到的方向键按住位图（0..3 位；-1=尚未初始化）
    private int runeActiveDir = -1;                             // 当前按住生效的方向（后按下的优先）
    private int runeTapDir = -1;                                // 本 tick 前新按下的方向（keyPressed 只登记“新按下”，系统自动重复不入队）
    private boolean runeUndoDown = false;                       // 退一步键（Z / Backspace）是否按住：防止系统自动重复连撤
    private boolean runeRestartDown = false;                    // 重刻键（R；docs/74 v4）是否按住：防止系统自动重复连发
    private double rotLastX, rotLastY;
    private float previewZoom = 1f;                             // 预览区滚轮缩放（1=适配边框）
    private ClientWorkbenchUI.CraftPartPreview preview;
    private boolean previewLoaded = false;
    private final Quaternionf previewRot = new Quaternionf().rotationYXZ((float)Math.toRadians(-18.0),(float)Math.toRadians(35.0),0f);
    private int gridX, gridY, pvX, pvY, pvSize;
    // ---- 改形（docs/60 M3）：shape = {宽X, 长Y, 厚Z, 锥度}；同拓扑缩放/锥度实时预览 ----
    private final float[] shape = {1f, 1f, 1f, 0f};
    private int shapeCacheKey = 0;
    private ClientWorkbenchUI.CraftPartPreview shapeCache = null;

    private CraftScreen(View view){
        super(Component.literal("荣耀锻造"));
        v=view;r=v.rules();t=v.trial();item=v.item();start=now()-(t==null?0:t.time);notice=view.message()==null?"":view.message();
        var progress=ClientWorkbenchUI.craftStack().get(ModDataComponents.ASSEMBLY_PROGRESS.get());
        if(progress!=null){allParts=progress.parts();for(var p:progress.parts())if(p.partId().equals(v.part()))part=p;}
        if(part!=null && v.kind().equals("gem")){
            int slots=Math.max(1,v.slots());
            if(part.gems().size()<slots)slot=Math.min(part.gems().size(),slots-1); else slot=0;
            if(t==null && slot<part.gems().size()){
                var g=part.gems().get(slot);
                face=Math.max(0,Math.min(Math.max(0,v.faces()-1),g.faceIndex()));
                posU=clamp(g.placeU(),0f,1f); posV=clamp(g.placeV(),0f,1f);
                gemSize=GemInlay.clampSize(g.size());
            }
        }
        if(v.kind().equals("gem") && t!=null){
            face=Math.max(0,Math.min(Math.max(0,v.faces()-1),t.face));
            posU=clamp(t.u,0f,1f); posV=clamp(t.v,0f,1f);
            gemSize=GemInlay.clampSize(t.size);
        }
        if(v.kind().equals("gem")){
            if(t!=null && t.model!=null && !t.model.isBlank()) model=GemStyleCatalog.normalizeModel(t.model);
            else if(t==null && part!=null && slot<part.gems().size()){
                var g=part.gems().get(slot);
                if(g.itemId().toString().equals(v.item()) && !g.model().isEmpty()) model=GemStyleCatalog.normalizeModel(g.model());
            }
            if(model.isEmpty()){
                var gid=ResourceLocation.tryParse(item);
                if(gid!=null) model=GemStyleCatalog.resolve(gid).model();
            }
        }
        if(v.kind().equals("polish")){
            if(t!=null && t.polishMode==1) polishTool=t.polishPhase==2?PolishTools.CLOTH:PolishTools.OIL;
            else if(t==null && part!=null && isPolishedPart(part)) polishTool=PolishTools.OIL;
            if(savedPolishRot!=null){previewRot.set(savedPolishRot);previewZoom=savedPolishZoom;}
        }
        if(v.kind().equals("rune") && t!=null){ runeSize=Finish.clampRuneSize(t.size); runeSlot=t.point==1?1:0; }
        else if(v.kind().equals("rune") && part!=null && part.finish().hasRune(0) && part.finish().runeFace()>=0 && !part.finish().runeArt().isEmpty()){
            runeSize=Finish.clampRuneSize(part.finish().runeSize());
        }
        if(v.kind().equals("rune")){
            if(t!=null){ // 恢复中的试炼沿用其纹饰/位置
                System.arraycopy(RunePattern.decode(t.art),0,art,0,RunePattern.CELLS); face=Math.max(0,t.face);
                posU=clamp(t.u,0f,1f); posV=clamp(t.v,0f,1f);
            }else{
                System.arraycopy(RunePattern.decode(v.art()),0,art,0,RunePattern.CELLS);
                if(v.face()>=0) face=Math.max(0,Math.min(Math.max(0,v.faces()-1),v.face()));
                posU=clamp(v.u(),0f,1f); posV=clamp(v.v(),0f,1f);
            }
        }
    }
    public static void open(String kind,String part,String item){CraftPacket.request(new Request("open",kind,part==null?"":part,item,0,0,0,0,0,0,0,"",-1,.5f,.5f,1f));}
    public static void toggle(String kind,String part){CraftPacket.request(new Request("start",kind,part==null?"":part,"",0,0,0,0,0,0,0,"",-1,.5f,.5f,1f));}
    public static void receive(View view){
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        if(mc.screen instanceof CraftScreen cs && cs.v!=null && "polish".equals(cs.v.kind())){
            // 打磨编辑页 ↔ 试炼页切换时保持模型旋转与缩放，避免瑕疵位置观感跳变
            savedPolishRot=new Quaternionf(cs.previewRot);
            savedPolishZoom=cs.previewZoom;
        }
        if(mc.screen instanceof CraftScreen)mc.popGuiLayer();
        if(!view.message().isEmpty()){
            if((view.kind().equals("polish") || view.kind().equals("gem")) && view.trial()==null){
                // 打磨完成 / 解纹失败后留在原编辑页：重建为编辑页并在页面内显示结果提示
                if(mc.screen!=null && mc.player.containerMenu!=mc.player.inventoryMenu)mc.pushGuiLayer(new CraftScreen(view));
                return;
            }
            // 提示显示在已打开的工作台界面内（底部状态栏）；工作台界面不在时退化为动作栏提示，不再刷聊天栏
            if(ClientWorkbenchUI.showCraftMessage(view.message()))return;
            mc.player.displayClientMessage(Component.literal(view.message()),true);
            return;
        }
        if(mc.screen!=null && mc.player.containerMenu!=mc.player.inventoryMenu)mc.pushGuiLayer(new CraftScreen(view));
    }
    public static void take(){CraftPacket.request(new Request("take","","","",0,0,0,0,0,0,0,"",-1,.5f,.5f,1f));}
    @Override public void onClose(){minecraft.popGuiLayer();}
    @Override public boolean isPauseScreen(){return false;}
    private static long now(){return System.nanoTime()/1000000;}
    private int elapsed(){return (int)(now()-start);}
    private boolean runeEditorMode(){return v.kind().equals("rune") && t==null;}
    private boolean gemEditorMode(){return v.kind().equals("gem") && t==null;}
    private boolean polishEditorMode(){return v.kind().equals("polish") && t==null;}
    private boolean shapeEditorMode(){return v.kind().equals("reshape") && t==null;}
    private boolean polishTrialMode(){return t!=null && t.kind.equals("polish");}
    private boolean runeTrialMode(){return t!=null && t.kind.equals("rune");}
    private boolean gemTrialMode(){return t!=null && t.kind.equals("gem");}
    private boolean editorMode(){return runeEditorMode()||gemEditorMode()||polishEditorMode()||shapeEditorMode();}
    private void begin(int mode){
        boolean rune=v.kind().equals("rune");
        boolean gem=v.kind().equals("gem");
        if(rune && RunePattern.isBlank(art)){
            // 与工作台既有提示一致：显示在工作台底部状态栏（同位置、同层级、同配色）
            ClientWorkbenchUI.hintStatus("! 请先在 16×16 画布上绘制纹饰", true);
            return;
        }
        if(gem){
            var gid=ResourceLocation.tryParse(item);
            if(gid==null){ClientWorkbenchUI.hintStatus("! 请先选择宝石", true);return;}
            if(gemOwned(gid)<=0){ClientWorkbenchUI.hintStatus("! 宝石数量不足", true);return;}
            if(part!=null && v.slots()>0 && slot>part.gems().size())slot=Math.min(slot,part.gems().size());
        }
        if(v.kind().equals("polish") && usePowder){
            var mc=Minecraft.getInstance();
            if(mc.player!=null && !mc.player.isCreative() && clientPowderCount()<=0){
                ClientWorkbenchUI.hintStatus("! 缺少 抛光粉", true);return;
            }
        }
        CraftPacket.request(new Request("start",v.kind(),v.part(),item,mode,rune?RUNE_TIER:difficulty,rune?runeSlot:(v.kind().equals("polish")?polishDir:point),slot,0,0,0,
                rune?RunePattern.encode(art):"", (rune||gem)?face:-1, (rune||gem)?posU:.5f, (rune||gem)?posV:.5f,
                rune?runeSize:(gem?gemSize:1f), gem?GemStyleCatalog.normalizeModel(model):"",
                mode==4?extraGroups:(v.kind().equals("polish")&&usePowder?1:0)));
    }
    private void play(int key){int ms=elapsed();if(t.accept(key,ms,r))CraftPacket.request(new Request("key",v.kind(),v.part(),"",0,0,0,0,key,ms,t.seed,"",-1,.5f,.5f,1f));}
    private void reset(){CraftPacket.request(new Request("cancel",v.kind(),v.part(),"",0,0,0,0,0,0,t.seed,"",-1,.5f,.5f,1f));open(v.kind(),v.part(),v.item());}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==256){onClose();return true;}
        if(polishEditorMode()||polishTrialMode()){
            if(improvePolish()){
                if(key==49){polishTool=PolishTools.OIL;return true;}
                if(key==50){polishTool=PolishTools.CLOTH;return true;}
            }else if(key>=49 && key<=53){polishTool=key-49;return true;}
        }
        if(t!=null && !t.done){
            if(t.kind.equals("forge")&&key==32)play(0);
            if(t.kind.equals("gem")){
                if(key>=49&&key<=53){play(key-49);return true;} // 1~5 选择灵纹
                if(key==259||key==261){play(Trial.CIPHER_BACK);return true;} // Backspace / Delete 退格
                if(key==257||key==335){play(Trial.CIPHER_SUBMIT);return true;} // Enter 提交
                if(key==67){play(Trial.CIPHER_CLEAR);return true;} // C 清空
                if(key==72){play(Trial.CIPHER_HINT);return true;} // H 提示固定一位
            }
            if(t.kind.equals("rune")){
                if(key==90||key==259){ // Z / Backspace：退一步（擦掉最后一格；免费不限次）
                    if(!runeUndoDown){runeUndoDown=true;play(Trial.KEY_UNDO);}
                    return true;
                }
                if(key==82){ // R：重刻（清空整条灵纹回到入口；免费不限次）
                    if(!runeRestartDown){runeRestartDown=true;play(Trial.KEY_RESTART);}
                    return true;
                }
                int dir=switch(key){case 87,265->0;case 68,262->1;case 83,264->2;case 65,263->3;default->-1;};
                // GLFW 的按键自动重复（action=2）也会进 keyPressed：只有「这个方向此前没按住」才算新按下，
                // 否则按住 0.5 秒后系统重复会把 70ms 连走节流和顶墙停发全部绕过去。实际走步统一在 tick() 里做。
                if(dir>=0 && (runeMaskPrev<0 || (runeMaskPrev&(1<<dir))==0) && runeActiveDir!=dir)runeTapDir=dir;
            }
        }return true;
    }
    @Override public boolean keyReleased(int key,int scan,int mods){
        if(key==90||key==259)runeUndoDown=false;
        if(key==82)runeRestartDown=false;
        return super.keyReleased(key,scan,mods);
    }
    /** 铭文刻符自动连走间隔（毫秒）。 */
    private static final int RUNE_REPEAT_MS=70;
    /** 当前按住的方向位图：bit0=上，bit1=右，bit2=下，bit3=左。 */
    private int runeMask(){
        long win=Minecraft.getInstance().getWindow().getWindow();
        int m=0;
        if(InputConstants.isKeyDown(win,87)||InputConstants.isKeyDown(win,265))m|=1<<0;
        if(InputConstants.isKeyDown(win,68)||InputConstants.isKeyDown(win,262))m|=1<<1;
        if(InputConstants.isKeyDown(win,83)||InputConstants.isKeyDown(win,264))m|=1<<2;
        if(InputConstants.isKeyDown(win,65)||InputConstants.isKeyDown(win,263))m|=1<<3;
        return m;
    }
    private static int pickDir(int mask){for(int d=0;d<4;d++)if((mask&(1<<d))!=0)return d;return -1;}
    private void resetRuneInput(){heldLastMs=-1;heldBlockedDir=-1;runeMaskPrev=-1;runeActiveDir=-1;runeTapDir=-1;runeUndoDown=false;runeRestartDown=false;}
    /** 尝试朝 dir 走一格：原地未动（撞墙/被封印/碰线/未轮到等）后同方向停发，直到松手或换方向；两次走步至少隔 RUNE_REPEAT_MS。 */
    private void runeStep(int dir,int ms){
        if(t==null||t.done||dir<0)return;
        if(dir==heldBlockedDir)return;
        if(heldLastMs>=0 && ms-heldLastMs<RUNE_REPEAT_MS)return;
        int posBefore=t.position,lenBefore=t.trailLen;
        play(dir);
        heldLastMs=ms;
        // v4（docs/74）：撞墙/被挡不再记刻歪，改用「位置与路径长度都没变」判断这一步没走成
        if(t.position==posBefore && t.trailLen==lenBefore){heldBlockedDir=dir;return;}
        // 冰面滑行停住（停在冰面上）：同方向停止自动连发，松手/换方向再恢复，
        // 否则按住方向键滑停后的下一拍会自动再走一步并撞墙/封印。
        if(!t.done && t.grid!=null && t.position>=0 && t.position<t.grid.length && t.grid[t.position]==Trial.ICE)heldBlockedDir=dir;
    }
    @Override public void tick(){
        super.tick();
        if(t==null||t.done||!t.kind.equals("rune")||editorMode()){resetRuneInput();return;}
        int mask=runeMask();
        int ms=elapsed();
        int tap=runeTapDir;runeTapDir=-1;
        if(runeMaskPrev<0){ // 界面打开时已经按住的键不触发首步；但首 tick 前的新按键要正常响应
            runeMaskPrev=mask;
            if(tap>=0){runeActiveDir=tap;runeStep(tap,ms);}
            return;
        }
        int newly=mask&~runeMaskPrev;
        runeMaskPrev=mask;
        if(tap>=0){runeActiveDir=tap;runeStep(tap,ms);return;}       // 新按下：下一 tick 立即响应（即使已松手）
        if(newly!=0){int d=pickDir(newly);runeActiveDir=d;runeStep(d,ms);return;}
        if(mask==0){heldLastMs=-1;heldBlockedDir=-1;runeActiveDir=-1;return;}
        if(runeActiveDir<0)return;                                   // 未由一次新按下激活（如开界面时键已按住）：不自动走
        if((mask&(1<<runeActiveDir))==0)runeActiveDir=pickDir(mask);  // 原方向已松开，切到仍按住的方向
        runeStep(runeActiveDir,ms);
    }
    @Override public boolean mouseClicked(double a,double b,int button){
        if(button==0){
            for(var h:hits)if(h.contains(a,b)){h.action.run();return true;}
        }
        if((editorMode()||polishTrialMode()) && !hasShiftDown()){
            if(runeEditorMode() && inGrid(a,b) && (button==0||button==1)){draggingArt=true;lastCell=-1;paintAt(a,b,button==1?0:brush);return true;}
            if(inPreview(a,b)){
                if(polishTrialMode() && button==0 && t!=null && !t.done){
                    if(t.polishPhase>=1 && t.polishPhase<=2){
                        int need=t.polishPhase==1?PolishTools.OIL:PolishTools.CLOTH;
                        if(polishTool==need){
                            syncFoamPhase();
                            foamDragging=true;foamLastX=a;foamLastY=b;
                            applyFoamStroke(a,b,a,b,t.polishPhase==2);
                        }else if(t.polishMode==0){
                            playPolish(-1,polishTool);
                        }else{
                            // 提升打磨无失误判定，仅本地提示当前阶段需要的工具，不换工具也不发包
                            t.feedback=t.polishPhase==1?"当前需要抛光油":"当前需要抹布";
                        }
                    }else{
                        int hit=polishSpotAt(a,b);
                        if(hit>=0)playPolish(hit,polishTool);
                        else playPolish(-1,polishTool);
                    }
                    return true;
                }
                if(button==0 && (runeEditorMode()||gemEditorMode())){draggingSticker=true;pickOnPreview(a,b);return true;}
                // GLFW 鼠标键位：0=左键，1=右键（此前误判为 2=中键，导致右键拖动旋转从未触发）
                if(button==1){rotatingPreview=true;rotLastX=a;rotLastY=b;return true;}
            }
        }
        return true;
    }
    @Override public boolean mouseDragged(double a,double b,int button,double dx,double dy){
        if(rotatingPreview){
            rotatePreview(a-rotLastX,b-rotLastY);rotLastX=a;rotLastY=b;return true;
        }
        if(foamDragging){
            if(polishTrialMode() && t!=null && !t.done && inPreview(a,b)){
                int need=t.polishPhase==1?PolishTools.OIL:PolishTools.CLOTH;
                if(polishTool==need){
                    applyFoamStroke(foamLastX,foamLastY,a,b,t.polishPhase==2);
                }else{
                    // 阶段切换后当前工具不再匹配：停止本轮拖拽，等玩家手动换工具
                    foamDragging=false;
                }
            }
            foamLastX=a;foamLastY=b;
            return true;
        }
        if(draggingArt){
            if(inGrid(a,b))paintAt(a,b,button==1?0:brush);
            else lastCell=-1;
            return true;
        }
        if(draggingSticker){pickOnPreview(a,b);return true;}
        return super.mouseDragged(a,b,button,dx,dy);
    }
    @Override public boolean mouseReleased(double a,double b,int button){
        boolean was=draggingArt||draggingSticker||rotatingPreview||foamDragging;
        draggingArt=false;draggingSticker=false;rotatingPreview=false;foamDragging=false;lastCell=-1;
        return was || super.mouseReleased(a,b,button);
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        if(gemTrialMode()&&t!=null&&!t.done){
            int maxScroll=Math.max(0,t.cipherAttempts()-GEM_HIST_ROWS);
            gemScroll=Math.max(0,Math.min(maxScroll,gemScroll+(int)dy));
            return true;
        }
        if((editorMode()||polishTrialMode()) && inPreview(a,b)){
            // 预览区滚轮：放大/缩小部件与铭文查看细节（0.6×~4×）
            previewZoom=clamp(previewZoom*(float)Math.pow(1.15,clamp((float)dy,-3f,3f)),0.6f,4f);
            return true;
        }
        scroll=Math.max(0,scroll-(int)dy);return true;
    }
    private boolean inPreview(double a,double b){return pvSize>0 && a>=pvX && a<pvX+pvSize && b>=pvY && b<pvY+pvSize;}
    /** 按住右键拖动：绕预览坐标轴旋转部件（水平改偏航、垂直改俯仰；不受所选面限制）。 */
    private void rotatePreview(double dx,double dy){
        float yaw=(float)Math.toRadians(dx*0.9),pitch=(float)Math.toRadians(dy*0.9);
        previewRot.premul(new Quaternionf().rotationY(yaw));
        previewRot.premul(new Quaternionf().rotationX(pitch));
        previewRot.normalize();
    }
    private void text(GuiGraphics g,int a,int b,String label,int color){g.drawString(font,label,x+a,y+b,color,false);}
    private void center(GuiGraphics g,int b,String s,int c){g.drawCenteredString(font,s,x+bw/2,y+b,c);}
    /** 3×5 像素数字，用于在刻盘符眼格上标顺序（1~9），以 (cx,cy) 为中心、每像素 s 大小绘制。 */
    private static void runeDigit(GuiGraphics g,int d,int cx,int cy,int s,int color){
        int[][] p=switch(d){
            case 1->new int[][]{{0,1,0},{1,1,0},{0,1,0},{0,1,0},{1,1,1}};
            case 2->new int[][]{{1,1,1},{0,0,1},{1,1,1},{1,0,0},{1,1,1}};
            case 3->new int[][]{{1,1,1},{0,0,1},{1,1,1},{0,0,1},{1,1,1}};
            case 4->new int[][]{{1,0,1},{1,0,1},{1,1,1},{0,0,1},{0,0,1}};
            case 5->new int[][]{{1,1,1},{1,0,0},{1,1,1},{0,0,1},{1,1,1}};
            case 6->new int[][]{{1,1,1},{1,0,0},{1,1,1},{1,0,1},{1,1,1}};
            case 7->new int[][]{{1,1,1},{0,0,1},{0,0,1},{0,0,1},{0,0,1}};
            case 8->new int[][]{{1,1,1},{1,0,1},{1,1,1},{1,0,1},{1,1,1}};
            default->new int[][]{{1,1,1},{1,0,1},{1,1,1},{0,0,1},{1,1,1}};
        };
        int ox=cx-3*s/2, oy=cy-5*s/2;
        for(int yy=0;yy<5;yy++)for(int xx=0;xx<3;xx++)if(p[yy][xx]!=0)g.fill(ox+xx*s,oy+yy*s,ox+(xx+1)*s,oy+(yy+1)*s,color);
    }
    /** 3×5 像素字母（A~D），用于传送阵格上的配对编号；以 (cx,cy) 为中心、每像素 s 大小绘制。 */
    private static void runeLetter(GuiGraphics g,int ch,int cx,int cy,int s,int color){
        int[][] p=switch(ch){
            case 'A'->new int[][]{{0,1,0},{1,0,1},{1,1,1},{1,0,1},{1,0,1}};
            case 'B'->new int[][]{{1,1,0},{1,0,1},{1,1,0},{1,0,1},{1,1,0}};
            case 'C'->new int[][]{{0,1,1},{1,0,0},{1,0,0},{1,0,0},{0,1,1}};
            default->new int[][]{{1,1,0},{1,0,1},{1,0,1},{1,0,1},{1,1,0}};
        };
        int ox=cx-3*s/2, oy=cy-5*s/2;
        for(int yy=0;yy<5;yy++)for(int xx=0;xx<3;xx++)if(p[yy][xx]!=0)g.fill(ox+xx*s,oy+yy*s,ox+(xx+1)*s,oy+(yy+1)*s,color);
    }
    /** 静态标签框（与按钮同尺寸外观、不响应点击）：用来显示当前固定模式（docs/75）。 */
    private void labelBox(GuiGraphics g,int a,int b,int w,String s){
        g.fill(x+a,y+b,x+a+w,y+b+17,BTN_LINE);
        g.fill(x+a+1,y+b+1,x+a+w-1,y+b+16,BTN);
        g.drawCenteredString(font,font.plainSubstrByWidth(s,w-6),x+a+w/2,y+b+5,GOLD);
    }
    /** 复古铜金按钮：铜边 + 深棕底，hover 亮金边/金文字。 */
    private void button(GuiGraphics g,int a,int b,int w,String s,Runnable action){
        var h=new Hit(x+a,y+b,w,17,action);hits.add(h);boolean over=h.contains(mx,my);
        int line=over?BTN_LIT:BTN_LINE;
        g.fill(h.x,h.y,h.x+w,h.y+17,line);
        g.fill(h.x+1,h.y+1,h.x+w-1,h.y+16,over?BTN_HOVER:BTN);
        g.drawCenteredString(font,font.plainSubstrByWidth(s,w-6),h.x+w/2,h.y+5,over?GOLD:WHITE);
    }
    private int mx,my;
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta){
        hits.clear();mx=mouseX;my=mouseY;
        boolean wide=editorMode()||polishTrialMode()||runeTrialMode()||gemTrialMode();
        bw=wide?460:300;int bh=wide?306:220;
        x=width/2-bw/2;y=height/2-bh/2;
        // 遮罩 + 暖铜外框 + 深棕面板 + 标题栏（与 FittedDialog/openModal 同一风格）
        g.fill(0,0,width,height,0xB01A120C);
        g.fill(x-2,y-2,x+bw+2,y+bh+2,FRAME);
        g.fill(x,y,x+bw,y+bh,PANEL);
        g.fill(x,y,x+bw,y+20,TITLE_BG);
        g.fill(x,y+20,x+bw,y+21,LINE);
        String title=switch(v.kind()){case "forge"->"锤击成型";case "polish"->"打磨 · 去疵";case "rune"->"铭文 · 灵纹槽";case "gem"->gemTrialMode()?"宝石 · 解纹":"宝石 · 嵌灵位";case "replace"->"部件换材";case "reshape"->"改形 · 外形微调";default->"整件修复";};
        text(g,9,6,v.part().isEmpty()?title:title+"  /  "+v.part(),GOLD);button(g,bw-30,2,26,"×",this::onClose);
        if(t!=null){game(g);return;}
        if(hasShiftDown() && part!=null && !v.kind().equals("replace")){details(g,0);return;}
        if(runeEditorMode()){runeEditor(g);return;}
        if(gemEditorMode()){gemEditor(g);return;}
        if(polishEditorMode()){polishEditor(g);return;}
        if(shapeEditorMode()){shapeEditor(g);return;}
        switch(v.kind()){
            case "repair" -> {details(g,1);button(g,40,193,220,"按清单修复（完整度按修复比例下降）",()->begin(0));return;}
            case "replace" -> {
                text(g,10,26,"更换材料将恢复完整度，并清除打磨、宝石与铭文",GOLD);
                scroll=Math.min(scroll,Math.max(0,v.details().size()-8));
                for(int i=scroll;i<Math.min(v.details().size(),scroll+8);i++){String[] entry=v.details().get(i).split("\\|");if(entry.length==3)button(g,12,43+19*(i-scroll),276,entry[2],()->{item=entry[0]+"|"+entry[1];begin(0);});}
                center(g,200,"滚轮翻页 · 点击确认更换",DIM);return;
            }
            case "gem" -> {gemEditor(g);return;}
            case "forge" -> {
                center(g,38,v.details().getFirst(),GOLD);
                center(g,54,"摆锤经过绿色区时点击或按空格",ACCENT);
                center(g,68,"追加锤每锤完美 +"+String.format(Locale.ROOT,"%.2f",r.overchargePerHit)
                        +" 品质，可超过 1.00（上限 "+String.format(Locale.ROOT,"%.2f",r.maxQuality)+"）",WHITE);
                int groupsShown=Math.min(2,Math.max(0,r.maxExtraGroups));
                for(int gi=0;gi<groupsShown;gi++){
                    int grp=gi+1;
                    int bx=groupsShown==1?55:(gi==0?9:151), bw2=groupsShown==1?190:140;
                    button(g,bx,86,bw2,"追加"+grp+"组 · "+name(r.extra)+"×"+grp,()->{extraGroups=grp;begin(4);});
                }
                for(int i=1;i<v.details().size();i++){
                    String line=v.details().get(i);
                    if(line.startsWith("品级不足")){
                        center(g,114,font.plainSubstrByWidth(line,bw-24),DANGER);
                        break;
                    }
                }
            }
            case "polish" -> { /* 新版打磨编辑页见 polishEditor(g) */ }
        }
        button(g,9,133,138,difficultyLabel(),()->difficulty=(difficulty+1)%3);
        button(g,151,133,140,"开始挑战",()->begin(0));
        button(g,9,154,282,"保底跳过 · 固定 "+r.guarantee,()->begin(1));
        button(g,9,175,138,name(r.expert)+" ×1 · "+r.expertQuality,()->begin(2));button(g,151,175,140,name(r.master)+" ×1 · "+r.masterQuality,()->begin(3));
        center(g,201,part==null?"选择一种方式开始镌刻":"按住 Shift 查看材料",DIM);
    }
    private static ItemStack icon(String id){var key=ResourceLocation.tryParse(id);return key==null?ItemStack.EMPTY:new ItemStack(BuiltInRegistries.ITEM.get(key));}
    private static String name(String id){return icon(id).getHoverName().getString();}
    private void details(GuiGraphics g,int repair){
        List<net.minecraft.util.FormattedCharSequence> lines=new ArrayList<>();
        for(String s:v.details())lines.addAll(font.split(Component.literal(s),Math.max(120,bw-20)));
        scroll=Math.min(scroll,Math.max(0,lines.size()-13));for(int i=scroll;i<Math.min(lines.size(),scroll+13);i++)g.drawString(font,lines.get(i),x+10,y+25+12*(i-scroll),i==0?GOLD:WHITE,false);
        center(g,repair==1?276:(bw>320?286:182),repair==1?"滚轮查看清单及材料详情":"松开 Shift 返回",ACCENT);
    }

    // ------------------------------------------------------------------ 宝石：选择类型 + 部件表面三维放置（与铭文编辑页一致，无绘制步骤）

    private List<ResourceLocation> gemTypes(){
        List<? extends String> lines;
        try{lines=GloryConfig.GEM_DEFINITIONS.get();}catch(Throwable t){lines=GemCatalog.defaultDefinitionLines();}
        Map<ResourceLocation,GemCatalog.GemDef> defs=GemCatalog.activeDefinitions(lines);
        if(defs.isEmpty())defs=GemCatalog.parseDefinitions(GemCatalog.defaultDefinitionLines());
        return new ArrayList<>(defs.keySet());
    }

    private Map<ResourceLocation,GemCatalog.GemDef> gemDefs(){
        List<? extends String> lines;
        try{lines=GloryConfig.GEM_DEFINITIONS.get();}catch(Throwable t){lines=GemCatalog.defaultDefinitionLines();}
        Map<ResourceLocation,GemCatalog.GemDef> defs=GemCatalog.activeDefinitions(lines);
        if(defs.isEmpty())defs=GemCatalog.parseDefinitions(GemCatalog.defaultDefinitionLines());
        return defs;
    }

    private int gemOwned(ResourceLocation id){
        if(id==null||minecraft==null||minecraft.player==null)return 0;
        Item it=BuiltInRegistries.ITEM.get(id);
        if(it==null||it==Items.AIR)return 0;
        int total=0;
        for(ItemStack st:minecraft.player.getInventory().items)if(!st.isEmpty()&&st.is(it))total+=st.getCount();
        for(ItemStack st:minecraft.player.getInventory().offhand)if(!st.isEmpty()&&st.is(it))total+=st.getCount();
        return total;
    }

    private static String gemAttrText(Map<String,Double> attrs){
        if(attrs==null||attrs.isEmpty())return "无额外属性";
        List<String> parts=new ArrayList<>();
        for(var e:attrs.entrySet()){
            String k=switch(e.getKey()){
                case "attack"->"攻击";case "durability"->"耐久";case "attackSpeed"->"攻速";
                case "weight"->"重量";case "reach"->"攻击距离";default->e.getKey();
            };
            double v=e.getValue()==null?0:e.getValue();
            String val=Math.abs(v-Math.rint(v))<1e-6?String.valueOf((long)Math.rint(v)):String.format(Locale.ROOT,"%.2f",v);
            parts.add(k+" "+(v>=0?"+":"")+val);
        }
        return String.join(" · ",parts);
    }

    /** 镶嵌当前预览宝石后的武器属性变化（与换材预览同一套 AttributeResolver 结算）。 */
    private List<AttrDiff> gemEffectPreview(ResourceLocation gid,GemCatalog.GemDef def){
        if(part==null||v==null)return List.of();
        if(slot<0||slot>part.gems().size()||slot>=v.slots())return List.of();
        GemStyle style=GemStyleCatalog.resolve(gid);
        String shape=model.isEmpty()?style.model():GemStyleCatalog.normalizeModel(model);
        return ClientWorkbenchUI.previewWeaponDiff(v.part(),p->{
            List<GemInlay> gems=new ArrayList<>(p.gems());
            GemInlay gem=new GemInlay(gid,WeaponRefineService.gemLabel(gid),def.attributes(),-1,
                    shape,style.texture().toString(),face,posU,posV,gemSize);
            if(slot<gems.size())gems.set(slot,gem);else gems.add(gem);
            return p.withGems(gems);
        });
    }

    private static String attrDiffText(AttrDiff d){
        String k=switch(d.attribute()){case "attack"->"攻击";case "durability"->"耐久";case "attackSpeed"->"攻速";case "weight"->"重量";case "reach"->"攻击距离";default->d.attribute();};
        double v="reach".equals(d.attribute())
                ? com.morrow.glorymod.weapon.WeaponReach.effectiveReach(d.after())-com.morrow.glorymod.weapon.WeaponReach.effectiveReach(d.before())
                : d.delta();
        String val=Math.abs(v-Math.rint(v))<1e-6?String.format(Locale.ROOT,"%+.0f",v):String.format(Locale.ROOT,"%+.2f",v);
        return k+" "+val;
    }

    private void adjustGemSize(float delta){
        gemSize=GemInlay.clampSize(gemSize+delta);
    }

    private void adjustRuneSize(float delta){
        runeSize=Finish.clampRuneSize(runeSize+delta);
    }

    private void cycleSlot(){
        if(part==null)return;
        int slots=Math.max(1,v.slots());
        int max=Math.max(1,Math.min(slots,part.gems().size()+1));
        if(r.replaceGem)slot=(slot+1)%max; else slot=Math.min(slot,part.gems().size());
    }

    private GemInlay previewGem(){
        var gid=ResourceLocation.tryParse(item);
        if(gid==null)return null;
        GemStyle style=GemStyleCatalog.resolve(gid);
        String shape=model.isEmpty()?style.model():GemStyleCatalog.normalizeModel(model);
        return new GemInlay(gid,WeaponRefineService.gemLabel(gid),Map.of(),-1,
                shape,style.texture().toString(),face,posU,posV,gemSize);
    }

    private void cycleShape(int dir){
        int idx=GemStyleCatalog.SHAPES.indexOf(GemStyleCatalog.normalizeModel(model));
        if(idx<0)idx=0;
        int n=GemStyleCatalog.SHAPES.size();
        model=GemStyleCatalog.SHAPES.get(((idx+dir)%n+n)%n);
    }

    private static String defaultShapeFor(String idStr){
        var gid=ResourceLocation.tryParse(idStr);
        return gid==null?GemStyleCatalog.DEFAULT_MODEL:GemStyleCatalog.resolve(gid).model();
    }

    private void gemEditor(GuiGraphics g){
        if(!previewLoaded){
            preview=ClientWorkbenchUI.craftPartPreview(v.part());previewLoaded=true;
            if(preview!=null)alignPreviewToFace();
        }
        // 左：宝石类型列表（点击选择；显示持有数量）
        text(g,14,27,"选择宝石",GOLD);
        List<ResourceLocation> types=gemTypes();
        int rowW=150,rowH=26,rowY=y+40;
        int shown=Math.min(types.size(),6);
        for(int i=0;i<shown;i++){
            ResourceLocation gid=types.get(i);String idStr=gid.toString();boolean sel=idStr.equals(item);int have=gemOwned(gid);
            int rx=x+14,ry=rowY+i*rowH;
            var h=new Hit(rx,ry,rowW,rowH-2,()->{item=idStr;model=defaultShapeFor(idStr);});hits.add(h);boolean over=h.contains(mx,my);
            g.fill(rx,ry,rx+rowW,ry+rowH-2,sel?0xFF8A5A22:(over?CELL_HOVER:CELL));
            g.fill(rx,ry,rx+rowW,ry+1,sel?BTN_LIT:LINE);g.fill(rx,ry+rowH-3,rx+rowW,ry+rowH-2,sel?BTN_LIT:LINE);
            g.fill(rx,ry,rx+1,ry+rowH-2,sel?BTN_LIT:LINE);g.fill(rx+rowW-1,ry,rx+rowW,ry+rowH-2,sel?BTN_LIT:LINE);
            g.renderItem(icon(idStr),rx+4,ry+4);
            String label=WeaponRefineService.gemLabel(gid);
            g.drawString(font,font.plainSubstrByWidth(label,rowW-62),rx+24,ry+8,sel?GOLD:WHITE,false);
            String cnt="×"+have;
            g.drawString(font,cnt,rx+rowW-5-font.width(cnt),ry+8,have>0?GOLD:DIM,false);
        }
        if(types.isEmpty())text(g,14,44,"没有可用宝石",DIM);
        text(g,14,rowY+shown*rowH+4,"点击选择宝石",DIM);

        // 中：部件三维预览（左键拖动放置到选中面、滚轮缩放、右键拖动旋转）
        pvX=x+174;pvY=y+30;pvSize=PREVIEW_SIZE;
        g.fill(pvX-1,pvY-1,pvX+pvSize+1,pvY+pvSize+1,LINE);
        g.fill(pvX,pvY,pvX+pvSize,pvY+pvSize,0xFFD6CBB3);
        renderPreview(g);
        text(g,pvX-x,pvY-y+pvSize+5,"面 "+(face+1)+" / "+Math.max(1,v.faces())+" · "+Math.round(previewZoom*100)+"%",WHITE);
        text(g,pvX-x,pvY-y+pvSize+17,preview==null?"三维预览不可用":"左键拖动放置 · 滚轮缩放 · 右键拖动旋转",DIM);

        // 右：当前宝石信息、槽位与目标面
        int rx=332,ly=30;
        ResourceLocation gid=ResourceLocation.tryParse(item);
        String label=gid==null?"未选择宝石":WeaponRefineService.gemLabel(gid);
        text(g,rx,ly,label,GOLD);ly+=14;
        if(gid!=null){
            GemStyle style=GemStyleCatalog.resolve(gid);
            if(model.isEmpty())model=style.model();
            // 玩家可自由切换的宝石形状（12 种常见切工 + 专属/兼容模型），随试炼结算保存为该颗宝石的 model
            text(g,rx,ly,"形状 "+GemStyleCatalog.modelLabel(model),WHITE);ly+=14;
            button(g,rx,ly-3,58,"上一个",()->cycleShape(-1));
            button(g,rx+62,ly-3,58,"下一个",()->cycleShape(1));ly+=17;
            String tp=style.texture().getPath();int slash=tp.lastIndexOf('/');
            text(g,rx,ly,"纹理 "+(slash>=0?tp.substring(slash+1):tp),DIM);ly+=12;
            GemCatalog.GemDef def=gemDefs().get(gid);
            if(def!=null){
                for(var s:font.split(Component.literal(gemAttrText(def.attributes())),116)){g.drawString(font,s,x+rx,y+ly,ACCENT,false);ly+=11;}
                List<AttrDiff> diffs=gemEffectPreview(gid,def);
                if(!diffs.isEmpty()){
                    StringBuilder sb=new StringBuilder("镶嵌后 ");
                    for(var d:diffs){if(sb.length()>4)sb.append(" · ");sb.append(attrDiffText(d));}
                    for(var s:font.split(Component.literal(sb.toString()),116)){g.drawString(font,s,x+rx,y+ly,OK,false);ly+=11;}
                    ly+=2;
                }
            }
            text(g,rx,ly,"持有 ×"+gemOwned(gid)+" · 消耗 ×1",WHITE);ly+=16;
        }
        // 宝石大小调节（0.4~2.0 倍）
        text(g,rx,ly,"大小 "+Math.round(gemSize*100)+"%",WHITE);
        button(g,rx+70,ly-3,22,"-",()->adjustGemSize(-0.1f));
        button(g,rx+96,ly-3,22,"+",()->adjustGemSize(0.1f));
        ly+=18;
        int n=part==null?0:part.gems().size();
        int slots=Math.max(0,v.slots());
        String slotTxt="槽 "+(Math.min(slot,Math.max(0,slots-1))+1)+" / "+slots+(slot<n?" · 替换":" · 新增");
        button(g,rx,ly,120,slotTxt,this::cycleSlot);ly+=21;
        button(g,rx,ly,120,"切换面 "+(face+1)+" / "+Math.max(1,v.faces()),this::cycleFace);ly+=21;
        if(slot<n)text(g,rx,ly,r.destroyOld?"替换后原宝石消失":"替换后原宝石返还",GOLD);

        // 底部：放好位置与形状后进入「嵌灵解纹」小游戏（docs/79）；解出才消耗并镶嵌，失败不消耗宝石
        button(g,9,252,442,"解纹并镶嵌（消耗 1 颗）",()->begin(0));
        String hint=notice.isEmpty()?"放好位置后点击确认，进入「解纹」挑战（7 次内猜出 4 枚灵纹）":notice;
        center(g,276,hint,notice.isEmpty()?DIM:(notice.contains("失败")?DANGER:OK));
    }

    // ------------------------------------------------------------------ 改形：同拓扑缩放 + 锥度（docs/60 M3）

    private boolean shapeChanged(){
        return Math.abs(shape[0]-1f)>1e-4f||Math.abs(shape[1]-1f)>1e-4f||Math.abs(shape[2]-1f)>1e-4f||Math.abs(shape[3])>1e-4f;
    }

    private ClientWorkbenchUI.CraftPartPreview reshapedPreview(){
        if(preview==null||preview.mesh()==null)return null;
        int key=Float.floatToIntBits(shape[0]);
        key=key*31+Float.floatToIntBits(shape[1]);
        key=key*31+Float.floatToIntBits(shape[2]);
        key=key*31+Float.floatToIntBits(shape[3]);
        if(shapeCache!=null&&key==shapeCacheKey)return shapeCache;
        PartMeshData nm=com.morrow.glorymod.geometry.MeshOps.reshape(preview.mesh(),shape[0],shape[1],shape[2],shape[3]).orElse(null);
        shapeCacheKey=key;
        shapeCache=nm==null?null:new ClientWorkbenchUI.CraftPartPreview(BakedPartMesh.bake(nm),nm,preview.looks());
        return shapeCache;
    }

    private List<com.morrow.glorymod.part.MaterialFill> reshapedFills(PartMeshData newMesh){
        if(part==null||preview==null||preview.mesh()==null||newMesh==null)return part==null?List.of():part.fills();
        double oldVol=com.morrow.glorymod.geometry.MeshOps.volume(preview.mesh());
        double newVol=com.morrow.glorymod.geometry.MeshOps.volume(newMesh);
        double ratio=oldVol>1e-9?newVol/oldVol:1.0;
        return com.morrow.glorymod.part.PartReshape.scaleFills(part.fills(),ratio);
    }

    private static float round2(float v){
        return Math.round(v*100f)/100f;
    }

    private void shapeRow(GuiGraphics g,int idx,int ry,String label,float step,float min,float max,float neutral){
        float v=shape[idx];
        boolean diff=Math.abs(v-neutral)>1e-4f;
        String vt=idx==3?((v>0?"+":"")+Math.round(v*100)+"%"):(Math.round(v*100)+"%");
        text(g,12,ry,label+" "+vt,diff?GOLD:WHITE);
        int by=ry+12;
        button(g,12,by,26,"-",()->shape[idx]=round2(Math.max(min,shape[idx]-step)));
        button(g,122,by,26,"+",()->shape[idx]=round2(Math.min(max,shape[idx]+step)));
        g.fill(x+44,y+by+8,x+116,y+by+10,LINE);
        float t=(v-min)/(max-min);
        int px=x+44+(int)(t*68f);
        g.fill(px-1,y+by+5,px+2,y+by+13,BTN_LIT);
    }

    private int shapeLine(GuiGraphics g,int rx,int ly,String txt,int color){
        for(var line:font.split(Component.literal(txt),132)){g.drawString(font,line,x+rx,y+ly,color,false);ly+=10;}
        return ly;
    }

    private int clientItemCount(Item item){
        var mc=Minecraft.getInstance();
        if(mc.player==null||item==null||item==Items.AIR)return 0;
        int n=0;
        for(var s:mc.player.getInventory().items)if(!s.isEmpty()&&s.is(item))n+=s.getCount();
        for(var s:mc.player.getInventory().offhand)if(!s.isEmpty()&&s.is(item))n+=s.getCount();
        return n;
    }

    private void shapeEditor(GuiGraphics g){
        if(!previewLoaded){preview=ClientWorkbenchUI.craftPartPreview(v.part());previewLoaded=true;}
        // 左栏：长(Y)/宽(X)/厚(Z)/锥度 各 +/- 调整
        text(g,12,26,"外形微调 · 长/宽/厚 75%~125%",GOLD);
        shapeRow(g,1,42,"长 (Y)",0.05f,0.75f,1.25f,1f);
        shapeRow(g,0,82,"宽 (X)",0.05f,0.75f,1.25f,1f);
        shapeRow(g,2,122,"厚 (Z)",0.05f,0.75f,1.25f,1f);
        shapeRow(g,3,162,"锥度",0.10f,-0.50f,0.50f,0f);
        button(g,12,206,136,"重置",()->{shape[0]=1f;shape[1]=1f;shape[2]=1f;shape[3]=0f;});
        text(g,12,230,"放大按体积补料 · 缩小不退料",DIM);

        // 中间：3D 预览（实时显示改形后的部件）
        ClientWorkbenchUI.CraftPartPreview rp=reshapedPreview();
        pvX=x+162;pvY=y+38;pvSize=150;
        g.fill(pvX-1,pvY-1,pvX+pvSize+1,pvY+pvSize+1,LINE);
        g.fill(pvX,pvY,pvX+pvSize,pvY+pvSize,0xFFD6CBB3);
        renderPreview(g,rp!=null?rp:preview);
        text(g,pvX-x,pvY-y+pvSize+5,preview==null?"三维预览不可用":"右键拖动旋转 · 滚轮缩放",DIM);
        text(g,pvX-x,pvY-y+pvSize+16,"缩放 "+Math.round(previewZoom*100)+"%",WHITE);

        // 右栏：体积/攻击距离/属性差/补料
        int rx=322,ly=26;
        if(preview==null||part==null||rp==null){
            text(g,rx,ly,"参数超出可变形范围",DANGER);
        }else{
            double oldV=com.morrow.glorymod.geometry.MeshOps.volume(preview.mesh());
            double newV=com.morrow.glorymod.geometry.MeshOps.volume(rp.mesh());
            double ratio=oldV>1e-9?newV/oldV:1.0;
            text(g,rx,ly,String.format(Locale.ROOT,"体积 ×%.2f",ratio),Math.abs(ratio-1.0)>1e-3?GOLD:WHITE);ly+=12;
            double before=ClientWorkbenchUI.previewReachAfterMesh(v.part(),preview.mesh());
            double after=ClientWorkbenchUI.previewReachAfterMesh(v.part(),rp.mesh());
            if(!Double.isNaN(before)&&!Double.isNaN(after)){
                double dv=after-before;
                String dtxt=String.format(Locale.ROOT,"%.1f→%.1f",before,after)+(Math.abs(dv)>0.049?" ("+(dv>0?"+":"")+String.format(Locale.ROOT,"%.1f",dv)+")":"");
                ly=shapeLine(g,rx,ly,"攻击距离 "+dtxt,Math.abs(dv)>0.049?(dv>0?OK:ACCENT):WHITE);
            }
            List<com.morrow.glorymod.part.MaterialFill> newFills=reshapedFills(rp.mesh());
            List<AttrDiff> diffs=ClientWorkbenchUI.previewWeaponDiff(v.part(),p->p.withFills(newFills));
            int shown=0;
            for(AttrDiff d:diffs){
                if("reach".equals(d.attribute())||shown>=4)continue;
                ly=shapeLine(g,rx,ly,attrDiffText(d),GOLD);shown++;
            }
            if(!shapeChanged()){
                ly=shapeLine(g,rx,ly,"调整左侧滑块查看变化",DIM);
            }
            ly+=2;
            var needs=com.morrow.glorymod.part.PartReshape.extraNeeds(part.fills(),newFills);
            if(needs.isEmpty()){
                text(g,rx,ly,"补料：无",DIM);
            }else{
                text(g,rx,ly,"补料",GOLD);ly+=11;
                int cnt=0;
                for(var need:needs){
                    if(cnt>=4){ly=shapeLine(g,rx,ly,"…等 "+needs.size()+" 项",DIM);break;}
                    Item it=icon(need.item().toString()).getItem();
                    String nm=it==Items.AIR?need.item().getPath():Component.translatable(it.getDescriptionId()).getString();
                    int have=clientItemCount(it);
                    ly=shapeLine(g,rx,ly,nm+" ×"+need.units()+(have<need.units()?"（持有 "+have+"）":""),have>=need.units()?WHITE:DANGER);
                    cnt++;
                }
            }
        }

        // 底部：确认改形（直接结算，成功后退回精修页）
        button(g,9,252,220,"确认改形",this::confirmReshape);
        text(g,240,257,"铭文/宝石/打磨跟随",DIM);
        center(g,276,"放大按体积补料 · 缩小不退料 · 锻造台/铁砧精修均可用",DIM);
    }

    private void confirmReshape(){
        if(!shapeChanged()){ClientWorkbenchUI.hintStatus("! 请先调整长/宽/厚或锥度",true);return;}
        CraftPacket.request(new Request("start","reshape",v.part(),"",0,0,0,0,0,0,0,"",-1,.5f,.5f,1f,"",0,0,0,
                shape[0],shape[1],shape[2],shape[3]));
    }

    // ------------------------------------------------------------------ 打磨：光点瑕疵 + 工序工具（docs/54-A2-v3）

    private static boolean isPolishedPart(PartState p){
        int total=Blemishes.total(p);
        return total<=0 || Blemishes.cleared(p)>=total;
    }
    /** 当前是否为「提升打磨」（已抛光部件的后续打磨）：只有抛光油/抹布两种工具，无瑕疵、无失误/品质判定。 */
    private boolean improvePolish(){
        if(polishTrialMode())return t.polishMode==1;
        return part!=null && isPolishedPart(part);
    }

    private List<Blemishes.Spot> polishSessionSpots(){
        if(part==null)return List.of();
        // 面数必须与 3D 渲染的网格一致（试炼 View 曾发 0 导致只按 1 个面生成，与编辑页瑕疵位置/种类完全不同）
        int faces=preview!=null&&preview.mesh()!=null&&!preview.mesh().faces().isEmpty()
                ?preview.mesh().faces().size():Math.max(1,v.faces());
        if(polishTrialMode()){
            if(t.polishMode==0){
                var all=Blemishes.spots(part,faces);
                int cleared=Math.min(all.size(),Blemishes.cleared(part));
                return cleared>=all.size()?List.of():new ArrayList<>(all.subList(cleared,all.size()));
            }
            // 提升打磨（mode=1）没有修瑕疵步骤，只有上油/擦亮（docs/54 第三轮反馈）
            return List.of();
        }
        var all=Blemishes.spots(part,faces);
        int cleared=Math.min(all.size(),Blemishes.cleared(part));
        return cleared>=all.size()?List.of():new ArrayList<>(all.subList(cleared,all.size()));
    }

    private List<Blemishes.Spot> visiblePolishSpots(){
        var list=polishSessionSpots();
        if(!polishTrialMode())return list;
        List<Blemishes.Spot> out=new ArrayList<>();
        for(int i=0;i<list.size();i++){if(t.polishSpotDone(i))continue;out.add(list.get(i));}
        return out;
    }

    private float[] spotScreenPos(Blemishes.Spot sp){
        if(preview==null)return null;
        PartMeshData mesh=preview.mesh();
        FaceBasis b=FaceBasis.of(mesh,sp.face());if(b==null)return null;
        float[] c=b.anchorLocal(sp.u(),sp.v());float[] w=b.toWorld(c[0],c[1],0.002f);
        float[] bd=mesh.bounds();
        float cx=(bd[0]+bd[3])/2f,cy=(bd[1]+bd[4])/2f,cz=(bd[2]+bd[5])/2f;
        float span=Math.max(1e-4f,Math.max(bd[3]-bd[0],Math.max(bd[4]-bd[1],bd[5]-bd[2])));
        float scale=pvSize*0.68f/span*previewZoom;
        Vector3f q=new Vector3f(w[0]-cx,w[1]-cy,w[2]-cz).rotate(previewRot).mul(scale);
        return new float[]{pvX+pvSize/2f+q.x, pvY+pvSize/2f-q.y};
    }

    private int polishSpotAt(double mxs,double mys){
        var list=polishSessionSpots();int best=-1;double bestD=14*14;
        for(int i=0;i<list.size();i++){
            if(t!=null&&t.polishSpotDone(i))continue;
            float[] p=spotScreenPos(list.get(i));if(p==null)continue;
            double dx=mxs-p[0],dy=mys-p[1],d=dx*dx+dy*dy;
            if(d<bestD){bestD=d;best=i;}
        }
        return best;
    }

    private void drawPolishRings(GuiGraphics g){
        if(!polishTrialMode())return;
        var list=polishSessionSpots();
        for(int i=0;i<list.size();i++){
            if(t.polishSpotDone(i))continue;
            float[] p=spotScreenPos(list.get(i));if(p==null)continue;
            int sx=(int)p[0],sy=(int)p[1];
            // 缩放放大后落在 3D 预览窗口外的光点不渲染（docs/54 第三轮反馈）
            if(sx<pvX||sx>=pvX+pvSize||sy<pvY||sy>=pvY+pvSize)continue;
            int col=t.pStage[i]==0?GOLD:ACCENT;
            for(int d=7;d<=8;d++){
                g.fill(sx-d,sy-d,sx+d,sy-d+1,col);g.fill(sx-d,sy+d-1,sx+d+1,sy+d,col);
                g.fill(sx-d,sy-d,sx-d+1,sy+d+1,col);g.fill(sx+d-1,sy-d,sx+d,sy+d+1,col);
            }
            g.fill(sx-1,sy-1,sx+2,sy+2,col);
            if(Math.abs(sx-mx)<=10&&Math.abs(sy-my)<=10){
                String nm=Blemishes.KIND_NAMES[list.get(i).kind()]+(t.pStage[i]==0?"":" · 已初处理");
                int tx=Math.max(pvX+2,Math.min(pvX+pvSize-font.width(nm)-2,sx+11));
                int ty=Math.max(pvY+2,Math.min(pvY+pvSize-11,sy-6));
                // 文字底衬，保证悬停在亮色背景/按钮上时也清晰
                g.fill(tx-2,ty-1,tx+font.width(nm)+2,ty+10,0xCC241B13);
                g.drawString(font,nm,tx,ty,GOLD,false);
            }
        }
    }

    private void drawPolishTools(GuiGraphics g,int lx){
        boolean improve=improvePolish();
        int[] tools=improve?new int[]{PolishTools.OIL,PolishTools.CLOTH}
                :new int[]{PolishTools.COARSE,PolishTools.PLANISH,PolishTools.FINE,PolishTools.OIL,PolishTools.CLOTH};
        text(g,lx,27,"工序工具（数字键 1-"+tools.length+"）",GOLD);
        for(int i=0;i<tools.length;i++){
            final int tool=tools[i];int by=40+i*20;
            String label=(i+1)+" "+PolishTools.NAMES[tool];
            Hit h=new Hit(x+lx,y+by,124,18,()->polishTool=tool);hits.add(h);
            boolean over=h.contains(mx,my),sel=polishTool==tool;
            g.fill(x+lx,y+by,x+lx+124,y+by+18,sel?BTN_LIT:(over?BTN_LINE:LINE));
            g.fill(x+lx+1,y+by+1,x+lx+123,y+by+17,sel?0xFF6E5327:(over?BTN_HOVER:BTN));
            g.drawString(font,label,x+lx+5,y+by+5,sel?GOLD:(over?GOLD:WHITE),false);
        }
        int hy=44+tools.length*20;
        String hint=PolishTools.HINTS[Math.max(0,Math.min(PolishTools.COUNT-1,polishTool))];
        for(var line:font.split(Component.literal(hint),122)){g.drawString(font,line,x+lx,y+hy,GOLD,false);hy+=11;}
        hy+=2;
        for(var line:font.split(Component.literal("每步消耗 1 个对应工具材料"),122)){g.drawString(font,line,x+lx,y+hy,DIM,false);hy+=10;}
        if(!improve){
            for(var line:font.split(Component.literal("氧化斑/夹渣/毛刺: 粗砂纸→细油石；锤印/砂眼: 平锤→细油石；划痕: 细油石"),122)){
                g.drawString(font,line,x+lx,y+hy,DIM,false);hy+=10;
            }
        }
    }

    // ------------------------------------------------------------------ 抛光油泡沫（2D 投影覆盖层，跟随缩放/旋转）

    private float[] worldToScreen(float[] w){
        if(preview==null||w==null)return null;
        PartMeshData mesh=preview.mesh();
        float[] bd=mesh.bounds();
        float cx=(bd[0]+bd[3])/2f,cy=(bd[1]+bd[4])/2f,cz=(bd[2]+bd[5])/2f;
        float span=Math.max(1e-4f,Math.max(bd[3]-bd[0],Math.max(bd[4]-bd[1],bd[5]-bd[2])));
        float scale=pvSize*0.68f/span*previewZoom;
        Vector3f q=new Vector3f(w[0]-cx,w[1]-cy,w[2]-cz).rotate(previewRot).mul(scale);
        return new float[]{pvX+pvSize/2f+q.x,pvY+pvSize/2f-q.y};
    }

    private static List<float[]> buildFoamPoints(PartMeshData mesh){
        List<int[]> tris=new ArrayList<>();List<Double> areas=new ArrayList<>();double total=0;
        for(int fi=0;fi<mesh.faces().size();fi++){
            var f=mesh.faces().get(fi);var ids=f.indices();if(ids.size()<3)continue;
            float[] v0=mesh.vertices().get(ids.get(0));
            for(int i=1;i<ids.size()-1;i++){
                int i1=ids.get(i),i2=ids.get(i+1);
                float[] v1=mesh.vertices().get(i1),v2=mesh.vertices().get(i2);
                double ux=v1[0]-v0[0],uy=v1[1]-v0[1],uz=v1[2]-v0[2];
                double vx=v2[0]-v0[0],vy=v2[1]-v0[1],vz=v2[2]-v0[2];
                double cx=uy*vz-uz*vy,cy=uz*vx-ux*vz,cz=ux*vy-uy*vx;
                double area=0.5*Math.sqrt(cx*cx+cy*cy+cz*cz);
                if(area>1e-9){tris.add(new int[]{ids.get(0),i1,i2});areas.add(area);total+=area;}
            }
        }
        List<float[]> pts=new ArrayList<>();
        if(tris.isEmpty()||total<=0)return pts;
        Random rnd=new Random(0x5EED1234L);
        int target=210;
        for(int k=0;k<target;k++){
            double pick=rnd.nextDouble()*total,acc=0;int ti=0;
            for(;ti<tris.size()-1;ti++){acc+=areas.get(ti);if(acc>=pick)break;}
            int[] t=tris.get(ti);
            double r1=Math.sqrt(rnd.nextDouble()),r2=rnd.nextDouble();
            float a=(float)(1-r1),b=(float)(r1*(1-r2)),c=(float)(r1*r2);
            float[] p0=mesh.vertices().get(t[0]),p1=mesh.vertices().get(t[1]),p2=mesh.vertices().get(t[2]);
            pts.add(new float[]{a*p0[0]+b*p1[0]+c*p2[0],a*p0[1]+b*p1[1]+c*p2[1],a*p0[2]+b*p1[2]+c*p2[2]});
        }
        return pts;
    }

    private void ensureFoam(){
        if(preview==null||preview.mesh()==null)return;
        PartMeshData mesh=preview.mesh();
        int key=System.identityHashCode(mesh)*31+mesh.faces().size()*7+mesh.vertices().size();
        if(foamPoints==null||foamState==null||foamMeshKey!=key){
            foamPoints=buildFoamPoints(mesh);foamState=new byte[foamPoints.size()];foamMeshKey=key;foamPhase=-1;
        }
    }

    /** 阶段切换时同步泡沫状态：进入上油=空，进入擦亮=满涂层（若在擦亮阶段重开界面也恢复满泡沫）。 */
    private void syncFoamPhase(){
        if(t==null)return;
        ensureFoam();
        if(foamPoints==null||foamState==null)return;
        int ph=t.polishPhase;
        if(ph!=foamPhase){
            if(ph==1)Arrays.fill(foamState,(byte)0);
            else if(ph==2)Arrays.fill(foamState,(byte)1);
            foamPhase=ph;
        }
    }

    private float foamRatio(){
        if(foamState==null||foamState.length==0)return 0f;
        int n=0;for(byte b:foamState)if(b!=0)n++;
        return (float)n/foamState.length;
    }

    private boolean foamPaint(double a,double b,boolean erase){
        if(foamPoints==null||foamState==null)return false;
        boolean changed=false;double rad=16*16;
        for(int i=0;i<foamPoints.size();i++){
            float[] p=worldToScreen(foamPoints.get(i));if(p==null)continue;
            if(p[0]<pvX-4||p[0]>pvX+pvSize+4||p[1]<pvY-4||p[1]>pvY+pvSize+4)continue;
            double dx=a-p[0],dy=b-p[1];
            if(dx*dx+dy*dy<=rad){
                byte want=erase?(byte)0:(byte)1;
                if(foamState[i]!=want){foamState[i]=want;changed=true;}
            }
        }
        return changed;
    }

    private void applyFoamStroke(double x0,double y0,double x1,double y1,boolean erase){
        double dx=x1-x0,dy=y1-y0,len=Math.sqrt(dx*dx+dy*dy);
        int steps=Math.max(1,(int)Math.ceil(len/6.0));
        boolean changed=false;
        for(int i=0;i<=steps;i++){
            double t=i/(double)steps;
            changed|=foamPaint(x0+dx*t,y0+dy*t,erase);
        }
        if(!changed||t==null||t.done)return;
        float ratio=foamRatio();
        if(t.polishPhase==1 && ratio>=0.85f){ advancePolish(PolishTools.OIL,-2); }
        else if(t.polishPhase==2 && ratio<=0.15f){ advancePolish(PolishTools.CLOTH,-3); }
    }

    private void advancePolish(int tool,int spot){
        if(t==null||t.done)return;
        int oldPhase=t.polishPhase,ms=elapsed();
        if(t.acceptPolish(tool,spot,ms,r)){
            if(t.polishPhase!=oldPhase){
                foamDragging=false;
                if(t.polishPhase==2)syncFoamPhase();
            }
            CraftPacket.request(new Request("key",v.kind(),v.part(),"",0,0,0,0,0,ms,t.seed,"",-1,.5f,.5f,1f,"",0,spot,tool));
        }
    }

    private void drawFoam(GuiGraphics g){
        if(foamPoints==null||foamState==null)return;
        for(int i=0;i<foamPoints.size();i++){
            if(foamState[i]==0)continue;
            float[] p=worldToScreen(foamPoints.get(i));if(p==null)continue;
            int sx=Math.round(p[0]),sy=Math.round(p[1]);
            if(sx<pvX-4||sx>pvX+pvSize+4||sy<pvY-4||sy>pvY+pvSize+4)continue;
            int r=1+((i*13)%3);
            int base=(i%4==0)?0xFFB6B6BE:((i%4==1)?0xFF9E9EA9:((i%4==2)?0xFFC7C7CF:0xFFADADB8));
            g.fill(sx-r,sy-r,sx+r+1,sy+r+1,base);
            g.fill(sx-r+1,sy-r+1,sx+r-1,sy+r,0xFFE3E3E8);
        }
    }

    private void drawToolIcon(GuiGraphics g,int tool,int sx,int sy){
        int ti=Math.max(0,Math.min(PolishTools.COUNT-1,tool));
        var rl=ResourceLocation.tryParse(PolishTools.ITEMS[ti]);
        if(rl==null)return;
        Item it=BuiltInRegistries.ITEM.get(rl);
        if(it!=null&&it!=Items.AIR)g.renderItem(new ItemStack(it),sx,sy);
    }

    private void polishEditor(GuiGraphics g){
        if(!previewLoaded){preview=ClientWorkbenchUI.craftPartPreview(v.part());previewLoaded=true;}
        PolishState ps=part==null?null:part.polish();
        int total=part==null?0:Blemishes.total(part);
        int cleared=total<=0?0:Math.min(total,ps==null?0:ps.cleared());
        boolean polished=total>0&&cleared>=total;
        float charge=PolishCharge.get(ClientWorkbenchUI.craftStack());

        // 左栏：方向选择 + 部件状态
        text(g,12,28,"打磨方向",GOLD);
        for(int i=0;i<4;i++){
            final int dir=i;float cur=ps==null?0f:ps.bonus(i);
            String label=PolishState.DIR_NAMES[i]+" "+PolishState.DIR_DESC[i]+" +"+PolishState.pct(cur);
            int by=40+i*23;
            Hit h=new Hit(x+10,y+by,144,20,()->polishDir=dir);hits.add(h);
            boolean over=h.contains(mx,my),sel=polishDir==dir;
            g.fill(x+10,y+by,x+154,y+by+20,sel?BTN_LIT:(over?BTN_LINE:LINE));
            g.fill(x+11,y+by+1,x+153,y+by+19,sel?0xFF6E5327:(over?BTN_HOVER:BTN));
            g.drawString(font,font.plainSubstrByWidth(label,136),x+14,y+by+6,sel?GOLD:(over?GOLD:WHITE),false);
        }
        int sy=138;
        g.fill(x+10,y+sy,x+154,y+sy,LINE);
        text(g,12,sy+8,"瑕疵 "+cleared+" / "+total+(polished?" · 已抛光":""),polished?OK:WHITE);
        text(g,12,sy+21,"打磨度 "+Math.round(charge*100)+"%",charge>=0.999f?OK:WHITE);
        text(g,12,sy+38,polished?"提升打磨需打磨度满 100%":"首次清理无需打磨度",polished?GOLD:DIM);
        text(g,12,sy+50,"每步消耗 1 个对应工具材料",DIM);
        text(g,12,sy+62,"方向上限 +"+PolishState.pct(r.polishMax),DIM);
        float qm=r.polishQualityMean+(usePowder?Math.max(0f,r.polishPowderMeanBonus):0f);
        String gradeLine="品质均值 "+Math.round(Math.min(1f,qm)*100)+"%";
        if(r.polishPowderMeanBonus>0f)gradeLine+="（粉 +"+Math.round(r.polishPowderMeanBonus*100)+"%）";
        text(g,12,sy+74,font.plainSubstrByWidth(gradeLine,142),DIM);
        if(!notice.isEmpty()){
            int ny=224,lines=0;
            for(var line:font.split(Component.literal(notice),144)){
                if(lines>=2)break;
                g.drawString(font,line,x+12,y+ny,OK,false);ny+=11;lines++;
            }
        }

        // 中间：3D 预览
        pvX=x+162;pvY=y+38;pvSize=150;
        g.fill(pvX-1,pvY-1,pvX+pvSize+1,pvY+pvSize+1,LINE);
        g.fill(pvX,pvY,pvX+pvSize,pvY+pvSize,0xFFD6CBB3);
        renderPreview(g);
        text(g,pvX-x,pvY-y+pvSize+5,preview==null?"三维预览不可用":"滚轮缩放 · 右键旋转",DIM);
        text(g,pvX-x,pvY-y+pvSize+17,"缩放 "+Math.round(previewZoom*100)+"%",WHITE);

        // 右栏：工序工具
        drawPolishTools(g,324);

        // 底部操作区：无难度分级；抛光粉为可选道具（每次打磨提升品质均值）
        g.fill(x+10,y+248,x+450,y+248,LINE);
        button(g,10,252,182,polished?"开始打磨":"开始清理瑕疵",()->begin(0));
        button(g,198,252,124,(usePowder?"✓ ":"")+"抛光粉 ×1",()->usePowder=!usePowder);
        text(g,330,255,"按住 Shift",DIM);
        text(g,330,267,"查看材料",DIM);
    }

    private static int clientPowderCount(){
        var mc=Minecraft.getInstance();
        if(mc.player==null)return 0;
        int n=0;var item=com.morrow.glorymod.registry.ModItems.POLISH_POWDER.get();
        for(var s:mc.player.getInventory().items)if(!s.isEmpty()&&s.is(item))n+=s.getCount();
        for(var s:mc.player.getInventory().offhand)if(!s.isEmpty()&&s.is(item))n+=s.getCount();
        return n;
    }

    private void playPolish(int spot,int tool){
        if(t==null||t.done)return;
        int oldPhase=t.polishPhase,ms=elapsed();
        if(t.acceptPolish(tool,spot,ms,r)){
            if(t.polishPhase!=oldPhase){
                foamDragging=false;
                if(t.polishPhase==1){ensureFoam();if(foamState!=null)Arrays.fill(foamState,(byte)0);foamPhase=1;}
                else if(t.polishPhase==2){ensureFoam();if(foamState!=null)Arrays.fill(foamState,(byte)1);foamPhase=2;}
            }
            CraftPacket.request(new Request("key",v.kind(),v.part(),"",0,0,0,0,0,ms,t.seed,"",-1,.5f,.5f,1f,"",0,spot,tool));
        }
    }

    /** 解纹历史可视行数（不限次数后改为滚动窗口）。 */
    private static final int GEM_HIST_ROWS=5;
    /** 嵌灵解纹（docs/79 改版）：左侧可滚动历史（5 行/滚轮/点击回填）+ 当前输入行；右侧灵纹面板、退格/清空/提示/提交/退出/跳过。 */
    private void cipherTile(GuiGraphics g,int px,int py,int size,int sym){
        if(sym<0||sym>=CIPHER_COL.length){
            g.fill(px,py,px+size,py+size,INPUT);
            g.fill(px,py,px+size,py+1,BTN_LINE);g.fill(px,py+size-1,px+size,py+size,BTN_LINE);
            g.fill(px,py,px+1,py+size,BTN_LINE);g.fill(px+size-1,py,px+size,py+size,BTN_LINE);
            return;
        }
        g.fill(px,py,px+size,py+size,0xFF140E09);
        g.fill(px+1,py+1,px+size-1,py+size-1,CIPHER_COL[sym]);
        g.fill(px+3,py+3,px+size-3,py+4,0x55FFFFFF);
        g.fill(px+3,py+size-4,px+size-3,py+size-3,0x33000000);
        runeDigit(g,sym+1,px+size/2,py+size/2,Math.max(1,(size-4)/7),0xFF2A1C10);
    }
    private void cipherTileFixed(GuiGraphics g,int px,int py,int size,int sym){
        cipherTile(g,px,py,size,sym);
        // 提示固定的位：金色外框 + 右上角小锁点，明确不可修改
        g.fill(px-2,py-2,px+size+2,py-1,GOLD);g.fill(px-2,py+size+1,px+size+2,py+size+2,GOLD);
        g.fill(px-2,py-2,px-1,py+size+2,GOLD);g.fill(px+size+1,py-2,px+size+2,py+size+2,GOLD);
        g.fill(px+size-6,py+2,px+size-2,py+6,0xFF140E09);
        g.fill(px+size-5,py+3,px+size-3,py+5,GOLD);
    }
    private void cipherPeg(GuiGraphics g,int px,int py,int col){
        g.fill(px,py,px+7,py+7,0xFF140E09);
        g.fill(px+1,py+1,px+6,py+6,col);
    }
    private void gemTrial(GuiGraphics g){
        int len=Math.max(1,t.gemLen);
        int tries=t.cipherAttempts(), hints=t.cipherHints();
        int size=24, pitch=28, rowH=30;
        int left=x+20, top=y+42;
        int maxScroll=Math.max(0,tries-GEM_HIST_ROWS);
        if(gemScroll>maxScroll)gemScroll=maxScroll;
        int end=tries-gemScroll, start=Math.max(0,end-GEM_HIST_ROWS);
        text(g,20,26,"猜测记录 · 共 "+tries+" 次",GOLD);
        if(maxScroll>0)text(g,168,26,"滚轮翻页",DIM);
        for(int r=0;r<GEM_HIST_ROWS;r++){
            int idx=start+r;
            int ry=top+r*rowH;
            if(idx<end){
                int packed=t.gemTries[idx];
                for(int i=0;i<len;i++)cipherTile(g,left+i*pitch,ry,size,Trial.cipherAt(packed,i));
                int ex=idx<t.gemExact.length?t.gemExact[idx]:0;
                int pa=idx<t.gemPartial.length?t.gemPartial[idx]:0;
                int bx=left+len*pitch+12, by=ry+3;
                for(int p=0;p<4;p++){
                    int col=p<ex?GOLD:(p<ex+pa?CIPHER_SILVER:0xFF3A3026);
                    cipherPeg(g,bx+(p%2)*10,by+(p/2)*10,col);
                }
                final int recall=idx;
                var h=new Hit(left-4,ry-2,left+len*pitch+32,size+4,()->play(Trial.CIPHER_RECALL_BASE+recall));hits.add(h);
                if(h.contains(mx,my)){
                    g.fill(left-4,ry-2,left+len*pitch+8,ry-1,GOLD);
                    g.fill(left-4,ry+size+1,left+len*pitch+8,ry+size+2,GOLD);
                }
            } else {
                for(int i=0;i<len;i++)cipherTile(g,left+i*pitch,ry,size,-1);
            }
        }
        // 当前输入行（固定位金框锁定，不可修改）
        text(g,20,198,"当前输入（金框=提示固定）",WHITE);
        int cy=y+210;
        g.fill(left-5,cy-3,left+len*pitch+8,cy+size+3,0x40FFD98A);
        g.fill(left-5,cy-3,left+len*pitch+8,cy-2,GOLD);g.fill(left-5,cy+size+2,left+len*pitch+8,cy+size+3,GOLD);
        g.fill(left-5,cy-3,left-4,cy+size+3,GOLD);g.fill(left+len*pitch+7,cy-3,left+len*pitch+8,cy+size+3,GOLD);
        for(int i=0;i<len;i++){
            int sym=t.gemGuess!=null&&i<t.gemGuess.length?t.gemGuess[i]:-1;
            if(t.cipherFixed(i))cipherTileFixed(g,left+i*pitch,cy,size,sym);
            else cipherTile(g,left+i*pitch,cy,size,sym);
        }
        text(g,20,264,"点击历史行回填 · 滚轮翻看历史",DIM);

        int rx=266; // 右侧面板：用相对坐标交给 text/button（内部会再加 x/y）
        text(g,rx,26,"嵌灵 · 解纹",GOLD);
        text(g,rx,42,"猜出 4 位灵纹（5 选 1，可重复）",WHITE);
        text(g,rx,55,"金点=全对 · 银点=错位",DIM);
        int fitPct=Math.round(t.gemScale()*100);
        text(g,rx,70,"已猜 "+tries+" 次 · 契合 "+fitPct+"%",fitPct>=100?OK:GOLD);
        if(t.feedback!=null&&!t.feedback.isEmpty())
            text(g,rx,84,font.plainSubstrByWidth(t.feedback,182),t.feedback.contains("只差")?GOLD:ACCENT);
        text(g,rx,100,"选择灵纹（点击或按 1~5）",DIM);
        for(int i=0;i<Math.min(t.gemSymbols,CIPHER_COL.length);i++){
            final int sym=i;
            int pgx=x+rx+i*34, pgy=y+110;
            var h=new Hit(pgx,pgy,32,26,()->play(sym));hits.add(h);
            boolean over=h.contains(mx,my);
            g.fill(pgx,pgy,pgx+32,pgy+26,over?BTN_LIT:BTN_LINE);
            g.fill(pgx+1,pgy+1,pgx+31,pgy+25,over?BTN_HOVER:BTN);
            cipherTile(g,pgx+4,pgy+1,24,sym);
        }
        button(g,rx,144,58,"退格",()->play(Trial.CIPHER_BACK));
        button(g,rx+62,144,58,"清空",()->play(Trial.CIPHER_CLEAR));
        button(g,rx+124,144,58,"提示 "+(len-hints),()->play(Trial.CIPHER_HINT));
        button(g,rx,166,182,"提交解纹  /  Enter",()->play(Trial.CIPHER_SUBMIT));
        button(g,rx,190,56,"退出",this::reset);
        button(g,rx+62,190,120,"跳过 · 契合 90%",this::skipGem);
        text(g,rx,216,"每用 1 次提示 -3%，最低 90%",DIM);
        text(g,rx,228,"跳过解纹 = 契合 90%",DIM);
        text(g,rx,240,"0 提示解出 = 契合 100%",DIM);
        text(g,rx,252,"H 提示 · Backspace 退格",DIM);
    }
    /** 解纹跳过：服务端直接按 90% 契合镶嵌并扣 1 颗宝石。 */
    private void skipGem(){
        if(t==null||gemSkipSent)return;
        gemSkipSent=true;
        CraftPacket.request(new Request("skip",v.kind(),v.part(),v.item(),0,0,0,0,0,0,t.seed,"",-1,.5f,.5f,1f));
    }
    /** docs/80：解纹成功后的完成界面（不立刻退出），展示本次灵纹、次数、提示次数与契合度，点击完成后才结算。 */
    private void gemDone(GuiGraphics g){
        int len=Math.max(1,t.gemLen);
        int tries=t.cipherAttempts();
        int last=tries>0&&t.gemTries!=null&&tries<=t.gemTries.length?t.gemTries[tries-1]:Trial.cipherPack(t.gemCode);
        float scale=t.gemScale();
        int pct=Math.round(scale*100);
        int left=x+24, ty=64, size=34, pitch=42;
        text(g,24,32,"解纹成功",GOLD);
        text(g,24,50,"本次灵纹",WHITE);
        for(int i=0;i<len;i++)cipherTile(g,left+i*pitch,y+ty,size,Trial.cipherAt(last,i));
        for(int p=0;p<len;p++)cipherPeg(g,left+26+p*12,y+ty+size+12,GOLD);
        text(g,24,ty+size+34,"全对 "+len+" · 已猜 "+tries+" 次",WHITE);
        text(g,24,ty+size+48,"使用提示 "+t.cipherHints()+" 次",t.cipherHints()>0?ACCENT:DIM);
        int rx=266;
        text(g,rx,30,"镶嵌结果",GOLD);
        text(g,rx,52,"契合度 "+pct+"%",pct>=100?OK:GOLD);
        text(g,rx,68,"宝石属性 ×"+String.format(Locale.ROOT,"%.2f",scale),WHITE);
        text(g,rx,90,"0 提示解出可保持 100%",DIM);
        text(g,rx,102,"每用 1 次提示 -3%",DIM);
        text(g,rx,116,"确认后消耗 1 颗宝石并镶嵌",DIM);
        button(g,60,252,340,"完成 · 镶嵌宝石",this::finishTrial);
    }
    /** 符文/解纹完成界面点「完成」：发 finish 请求，服务端此刻才扣材料/写成品并返回结果。 */
    private void finishTrial(){
        if(t==null||finishSent)return;
        finishSent=true;
        CraftPacket.request(new Request("finish",v.kind(),v.part(),v.item(),0,0,0,0,0,0,t.seed,"",-1,.5f,.5f,1f));
    }

    private void polishTrial(GuiGraphics g){
        if(!previewLoaded||preview==null){preview=ClientWorkbenchUI.craftPartPreview(v.part());previewLoaded=true;}
        text(g,12,28,"方向："+PolishState.DIR_NAMES[Math.max(0,Math.min(3,t.point))],GOLD);
        int ly=44;
        String phaseTxt=switch(t.polishPhase){
            case 0->"修理瑕疵 "+t.next+"/"+t.pKind.length;
            case 1->"上油";
            case 2->"擦亮";
            default->"完成";
        };
        text(g,12,ly,phaseTxt,WHITE);ly+=16;
        text(g,12,ly,t.polishMode==0?"首次清理 · 无需打磨度":"提升打磨 · 需打磨度满 100%",ACCENT);
        int fy=96;
        for(var line:font.split(Component.literal(t.feedback),134)){g.drawString(font,line,x+12,y+fy,OK,false);fy+=11;}
        boolean finished=t.done||t.polishPhase>=3;
        if(!finished){
            if(t.polishPhase==0)text(g,12,220,"左键点击光点使用当前工具",DIM);
            else if(t.polishPhase==1)text(g,12,220,"按住左键拖动涂抹抛光油",DIM);
            else text(g,12,220,"按住左键拖动擦净泡沫",DIM);
        }
        if(!finished)text(g,12,232,"右键拖动旋转 · 滚轮缩放",DIM);

        pvX=x+162;pvY=y+38;pvSize=150;
        g.fill(pvX-1,pvY-1,pvX+pvSize+1,pvY+pvSize+1,LINE);
        g.fill(pvX,pvY,pvX+pvSize,pvY+pvSize,0xFFD6CBB3);
        renderPreview(g);
        if(t.polishPhase>=1 && t.polishPhase<=2){
            syncFoamPhase();
            g.enableScissor(pvX,pvY,pvX+pvSize,pvY+pvSize);
            g.pose().pushPose();
            g.pose().translate(0f,0f,250f);
            drawFoam(g);
            // 左上角与鼠标图标始终显示「当前选中的工具」，不再按阶段自动换成抹布
            int need=t.polishPhase==1?PolishTools.OIL:PolishTools.CLOTH;
            int icon=polishTool==PolishTools.OIL||polishTool==PolishTools.CLOTH?polishTool:need;
            drawToolIcon(g,icon,pvX+4,pvY+4);
            if(foamDragging){
                int ix=(int)clamp(mx-8,pvX+2,pvX+pvSize-18),iy=(int)clamp(my-8,pvY+2,pvY+pvSize-18);
                drawToolIcon(g,icon,ix,iy);
            }
            g.pose().popPose();
            g.disableScissor();
        }
        String cap=finished?"":t.polishPhase==1?("已涂抹 "+Math.round(foamRatio()*100)+"%")
                :t.polishPhase==2?("泡沫剩余 "+Math.round(foamRatio()*100)+"%")
                :"";
        String capTxt=preview==null?"三维预览不可用":cap;
        if(!capTxt.isEmpty())text(g,pvX-x,pvY-y+pvSize+4,capTxt,DIM);

        drawPolishTools(g,320);
        button(g,9,270,146,"放弃并重选",this::reset);
        button(g,165,270,146,"保存并返回",this::onClose);
        // 光点与悬停文字必须在 3D 预览和全部面板控件之后绘制，抬高 z 层并裁剪在预览窗口内
        g.pose().pushPose();
        g.pose().translate(0f,0f,260f);
        g.enableScissor(pvX,pvY,pvX+pvSize,pvY+pvSize);
        drawPolishRings(g);
        g.disableScissor();
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ 铭文：16×16 自定义纹饰 + 部件表面拖动定位

    /** 难度按钮文字：普通/困难/极限 + 当前难度棋盘边长 + 品质上限。 */
    private String difficultyLabel(){
        int d=Math.max(0,Math.min(2,difficulty));
        int n=Math.clamp(r.runeMazeBase+r.runeMazeStep*d,5,19);
        return new String[]{"普通","困难","极限"}[d]+" "+n+"×"+n+" · 上限 "+r.caps[d];
    }
    private void runeEditor(GuiGraphics g){
        if(!previewLoaded){preview=ClientWorkbenchUI.craftPartPreview(v.part());previewLoaded=true;}
        // 左：16×16 绘制画布
        gridX=x+14;gridY=y+30;
        int size=RunePattern.GRID*GRID_PX;
        g.fill(gridX-1,gridY-1,gridX+size+1,gridY+size+1,LINE);
        g.fill(gridX,gridY,gridX+size,gridY+size,INPUT);
        for(int cy=0;cy<RunePattern.GRID;cy++){
            for(int cx=0;cx<RunePattern.GRID;cx++){
                int c=RunePattern.colorOf(art[cy*RunePattern.GRID+cx]);
                if(c==0)continue;
                int ax=gridX+cx*GRID_PX,ay=gridY+cy*GRID_PX;
                g.fill(ax,ay,ax+GRID_PX,ay+GRID_PX,c);
            }
        }
        for(int i=1;i<RunePattern.GRID;i++){
            g.fill(gridX+i*GRID_PX,gridY,gridX+i*GRID_PX+1,gridY+size,0x339A6E32);
            g.fill(gridX,gridY+i*GRID_PX,gridX+size,gridY+i*GRID_PX+1,0x339A6E32);
        }
        if(inGrid(mx,my)){
            int hx=(int)((mx-gridX)/GRID_PX),hy=(int)((my-gridY)/GRID_PX);
            int ax=gridX+hx*GRID_PX,ay=gridY+hy*GRID_PX;
            g.fill(ax,ay,ax+GRID_PX,ay+1,BTN_LIT);g.fill(ax,ay+GRID_PX-1,ax+GRID_PX,ay+GRID_PX,BTN_LIT);
            g.fill(ax,ay,ax+1,ay+GRID_PX,BTN_LIT);g.fill(ax+GRID_PX-1,ay,ax+GRID_PX,ay+GRID_PX,BTN_LIT);
        }
        // 调色盘 15 色：严格按 RunePattern.PALETTE 配置顺序排布（5 列×3 行，前 10 色与建模页「外观颜色」同序同列）
        for(int i=0;i<RunePattern.PALETTE.length;i++){
            int sx=gridX+(i%5)*28,sy=gridY+size+10+(i/5)*18;
            int idx=i+1;boolean sel=brush==idx;boolean over=mx>=sx&&mx<sx+24&&my>=sy&&my<sy+14;
            g.fill(sx,sy,sx+24,sy+14,sel?BTN_LIT:(over?BTN_LINE:LINE));
            g.fill(sx+2,sy+2,sx+22,sy+12,RunePattern.PALETTE[i]);
            hits.add(new Hit(sx,sy,24,14,()->brush=idx));
        }
        button(g,14,222,58,"橡皮",()->brush=0);
        button(g,76,222,58,"清空",()->Arrays.fill(art,0));
        text(g,140,227,brush==0?"当前：橡皮":"当前：颜色 "+brush,brush==0?GOLD:ACCENT);
        center(g,241,"左键绘制 · 右键擦除",DIM);

        // 中：部件三维预览（可在部件表面自由拖动定位，纹饰半透明缓慢闪烁模拟显示）
        pvX=x+174;pvY=y+30;pvSize=PREVIEW_SIZE;
        g.fill(pvX-1,pvY-1,pvX+pvSize+1,pvY+pvSize+1,LINE);
        g.fill(pvX,pvY,pvX+pvSize,pvY+pvSize,0xFFD6CBB3);
        renderPreview(g);
        text(g,pvX-x,pvY-y+pvSize+5,"面 "+(face+1)+" / "+Math.max(1,v.faces())+" · "+Math.round(previewZoom*100)+"%",WHITE);
        text(g,pvX-x,pvY-y+pvSize+17,preview==null?"三维预览不可用":"左键拖动定位 · 滚轮缩放 · 右键拖动旋转",DIM);

        // 右：符文模板、铭文槽与笔墨需求
        var rune=r.runes[slot];
        button(g,332,30,120,rune.name()+" · 切换",()->slot=(slot+1)%r.runes.length);
        int slotCount=part==null?1:RuneTuning.runeSlots(part);
        int lineY=54;
        if(slotCount>1){
            button(g,332,50,120,"铭文槽 "+(runeSlot+1)+"/"+slotCount+" · 切换",()->selectRuneSlot((runeSlot+1)%slotCount));
            lineY=72;
        }
        text(g,333,lineY,"模板 "+name(rune.template())+"（保留）",GOLD);lineY+=14;
        text(g,333,lineY,"消耗 "+name(rune.cost())+" ×"+rune.amount(),WHITE);lineY+=14;
        String eff=rune.effect().isEmpty()?"最高减重 "+Math.round(100*rune.weight())+"%":Component.translatable("enchantment."+rune.effect().replace(':','.')).getString()+" · 最高 "+rune.level()+" 级";
        for(var s:font.split(Component.literal(eff),116)){g.drawString(font,s,x+333,y+lineY,ACCENT,false);lineY+=11;}
        lineY+=4;
        for(var s:font.split(Component.literal("再次镌刻会覆盖原铭文 · 金部件可刻 2 枚"),116)){g.drawString(font,s,x+333,y+lineY,WHITE,false);lineY+=11;}
        int extra=RuneTuning.extraRuneLevels(allParts);
        text(g,333,lineY,"金纹增幅 +"+extra+" 级",extra>0?GOLD:DIM);lineY+=12;
        // 当前难度上限对应的笔墨需求与成功率预览
        int previewBase=runeBaseLevel(rune,r.caps[RUNE_TIER]);
        int previewLevel=Math.max(1,previewBase+extra);
        int reqInk=RuneTuning.inkGradeForLevel(previewLevel);
        int penCost=RuneTuning.penDurabilityCost(previewLevel);
        int bestPen=bestPenGrade(penCost);
        int inkHave=inkOwned(reqInk);
        text(g,333,lineY,"墨 "+RuneTuning.inkDisplayName(reqInk)+" 持"+inkHave,inkHave>0?OK:DANGER);lineY+=11;
        String penTxt="笔 -"+penCost+"耐 "+(bestPen<0?"无可用笔":Math.round(RuneTuning.successChance(bestPen,reqInk)*100)+"%");
        text(g,333,lineY,penTxt,bestPen<0?DANGER:OK);lineY+=12;

        int faceBtnY=Math.max(lineY+4,132);
        button(g,332,faceBtnY,120,"切换面 "+(face+1)+" / "+Math.max(1,v.faces()),this::cycleFace);
        // 铭文大小调节（0.4~1.8 倍）
        int sizeY=faceBtnY+21;
        text(g,332,sizeY,"大小 "+Math.round(runeSize*100)+"%",WHITE);
        button(g,402,sizeY-3,22,"-",()->adjustRuneSize(-0.1f));
        button(g,428,sizeY-3,22,"+",()->adjustRuneSize(0.1f));

        // 底部：挑战方式（docs/75 起灵纹迷宫只保留单一 11×11「永久迷雾 · 逐个显现符眼」模式，不再循环难度）
        int runeN=Math.clamp(r.runeMazeBase+r.runeMazeStep*RUNE_TIER,5,19);
        labelBox(g,9,252,146,"灵纹迷宫 "+runeN+"×"+runeN+" · 迷雾");
        button(g,161,252,146,"开始挑战",()->begin(0));
        button(g,313,252,138,"保底跳过 · 固定 "+r.guarantee,()->begin(1));
        button(g,9,274,146,name(r.expert)+" ×1 · "+r.expertQuality,()->begin(2));
        button(g,161,274,146,name(r.master)+" ×1 · "+r.masterQuality,()->begin(3));
        text(g,317,279,"按住 Shift 查看材料",DIM);
    }

    /** 当前难度上限下该符文能达到的基础等级（与 CraftServer.runeBaseLevel 一致）。 */
    private static int runeBaseLevel(com.morrow.glorymod.craft.Rules.Rune rune,float q){
        return q<rune.threshold()?0:Math.max(1,(int)Math.floor(q*rune.level()));
    }

    /** 切换到指定铭文槽并载入该槽已保存的纹饰/位置/大小；空槽则清空画布。 */
    private void selectRuneSlot(int target){
        if(part==null)return;
        int slots=RuneTuning.runeSlots(part);
        runeSlot=Math.max(0,Math.min(slots-1,target));
        Finish pf=part.finish();
        if(pf.hasRune(runeSlot) && pf.faceAt(runeSlot)>=0 && !pf.artAt(runeSlot).isEmpty()){
            System.arraycopy(RunePattern.decode(pf.artAt(runeSlot)),0,art,0,RunePattern.CELLS);
            face=Math.max(0,Math.min(Math.max(0,v.faces()-1),pf.faceAt(runeSlot)));
            posU=clamp(pf.uAt(runeSlot),0f,1f);posV=clamp(pf.vAt(runeSlot),0f,1f);
            runeSize=Finish.clampRuneSize(pf.sizeAt(runeSlot));
        }else{
            Arrays.fill(art,0);
            face=Math.max(0,Math.min(face,Math.max(0,v.faces()-1)));
            posU=.5f;posV=.5f;runeSize=1f;
        }
    }

    private static int penGradeOf(ItemStack st,int cost){
        if(st==null||st.isEmpty())return -1;
        var key=BuiltInRegistries.ITEM.getKey(st.getItem());
        int g=key==null?-1:RuneTuning.penGradeByPath(key.getPath());
        if(g<0)return -1;
        if(st.getMaxDamage()<=0||st.getDamageValue()+cost>st.getMaxDamage())return -1;
        return g;
    }

    private int bestPenGrade(int cost){
        if(minecraft==null||minecraft.player==null)return -1;
        int best=-1;
        for(ItemStack st:minecraft.player.getInventory().items)best=Math.max(best,penGradeOf(st,cost));
        for(ItemStack st:minecraft.player.getInventory().offhand)best=Math.max(best,penGradeOf(st,cost));
        return best;
    }

    private int inkOwned(int minGrade){
        if(minecraft==null||minecraft.player==null)return 0;
        int n=0;
        for(ItemStack st:minecraft.player.getInventory().items)n+=inkCountOf(st,minGrade);
        for(ItemStack st:minecraft.player.getInventory().offhand)n+=inkCountOf(st,minGrade);
        return n;
    }

    private static int inkCountOf(ItemStack st,int minGrade){
        if(st==null||st.isEmpty())return 0;
        var key=BuiltInRegistries.ITEM.getKey(st.getItem());
        int g=key==null?-1:RuneTuning.inkGradeByPath(key.getPath());
        return g>=minGrade?st.getCount():0;
    }

    /** 预览基准旋转（正面朝向相机略偏 3/4 视角）。 */
    private static Quaternionf baseRotation(){
        return new Quaternionf().rotationYXZ((float)Math.toRadians(-18.0),(float)Math.toRadians(35.0),0f);
    }

    /** 切换纹饰所在面，并把预览转到该面朝外，便于在背面等不可见面刻纹饰。 */
    private void cycleFace(){
        if(preview==null)return;
        int n=preview.mesh().faces().size();
        if(n<=0)return;
        setFace((face+1)%n);
    }

    private void setFace(int target){
        if(preview==null)return;
        var faces=preview.mesh().faces();
        if(target<0||target>=faces.size())return;
        face=target;
        alignPreviewToFace();
        posU=clamp(posU,0f,1f);
        posV=clamp(posV,0f,1f);
    }

    private void alignPreviewToFace(){
        if(preview==null||face<0||face>=preview.mesh().faces().size())return;
        var n=com.morrow.glorymod.geometry.MeshOps.faceNormal(preview.mesh(),preview.mesh().faces().get(face));
        previewRot.set(baseRotation());
        if(n!=null)previewRot.mul(new Quaternionf().rotationTo(new Vector3f(n),new Vector3f(0f,0f,1f)));
    }

    private void renderPreview(GuiGraphics g){
        renderPreview(g,preview);
    }

    private void renderPreview(GuiGraphics g,ClientWorkbenchUI.CraftPartPreview pv){
        if(pv==null)return;
        BakedPartMesh baked=pv.baked();PartMeshData mesh=pv.mesh();
        if(baked==null||mesh==null||baked.quads().isEmpty())return;
        float[] b=mesh.bounds();
        float cx=(b[0]+b[3])/2f,cy=(b[1]+b[4])/2f,cz=(b[2]+b[5])/2f;
        float span=Math.max(1e-4f,Math.max(b[3]-b[0],Math.max(b[4]-b[1],b[5]-b[2])));
        float scale=pvSize*0.68f/span*previewZoom;
        PoseStack pose=g.pose();
        // 放大后部件不能画到预览框外：按预览框裁剪（裁剪窗口内的缓冲区再统一冲刷）
        g.enableScissor(pvX,pvY,pvX+pvSize,pvY+pvSize);
        pose.pushPose();
        pose.translate(pvX+pvSize/2f,pvY+pvSize/2f,160f);
        pose.scale(scale,-scale,scale);
        pose.mulPose(previewRot);
        pose.translate(-cx,-cy,-cz);
        MultiBufferSource.BufferSource buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        PartMeshRenderer.drawMesh(pose,buffers,baked,pv.looks(),0xF000F0,OverlayTexture.NO_OVERLAY,false);
        // 先冲刷原有部件图层，再画附加图层：瑕疵/光泽/铭文/宝石始终在原层之上
        buffers.endBatch();
        // 瑕疵只在打磨页面显示（docs/54-A2-v3），武器本体/其他页面不渲染；抛光光泽层作用在已抛光部件
        if(part!=null){
            if(v.kind().equals("polish")){
                var vis=visiblePolishSpots();
                if(!vis.isEmpty())PartMeshRenderer.blemishSpotsLayer(pose,buffers,mesh,vis,0xF000F0);
            }
            PartMeshRenderer.glossLayer(pose,buffers,mesh,part,0xF000F0);
        }
        if(runeEditorMode()){
            // 金部件双铭文槽：预览里保留另一槽已刻的铭文，再叠加当前正在编辑的纹饰
            if(part!=null){
                Finish pf=part.finish();
                int other=1-runeSlot;
                if(RuneTuning.runeSlots(part)>other && pf.hasRune(other) && pf.faceAt(other)>=0 && !pf.artAt(other).isEmpty()){
                    PartMeshRenderer.runeLayer(pose,buffers,mesh,pf.faceAt(other),pf.uAt(other),pf.vAt(other),pf.artAt(other),0xF000F0,pf.glow(),pulse(),pf.sizeAt(other));
                }
            }
            String enc=RunePattern.encode(art);
            if(!enc.isEmpty())PartMeshRenderer.runeLayer(pose,buffers,mesh,face,posU,posV,enc,0xF000F0,true,pulse(),runeSize);
        }else if(gemEditorMode() && part!=null){
            // 部件已有铭文照常显示；宝石图层用候选宝石替换/追加当前槽位，实时预览 3D 模型贴合效果
            PartMeshRenderer.runeLayer(pose,buffers,mesh,part,0xF000F0);
            GemInlay cand=previewGem();
            List<GemInlay> shown=new ArrayList<>(part.gems());
            if(cand!=null){
                if(slot<shown.size())shown.set(slot,cand); else shown.add(cand);
            }
            PartMeshRenderer.gemLayer(pose,buffers,mesh,shown,part.finish().sparkle(),0xF000F0);
        }
        buffers.endBatch();
        pose.popPose();
        g.disableScissor();
    }

    /** 按难度读取 Rules 里的灵纹迷宫 [普通,困难,极限] 配置数组（越界/空安全）。 */
    private static boolean flag(boolean[] a,int i){return a!=null&&i>=0&&i<a.length&&a[i];}
    private static int at(int[] a,int i){return at(a,i,0);}
    private static int at(int[] a,int i,int def){return a!=null&&i>=0&&i<a.length?a[i]:def;}
    /** 迷雾视野（docs/75）：按 Trial.explored 位图渲染——曾照亮过的格子永久可见（退一步/重刻都不清除）；未探索区不绘制。 */
    private static boolean[] runeVisible(Trial t,int radius,int n){
        boolean[] vis=new boolean[n*n];
        long[] bits=t.exploredBits(radius);
        for(int i=0;i<vis.length&&(i>>6)<bits.length;i++)vis[i]=(bits[i>>6]&(1L<<(i&63)))!=0;
        return vis;
    }
    private static float pulse(){
        return PartMeshRenderer.defaultPulse(System.currentTimeMillis());
    }

    private boolean inGrid(double a,double b){
        return a>=gridX&&a<gridX+RunePattern.GRID*GRID_PX&&b>=gridY&&b<gridY+RunePattern.GRID*GRID_PX;
    }

    private void paintAt(double a,double b,int color){
        int cx=Math.max(0,Math.min(RunePattern.GRID-1,(int)Math.floor((a-gridX)/GRID_PX)));
        int cy=Math.max(0,Math.min(RunePattern.GRID-1,(int)Math.floor((b-gridY)/GRID_PX)));
        int idx=cy*RunePattern.GRID+cx;
        if(lastCell>=0&&lastCell!=idx){
            int x0=lastCell%RunePattern.GRID,y0=lastCell/RunePattern.GRID;
            int dx=Math.abs(cx-x0),dy=Math.abs(cy-y0),sx=x0<cx?1:-1,sy=y0<cy?1:-1,err=dx-dy;
            while(true){
                art[y0*RunePattern.GRID+x0]=color;
                if(x0==cx&&y0==cy)break;
                int e2=err*2;
                if(e2>-dy){err-=dy;x0+=sx;}
                if(e2<dx){err+=dx;y0+=sy;}
            }
        }else{
            art[idx]=color;
        }
        lastCell=idx;
    }

    /** 三维预览命中：取屏幕投影后最近（深度最大）的面，并换算为面内归一化中心 (posU,posV)。 */
    private void pickOnPreview(double mX,double mY){
        if(preview==null||pvSize<=0)return;
        PartMeshData mesh=preview.mesh();
        float[] b=mesh.bounds();
        Vector3f c=new Vector3f((b[0]+b[3])/2f,(b[1]+b[4])/2f,(b[2]+b[5])/2f);
        float span=Math.max(1e-4f,Math.max(b[3]-b[0],Math.max(b[4]-b[1],b[5]-b[2])));
        float s=pvSize*0.68f/span*previewZoom;
        Quaternionf rot=previewRot;
        float cx=pvX+pvSize/2f,cy=pvY+pvSize/2f;
        float bestZ=-1e9f;int bestFace=-1;float bestA=.5f,bestB=.5f;
        for(int fi=0;fi<mesh.faces().size();fi++){
            var f=mesh.faces().get(fi);var ids=f.indices();if(ids.size()<3)continue;
            int[] vi={ids.get(0),ids.get(1),ids.get(2),ids.get(Math.min(3,ids.size()-1))};
            float[] sx=new float[4],sy=new float[4],zz=new float[4];
            for(int i=0;i<4;i++){
                Vector3f q=new Vector3f(mesh.vertices().get(vi[i])).sub(c).rotate(rot).mul(s);
                sx[i]=cx+q.x;sy[i]=cy-q.y;zz[i]=q.z;
            }
            for(int tri=0;tri<2;tri++){
                int i1=tri==0?1:2,i2=tri==0?2:3;
                double area=(sx[i1]-sx[0])*(sy[i2]-sy[0])-(sx[i2]-sx[0])*(sy[i1]-sy[0]);
                if(Math.abs(area)<1e-4)continue;
                double w1=((mX-sx[0])*(sy[i2]-sy[0])-(sx[i2]-sx[0])*(mY-sy[0]))/area;
                double w2=((sx[i1]-sx[0])*(mY-sy[0])-(mX-sx[0])*(sy[i1]-sy[0]))/area;
                double w0=1-w1-w2;
                if(w0<-0.002||w1<-0.002||w2<-0.002)continue;
                float z=(float)(w0*zz[0]+w1*zz[i1]+w2*zz[i2]);
                if(z<=bestZ)continue;
                float aq,bq;
                if(tri==0){aq=(float)(w1+w2);bq=(float)w2;}
                else{aq=(float)w1;bq=(float)(w1+w2);}
                bestZ=z;bestFace=fi;bestA=aq;bestB=bq;
            }
        }
        if(bestFace>=0){
            face=bestFace;
            posU=clamp(bestA,0f,1f);
            posV=clamp(bestB,0f,1f);
        }
    }

    private static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}

    private void game(GuiGraphics g){
        if(polishTrialMode()){polishTrial(g);return;}
        int ms=elapsed();
        if(t.done&&t.kind.equals("gem")){gemDone(g);return;}
        if(t.done&&!t.kind.equals("rune")){center(g,90,"等待校验…",GOLD);return;}
        switch(t.kind){
            case "gem" -> {gemTrial(g);return;}
            case "forge" -> {
                String phase=(t.extraGroups>0&&t.steps>=t.baseHits)?"追加锤 ":"";
                center(g,34,phase+"第 "+(t.steps+1)+" / "+t.hits+" 锤   "+t.feedback,GOLD);
                double a=t.swing(ms,r);int pos=(int)(110*a);
                for(int i=0;i<=32;i++){int cx=x+150+pos*i/32,cy=y+53+(int)(Math.sqrt(1-a*a*.74)*36*i/32);g.fill(cx-2,cy,cx+3,cy+3,0xFFD9B77E);}
                g.fill(x+39,y+99,x+262,y+115,DANGER_DEEP);int w=(int)(110*r.good*t.window(r)),p=(int)(110*r.perfect*t.window(r));g.fill(x+150-w,y+99,x+151+w,y+115,BTN_LINE);g.fill(x+150-p,y+99,x+151+p,y+115,OK);g.fill(x+148+pos,y+94,x+153+pos,y+120,WHITE);
                button(g,60,136,180,"锤击  /  空格",()->play(0));center(g,164,"绿色完美 · 铜色良好 · 深红失误",DIM);
            }
            case "rune" -> {
                // 灵纹迷宫（docs/59 v2 + docs/67 传送阵 + docs/75 单档 11×11 永久迷雾 / 逐个显现符眼）：墙位掩码迷宫，入口在左、出口在右。
                // docs/76 版式：棋盘放大到 11×22=242px（占满左栏高度，格 19→22px），符眼/传送字母/封印数字同步放大。
                int n=Math.max(1,t.cols);
                int dd=Math.max(0,Math.min(2,t.difficulty));
                int cs=Math.max(8,Math.min(22,242/n)), size=n*cs;
                int left=x+10+(244-size)/2, top=y+26+(242-size)/2;
                int floorCol=0xFF2C2117, wallCol=0xFFB0803C, trailLine=0xFFE7C07A;
                int fog=Math.max(0,Math.min(4,at(r.runeFogRadius,dd)));
                if("mist".equals(t.affix))fog=Math.max(1,fog); // 词缀「迷雾」（docs/71）
                boolean[] vis=fog>0?runeVisible(t,fog,n):null;
                int iceCount=0, gateCount=0;
                for(int i=0;i<t.grid.length;i++){
                    if(t.grid[i]==Trial.ICE)iceCount++;
                    if(t.gateNeedAt(i)>0)gateCount++;
                }
                g.fill(left-5,top-5,left+size+5,top+size+5,0xFF0F0A06);
                g.fill(left-3,top-3,left+size+3,top+size+3,FRAME);
                g.fill(left,top,left+size,top+size,floorCol);
                // 未探明格（docs/75 迷雾）：暗色棋盘纹理——格子位置看得见、内容不可见，整块棋盘不再是一片空白
                if(vis!=null){
                    for(int i=0;i<t.grid.length;i++){
                        if(vis[i])continue;
                        int a=left+i%n*cs, b=top+i/n*cs;
                        g.fill(a,b,a+cs,b+cs,(((i%n)+(i/n))&1)==0?0xFF231910:0xFF281D13);
                    }
                }
                int[] trail=t.trail==null?new int[0]:t.trail;
                int trailLen=Math.min(t.trailLen,trail.length);
                boolean[] used=new boolean[t.grid.length];
                for(int i=0;i<trailLen;i++)used[trail[i]]=true;
                // 迷雾（docs/70）：只显示已刻路径周围 fog 格内的地板/冰面；未探索区保持暗底
                for(int i=0;i<t.grid.length;i++){
                    if(vis!=null && !vis[i])continue;
                    int a=left+i%n*cs, b=top+i/n*cs;
                    if(t.gateNeedAt(i)>0){
                        // 封印格（docs/71）：未解封=暗红底+四道栅栏+需求符眼数；解封后=暗铜底
                        boolean closed=t.gateClosed(i);
                        g.fill(a+2,b+2,a+cs-2,b+cs-2,closed?GATE_CLOSED:GATE_OPEN);
                        if(closed){
                            int q=Math.max(2,cs/4);
                            g.fill(a+q,b+2,a+q+2,b+cs-2,GATE_EDGE);g.fill(a+cs-q-2,b+2,a+cs-q,b+cs-2,GATE_EDGE);
                            g.fill(a+2,b+q,a+cs-2,b+q+2,GATE_EDGE);g.fill(a+2,b+cs-q-2,a+cs-2,b+cs-q,GATE_EDGE);
                            int md=Math.min(cs-6,18);
                            runeDigit(g,t.gateNeedAt(i),a+cs/2,b+cs/2,md>=15?3:md>=9?2:1,WHITE);
                        } else if(used[i]){
                            g.fill(a+1,b+1,a+cs-1,b+cs-1,CELL_HOVER);
                        }
                    } else if(t.grid[i]==Trial.ICE){
                        g.fill(a+2,b+2,a+cs-2,b+cs-2,used[i]?ICE_USED:ICE_FLOOR);
                        g.fill(a+4,b+4,a+cs-4,b+5,ICE_EDGE);g.fill(a+4,b+cs-5,a+cs-4,b+cs-4,ICE_EDGE);
                    } else if(used[i]){
                        g.fill(a+1,b+1,a+cs-1,b+cs-1,CELL);
                    }
                }
                // 已刻路径中心连线
                int lt=Math.max(3,cs/5);
                for(int i=1;i<trailLen;i++){
                    int a=trail[i-1], b=trail[i];
                    int ax=left+a%n*cs+cs/2, ay=top+a/n*cs+cs/2, bx=left+b%n*cs+cs/2, by=top+b/n*cs+cs/2;
                    if(ay==by)g.fill(Math.min(ax,bx),ay-lt/2,Math.max(ax,bx)+1,ay-lt/2+lt,trailLine);
                    else g.fill(ax-lt/2,Math.min(ay,by),ax-lt/2+lt,Math.max(ay,by)+1,trailLine);
                }
                // 传送阵（docs/67）：A/B/C/D 方块；激活=亮青底+深色字母，已用/单向出口端=暗灰，锁定未激活=暗底细框
                int portalCount=t.portalCount();
                boolean portalsLocked=t.portalLockedNow();
                for(int pair=0;pair<portalCount;pair++){
                    int pa=t.portals[pair*2], pb=t.portals[pair*2+1];
                    boolean oneWay=t.portalOneWay!=null && pair<t.portalOneWay.length && t.portalOneWay[pair];
                    for(int end=0;end<2;end++){
                        int cell=end==0?pa:pb;
                        if(cell<0||cell>=t.grid.length)continue;
                        if(vis!=null && !vis[cell])continue;
                        int gx=left+cell%n*cs, gy=top+cell/n*cs;
                        boolean inert=oneWay&&end==1;
                        boolean usedHere=used[cell]||(!oneWay&&used[end==0?pb:pa]);
                        int m=Math.max(2,cs/9);
                        int ls=Math.max(1,(cs-6)/5);
                        if(usedHere||inert){
                            g.fill(gx+m,gy+m,gx+cs-m,gy+cs-m,PORTAL_DIM);
                            runeLetter(g,'A'+pair*2+end,gx+cs/2,gy+cs/2,ls,DIM);
                        } else if(portalsLocked){
                            g.fill(gx+m,gy+m,gx+cs-m,gy+cs-m,INPUT);
                            g.fill(gx+m,gy+m,gx+cs-m,gy+m+1,PORTAL_DIM);g.fill(gx+m,gy+cs-m-1,gx+cs-m,gy+cs-m,PORTAL_DIM);
                            g.fill(gx+m,gy+m,gx+m+1,gy+cs-m,PORTAL_DIM);g.fill(gx+cs-m-1,gy+m,gx+cs-m,gy+cs-m,PORTAL_DIM);
                            runeLetter(g,'A'+pair*2+end,gx+cs/2,gy+cs/2,ls,DIM);
                        } else {
                            g.fill(gx+m,gy+m,gx+cs-m,gy+cs-m,PORTAL);
                            g.fill(gx+m,gy+m,gx+cs-m,gy+m+1,PORTAL_FX);
                            runeLetter(g,'A'+pair*2+end,gx+cs/2,gy+cs/2,ls,PORTAL_INK);
                        }
                    }
                }
                // 墙线（每格四面，按位掩码画；同色叠画无碍）
                if(t.walls!=null)for(int i=0;i<t.grid.length && i<t.walls.length;i++){
                    if(vis!=null && !vis[i])continue;
                    int w=t.walls[i]; if(w==0)continue;
                    int a=left+i%n*cs, b=top+i/n*cs;
                    if((w&1)!=0)g.fill(a-1,b-1,a+cs+1,b+1,wallCol);
                    if((w&2)!=0)g.fill(a+cs-1,b-1,a+cs+1,b+cs+1,wallCol);
                    if((w&4)!=0)g.fill(a-1,b+cs-1,a+cs+1,b+cs+1,wallCol);
                    if((w&8)!=0)g.fill(a-1,b-1,a+1,b+cs+1,wallCol);
                }
                // 起点 / 出口 / 符眼 / 当前位置
                // docs/75：顺序模式逐个显现符眼——只画「已点亮 + 下一个」，未轮到的完全不画（runeNumberNextOnly=false 才保留暗点）；
                // 下一个符眼即使在迷雾里也透雾画出来当目标（已点亮的必然踩过、已在已探明区）。
                // docs/76：符眼点亮全部符眼后，出口也透雾显示并加白框，作为最后的目标提示；符号随格子放大。
                boolean numberNextOnly=flag(r.runeNumberNextOnly,dd);
                int sd=Math.max(3,cs/5), gr=Math.max(6,cs*2/5);
                for(int i=0;i<t.grid.length;i++){
                    int k=t.grid[i];
                    boolean eyeCell=k>=4 && k<Trial.ICE;
                    boolean nextEye=eyeCell && !t.freeEyeOrder && t.eyeNext(k-4);
                    boolean goalTarget=k==3 && t.eyesDone();
                    boolean hiddenEye=eyeCell && !t.freeEyeOrder && numberNextOnly && !t.eyeLit(k-4) && !nextEye;
                    if(hiddenEye)continue;
                    if(vis!=null && !vis[i] && !nextEye && !goalTarget)continue;
                    int a=left+i%n*cs, b=top+i/n*cs, cx=a+cs/2, cy=b+cs/2;
                    if(k==2){g.fill(cx-sd,cy-sd,cx+sd+1,cy+sd+1,GOLD);}
                    else if(k==3){
                        g.fill(cx-gr,cy-gr,cx+gr+1,cy+gr+1,GOLD);
                        g.fill(cx-gr+2,cy-gr+2,cx+gr-1,cy+gr-1,floorCol);
                        g.fill(cx-gr+4,cy-gr+4,cx+gr-3,cy+gr-3,GOLD);
                        if(goalTarget){
                            int f=gr+1;
                            g.fill(cx-f,cy-f,cx+f+1,cy-f+1,WHITE);g.fill(cx-f,cy+f,cx+f+1,cy+f+1,WHITE);
                            g.fill(cx-f,cy-f,cx-f+1,cy+f+1,WHITE);g.fill(cx+f,cy-f,cx+f+1,cy+f+1,WHITE);
                        }
                    } else if(eyeCell){
                        int idx=k-4;
                        boolean lit=t.eyeLit(idx);
                        int md=Math.min(cs-5,18), h=md/2;
                        if(numberNextOnly && !t.freeEyeOrder && !lit && !nextEye){
                            // 暗点模式（仅 runeNumberNextOnly=false 时）：未轮到的符眼只画暗色小菱形，不给编号/高亮
                            int s=Math.max(2,md/4);
                            g.fill(cx-s,cy-1,cx+s+1,cy+2,BTN_LINE);
                            g.fill(cx-1,cy-s,cx+2,cy+s+1,BTN_LINE);
                        } else {
                            g.fill(cx-h,cy-h,cx+h+1,cy+h+1,lit?OK:nextEye?GOLD:BTN_LINE);
                            if(nextEye){
                                g.fill(cx-h-1,cy-h-1,cx+h+2,cy-h,WHITE);g.fill(cx-h-1,cy+h+1,cx+h+2,cy+h+2,WHITE);
                                g.fill(cx-h-1,cy-h-1,cx-h,cy+h+2,WHITE);g.fill(cx+h+1,cy-h-1,cx+h+2,cy+h+2,WHITE);
                            }
                            runeDigit(g,idx+1,cx,cy,md>=15?3:md>=9?2:1,PANEL);
                        }
                    }
                    if(i==t.position){
                        g.fill(a,b,a+cs-1,b+2,WHITE);g.fill(a,b+cs-3,a+cs-1,b+cs-1,WHITE);
                        g.fill(a,b,a+2,b+cs-1,WHITE);g.fill(a+cs-3,b,a+cs-1,b+cs-1,WHITE);
                    }
                }
                // 传送光弧（docs/67）：最近一次传送后 450ms 内从 A 画一道渐隐的光线到 B，并在落点扩散一圈脉冲
                if(t.portalFxAt>0 && t.portals!=null){
                    long age=System.nanoTime()/1000000L-t.portalFxAt;
                    int from=t.portalFxFrom, to=t.portalFxTo;
                    if(age>=0 && age<450 && from>=0 && to>=0 && from<t.grid.length && to<t.grid.length){
                        int ax=left+from%n*cs+cs/2, ay=top+from/n*cs+cs/2;
                        int bx=left+to%n*cs+cs/2, by=top+to/n*cs+cs/2;
                        float k=1f-age/450f;
                        int alpha=Math.max(0,Math.min(255,(int)(235*k)));
                        int beam=(alpha<<24)|(PORTAL_FX&0xFFFFFF);
                        int stepsLen=Math.max(1,Math.max(Math.abs(bx-ax),Math.abs(by-ay)));
                        for(int i=0;i<=stepsLen;i++){
                            int px=ax+(bx-ax)*i/stepsLen, py=ay+(by-ay)*i/stepsLen;
                            g.fill(px-1,py-1,px+2,py+2,beam);
                        }
                        int rad=cs/2+(int)((1-k)*10);
                        int pac=(int)(200*k)<<24|(PORTAL_FX&0xFFFFFF);
                        g.fill(bx-rad,by-rad,bx+rad,by-rad+1,pac);g.fill(bx-rad,by+rad-1,bx+rad,by+rad,pac);
                        g.fill(bx-rad,by-rad,bx-rad+1,by+rad,pac);g.fill(bx+rad-1,by-rad,bx+rad,by+rad,pac);
                    }
                }
                // docs/80：收笔成功后先停留在完成界面（保留最终棋盘），等玩家点击「完成」再写铭文结算
                if(t.done){
                    int rx=x+266;
                    int qp=Math.round(t.quality(r)*100);
                    int carvedDone=t.carvedLength();
                    text(g,rx,30,"收笔完成",GOLD);
                    text(g,rx,50,"符眼 "+t.rows+" / "+t.rows+" 全部点亮",OK);
                    text(g,rx,68,"铭纹 "+carvedDone+" 步 · 标准 "+t.par,carvedDone<=t.par?WHITE:GOLD);
                    text(g,rx,88,"品质 "+qp+"%",qp>=Math.round(r.caps[Math.clamp(dd,0,2)]*100)?OK:GOLD);
                    text(g,rx,112,"最终路线已保留在左侧棋盘",DIM);
                    text(g,rx,126,"确认后写入铭文并消耗材料",DIM);
                    button(g,60,276,340,"完成 · 收笔",this::finishTrial);
                    return;
                }
                // 右侧信息栏（docs/74 精简；docs/76 随棋盘放大重排间距，底部留出反馈行）
                int rx=x+266;
                text(g,rx,30,"灵纹迷宫",GOLD);
                text(g,rx,48,"方向键 / WASD 落笔",WHITE);
                int py=64;
                String tail=t.eyesDone()?"出口已显现，走过去收笔":"点全后走到出口收笔";
                if(t.freeEyeOrder){
                    text(g,rx,py,"点亮全部符眼（顺序不限），",WHITE);py+=12;
                    text(g,rx,py,tail,t.eyesDone()?ACCENT:WHITE);py+=20;
                }else{
                    text(g,rx,py,"按 1→"+t.rows+" 顺序经过符眼，",WHITE);py+=12;
                    text(g,rx,py,tail,t.eyesDone()?ACCENT:WHITE);py+=20;
                }
                text(g,rx,py,"符眼  "+t.next+" / "+t.rows,t.eyesDone()?OK:GOLD);py+=16;
                int carved=t.carvedLength();
                text(g,rx,py,"铭纹  "+carved+" / 标准 "+t.par,carved<=t.par?WHITE:GOLD);py+=18;
                if(portalCount>0){
                    text(g,rx,py,portalCount>1?"传送 A↔B · C→D 单向":"传送 A↔B · 踩上即传",GOLD);py+=12;
                    if(t.portalLock){
                        boolean lockedNow=t.portalLockedNow();
                        text(g,rx,py,lockedNow?"传送阵需 "+t.portalUnlockNeed()+" 个符眼解锁":"传送阵已激活",lockedNow?ACCENT:OK);py+=12;
                    }
                }
                String affixName=Trial.affixName(t.affix);
                if(!affixName.isEmpty()){text(g,rx,py,"词缀 · "+affixName,ACCENT);py+=12;}
                String extra="";
                if(iceCount>0)extra+="冰面 "+iceCount+" ";
                if(gateCount>0)extra+="封印 "+gateCount+" ";
                if(fog>0)extra+="迷雾 "+fog+"（永久）";
                if(!extra.isBlank()){text(g,rx,py,extra.trim(),ACCENT);py+=18;}
                text(g,rx,py,"Z 退一步 · R 重刻 · 不限次",WHITE);py+=12;
                text(g,rx,py,"亮线是已刻灵纹，不能碰线",DIM);py+=12;
                if(!t.feedback.isEmpty())text(g,rx,238,font.plainSubstrByWidth("· "+t.feedback,188),ACCENT);
                button(g,16,276,208,"放弃并重选",this::reset);button(g,236,276,208,"保存并返回",this::onClose);
                return;
            }
        }
        button(g,10,194,126,"放弃并重选",this::reset);button(g,143,194,146,"保存并返回",this::onClose);
    }
}
