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
    /** 铭文「一笔刻符」（docs/59）：cols=刻盘边长（n×n），par=标准步数（生成见证路线长度-1），goal=终点格下标，
     *  trail[0..trailLen-1]=当前已刻路径（回刀会弹出末格）。 */
    public int cols, par, goal, trailLen;
    public int[] trail=new int[0];
    /** 生成器找到的可行解路径（格下标，含起点与终点），仅供回归检查步行；不参与判定，不随网络下发。 */
    public transient int[] solution=new int[0];
    public float sum,baseSum,extraSum;
    public int[] grid;
    /** 灵纹迷宫墙位掩码：walls[cell] 的 bit d（1<<d, 0=N,1=E,2=S,3=W）为 1 表示该方向有墙；仅 rune 试炼使用。 */
    public int[] walls=new int[0];
    public String feedback="";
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
        // 宝石镶嵌已取消迷宫小游戏（编辑页确认后直接结算）；仅铭文保留「一笔刻符」试炼
        if(kind.equals("rune")) carve(r);
    }

    // ---------- 铭文 · 灵纹迷宫（docs/59 v2） ----------
    // 每格四面墙位掩码：bit d（1<<d）为 1 表示方向 d 有墙，方向 0=北,1=东,2=南,3=西。
    // grid 仍用：1=走道，2=起点（入口），3=终点（出口），4+k=第 k 个符眼；所有格都是可走格，通行只看墙。
    // 玩家从入口起笔，四方向走到相邻无墙格；按 1→2→… 顺序经过符眼，点全后走进出口收笔；旧痕不可再踩，踩回上一步=回刀。
    private static final int OPEN=1, START=2, GOAL=3, EYE=4;
    private static final int WALL_E=1<<1, WALL_W=1<<3;
    private static final int[] DX={0,1,0,-1}, DY={-1,0,1,0};
    private static final int MAZE_ATTEMPTS=32;

    /**
     * 生成灵纹迷宫（docs/59 v2）：
     * 1) 随机回溯（DFS）生成完美迷宫（n=9/11/13，全格连通、无环）；
     * 2) 按 runeBraid 比例编织死胡同（打通一堵内墙）形成回路，减少“进死路”回退成本；
     * 3) 入口在左边界随机行、出口在右边界随机行，边界留缺口；
     * 4) BFS 最短路要求长度落在 [runePathMin×n, runePathMax×n]，不满足就换种子重试（最多 24 次）；
     * 5) 符眼沿最短路等距摆放，par=最短路步数（点全符眼后再到出口的最短步数就是它）。
     */
    private void carve(Rules rules){
        int diff=Math.clamp(difficulty,0,2);
        int n=9+2*diff;
        int eyes=3+diff;
        float braid=Math.max(0f,Math.min(1f,rules.runeBraidBase+rules.runeBraidStep*diff));
        int minLen=Math.round(rules.runePathMin*n), maxLen=Math.round(rules.runePathMax*n);
        Random rnd=new Random(seed^0x9E3779B97F4A7C15L);
        int[] chosenWalls=null, chosenPath=null; int chosenStart=0, chosenGoal=0;
        for(int attempt=0;attempt<MAZE_ATTEMPTS;attempt++){
            int[] walls=perfectMaze(n,rnd);
            braidMaze(walls,n,braid,rnd);
            int sr=rnd.nextInt(n), gr=rnd.nextInt(n);
            if(sr==gr)gr=(gr+1)%n;
            int s=sr*n, g=gr*n+n-1;
            walls[s]&=~WALL_W; // 左侧入口缺口
            walls[g]&=~WALL_E; // 右侧出口缺口
            int[] path=bfsPath(walls,n,s,g);
            if(path==null)continue;
            if(chosenPath==null){chosenWalls=walls;chosenPath=path;chosenStart=s;chosenGoal=g;}
            int len=path.length-1;
            if(len>=minLen && len<=maxLen){chosenWalls=walls;chosenPath=path;chosenStart=s;chosenGoal=g;break;}
        }
        if(chosenPath==null){ // 理论兜底：一条横穿走廊
            int total=n*n; int[] walls=new int[total]; Arrays.fill(walls,0b1111);
            for(int c=0;c<n-1;c++){walls[c]&=~WALL_E;walls[c+1]&=~WALL_W;}
            walls[0]&=~WALL_W; walls[n-1]&=~WALL_E;
            chosenWalls=walls; chosenStart=0; chosenGoal=n-1;
            chosenPath=new int[n]; for(int i=0;i<n;i++)chosenPath[i]=i;
        }
        int steps=chosenPath.length-1;
        int[] eyeCells=new int[eyes];
        int prev=0;
        for(int k=0;k<eyes;k++){
            int idx=Math.round((k+1)*(float)steps/(eyes+1));
            idx=Math.max(prev+1,Math.min(steps-1-(eyes-1-k),idx));
            eyeCells[k]=chosenPath[idx]; prev=idx;
        }
        buildBoard(n,chosenStart,chosenGoal,eyeCells,chosenWalls,chosenPath);
    }

    /** 随机回溯（迭代版）生成完美迷宫：每个格四面初始有墙，向未访问邻居凿通。 */
    private static int[] perfectMaze(int n,Random rnd){
        int total=n*n;
        int[] walls=new int[total]; Arrays.fill(walls,0b1111);
        boolean[] seen=new boolean[total];
        int[] stack=new int[total]; int sp=0;
        int start=rnd.nextInt(total); seen[start]=true; stack[sp++]=start;
        int[] cand=new int[4];
        while(sp>0){
            int cur=stack[sp-1]; int c=cur%n, r=cur/n; int cnt=0;
            for(int d=0;d<4;d++){
                int nc=c+DX[d], nr=r+DY[d];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                int nb=nr*n+nc;
                if(seen[nb])continue;
                cand[cnt++]=d;
            }
            if(cnt==0){sp--;continue;}
            int d=cand[rnd.nextInt(cnt)];
            int nb=(r+DY[d])*n+(c+DX[d]);
            walls[cur]&=~(1<<d);
            walls[nb]&=~(1<<((d+2)&3));
            seen[nb]=true; stack[sp++]=nb;
        }
        return walls;
    }

    /** 编织：按比例把死胡同（恰好 3 面墙）的一堵内墙打通，制造回路，减少回退成本。 */
    private static void braidMaze(int[] walls,int n,float ratio,Random rnd){
        if(ratio<=0f)return;
        int total=n*n;
        int[] dead=new int[total]; int cnt=0;
        for(int c=0;c<total;c++)if(Integer.bitCount(walls[c])==3)dead[cnt++]=c;
        for(int i=cnt-1;i>0;i--){int j=rnd.nextInt(i+1);int t=dead[i];dead[i]=dead[j];dead[j]=t;}
        for(int i=0;i<cnt;i++){
            if(rnd.nextFloat()>ratio)continue;
            int cur=dead[i]; int c=cur%n, r=cur/n;
            int[] opts=new int[4]; int oc=0;
            for(int d=0;d<4;d++){
                if((walls[cur]&(1<<d))==0)continue;
                int nc=c+DX[d], nr=r+DY[d];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                opts[oc++]=d;
            }
            if(oc==0)continue;
            int d=opts[rnd.nextInt(oc)];
            int nb=(r+DY[d])*n+(c+DX[d]);
            walls[cur]&=~(1<<d);
            walls[nb]&=~(1<<((d+2)&3));
        }
    }

    /** 最短路（BFS）：按墙通行，返回 start→goal 的格下标序列；不连通返回 null。 */
    private static int[] bfsPath(int[] walls,int n,int start,int goal){
        int total=n*n; int[] prev=new int[total]; Arrays.fill(prev,-1); prev[start]=start;
        int[] q=new int[total]; int qh=0,qt=0; q[qt++]=start;
        while(qh<qt){
            int cur=q[qh++]; if(cur==goal)break;
            int c=cur%n, r=cur/n;
            for(int d=0;d<4;d++){
                if((walls[cur]&(1<<d))!=0)continue;
                int nc=c+DX[d], nr=r+DY[d];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                int nb=nr*n+nc;
                if(prev[nb]!=-1)continue;
                prev[nb]=cur; q[qt++]=nb;
            }
        }
        if(prev[goal]==-1)return null;
        int len=1; for(int cur=goal;cur!=start;cur=prev[cur])len++;
        int[] path=new int[len]; int cur=goal;
        for(int i=len-1;i>=0;i--){path[i]=cur;cur=prev[cur];}
        return path;
    }

    private void buildBoard(int n,int start,int goalCell,int[] eyeCells,int[] walls,int[] path){
        int total=n*n;
        grid=new int[total]; Arrays.fill(grid,OPEN);
        for(int k=0;k<eyeCells.length;k++)grid[eyeCells[k]]=EYE+k;
        grid[start]=START; grid[goalCell]=GOAL;
        this.walls=walls;
        cols=n; rows=eyeCells.length; par=path.length-1; goal=goalCell; position=start;
        solution=path.clone();
        trail=new int[total]; trail[0]=start; trailLen=1;
        next=0; errors=0; steps=0; time=0; done=false;
    }

