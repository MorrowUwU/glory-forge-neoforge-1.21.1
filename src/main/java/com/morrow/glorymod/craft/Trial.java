package com.morrow.glorymod.craft;

import java.util.*;

/** 两端使用同一套确定性规则。网络输入只有按键、格子和时间，不接受分数。 */
public final class Trial {
    public String kind,part,item;
    public int difficulty,point,slot,hits,level,steps,time,errors,next,position,rows,strokes,first=-1,last=-1;
    /** 基础锤数（复杂度决定，前 baseHits 锤计入基础品质）与追加组数（每组 extraHits 锤，单独计分并叠加超品质）。 */
    public int baseHits,extraGroups;
    /** 整器有效复杂度 C_eff（影响摆锤周期与判定窗口）。 */
    public double complexity;
    public long seed;
    public boolean extra,done,bonus,trap;
    /** 自定义铭文纹饰与贴放位置（仅 rune 试炼使用；旧版数据缺省为空/0.5）。 */
    public String art=""; public int face; public float u=0.5f,v=0.5f;
    /** 玩家可调大小倍率（铭文/宝石镶嵌试炼携带；1.0=默认）。 */
    public float size=1f;
    /** 玩家在宝石编辑页选择的形状（模型名）；空则按该宝石类型默认样式。 */
    public String model="";
    /** 打磨交互（docs/54-A2-v3）：polishMode 0=首次清瑕(免费) 1=提升打磨；pKind/pStage 与本次 session 的光点一一对应；
     *  polishPhase 0=修瑕疵 1=上油 2=擦亮 3=完成；oil/wipe 为对应阶段已完成次数。 */
    public int polishMode, polishPhase, oil, wipe;
    public int[] pKind=new int[0], pStage=new int[0];
    /** 上一次 acceptPolish 是否为「有效步骤」（正确推进进度）；失误/错工具为 false，服务端只对有效步骤扣材料。 */
    public transient boolean lastStepValid;
    /** 本次打磨是否投入了抛光粉（0/1）：把随机品质分布均值上调 polishPowderMeanBonus。 */
    public int polishCharm;
    /** 改形参数（kind=reshape，docs/60 M3）：长(Y)/宽(X)/厚(Z) 缩放与沿最长轴的锥度。 */
    public float sx=1f, sy=1f, sz=1f, taper=0f;
    public float sum,baseSum,extraSum;
    public int[] grid;
    public String feedback="";
    public static final int WIDTH=13;
    /** 兼容旧调用：hits 视为总锤数（基础锤），无复杂度与追加锤。 */
    public Trial(String kind,String part,String item,int difficulty,int point,int slot,long seed,int hits,int level,boolean extra,Rules r){
        this(kind,part,item,difficulty,point,slot,seed,hits,extra?1:0,0.0,level,extra,r);
    }
    public Trial(String kind,String part,String item,int difficulty,int point,int slot,long seed,int baseHits,int extraGroups,double complexity,int level,boolean extra,Rules r){
        this.kind=kind; this.part=part;this.item=item;this.difficulty=difficulty;this.point=point;this.slot=slot;this.seed=seed;this.level=level;this.extra=extra;
        this.baseHits=Math.max(1,baseHits);
        this.extraGroups=Math.max(0,extraGroups);
        this.complexity=Math.max(0.0,complexity);
        this.hits=this.baseHits+this.extraGroups*r.extraHits;
        rows=Math.clamp(r.mazeRows+difficulty+level/r.mazeFacesStep,3,7);
        // 宝石镶嵌已取消迷宫小游戏（编辑页确认后直接结算）；仅铭文保留灵纹路线试炼
        if(kind.equals("rune")) maze();
    }

    /** 初始化打磨交互：mode 0=首次清理永久瑕疵（免费），1=提升打磨（消耗打磨度）。kinds 为本局光点类型（与客户端光点顺序一致）。 */
    public void initPolish(int mode,int[] kinds){
        initPolish(mode,kinds,0);
    }

    /** charm=1 表示本次打磨投入了抛光粉（提升随机品质均值）。 */
    public void initPolish(int mode,int[] kinds,int charm){
        polishMode=mode; pKind=kinds==null?new int[0]:kinds.clone(); pStage=new int[pKind.length];
        // 提升打磨（mode=1）没有瑕疵修理步骤，直接进入上油阶段（docs/54 第三轮反馈）
        polishPhase=mode==1?1:0; oil=0; wipe=0; next=0; errors=0; steps=0; time=0; feedback=mode==1?"用抛光油涂抹表面":"";
        polishCharm=Math.max(0,charm); done=false;
    }

