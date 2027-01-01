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

    // ---------- 铭文 · 一笔刻符（docs/59） ----------
    // 刻盘编码：0=障格，1=走道，2=起点，3=终点，4+k=第 k 个符眼。玩家从起点起笔，
    // 只能四方向走到未刻过的走道；可按顺序经过的符眼点亮、点全后走进终点收笔；踩回上一步=回刀（撤销，计步不计错）。
    private static final int WALL=0, OPEN=1, START=2, GOAL=3, EYE=4;
    private static final int[] DX={0,1,0,-1}, DY={-1,0,1,0};
    private static final int CARVE_ATTEMPTS=8, CARVE_BUDGET=60000;

        /**
     * 生成一张「起笔 → 按序点全符眼 → 收笔」必然有解的刻盘：
     * 1) 两端各取一条边界上的起终点；2) 用定长 DFS 找一条长度约 2.6n 的简单路径（先保证能走通，步数可控）；
     * 3) 符眼按路径顺序均匀地摆在路径上；4) 障格只摆在路径之外的格子里。路径始终保留，所以一定有解。
     */
    private void carve(Rules rules){
        int n=7+Math.clamp(difficulty,0,2);
        int eyes=3+Math.clamp(difficulty,0,2);
        int obstacles=(int)Math.round(n*n*(rules.runeObstacleBase+rules.runeObstacleStep*Math.clamp(difficulty,0,2)));
        Random rnd=new Random(seed^0x9E3779B97F4A7C15L);
        int[] ends=pickEnds(n,rnd);
        int[] path=null;
        for(int attempt=0;attempt<CARVE_ATTEMPTS && path==null;attempt++){
            if(attempt>0)ends=pickEnds(n,rnd);
            // 起终点每次重选后都要重算曼哈顿距离：网格是二分图，路径步数必须与它同奇偶，否则必然搜不到
            int lb=Math.abs(ends[0]%n-ends[1]%n)+Math.abs(ends[0]/n-ends[1]/n);
            int steps=Math.round(2.6f*n)+(attempt&1);
            if(((steps-lb)&1)!=0)steps++;
            steps=Math.max(lb,Math.min(n*n-1,steps));
            path=findPath(n,ends[0],ends[1],steps,rnd,CARVE_BUDGET);
        }
        if(path==null){ // 兜底：最短路必然存在且一定可走通
            ends=pickEnds(n,rnd);
            path=shortestPath(n,ends[0],ends[1]);
        }
        int steps=path.length-1;
        int[] eyeCells=new int[eyes];
        int prev=0;
        for(int k=0;k<eyes;k++){
            int idx=Math.round((k+1)*(float)steps/(eyes+1));
            idx=Math.max(prev+1,Math.min(steps-1-(eyes-1-k),idx));
            eyeCells[k]=path[idx]; prev=idx;
        }
        buildBoard(n,ends[0],ends[1],eyeCells,path,obstacles,rnd);
    }

    /** 起终点取在两条相对边界上，曼哈顿距离不少于边长。 */
    private static int[] pickEnds(int n,Random rnd){
        for(int tries=0;tries<64;tries++){
            int s=borderCell(n,rnd), g=borderCell(n,rnd);
            if(s!=g && Math.abs(s%n-g%n)+Math.abs(s/n-g/n)>=n)return new int[]{s,g};
        }
        return new int[]{0,n*n-1};
    }
    private static int borderCell(int n,Random rnd){
        int side=rnd.nextInt(4), k=rnd.nextInt(n);
        return switch(side){case 0->k;case 1->(n-1)*n+k;case 2->k*n;default->k*n+n-1;};
    }

    /** 定长简单路径：恰好走 steps 步从 start 到 goal；剪枝 = 已走步数 + 曼哈顿距离(当前, 终点) > steps。 */
    private static int[] findPath(int n,int start,int goal,int steps,Random rnd,int budget){
        boolean[] used=new boolean[n*n];
        int[] path=new int[steps+1];
        used[start]=true; path[0]=start;
        int[] left={budget};
        int len=dfsPath(n,start,goal,steps,0,used,path,left,rnd);
        return len<0?null:path;
    }
    private static int dfsPath(int n,int cur,int goal,int steps,int d,boolean[] used,int[] path,int[] left,Random rnd){
        if(--left[0]<=0)return -1;
        if(d==steps)return cur==goal?d:-1;
        int c=cur%n, r=cur/n;
        if(d+Math.abs(c-goal%n)+Math.abs(r-goal/n)>steps)return -1;
        int[] cand=new int[4]; int cnt=0;
        for(int k=0;k<4;k++){
            int nc=c+DX[k], nr=r+DY[k];
            if(nc<0||nr<0||nc>=n||nr>=n)continue;
            int nb=nr*n+nc;
            if(used[nb])continue;
            if(nb==goal && d+1<steps)continue;
            cand[cnt++]=nb;
        }
        for(int i=cnt-1;i>0;i--){int j=rnd.nextInt(i+1);int t=cand[i];cand[i]=cand[j];cand[j]=t;}
        for(int i=0;i<cnt;i++){
            int nb=cand[i]; used[nb]=true; path[d+1]=nb;
            int res=dfsPath(n,nb,goal,steps,d+1,used,path,left,rnd);
            if(res>=0)return res;
            used[nb]=false;
        }
        return -1;
    }

    /** 兜底最短路（BFS），只在定长搜索全部失败时使用。 */
    private static int[] shortestPath(int n,int start,int goal){
        int total=n*n; int[] prev=new int[total]; Arrays.fill(prev,-1); prev[start]=start;
        ArrayDeque<Integer> q=new ArrayDeque<>(); q.add(start);
        while(!q.isEmpty()){
            int cur=q.poll(); if(cur==goal)break;
            int c=cur%n, r=cur/n;
            for(int k=0;k<4;k++){
                int nc=c+DX[k], nr=r+DY[k];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                int nb=nr*n+nc; if(prev[nb]!=-1)continue;
                prev[nb]=cur; q.add(nb);
            }
        }
        int len=1; for(int cur=goal;cur!=start;cur=prev[cur])len++;
        int[] path=new int[len]; int cur=goal;
        for(int i=len-1;i>=0;i--){path[i]=cur;cur=prev[cur];}
        return path;
    }

    private void buildBoard(int n,int start,int goalCell,int[] eyeCells,int[] path,int obstacles,Random rnd){
        int total=n*n;
        boolean[] onPath=new boolean[total];
        for(int p:path)onPath[p]=true;
        grid=new int[total]; Arrays.fill(grid,OPEN);
        int[] cand=new int[total]; int cnt=0;
        for(int c=0;c<total;c++)if(!onPath[c])cand[cnt++]=c;
        for(int i=cnt-1;i>0;i--){int j=rnd.nextInt(i+1);int t=cand[i];cand[i]=cand[j];cand[j]=t;}
        for(int i=0,placed=0;i<cnt && placed<obstacles;i++){grid[cand[i]]=WALL;placed++;}
        for(int k=0;k<eyeCells.length;k++)grid[eyeCells[k]]=EYE+k;
        grid[start]=START; grid[goalCell]=GOAL;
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
                if(cols<=0||grid==null||grid.length!=cols*cols||trail==null||trail.length<cols*cols)return false;
                if(steps>0 && ms-time<r.minStepMs)return false;
                int c=position%cols+DX[key], rw=position/cols+DY[key];
                if(c<0||rw<0||c>=cols||rw>=cols){errors++;feedback="刻歪 · 边界";steps++;time=ms;return true;}
                int p=rw*cols+c, cell=grid[p];
                if(cell==WALL){errors++;feedback="刻歪 · 障格";steps++;time=ms;return true;}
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
                // 一笔刻符：刻歪按 wallPenalty 扣；步数超过「标准步数 + 15% 容差」的部分按 slowPenalty 折算（与时间无关）
                int slack=Math.round(par*Math.max(0f,r.runeSlack));
                int extra=Math.max(0,steps-par-slack);
                yield 1-errors*r.wallPenalty-(par<=0?0f:(extra/(float)par)*r.slowPenalty);
            }
            default -> 1-errors*r.trapCost+(bonus?r.reward:0)-Math.max(0,(last-first)/(8f*r.polishMs)-1)*r.slowPenalty;
        };
        return Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1,raw)));
    }
}