private boolean seen(int cell){for(int i=0;i<trailLen;i++)if(trail[i]==cell)return true;return false;}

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
    public int period(Rules r){return Math.max(r.minPeriodMs,r.periodMs-difficulty*r.periodPerTier-level*r.periodPerLevel-(int)Math.round(complexity*r.complexityPeriodMs));}
    public double swing(int ms,Rules r){return Math.sin((ms+Math.floorMod(seed+steps*331,period(r)))*2*Math.PI/period(r));}
    public double window(Rules r){return 1/(1+difficulty*r.windowPerTier+level*Math.max(0,r.hardnessFactor)+complexity*r.complexityWindowFactor);}
    /** 旧版迷宫目标时间；「一笔刻符」不再用计时，保留方法供旧调用兼容。 */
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
                if(key<0||key>3)return false;
                if(cols<=0||grid==null||grid.length!=cols*cols||walls==null||walls.length!=cols*cols||trail==null||trail.length<cols*cols)return false;
                if(steps>0 && ms-time<r.minStepMs)return false;
                if((walls[position]&(1<<key))!=0){errors++;feedback="刻歪 · 撞墙";steps++;time=ms;return true;}
                int c=position%cols+DX[key], rw=position/cols+DY[key];
                if(c<0||rw<0||c>=cols||rw>=cols){errors++;feedback="刻歪 · 边界";steps++;time=ms;return true;}
                int p=rw*cols+c, cell=grid[p];
                if(cell==GOAL && next<rows){errors++;feedback="符眼未点全 "+next+"/"+rows;steps++;time=ms;return true;}
                int prev=trailLen>=2?trail[trailLen-2]:-1;
                if(p==prev){trailLen--;position=p;feedback="回刀";steps++;time=ms;return true;}
                if(seen(p)){errors++;feedback="刻歪 · 旧痕不可再刻";steps++;time=ms;return true;}
                if(cell>=EYE){
                    int k=cell-EYE;
                    if(k>next){errors++;feedback="刻歪 · 应先刻符眼 "+(next+1);steps++;time=ms;return true;}
                    boolean fresh=k==next;
                    if(fresh)next++;
                    trail[trailLen++]=p; position=p;
                    feedback=fresh?"符眼 "+next+"/"+rows+" 点亮":"符眼 "+(k+1)+" 已点亮";
                    steps++; time=ms; return true;
                }
                trail[trailLen++]=p; position=p;
                if(cell==GOAL){done=true; feedback="收笔完成";}
                else feedback="";
                steps++; time=ms; return true;
            }
            case "polish" -> {
                if(ms<r.previewMs||(steps>0&&ms-time<r.minPointMs))return false;
                if(key==9 && r.trap && !trap){trap=true;errors++;feedback="陷阱";}
                else if(key==10 && r.bonus && !bonus){bonus=true;shuffle(~seed);feedback="奖励 · 已重排";}
                else if(key>=0 && key<9){
                    if(grid[key]!=next+1){errors++;feedback="顺序错误";}
                    else {if(first<0)first=ms;last=ms;next++;feedback="";done=next==9;}
                }else return false;
                steps++;time=ms;return true;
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
            case "rune" -> {
                // 灵纹迷宫：刻歪按 wallPenalty 扣；步数超过「标准步数 + 15% 容差」的部分按 slowPenalty 折算（与时间无关）
                int slack=Math.round(par*Math.max(0f,r.runeSlack));
                int extra=Math.max(0,steps-par-slack);
                yield 1-errors*r.wallPenalty-(par<=0?0f:(extra/(float)par)*r.slowPenalty);
            }
            default -> 1-errors*r.trapCost+(bonus?r.reward:0)-Math.max(0,(last-first)/(8f*r.polishMs)-1)*r.slowPenalty;
        };
        return Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1,raw)));
    }
}