    /**
     * 打磨品质（docs/54 打磨第二版）：按开局种子生成确定性正态分布随机值 N(mean + charm×bonus, sigma)，
     * z 截断到 ±3，再夹到 [polishQualityMin, 1]。同一局两端/多次调用结果一致；无难度分级。
     */
    public float polishQuality(Rules r){
        double mean=r.polishQualityMean+(polishCharm>0?Math.max(0f,r.polishPowderMeanBonus):0.0);
        double sigma=Math.max(0.0001,r.polishQualitySigma);
        java.util.Random rnd=new java.util.Random(seed^0x9E3779B97F4A7C15L);
        double z=Math.max(-3.0,Math.min(3.0,rnd.nextGaussian()));
        return (float)Math.max(r.polishQualityMin,Math.min(1.0,mean+z*sigma));
    }

    /** 第 i 个光点所需的工序总数；越界返回 0。 */
    public int polishRequiredSteps(int i){
        if(i<0||i>=pKind.length)return 0;
        return com.morrow.glorymod.polish.PolishTools.requiredSteps(pKind[i]).length;
    }

    /** 第 i 个光点是否已完成全部所需工序（按瑕疵类型动态判断，单步划痕修完即完成）。 */
    public boolean polishSpotDone(int i){
        return i>=0&&i<pStage.length&&pStage[i]>=polishRequiredSteps(i);
    }

    public int polishSpotsLeft(){
        int left=0; for(int i=0;i<pStage.length;i++) if(!polishSpotDone(i)) left++; return left;
    }

