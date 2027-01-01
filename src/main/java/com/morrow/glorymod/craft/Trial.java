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
    /** 灵纹迷宫传送阵（docs/67）：portals[2p]=A 端、portals[2p+1]=B 端（格下标）；portalOneWay[p]=true 时只在 A 端触发（A→B）； */
    public int[] portals=new int[0];
    public boolean[] portalOneWay=new boolean[0];
    /** true 时符眼全部点亮前传送阵不激活（踩上去按普通地板处理，且照常刻入路径）。 */
    public boolean portalLock;
    /** 已使用的回刀次数（docs/70）：踩回上一步与 KEY_UNDO 共用，旧存档缺省为 0=未用；上限见 Rules.runeUndos。 */
    public int undosUsed;
    /** 符眼是否顺序不限（docs/70，极限默认开启）：开启时 eyeMask 记录已点亮位图，next=已点亮个数；顺序模式下用 next 即可。 */
    public boolean freeEyeOrder;
    public int eyeMask;
    /** 每局随机词缀（docs/71）：空=无；取值 mist / no_undo / free_order / ice / portal_lock / tight_steps，生成时按 seed 从 Rules.runeAffixPool 抽取。 */
    public String affix="";
    /** 封印格（docs/71）：gateNeed[cell] &gt; 0 表示该格需已点亮至少 gateNeed[cell] 个符眼才可进入；长度 0 或旧存档缺失=无封印。 */
    public int[] gateNeed=new int[0];
    /** 客户端「传送光弧」提示（transient，不参与存读档）：最近一次传送的发出端/落点与发生时刻（nanoTime 毫秒）。 */
    public transient int portalFxFrom,portalFxTo;
    public transient long portalFxAt;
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

    // ---------- 铭文 · 灵纹迷宫（docs/59 v2 + docs/67 传送阵） ----------
    // 每格四面墙位掩码：bit d（1<<d）为 1 表示方向 d 有墙，方向 0=北,1=东,2=南,3=西。
    // grid 仍用：1=走道，2=起点（入口），3=终点（出口），4+k=第 k 个符眼；所有格都是可走格，通行只看墙。
    // 玩家从入口起笔，四方向走到相邻无墙格；按 1→2→… 顺序经过符眼，点全后走进出口收笔；旧痕不可再踩，踩回上一步=回刀。
    // 传送阵（docs/67）：portals[2p]=A 端、portals[2p+1]=B 端；踩上即跨墙落到另一端，走进阵 1 步 + 传送 1 步，两端都刻入路径
    // （旧痕不可再入 → 每对天然一局一次）；单向对只在 A 端触发；portalLock 时符眼全亮前不激活；落点已是旧痕则不发动。
    private static final int OPEN=1, START=2, GOAL=3, EYE=4;
    /** 冰面滑行格（docs/70）：进入后沿移动方向继续滑动，直到下一格不可进（墙/边界/符眼/终点/传送阵/旧痕）或落到普通走道为止。 */
    public static final int ICE=13;
    private static final int WALL_E=1<<1, WALL_W=1<<3;
    private static final int[] DX={0,1,0,-1}, DY={-1,0,1,0};
    private static final int MAZE_ATTEMPTS=48;
    private static final int START_PAIRS=10;
    /** 回刀键（Trial.accept 的 key=KEY_UNDO）：撤销最后一步；若最后一步是传送则连 A、B 两端一起撤回。 */
    public static final int KEY_UNDO=4;

    /** 一次成功生成的盘面数据：path 为见证路径（含传送跳跃：相邻两项可不相邻，对应一次传送），eyeIdx 为符眼在 path 中的下标。 */
    private record Carved(int[] walls,int start,int goal,int[] path,int par,int[] portals,boolean[] oneWay,boolean lock,int[] eyeIdx){}

    /**
     * 生成灵纹迷宫（docs/59 v2 + docs/67）：
     * 1) 随机回溯（DFS）生成完美迷宫（n=9/11/13），按 runeBraid 比例编织死胡同形成回路；
     * 2) 入口在左边界随机行、出口在右边界随机行，边界留缺口；每个迷宫换最多 START_PAIRS 组起终点行；
     * 3) 按难度放置传送阵（docs/67）：
     *    - 普通：1 对双向可选传送，放在见证路径外的支路口，par 仍为不传送的最短路；
     *    - 困难：1 对双向必经传送，放在见证路径上并跳过 [runePortalMinSkip, runePortalMaxSkip] 步，par=含传送最短路；
     *    - 极限：困难基础上再放 1 对单向诱饵（A→B，不在见证路径上），并锁定到符眼全部点亮后才激活；
     * 4) 符眼沿见证路径摆放（困难/极限避开传送格；极限锁定模式要求全部符眼在传送阵 A 之前）；
     * 5) par=见证路径步数（含传送的 1 步），保证落在 [runePathMin, runePathMax]×n。
     */
    private void carve(Rules rules){
        int diff=Math.clamp(difficulty,0,2);
        int n=Math.clamp(rules.runeMazeBase+rules.runeMazeStep*diff,5,19);
        int eyes=Math.clamp(rules.runeEyesBase+rules.runeEyesStep*diff,1,9);
        float braid=Math.max(0f,Math.min(1f,rules.runeBraidBase+rules.runeBraidStep*diff));
        int minLen=Math.round(rules.runePathMin*n), maxLen=Math.round(rules.runePathMax*n);
        int pairs=at(rules.runePortalPairs,diff,0);
        pairs=Math.clamp(pairs,0,2);
        boolean optional=pairs>0 && flag(rules.runePortalOptional,diff);
        String affix=rollAffix(rules,diff);
        this.affix=affix;
        boolean freeOrder=flag(rules.runeFreeEyeOrder,diff)||"free_order".equals(affix);
        boolean lock=pairs>0 && !optional && (flag(rules.runePortalLock,diff)||"portal_lock".equals(affix));
        boolean decoy=pairs>=2 && !optional && flag(rules.runePortalDecoy,diff);
        int minSkip=Math.max(1,rules.runePortalMinSkip), maxSkip=Math.max(minSkip,rules.runePortalMaxSkip);
        Random rnd=new Random(seed^0x9E3779B97F4A7C15L);
        Carved res=null;
        for(int maze=0;maze<MAZE_ATTEMPTS && res==null;maze++){
            int[] base=perfectMaze(n,rnd);
            braidMaze(base,n,braid,rnd);
            for(int sp=0;sp<START_PAIRS && res==null;sp++){
                int sr=rnd.nextInt(n), gr=rnd.nextInt(n);
                if(sr==gr)gr=(gr+1)%n;
                int[] walls=base.clone();
                int s=sr*n, g=gr*n+n-1;
                walls[s]&=~WALL_W; // 左侧入口缺口
                walls[g]&=~WALL_E; // 右侧出口缺口
                int[] plain=bfsPath(walls,n,s,g);
                if(plain==null)continue;
                if(pairs<=0) res=tryPlain(n,eyes,walls,s,g,plain,minLen,maxLen);
                else if(optional) res=tryOptional(n,eyes,walls,s,g,plain,minLen,maxLen,minSkip,rnd);
                else res=tryRequired(n,eyes,walls,s,g,plain,minLen,maxLen,minSkip,maxSkip,decoy,lock,rnd);
            }
        }
        if(res==null){ carveFallback(n,eyes,rules,diff,freeOrder); return; }
        int[] eyeCells=new int[eyes];
        for(int k=0;k<eyes;k++)eyeCells[k]=res.path[res.eyeIdx[k]];
        buildBoard(n,res.start,res.goal,eyeCells,res.walls,res.path,res.portals,res.oneWay,res.lock||lock,freeOrder);
        placeGates(rules,diff,res.path,eyes);
        placeIce(rules,diff,res.path,"ice".equals(affix)?1:0);
    }

    /** 词缀显示名；未知/空返回空串。 */
    public static String affixName(String a){
        if(a==null)return "";
        return switch(a){
            case "mist" -> "迷雾";
            case "no_undo" -> "无回刀";
            case "free_order" -> "符眼乱序";
            case "ice" -> "冰面+1";
            case "portal_lock" -> "传送阵锁定";
            case "tight_steps" -> "步数零容差";
            default -> "";
        };
    }
    private static final java.util.Set<String> AFFIXES=java.util.Set.of("mist","no_undo","free_order","ice","portal_lock","tight_steps");
    /** 每局词缀（docs/71）：用独立种子随机（不影响迷宫生成用的 rnd），与已有规则重复的自动跳过。 */
    private String rollAffix(Rules rules,int diff){
        if(!flag(rules.runeAffixEnabled,diff))return "";
        String pool=rules.runeAffixPool; if(pool==null||pool.isBlank())return "";
        List<String> cands=new ArrayList<>();
        for(String raw:pool.split(",")){
            String s=raw.trim();
            if(s.isEmpty()||!AFFIXES.contains(s))continue;
            if(s.equals("free_order")&&flag(rules.runeFreeEyeOrder,diff))continue;
            if(s.equals("portal_lock")&&(flag(rules.runePortalLock,diff)||flag(rules.runePortalOptional,diff)||at(rules.runePortalPairs,diff,0)<=0))continue;
            if(s.equals("no_undo")&&at(rules.runeUndos,diff,-1)==0)continue;
            if(s.equals("mist")&&at(rules.runeFogRadius,diff,0)>0)continue;
            cands.add(s);
        }
        if(cands.isEmpty())return "";
        // splitmix64 混合种子：java.util.Random 在相邻小种子下前几次抽取高度相关，不能直接用来抽词缀
        long z=seed+0x9E3779B97F4A7C15L*(diff+1L)+0x4146464958L;
        z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;
        z=(z^(z>>>27))*0x94D049BB133111EBL;
        z=z^(z>>>31);
        return cands.get((int)Long.remainderUnsigned(z,cands.size()));
    }

    /** 无传送阵（配置关闭）：见证路径即普通最短路。 */
    private static Carved tryPlain(int n,int eyes,int[] walls,int s,int g,int[] path,int minLen,int maxLen){
        int L=path.length-1;
        if(L<minLen||L>maxLen)return null;
        int[] idx=pickIndices(1,L-1,eyes);
        if(idx==null)return null;
        return new Carved(walls,s,g,path,L,new int[0],new boolean[0],false,idx);
    }

    /** 普通难度：1 对双向传送，放在见证路径之外的支路口（可选捷径）；par 仍为不传送路线的步数，符眼全部落在原路径上。 */
    private static Carved tryOptional(int n,int eyes,int[] walls,int s,int g,int[] path,int minLen,int maxLen,int minSkip,Random rnd){
        int L=path.length-1;
        if(L<minLen||L>maxLen)return null;
        boolean[] onPath=new boolean[n*n];
        for(int c:path)onPath[c]=true;
        List<int[]> cands=new ArrayList<>();
        for(int t=2;t+minSkip+2<=L-1;t++){
            for(int u=t+minSkip+2;u<=L-1;u++){
                if((t-1)+(L-1-u)<eyes)continue;
                cands.add(new int[]{t,u});
            }
        }
        shuffle(cands,rnd);
        for(int[] tu:cands){
            int t=tu[0], u=tu[1];
            int[] aOpts=offPathNeighbors(walls,n,path[t],onPath);
            int[] bOpts=offPathNeighbors(walls,n,path[u],onPath);
            for(int pa:aOpts)for(int pb:bOpts){
                if(pa==pb||manhattan(pa,pb,n)<3)continue;
                int[] eyeIdx=splitEyes(L,eyes,t,u);
                if(eyeIdx==null)continue;
                return new Carved(walls,s,g,path,L,new int[]{pa,pb},new boolean[]{false},false,eyeIdx);
            }
        }
        return null;
    }

    /** 困难/极限：主传送在见证路径上且必须使用（par=含传送最短路）；极限可追加单向诱饵并锁到符眼全亮后。 */
    private static Carved tryRequired(int n,int eyes,int[] walls,int s,int g,int[] plain,int minLen,int maxLen,int minSkip,int maxSkip,boolean decoy,boolean lock,Random rnd){
        int L0=plain.length-1;
        if(L0<minLen+minSkip||L0>maxLen+maxSkip)return null;
        int lo=Math.max(minLen,L0-maxSkip), hi=Math.min(maxLen,L0-minSkip);
        if(lo>hi)return null;
        int[] pars=range(lo,hi); shuffleInts(pars,rnd);
        for(int pi=0;pi<pars.length&&pi<4;pi++){
            int par=pars[pi], skip=L0-par;
            int iLo=lock?eyes+2:1, iHi=lock?par-2:par-1;
            if(iLo>iHi)continue;
            int[] is=range(iLo,iHi); shuffleInts(is,rnd);
            for(int ii=0;ii<is.length&&ii<8;ii++){
                int i=is[ii], j=i+skip+1;
                if(j>L0-1)continue;
                int A=plain[i], B=plain[j];
                if(manhattan(A,B,n)<3)continue;
                int[] path=bfsPathWithPortals(walls,n,s,g,new int[]{A,B},new boolean[]{false});
                if(path==null||path.length-1!=par)continue;
                int k=jumpIndex(path,n);
                if(k<0||path[k]!=A||path[k+1]!=B||secondJump(path,n,k))continue;
                int[] portals; boolean[] oneWay;
                if(decoy){
                    // 诱饵单向 C→D（docs/72）：C 必须紧挨见证路径（玩家在主路线上就能看见/一脚踩到，才可能中招），
                    // D 放在离 C 至少 4 格的路径外位置；加入后必须不改变含主传送阵的最短路（p2 与 path 相同）。
                    boolean[] onPath=new boolean[n*n];
                    for(int c:plain)onPath[c]=true;
                    boolean[] onWitness=new boolean[n*n]; for(int c:path)onWitness[c]=true;
                    for(int c:path)onPath[c]=true;
                    int[] near=new int[n*n], off=new int[n*n]; int nc=0, oc=0;
                    for(int c=0;c<n*n;c++){
                        if(onPath[c]||c==A||c==B)continue;
                        off[oc++]=c;
                        int cx=c%n, cy=c/n;
                        for(int d=0;d<4;d++){
                            if((walls[c]&(1<<d))!=0)continue;
                            int nx=cx+DX[d], ny=cy+DY[d];
                            if(nx<0||ny<0||nx>=n||ny>=n)continue;
                            if(onWitness[ny*n+nx]){near[nc++]=c;break;}
                        }
                    }
                    if(nc==0||oc<2)continue;
                    int[] dec=null;
                    for(int tr=0;tr<240&&dec==null;tr++){
                        int da=near[rnd.nextInt(nc)], db=off[rnd.nextInt(oc)];
                        if(da==db||manhattan(da,db,n)<4)continue;
                        int[] p2=bfsPathWithPortals(walls,n,s,g,new int[]{A,B,da,db},new boolean[]{false,true});
                        if(p2!=null&&Arrays.equals(p2,path))dec=new int[]{da,db};
                    }
                    if(dec==null)continue;
                    portals=new int[]{A,B,dec[0],dec[1]};
                    oneWay=new boolean[]{false,true};
                } else {
                    portals=new int[]{A,B};
                    oneWay=new boolean[]{false};
                }
                int[] eyeIdx;
                if(lock){ // 极限：全部符眼排在传送阵 A 之前（点齐后才激活传送）
                    eyeIdx=pickIndices(1,k-1,eyes);
                    if(eyeIdx==null)continue;
                } else {
                    int[] valid=new int[par-1]; int vc=0;
                    for(int x=1;x<par;x++)if(x!=k&&x!=k+1)valid[vc++]=x;
                    if(vc<eyes)continue;
                    int[] pick=pickIndices(0,vc-1,eyes);
                    if(pick==null)continue;
                    eyeIdx=new int[eyes];
                    for(int x=0;x<eyes;x++)eyeIdx[x]=valid[pick[x]];
                }
                return new Carved(walls,s,g,path,par,portals,oneWay,lock,eyeIdx);
            }
        }
        return null;
    }

    /** 兜底盘面（极端情况）：横穿走廊，无传送阵。 */
    private void carveFallback(int n,int eyes,Rules rules,int diff,boolean freeOrder){
        int total=n*n; int[] walls=new int[total]; Arrays.fill(walls,0b1111);
        for(int c=0;c<n-1;c++){walls[c]&=~WALL_E;walls[c+1]&=~WALL_W;}
        walls[0]&=~WALL_W; walls[n-1]&=~WALL_E;
        int[] path=new int[n]; for(int i=0;i<n;i++)path[i]=i;
        int[] eyeCells=new int[Math.min(eyes,n-2)];
        for(int k=0;k<eyeCells.length;k++)eyeCells[k]=1+k;
        buildBoard(n,0,n-1,eyeCells,walls,path,new int[0],new boolean[0],false,freeOrder);
        placeGates(rules,diff,path,eyes);
        placeIce(rules,diff,path,"ice".equals(affix)?1:0);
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
            walls[nb]&=~((1<<((d+2)&3)));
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
            walls[nb]&=~((1<<((d+2)&3)));
        }
    }

    /** 最短路（BFS，只走墙）：按墙通行，返回 start→goal 的格下标序列；不连通返回 null。 */
    private static int[] bfsPath(int[] walls,int n,int start,int goal){
        return bfsPathWithPortals(walls,n,start,goal,new int[0],new boolean[0]);
    }

    /** 带传送阵的最短路（BFS）：墙边与传送边都记 1 步；返回格下标序列（传送跳跃表现为相邻两项不相邻），不连通返回 null。 */
    private static int[] bfsPathWithPortals(int[] walls,int n,int start,int goal,int[] portals,boolean[] oneWay){
        int total=n*n;
        int[] prev=new int[total]; Arrays.fill(prev,-1); prev[start]=start;
        int[] q=new int[total]; int qh=0, qt=0; q[qt++]=start;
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
            for(int p=0;p*2+1<portals.length;p++){
                int a=portals[p*2], b=portals[p*2+1];
                boolean ow=oneWay!=null&&p<oneWay.length&&oneWay[p];
                int nb=-1;
                if(cur==a)nb=b;
                else if(cur==b&&!ow)nb=a;
                if(nb>=0&&prev[nb]==-1){prev[nb]=cur;q[qt++]=nb;}
            }
        }
        if(prev[goal]==-1)return null;
        int len=1; for(int cur=goal;cur!=start;cur=prev[cur])len++;
        int[] path=new int[len]; int cur=goal;
        for(int i=len-1;i>=0;i--){path[i]=cur;cur=prev[cur];}
        return path;
    }

    // ---- 生成器小工具 ----
    private static boolean flag(boolean[] a,int i){return a!=null&&i>=0&&i<a.length&&a[i];}
    private static int at(int[] a,int i,int def){return a!=null&&i>=0&&i<a.length?a[i]:def;}
    private static int manhattan(int a,int b,int n){return Math.abs(a%n-b%n)+Math.abs(a/n-b/n);}
    private static boolean adjacent(int a,int b,int n){return manhattan(a,b,n)==1;}
    /** 见证路径里第一处传送跳跃（相邻两项不相邻）的前一项下标；没有返回 -1。 */
    private static int jumpIndex(int[] path,int n){
        for(int i=0;i+1<path.length;i++)if(!adjacent(path[i],path[i+1],n))return i;
        return -1;
    }
    private static boolean secondJump(int[] path,int n,int first){
        for(int i=first+2;i+1<path.length;i++)if(!adjacent(path[i],path[i+1],n))return true;
        return false;
    }
    /** 在路径下标 [lo,hi] 里等距挑 count 个下标（含端点范围、严格递增）；放不下返回 null。 */
    private static int[] pickIndices(int lo,int hi,int count){
        if(count<=0)return new int[0];
        int len=hi-lo+1;
        if(count>len)return null;
        int[] out=new int[count];
        for(int k=0;k<count;k++)out[k]=lo+Math.round((k+1f)*(len+1)/(count+1))-1;
        return out;
    }
    private static int[] offPathNeighbors(int[] walls,int n,int cell,boolean[] onPath){
        int[] out=new int[4]; int cnt=0;
        int c=cell%n, r=cell/n;
        for(int d=0;d<4;d++){
            if((walls[cell]&(1<<d))!=0)continue;
            int nc=c+DX[d], nr=r+DY[d];
            if(nc<0||nr<0||nc>=n||nr>=n)continue;
            int nb=nr*n+nc;
            if(!onPath[nb])out[cnt++]=nb;
        }
        return Arrays.copyOf(out,cnt);
    }
    /** 可选传送（普通）：保留 [t,u] 作为捷径段（不放符眼），符眼按两侧长度比例分布在 [1,t-1] 与 [u+1,L-1]。 */
    private static int[] splitEyes(int L,int eyes,int t,int u){
        int leftLen=Math.max(0,t-1), rightLen=Math.max(0,L-1-u);
        if(leftLen+rightLen<eyes)return null;
        int lc=Math.round(eyes*(float)leftLen/(leftLen+rightLen));
        lc=Math.max(0,Math.min(Math.min(eyes,leftLen),lc));
        int rc=eyes-lc;
        if(rc>rightLen){lc=Math.min(leftLen,lc+(rc-rightLen));rc=rightLen;}
        if(lc+rc<eyes)return null;
        int[] li=pickIndices(1,t-1,lc), ri=pickIndices(u+1,L-1,rc);
        if(li==null||ri==null)return null;
        int[] out=Arrays.copyOf(li,li.length+ri.length);
        System.arraycopy(ri,0,out,li.length,ri.length);
        return out;
    }
    private static int[] range(int lo,int hi){int[] o=new int[hi-lo+1];for(int i=0;i<o.length;i++)o[i]=lo+i;return o;}
    private static void shuffleInts(int[] a,Random rnd){for(int i=a.length-1;i>0;i--){int j=rnd.nextInt(i+1);int t=a[i];a[i]=a[j];a[j]=t;}}
    private static <T> void shuffle(List<T> a,Random rnd){for(int i=a.size()-1;i>0;i--){int j=rnd.nextInt(i+1);T t=a.get(i);a.set(i,a.get(j));a.set(j,t);}}

    private void buildBoard(int n,int start,int goalCell,int[] eyeCells,int[] walls,int[] path,int[] portals,boolean[] oneWay,boolean lock,boolean freeOrder){
        int total=n*n;
        grid=new int[total]; Arrays.fill(grid,OPEN);
        for(int k=0;k<eyeCells.length;k++)grid[eyeCells[k]]=EYE+k;
        grid[start]=START; grid[goalCell]=GOAL;
        this.walls=walls;
        this.portals=portals==null?new int[0]:portals.clone();
        this.portalOneWay=oneWay==null?new boolean[0]:oneWay.clone();
        this.portalLock=lock;
        this.freeEyeOrder=freeOrder;
        this.gateNeed=new int[total];
        eyeMask=0; undosUsed=0;
        cols=n; rows=eyeCells.length; par=path.length-1; goal=goalCell; position=start;
        solution=path.clone();
        trail=new int[total]; trail[0]=start; trailLen=1;
        next=0; errors=0; steps=0; time=0; done=false;
    }

    /**
     * 封印格（docs/72 生成算法 v2）：优先摆在见证路径上作为「区域封印」——
     * 需求 need = 沿路径走到该格之前已经点亮的符眼数（1,2,4…），按见证路径走时到达即已解封；
     * 但玩家若想抄近路/乱序冲过去会被挡住，每局必定出现在主路线上，不再随机丢在没人去的支路。
     * 某档需求在路径上找不到可用走道格时，才回退到路径外的走廊格（优先非死胡同）。
     */
    private void placeGates(Rules rules,int diff,int[] path,int eyes){
        int count=Math.max(0,Math.min(24,at(rules.runeGateCount,diff,0)));
        if(count<=0||grid==null||eyes<=0)return;
        int total=grid.length;
        int[] walls=this.walls; int n=cols;
        int[] levels=new int[count];
        for(int k=0;k<count;k++)levels[k]=Math.max(1,Math.min(eyes,1+k*eyes/Math.max(1,count)));
        Random rnd=new Random(seed^0x6A7E5EA1L^(diff*0x9E3779B9L));
        boolean[] done=new boolean[count];
        if(path!=null&&path.length>=3){
            int L=path.length-1;
            int[] prefix=new int[path.length];
            int seenEyes=0;
            for(int i=0;i<path.length;i++){
                prefix[i]=seenEyes;
                int c=path[i];
                if(c>=0&&c<total&&grid[c]>=EYE&&grid[c]<ICE)seenEyes++;
            }
            for(int k=0;k<count;k++){
                int need=levels[k];
                int[] cand=new int[path.length]; int cc=0;
                for(int i=1;i<L;i++){
                    int c=path[i];
                    if(prefix[i]!=need||grid[c]!=OPEN||portalPairOf(c)>=0||gateNeed[c]>0)continue;
                    cand[cc++]=c;
                }
                if(cc==0){ // 该档位没有「刚好点亮 need 个符眼后」的走道格：退而求其次放在已点亮更多符眼之后（仍满足需求，且仍在主路线上）
                    for(int i=1;i<L;i++){
                        int c=path[i];
                        if(prefix[i]<need||grid[c]!=OPEN||portalPairOf(c)>=0||gateNeed[c]>0)continue;
                        cand[cc++]=c;
                    }
                }
                if(cc==0)continue;
                int cell=cand[rnd.nextInt(cc)];
                gateNeed[cell]=need; done[k]=true;
            }
        }
        // 回退：路径外走廊格（优先非死胡同），补上路径上没放成的那些档位
        int missing=0; for(boolean d:done)if(!d)missing++;
        if(missing>0){
            boolean[] reserved=new boolean[total];
            if(path!=null)for(int c:path)if(c>=0&&c<total)reserved[c]=true;
            if(portals!=null)for(int c:portals)if(c>=0&&c<total)reserved[c]=true;
            int[] primary=new int[total], secondary=new int[total]; int pc=0, sc=0;
            for(int i=0;i<total;i++){
                if(grid[i]!=OPEN||reserved[i]||gateNeed[i]>0)continue;
                if(openNeighbors(walls,n,i)>=2)primary[pc++]=i; else secondary[sc++]=i;
            }
            shufflePrefix(primary,pc,rnd); shufflePrefix(secondary,sc,rnd);
            int room=pc+sc, idx=0;
            for(int k=0;k<count&&idx<room;k++){
                if(done[k])continue;
                int cell=idx<pc?primary[idx]:secondary[idx-pc];
                gateNeed[cell]=levels[k]; idx++;
            }
        }
    }

    /** 该格在本迷宫内可走的邻格数（0~4），用于避开死胡同尽头。 */
    private static int openNeighbors(int[] walls,int n,int cell){
        int c=cell%n, r=cell/n, cnt=0;
        for(int d=0;d<4;d++){
            if((walls[cell]&(1<<d))!=0)continue;
            int nc=c+DX[d], nr=r+DY[d];
            if(nc<0||nr<0||nc>=n||nr>=n)continue;
            cnt++;
        }
        return cnt;
    }
    private static void shufflePrefix(int[] a,int len,Random rnd){
        for(int i=len-1;i>0;i--){int j=rnd.nextInt(i+1);int t=a[i];a[i]=a[j];a[j]=t;}
    }
    /** 见证路径上该格是否普通走道（非起点/符眼/终点/传送阵/封印/冰面）。 */
    private boolean plainPathCell(int cell){
        return cell>=0&&cell<grid.length&&grid[cell]==OPEN&&portalPairOf(cell)<0&&gateNeedAt(cell)==0;
    }
    private static int dirBetween(int a,int b,int n){
        int dc=b%n-a%n, dr=b/n-a/n;
        if(dc==1&&dr==0)return 1;
        if(dc==-1&&dr==0)return 3;
        if(dc==0&&dr==1)return 2;
        if(dc==0&&dr==-1)return 0;
        return -1;
    }
    /** 从 cell 沿方向 d 再走一步，冰面滑行是否会停住（墙/边界/特殊格/传送阵/封印/旧痕），而不是滑进路外的普通走道。 */
    private boolean iceStopsAt(int cellIdx,int cell,int d,int n,boolean[] onPath){
        int cx=cell%n, cy=cell/n, nx=cx+DX[d], ny=cy+DY[d];
        if(nx<0||ny<0||nx>=n||ny>=n)return true;
        if((walls[cell]&(1<<d))!=0)return true;
        int ac=ny*n+nx;
        if(grid[ac]!=OPEN)return true;
        if(gateNeedAt(ac)>0||portalPairOf(ac)>=0)return true;
        return onPath!=null&&onPath[ac];
    }

    /**
     * 冰面滑行格（docs/72 生成算法 v2）：优先放在见证路径的直线段上——
     * 每段找 ≥3 格同向的普通走道（a…b），把 a+1 起至多 b-a-1 格设为冰面，
     * 滑行会从 a 一路沿该直线滑到普通走道 b 停下，滑过的格子本来就计入 par，不会破坏解法；
     * 每局都会真实踩到冰面。直线段容量不够或没有时，剩余数量才回退到路径外走廊格。
     */
    private void placeIce(Rules rules,int diff,int[] path,int extra){
        int count=Math.max(0,at(rules.runeIceCount,diff,0)+Math.max(0,extra));
        if(count<=0||grid==null)return;
        int total=grid.length; int n=cols;
        Random rnd=new Random(seed^0x51CE5EEDBEEFL^(diff*0x9E3779B9L));
        int placed=0;
        if(path!=null&&path.length>=4){
            int L=path.length-1;
            List<int[]> runs=new ArrayList<>();
            int i=0;
            while(i<L){
                if(!plainPathCell(path[i])){i++;continue;}
                int j=i;
                if(j+1<=L&&plainPathCell(path[j+1])){
                    int d=dirBetween(path[j],path[j+1],n);
                    if(d>=0){
                        j++;
                        while(j+1<=L&&plainPathCell(path[j+1])&&dirBetween(path[j],path[j+1],n)==d)j++;
                    }
                }
                if(j-i>=2){runs.add(new int[]{i,j}); i=j;} else i++;
            }
            shuffle(runs,rnd);
            boolean[] onPathCells=new boolean[total];
            for(int c:path)if(c>=0&&c<total)onPathCells[c]=true;
            for(int[] run:runs){
                if(placed>=count)break;
                int a=run[0], b=run[1];
                // 段内至少留一格普通落点：cap=b-a-1；如果从段尾格 b 沿原方向再往前一步会被挡住（墙/边界/特殊格/已在路径上的旧痕），
                // 冰面滑行会自然停在 b 上，于是 b 自己也能当冰面格（cap=b-a），不破坏见证路径
                int cap=b-a-1;
                int d=dirBetween(path[b-1],path[b],n);
                if(d>=0 && iceStopsAt(b,path[b],d,n,onPathCells))cap=b-a;
                if(cap<=0)continue;
                int k=Math.min(cap,count-placed);
                for(int t=1;t<=k;t++){
                    int c=path[a+t];
                    if(plainPathCell(c))grid[c]=ICE;
                }
                placed+=k;
            }
        }
        if(placed<count){ // 回退：路径外格子，优先紧挨见证路径的走道（玩家一定会看见/容易踩到），其次非死胡同走廊，最后才死胡同
            boolean[] reserved=new boolean[total];
            if(path!=null)for(int c:path)if(c>=0&&c<total)reserved[c]=true;
            if(portals!=null)for(int c:portals)if(c>=0&&c<total)reserved[c]=true;
            boolean[] pathCell=new boolean[total];
            if(path!=null)for(int c:path)if(c>=0&&c<total)pathCell[c]=true;
            int[] near=new int[total], corridor=new int[total], leaves=new int[total]; int nc=0, cc=0, lc=0;
            for(int i=0;i<total;i++){
                if(grid[i]!=OPEN||reserved[i]||gateNeed[i]>0)continue;
                boolean touches=false;
                int cx=i%n, cy=i/n;
                for(int d=0;d<4;d++){
                    if((walls[i]&(1<<d))!=0)continue;
                    int nx=cx+DX[d], ny=cy+DY[d];
                    if(nx<0||ny<0||nx>=n||ny>=n)continue;
                    if(pathCell[ny*n+nx]){touches=true;break;}
                }
                if(touches)near[nc++]=i; else if(openNeighbors(walls,n,i)>=2)corridor[cc++]=i; else leaves[lc++]=i;
            }
            shufflePrefix(near,nc,rnd); shufflePrefix(corridor,cc,rnd); shufflePrefix(leaves,lc,rnd);
            int idx=0;
            for(int k=placed;k<count;k++,idx++){
                int cell;
                if(idx<nc)cell=near[idx];
                else if(idx<nc+cc)cell=corridor[idx-nc];
                else if(idx<nc+cc+lc)cell=leaves[idx-nc-cc];
                else break;
                grid[cell]=ICE;
            }
        }
    }

    /** 封印格需要的已点亮符眼数（无封印/越界/旧存档返回 0）。 */
    public int gateNeedAt(int cell){return gateNeed!=null&&cell>=0&&cell<gateNeed.length?gateNeed[cell]:0;}
    /** 该格是否仍被封印（需已点亮符眼数不足）。 */
    public boolean gateClosed(int cell){int need=gateNeedAt(cell);return need>0&&next<need;}

    private boolean seen(int cell){for(int i=0;i<trailLen;i++)if(trail[i]==cell)return true;return false;}
    /** 该格是否已被刻入路径（客户端渲染传送阵「用过变灰」与旧痕判断用）。 */
    public boolean carved(int cell){return seen(cell);}
    /** 已刻路径长度（渲染迷雾视野时用）；trail 越界按 0 处理。 */
    public int trailCount(){return trail==null?0:Math.min(Math.max(0,trailLen),trail.length);}
    /** 本难度每局回刀上限（-1=不限）。 */
    public int undoLimit(Rules r){if("no_undo".equals(affix))return 0;return at(r==null?null:r.runeUndos,Math.clamp(difficulty,0,2),-1);}
    /** 剩余回刀次数（-1=不限）。 */
    public int undosLeft(Rules r){int lim=undoLimit(r);return lim<0?-1:Math.max(0,lim-Math.max(0,undosUsed));}
    /** 第 idx 个符眼是否已点亮（顺序与自由顺序两种模式统一）。 */
    public boolean eyeLit(int idx){
        if(idx<0)return false;
        return freeEyeOrder ? (eyeMask&(1<<idx))!=0 : idx<next;
    }
    /** 顺序模式下第 idx 个符眼是否为「下一个该点的」（自由顺序模式恒为 false）。 */
    public boolean eyeNext(int idx){return !freeEyeOrder && idx==next;}
    /** 是否所有符眼都已点亮。 */
    public boolean eyesDone(){return freeEyeOrder ? rows>0 && Integer.bitCount(eyeMask)>=rows : next>=rows;}
    /** 传送阵对数（旧存档 portals 为 null 时按 0 对处理）。 */
    public int portalCount(){return portals==null?0:portals.length/2;}
    private int portalPairOf(int cell){
        if(portals==null)return -1;
        for(int p=0;p*2+1<portals.length;p++)if(portals[p*2]==cell||portals[p*2+1]==cell)return p;
        return -1;
    }
    /** a、b 是否为同一对传送阵的两端（trail 末尾出现这种相邻两项即代表刚发生过传送）。 */
    private boolean portalJump(int a,int b){
        if(portals==null)return false;
        for(int p=0;p*2+1<portals.length;p++){
            int x=portals[p*2], y=portals[p*2+1];
            if((x==a&&y==b)||(x==b&&y==a))return true;
        }
        return false;
    }
    private static char portalLetter(int pair,int end){return (char)('A'+pair*2+end);}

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
                if(key<0||key>KEY_UNDO)return false;
                if(cols<=0||grid==null||grid.length!=cols*cols||walls==null||walls.length!=cols*cols||trail==null||trail.length<cols*cols)return false;
                if(steps>0 && ms-time<r.minStepMs)return false;
                if(key==KEY_UNDO){ // 回刀（docs/70 起受次数限制）：撤销最后一步；最后一步是传送则连 A、B 两端一起撤回（传送阵恢复可用）
                    if(trailLen<=1){feedback="没有可撤回的步骤";return true;} // 起点按 Z 只给本地反馈，不再让服务端判定为非法输入而踢出试炼
                    int lim=undoLimit(r);
                    boolean over=lim>=0 && undosUsed>=lim; // 免费次数用尽后仍可回刀，但每次记一次刻歪（不卡死）
                    boolean tele=trailLen>=2 && portalJump(trail[trailLen-2],trail[trailLen-1]);
                    trailLen-=tele?2:1;
                    position=trail[trailLen-1];
                    undosUsed++;
                    if(over){errors++;feedback=(tele?"回刀 · 撤回传送":"回刀")+"（超次）· 刻歪";}
                    else feedback=(tele?"回刀 · 撤回传送":"回刀")+undoSuffix(r);
                    steps++; time=ms; return true;
                }
                if((walls[position]&(1<<key))!=0){errors++;feedback="刻歪 · 撞墙";steps++;time=ms;return true;}
                int c=position%cols+DX[key], rw=position/cols+DY[key];
                if(c<0||rw<0||c>=cols||rw>=cols){errors++;feedback="刻歪 · 边界";steps++;time=ms;return true;}
                int p=rw*cols+c, cell=grid[p];
                if(cell==GOAL && !eyesDone()){errors++;feedback="符眼未点全 "+next+"/"+rows;steps++;time=ms;return true;}
                if(gateClosed(p)){errors++;feedback="刻歪 · 封印未解（需点亮 "+gateNeedAt(p)+" 个符眼）";steps++;time=ms;return true;}
                int prev=trailLen>=2?trail[trailLen-2]:-1;
                if(p==prev){ // 踩回上一步=回刀（计入回刀次数；免费次数用尽后仍可回，但记一次刻歪）
                    int lim=undoLimit(r);
                    boolean over=lim>=0 && undosUsed>=lim;
                    trailLen--; position=p; undosUsed++;
                    if(over){errors++;feedback="回刀（超次）· 刻歪";}
                    else feedback="回刀"+undoSuffix(r);
                    steps++; time=ms; return true;
                }
                if(seen(p)){errors++;feedback="刻歪 · 旧痕不可再刻";steps++;time=ms;return true;}
                if(cell>=EYE && cell<ICE){
                    int k=cell-EYE;
                    if(k<0||k>=rows){errors++;feedback="刻歪 · 符眼数据异常";steps++;time=ms;return true;}
                    if(freeEyeOrder){ // 符眼顺序不限（docs/70）：任意未点亮符眼都能点
                        boolean fresh=(eyeMask&(1<<k))==0;
                        if(fresh){eyeMask|=1<<k; next=Integer.bitCount(eyeMask);}
                        trail[trailLen++]=p; position=p;
                        feedback=fresh?"符眼 "+next+"/"+rows+" 点亮":"符眼 "+(k+1)+" 已点亮";
                    } else {
                        if(k>next){errors++;feedback="刻歪 · 应先刻符眼 "+(next+1);steps++;time=ms;return true;}
                        boolean fresh=k==next;
                        if(fresh)next++;
                        trail[trailLen++]=p; position=p;
                        feedback=fresh?"符眼 "+next+"/"+rows+" 点亮":"符眼 "+(k+1)+" 已点亮";
                    }
                    steps++; time=ms; return true;
                }
                // 传送阵（docs/67）：踩上 A/B 即跨墙落到另一端，跨墙步与传送各记 1 步，两端都刻入路径
                int pair=portalPairOf(p);
                if(pair>=0){
                    int pa=portals[pair*2], pb=portals[pair*2+1];
                    boolean oneWay=portalOneWay!=null && pair<portalOneWay.length && portalOneWay[pair];
                    int dest=-1, endAt=0, endTo=1;
                    if(portalLock && !eyesDone()){
                        feedback="传送阵未激活 · 先点齐符眼";
                    }else{
                        if(p==pa){dest=pb;endAt=0;endTo=1;}
                        else if(!oneWay){dest=pa;endAt=1;endTo=0;}
                        if(dest>=0 && ((grid[dest]>=EYE && grid[dest]<ICE) || grid[dest]==GOAL || seen(dest))){
                            feedback="传送失效 · 落点已被刻过"; dest=-1;
                        }
                    }
                    if(dest>=0){
                        trail[trailLen++]=p; trail[trailLen++]=dest; position=dest;
                        portalFxFrom=p; portalFxTo=dest; portalFxAt=System.nanoTime()/1000000L;
                        feedback="传送 "+portalLetter(pair,endAt)+" → "+portalLetter(pair,endTo);
                        steps+=2; time=ms; return true; // 走进阵 1 步 + 传送 1 步
                    }
                    trail[trailLen++]=p; position=p; steps++; time=ms; return true; // 未发动：按普通地板刻下
                }
                trail[trailLen++]=p; position=p;
                if(cell==GOAL){done=true; feedback="收笔完成";}
                else if(cell==ICE){ // 冰面滑行（docs/70）：进入后沿当前方向继续滑，停在普通走道或前方不可进
                    boolean slid=false;
                    while(grid[position]==ICE){
                        if((walls[position]&(1<<key))!=0)break;
                        int sc=position%cols+DX[key], sr=position/cols+DY[key];
                        if(sc<0||sr<0||sc>=cols||sr>=cols)break;
                        int q=sr*cols+sc, qc=grid[q];
                        if(qc!=OPEN && qc!=ICE)break; // 符眼 / 出口前停住
                        if(portalPairOf(q)>=0)break;    // 传送阵前停住（不滑进传送阵，避免不触发传送）
                        if(gateNeedAt(q)>0)break;       // 封印格前停住（不滑进封印）
                        if(seen(q))break;              // 不滑回旧痕
                        if(trailLen>=trail.length)break;
                        trail[trailLen++]=q; position=q; steps++; slid=true;
                    }
                    feedback=slid?"冰面滑行":"冰面 · 无法滑动";
                }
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
    private String undoSuffix(Rules r){int left=undosLeft(r);return left<0?"":"（剩 "+left+" 次）";}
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
                // 灵纹迷宫：刻歪按 wallPenalty 扣；步数超过「标准步数 + runeSlack 容差」的部分按 slowPenalty 折算（与时间无关）；词缀 tight_steps 把容差清零
                float slackFactor="tight_steps".equals(affix)?0f:Math.max(0f,r.runeSlack);
                int slack=Math.round(par*slackFactor);
                int extra=Math.max(0,steps-par-slack);
                yield 1-errors*r.wallPenalty-(par<=0?0f:(extra/(float)par)*r.slowPenalty);
            }
            default -> 1-errors*r.trapCost+(bonus?r.reward:0)-Math.max(0,(last-first)/(8f*r.polishMs)-1)*r.slowPenalty;
        };
        return Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1,raw)));
    }
}