    /** 打磨交互一次操作：tool 为工具索引(0..4)，spot 为光点下标（-1=在空处/表面涂抹）。返回 false 仅表示非法请求（不改变状态）。 */
    public boolean acceptPolish(int tool,int spot,int ms,Rules r){
        if(done || steps>=4096 || tool<0 || tool>=com.morrow.glorymod.polish.PolishTools.COUNT) return false;
        if(ms<time) return false;
        if(steps>0 && ms-time<r.minStepMs) return false;
        lastStepValid=false;
        var tools=com.morrow.glorymod.polish.PolishTools.class;
        if(polishPhase<=0){
            if(spot<0){ feedback="空处操作"; }
            else if(spot>=pKind.length) return false;
            else {
                int kind=pKind[spot];
                int[] req=com.morrow.glorymod.polish.PolishTools.requiredSteps(kind);
                int st=pStage[spot];
                if(st>=req.length){ feedback="此处已修好"; }
                else if(req[st]==tool){
                    lastStepValid=true;
                    pStage[spot]++;
                    if(pStage[spot]>=req.length){ next++; feedback=com.morrow.glorymod.polish.PolishTools.toolName(tool)+" · "+com.morrow.glorymod.polish.Blemishes.KIND_NAMES[kind]+" 已修复"; }
                    else feedback=com.morrow.glorymod.polish.PolishTools.toolName(tool)+" 处理中 · 下一步：还需细磨";
                    if(next>=pKind.length){ polishPhase=1; feedback="瑕疵已清 · 请用抛光油涂抹表面"; }
                } else {
                    feedback="工序错误";
                }
            }
        } else if(polishPhase==1){
            if(tool==com.morrow.glorymod.polish.PolishTools.OIL){
                lastStepValid=true;
                if(spot==-2){ polishPhase=2; oil=com.morrow.glorymod.polish.PolishTools.OIL_STEPS; feedback="油膜完成 · 用抹布擦亮"; }
                else { oil=Math.min(com.morrow.glorymod.polish.PolishTools.OIL_STEPS,oil+1); feedback="上油 "+oil+" / "+com.morrow.glorymod.polish.PolishTools.OIL_STEPS; }
            } else feedback="当前需用「抛光油」";
        } else if(polishPhase==2){
            if(tool==com.morrow.glorymod.polish.PolishTools.CLOTH){
                lastStepValid=true;
                if(spot==-3){ polishPhase=3; wipe=com.morrow.glorymod.polish.PolishTools.WIPE_STEPS; done=true; feedback="抛光完成"; }
                else { wipe=Math.min(com.morrow.glorymod.polish.PolishTools.WIPE_STEPS,wipe+1); feedback="擦亮 "+wipe+" / "+com.morrow.glorymod.polish.PolishTools.WIPE_STEPS; }
            } else feedback="当前需用「抹布」";
        }
        steps++; time=ms; return true;
    }
    private void shuffle(long value){Random rnd=new Random(value);for(int i=8;i>0;i--){int j=rnd.nextInt(i+1),v=grid[i];grid[i]=grid[j];grid[j]=v;}}
    // 每段都有宽的绕行路线、单格直通门和一条盲巷；末端按顺序嵌入节点。
    private void maze(){
        grid=new int[WIDTH*(4*rows-1)];Random rnd=new Random(seed);
        for(int i=0;i<rows;i++){
            int y=i*4*WIDTH, a=3+rnd.nextInt(5);
            Arrays.fill(grid,y,y+WIDTH,1);grid[y+a+1]=2;
            for(int k=0;k<=2;k++){grid[y+WIDTH*k+a]=grid[y+WIDTH*k+a+2]=1;grid[y+2*WIDTH+a+k]=1;}
            grid[y+WIDTH+(a>4?2:10)]=grid[y+2*WIDTH+(a>4?2:10)]=1;
            int end=y+(i%2==0?WIDTH-1:0);grid[end]=3+i;
            if(i<rows-1)for(int k=1;k<=3;k++)grid[end+k*WIDTH]=1;
        }
    }
    public int period(Rules r){return Math.max(r.minPeriodMs,r.periodMs-difficulty*r.periodPerTier-level*r.periodPerLevel-(int)Math.round(complexity*r.complexityPeriodMs));}
    public double swing(int ms,Rules r){return Math.sin((ms+Math.floorMod(seed+steps*331,period(r)))*2*Math.PI/period(r));}
    public double window(Rules r){return 1/(1+difficulty*r.windowPerTier+level*Math.max(0,r.hardnessFactor)+complexity*r.complexityWindowFactor);}
    public int target(Rules r){return Math.max(r.mazeMinMs,(rows*16)*r.mazeMs/(1+difficulty));}
    public boolean accept(int key,int ms,Rules r){
        if(done || ms<time || ms>3600000 || steps>=4096)return false;
        switch(kind){
            case "forge" -> {
                if(key!=0 || (steps>0 && ms-time<r.minHitMs))return false;
                double d=Math.abs(swing(ms,r))/window(r);
                feedback=d<=r.perfect?"完美":d<=r.good?"良好":"失误";
                double score=d<=r.perfect?1:d<=r.good?r.goodScore:r.missScore;
                sum+=score;
                // 基础锤：完美/良好/失误都按分数计入平均值；追加锤：单独计分（失误 0），完美 +overchargePerHit 品质
                if(steps<baseHits)baseSum+=score;
                else extraSum+=d<=r.perfect?1:d<=r.good?r.goodScore:0;
                done=steps+1==hits;
            }
            case "rune" -> {
                if(key<0||key>3||(steps>0&&ms-time<r.minStepMs))return false;
                int p=position+new int[]{-WIDTH,1,WIDTH,-1}[key];
                if(p<0||p>=grid.length||grid[p]==0||Math.abs(p%WIDTH-position%WIDTH)>1 || grid[p]>3+next || (grid[p]==2 && ms-time<r.narrowMs)){errors++;feedback="刻歪";}
                else {position=p;feedback="";if(grid[p]==3+next){next++;feedback="符文点亮";}done=next==rows;}
            }
            case "polish" -> {
                if(ms<r.previewMs||(steps>0&&ms-time<r.minPointMs))return false;
                if(key==9 && r.trap && !trap){trap=true;errors++;feedback="陷阱";}
                else if(key==10 && r.bonus && !bonus){bonus=true;shuffle(~seed);feedback="奖励 · 已重排";}
                else if(key>=0 && key<9){
                    if(grid[key]!=next+1){errors++;feedback="顺序错误";}
                    else {if(first<0)first=ms;last=ms;next++;feedback="";done=next==9;}
                }else return false;
            }
            default -> {return false;}
        }
        steps++;time=ms;return true;
    }
    public float quality(Rules r){
        if(kind.equals("forge")){
            // 基础锤平均品质（受难度上限约束，最高 1.0）+ 追加锤超品质（完美/良好按分数 × overchargePerHit，失误不计），
            // 总品质可超过 1.0，但不超过 maxQuality
            float base=baseHits<=0?0f:(float)(baseSum/baseHits);
            base=Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1f,base)));
            float over=(float)(extraSum*r.overchargePerHit);
            return Math.min(r.maxQuality,Math.max(r.floor,base+over));
        }
        // 打磨：无难度、无失误判定，品质为按种子生成的正态分布随机值（抛光粉提升均值）
        if(kind.equals("polish")) return polishQuality(r);
        float raw=switch(kind){
            case "rune" -> 1-errors*r.wallPenalty-Math.max(0,time/(float)target(r)-1)*r.slowPenalty;
            default -> 1-errors*r.trapCost+(bonus?r.reward:0)-Math.max(0,(last-first)/(8f*r.polishMs)-1)*r.slowPenalty;
        };
        return Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1,raw)));
    }
}
