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
    /** 宝石·嵌灵解纹（docs/79；2027-01-02 改版）：4 位灵纹密码（符号 0..gemSymbols-1）、**不限猜测次数**；
     *  gemRevealMask 记录已由提示固定的位（bit i=1），gemTries/gemExact/gemPartial 记录每次有效猜测与金/银点供两端绘制/存档恢复。 */
    public int gemLen=4, gemSymbols=5, gemSolved, gemRevealMask;
    public int[] gemCode=new int[0], gemGuess=new int[0], gemTries=new int[0], gemExact=new int[0], gemPartial=new int[0];
    /** 旧版「次数用尽失败」兼容字段（新版不限次数不再置 true）。 */
    public boolean failed;
    /** 本次镶嵌是否由「跳过」按钮直接结算（结果文案显示「已跳过解纹」；契合固定 90%）。 */
    public boolean gemSkipped;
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
    /** true 时需点亮至少 portalNeed 个符眼后传送阵才激活（踩上去按普通地板处理，且照常刻入路径）。 */
    public boolean portalLock;
    /** 传送阵激活所需的已点亮符眼数（docs/78：每局 0~眼睛数随机；0 表示旧存档/不锁定，此时 portalLock 为 false；旧存档 portalLock=true 且 portalNeed=0 按「全部符眼」兼容）。 */
    public int portalNeed;
    /** 已使用的回刀次数（docs/70）：踩回上一步与 KEY_UNDO 共用，旧存档缺省为 0=未用；上限见 Rules.runeUndos。 */
    public int undosUsed;
    /** 符眼是否顺序不限（docs/70，极限默认开启）：开启时 eyeMask 记录已点亮位图，next=已点亮个数；顺序模式下用 next 即可。 */
    public boolean freeEyeOrder;
    public int eyeMask;
    /** 每局随机词缀（docs/71）：空=无；取值 mist / no_undo / free_order / ice / portal_lock / tight_steps，生成时按 seed 从 Rules.runeAffixPool 抽取。 */
    public String affix="";
    /** 封印格（docs/71）：gateNeed[cell] &gt; 0 表示该格需已点亮至少 gateNeed[cell] 个符眼才可进入；长度 0 或旧存档缺失=无封印。 */
    public int[] gateNeed=new int[0];
    /** 迷雾探索记录（docs/75）：explored 位图每格 1 bit，记录「曾被照亮过」的格子；只增不减（退一步/重刻/传送都不清除），随存档与网络同步。 */
    public long[] explored=new long[0];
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
        else if(kind.equals("gem")) initGemCipher();
    }

    // ---------- 宝石 · 嵌灵解纹（docs/79：Mastermind 式 4 位灵纹推断小游戏） ----------
    /** 初始化解纹密码：4 位、5 种符号（可重复，排除全同）；用 splitmix64 从种子派生，避免相邻种子相关。 */
    private void initGemCipher(){
        gemLen=4; gemSymbols=5; gemSolved=0; gemRevealMask=0; failed=false; gemSkipped=false;
        gemGuess=new int[gemLen]; Arrays.fill(gemGuess,-1);
        gemTries=new int[0]; gemExact=new int[0]; gemPartial=new int[0];
        long z=seed+0x434950484552L;
        gemCode=new int[gemLen];
        for(int attempt=0;attempt<64;attempt++){
            int[] c=new int[gemLen]; boolean allSame=true;
            for(int i=0;i<gemLen;i++){
                z+=0x9E3779B97F4A7C15L;
                long x=z;
                x=(x^(x>>>30))*0xBF58476D1CE4E5B9L;
                x=(x^(x>>>27))*0x94D049BB133111EBL;
                x=x^(x>>>31);
                c[i]=(int)Long.remainderUnsigned(x,gemSymbols);
                if(i>0&&c[i]!=c[0])allSame=false;
            }
            if(!allSame||attempt==63){gemCode=c;break;}
        }
    }
    /** 已提交的有效猜测次数（重复猜测不计入历史）。 */
    public int cipherAttempts(){return gemExact==null?0:gemExact.length;}
    /** 已使用提示次数（固定位数）。 */
    public int cipherHints(){return Integer.bitCount(gemRevealMask);}
    /** 第 i 位是否已被提示固定。 */
    public boolean cipherFixed(int i){return i>=0&&i<gemLen&&(gemRevealMask&(1<<i))!=0;}
    /** 把一次猜测（每格 3 bit）打包成 int，供历史存档与绘制。 */
    public static int cipherPack(int[] g){
        int v=0;
        for(int i=0;i<g.length;i++)v|=(g[i]&7)<<(i*3);
        return v;
    }
    /** 从打包值取出第 i 格符号。 */
    public static int cipherAt(int packed,int i){return (packed>>(i*3))&7;}
    /** 契合度（=宝石属性倍率）：0 次提示 100%，每多 1 次提示 -3%（97/94/91），4 次及跳过 90%。 */
    public static float gemScaleForHints(int hints){
        return Math.max(0.90f,1f-0.03f*Math.max(0,hints));
    }
    public float gemScale(){return gemScaleForHints(cipherHints());}
    public float cipherQuality(){return gemScale();}
    /** 解纹输入：0..gemSymbols-1 填未固定的下一个空位（固定位不可改）；CIPHER_BACK/CLEAR 只作用于未固定位；
     *  CIPHER_HINT 固定最左未定位（最多 4 次）；CIPHER_SUBMIT 提交并记录金/银点（重复猜测不记录）；CIPHER_RECALL_BASE+i 回填历史。 */
    private boolean acceptCipher(int key,int ms){
        if(done||gemSolved>0)return false;
        if(key>=CIPHER_RECALL_BASE){
            int idx=key-CIPHER_RECALL_BASE;
            if(idx<0||idx>=cipherAttempts())return false;
            int packed=gemTries[idx];
            for(int i=0;i<gemLen;i++)if(!cipherFixed(i))gemGuess[i]=cipherAt(packed,i);
            feedback="已回填第 "+(idx+1)+" 次猜测";
            steps++; time=ms; return true;
        }
        if(key>=0&&key<gemSymbols){
            int slot=-1; for(int i=0;i<gemLen;i++)if(!cipherFixed(i)&&gemGuess[i]<0){slot=i;break;}
            if(slot<0)feedback="没有可填的位置（已填满或已固定）";
            else {gemGuess[slot]=key; feedback="";}
        } else if(key==CIPHER_BACK){
            int slot=-1; for(int i=gemLen-1;i>=0;i--)if(!cipherFixed(i)&&gemGuess[i]>=0){slot=i;break;}
            if(slot>=0)gemGuess[slot]=-1;
            feedback="退格";
        } else if(key==CIPHER_CLEAR){
            for(int i=0;i<gemLen;i++)if(!cipherFixed(i))gemGuess[i]=-1;
            feedback="已清空未固定位";
        } else if(key==CIPHER_HINT){
            int pos=-1; for(int i=0;i<gemLen;i++)if(!cipherFixed(i)){pos=i;break;}
            if(pos<0){feedback="已全部固定";}
            else{
                gemRevealMask|=1<<pos; gemGuess[pos]=gemCode[pos];
                int sym=gemCode[pos];
                String nm=sym>=0&&sym<CIPHER_NAMES.length?CIPHER_NAMES[sym]:String.valueOf(sym+1);
                feedback="提示：第 "+(pos+1)+" 位固定为「"+nm+"」 · 当前契合 "+Math.round(gemScale()*100)+"%";
            }
        } else if(key==CIPHER_SUBMIT){
            for(int i=0;i<gemLen;i++)if(gemGuess[i]<0){feedback="请先填满 "+gemLen+" 枚灵纹";steps++;time=ms;return true;}
            int packed=cipherPack(gemGuess);
            for(int i=0;i<cipherAttempts();i++)if(gemTries[i]==packed){feedback="这组灵纹已经猜过了（重复提交不记录）";steps++;time=ms;return true;}
            int[] code=gemCode.clone(), guess=gemGuess.clone();
            int exact=0;
            for(int i=0;i<gemLen;i++)if(guess[i]==code[i]){exact++;code[i]=-1;guess[i]=-1;}
            int[] fc=new int[gemSymbols], fg=new int[gemSymbols];
            for(int i=0;i<gemLen;i++){if(code[i]>=0)fc[code[i]]++; if(guess[i]>=0)fg[guess[i]]++;}
            int partial=0; for(int s=0;s<gemSymbols;s++)partial+=Math.min(fc[s],fg[s]);
            int n=cipherAttempts();
            gemTries=Arrays.copyOf(gemTries,n+1); gemTries[n]=packed;
            gemExact=Arrays.copyOf(gemExact,n+1); gemExact[n]=exact;
            gemPartial=Arrays.copyOf(gemPartial,n+1); gemPartial[n]=partial;
            for(int i=0;i<gemLen;i++)gemGuess[i]=cipherFixed(i)?gemCode[i]:-1;
            if(exact==gemLen){gemSolved=n+1;done=true;feedback="解纹成功 · 契合 "+Math.round(gemScale()*100)+"%";}
            else feedback="全对 "+exact+" · 错位 "+partial+(exact==gemLen-1?" · 只差 1 位":"");
        } else return false;
        steps++; time=ms; return true;
    }

    // ---------- 铭文 · 灵纹迷宫（docs/59 v2 + docs/67 传送阵 + docs/74 v4「可擦改的一笔刻符」） ----------
    // 每格四面墙位掩码：bit d（1<<d）为 1 表示方向 d 有墙，方向 0=北,1=东,2=南,3=西。
    // grid 仍用：1=走道，2=起点（入口），3=终点（出口），4+k=第 k 个符眼；所有格都是可走格，通行只看墙。
    // v4 规则：从入口起笔，四方向沿无墙通路刻下去；灵纹不能碰到自己（除上一格以外的旧痕格不可进）；
    // 走向上一格 / Z = 擦掉最后一格（退一步），R = 一键回到入口重刻：都不限次、不扣分、不计入铭纹长度；
    // 符眼按规则点亮（顺序模式 1→N，自由顺序任意），全亮后走进出口收笔；撞墙 / 未轮到 / 封印未解 / 提前出口都只是原地提示。
    // 结算只看最终铭纹长度（trailLen-1）与标准 par 的差（docs/74）。
    // 传送阵（docs/67）：portals[2p]=A 端、portals[2p+1]=B 端；踩上即跨墙落到另一端，走进阵 1 步 + 传送 1 步，两端都刻入路径
    // （旧痕不可再入 → 每对天然一局一次）；单向对只在 A 端触发；portalLock 时需点亮 portalNeed 个符眼后激活（docs/78：每局随机门槛）；落点已是旧痕则不发动。
    private static final int OPEN=1, START=2, GOAL=3, EYE=4;
    /** 冰面滑行格（docs/70）：进入后沿移动方向继续滑动，直到下一格不可进（墙/边界/符眼/终点/传送阵/旧痕）或落到普通走道为止。 */
    public static final int ICE=13;
    private static final int WALL_E=1<<1, WALL_W=1<<3;
    private static final int[] DX={0,1,0,-1}, DY={-1,0,1,0};
    private static final int MAZE_ATTEMPTS=48;
    private static final int START_PAIRS=10;
    /** 退一步键（Trial.accept 的 key=KEY_UNDO）：擦掉最后一格（v4 起免费不限次）；若最后一步是传送则连 A、B 两端一起撤回。 */
    public static final int KEY_UNDO=4;
    /** 重刻键（Trial.accept 的 key=KEY_RESTART）：清空整条灵纹、回到入口重新下笔（v4 起免费不限次，不计入铭纹长度）。 */
    public static final int KEY_RESTART=5;
    /** 嵌灵解纹（docs/79）按键：0..gemSymbols-1 = 选择灵纹符号；CIPHER_SUBMIT 提交，CIPHER_BACK 退格，CIPHER_CLEAR 清空，
     *  CIPHER_HINT 固定一位（最多 4 次），CIPHER_RECALL_BASE+i 回填第 i 次历史猜测。 */
    public static final int CIPHER_SUBMIT=5, CIPHER_BACK=6, CIPHER_CLEAR=7, CIPHER_HINT=8, CIPHER_RECALL_BASE=16;
    /** 跳过解纹直接镶嵌的契合度（docs/79：0/1/2/3/4 次提示 = 100/97/94/91/90%，跳过 = 90%）。 */
    public static final float GEM_SKIP_SCALE=0.90f;
    /** 灵纹符号显示名（与客户端调色条一致）。 */
    public static final String[] CIPHER_NAMES={"赤","金","翠","青","紫"};

    /** 一次成功生成的盘面数据：path 为见证路线（含传送跳跃：相邻两项可不相邻，对应一次传送），eyeCells 为各符眼格（按编号顺序）。 */
    private record Carved(int[] walls,int start,int goal,int[] path,int par,int[] portals,boolean[] oneWay,int portalNeed,int[] eyeCells){}

    /**
     * 生成灵纹迷宫（docs/59 v2 + docs/67 传送阵 + docs/74 生成算法 v3）：
     * 1) 随机回溯（DFS）生成完美迷宫（n=9/11/13），按 runeBraid 比例编织死胡同形成回路（v4 默认 35/45/55%，让路线有得选）；
     * 2) 入口在左边界随机行、出口在右边界随机行，边界留缺口；每个迷宫换最多 START_PAIRS 组起终点行；
     * 3) 按难度放置传送阵（docs/67/72/78）：见证路线上作为捷径（par 含传送）；单档铺点模式下每局随机解锁门槛（0~符眼数，0=开局可用），
     *    传送阵 A 摆在第 k 个符眼之后，k 个符眼在 A 前、其余在 B 之后；可选 2 对时第二对为单向诱饵（默认关）；
     * 4) 符眼沿见证路线摆放（旧的非铺点锁定模式要求全部符眼在传送阵 A 之前）；自由顺序模式再用状态 BFS 求真正最短的访问路线；
     * 5) par=见证路线步数（含传送的 1 步），落在 [runePathMin, runePathMax]×n；
     * 6) 决策段筛选：按必过节点切段，要求至少 1 段（普通）/ 2 段（困难、极限）存在「只长 ≤3 步的备选路线」，否则换种子重试，
     *    最多尝试 MAZE_ATTEMPTS×START_PAIRS 个候选，都不满足时取第一个可用候选（仍保证可解）。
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
        // docs/78：单档铺点模式下传送阵解锁门槛不再固定为「全部符眼」——每局在 0~eyes 之间随机（0=开局即可用）；
        // 若锁定来自 portal_lock 词缀则保持「全部符眼」；非铺点分支（旧配置）仍按全部符眼。
        int forcedNeed="portal_lock".equals(affix)?eyes:-1;
        boolean decoy=pairs>=2 && !optional && flag(rules.runePortalDecoy,diff);
        int minSkip=Math.max(1,rules.runePortalMinSkip), maxSkip=Math.max(minSkip,rules.runePortalMaxSkip);
        int needChoices=diff==0?1:2;
        boolean spread=pairs>0 && !optional && !decoy;
        Random rnd=new Random(seed^0x9E3779B97F4A7C15L);
        Carved res=null, fallback=null, bestSpread=null;
        int bestSpreadScore=-1;
        int mazeLimit=spread?Math.min(MAZE_ATTEMPTS,SPREAD_MAZE_TRIES):MAZE_ATTEMPTS;
        for(int maze=0;maze<mazeLimit && res==null;maze++){
            int[] base=perfectMaze(n,rnd);
            braidMaze(base,n,braid,rnd);
            if(spread){
                // 生成算法 v4（docs/77）：枚举左右边界所有出入口组合 → 预先按「路线穿过的象限数、长度」排序，挑最绕最长的几条；
                // 沿路线前段铺符眼、后段摆传送阵；候选按棋盘利用度评分，最优者胜出（找到满格候选立即收工）。
                List<int[]> raw=new ArrayList<>();
                int lo=minLen+minSkip, hi=maxLen+maxSkip;
                for(int sr=0;sr<n;sr++){
                    int[] dist=bfsDist(base,n,sr*n);
                    for(int gr=0;gr<n;gr++){
                        int L0=dist[gr*n+n-1];
                        if(L0>=lo&&L0<=hi)raw.add(new int[]{sr,gr,L0});
                    }
                }
                shuffle(raw,rnd);
                List<int[]> sp=new ArrayList<>(); // {sr,gr,L0,quads,reveal}
                for(int[] pr:raw){
                    int[] pth=bfsPath(base,n,pr[0]*n,pr[1]*n+n-1);
                    if(pth==null)continue;
                    sp.add(new int[]{pr[0],pr[1],pth.length-1,quadMask(n,pth),revealCount(n,pth)});
                }
                sp.sort((a,b)->{
                    int qa=Integer.bitCount(a[3]), qb=Integer.bitCount(b[3]);
                    if(qa!=qb)return qb-qa;
                    if(a[4]!=b[4])return b[4]-a[4]; // 同样穿满四象限时，优先照亮格数多的路线
                    return b[2]-a[2];
                });
                int lim=Math.min(sp.size(),SPREAD_PAIR_TRIES);
                for(int pi=0;pi<lim&&res==null;pi++){
                    int[] pr=sp.get(pi);
                    int[] walls=base.clone();
                    int s=pr[0]*n, g=pr[1]*n+n-1;
                    walls[s]&=~WALL_W; walls[g]&=~WALL_E;
                    int[] path=bfsPath(walls,n,s,g);
                    if(path==null||path.length-1!=pr[2])continue;
                    Carved cand=placeSpread(n,eyes,walls,s,g,path,minLen,maxLen,minSkip,maxSkip,lock,forcedNeed,rnd);
                    if(cand==null)continue;
                    if(freeOrder)cand=refineFreeOrder(n,walls,cand,minLen);
                    int sc=spreadScore(n,cand);
                    if(sc>bestSpreadScore){bestSpreadScore=sc;bestSpread=cand;}
                    if(!spreadCoverageOK(n,cand,true))continue;
                    if(nearTieSegments(n,walls,cand.path,cand.eyeCells,cand.portals,cand.oneWay)>=needChoices)res=cand;
                }
                continue;
            }
            for(int spn=0;spn<START_PAIRS && res==null;spn++){
                int sr=rnd.nextInt(n), gr=rnd.nextInt(n);
                if(sr==gr)gr=(gr+1)%n;
                int[] walls=base.clone();
                int s=sr*n, g=gr*n+n-1;
                walls[s]&=~WALL_W; // 左侧入口缺口
                walls[g]&=~WALL_E; // 右侧出口缺口
                int[] plain=bfsPath(walls,n,s,g);
                if(plain==null)continue;
                Carved cand;
                if(pairs<=0) cand=tryPlain(n,eyes,walls,s,g,plain,minLen,maxLen);
                else if(optional) cand=tryOptional(n,eyes,walls,s,g,plain,minLen,maxLen,minSkip,rnd);
                else cand=tryRequired(n,eyes,walls,s,g,plain,minLen,maxLen,minSkip,maxSkip,decoy,lock,rnd);
                if(cand==null)continue;
                if(freeOrder)cand=refineFreeOrder(n,walls,cand,minLen);
                if(fallback==null)fallback=cand;
                if(nearTieSegments(n,walls,cand.path,cand.eyeCells,cand.portals,cand.oneWay)>=needChoices){res=cand;break;}
            }
        }
        if(res==null)res=spread?bestSpread:fallback;
        if(res==null){ carveFallback(n,eyes,rules,diff,freeOrder); return; }
        buildBoard(n,res.start,res.goal,res.eyeCells,res.walls,res.path,res.portals,res.oneWay,res.portalNeed,freeOrder);
        reveal(fogAt(rules,diff),res.start); // 永久迷雾（docs/75）：开局照亮入口周围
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
    /** 每局词缀（docs/71）：用独立种子随机（不影响迷宫生成用的 rnd），与已有规则重复的自动跳过；no_undo 在 v4（docs/74）已退役不再抽到。 */
    private String rollAffix(Rules rules,int diff){
        if(!flag(rules.runeAffixEnabled,diff))return "";
        String pool=rules.runeAffixPool; if(pool==null||pool.isBlank())return "";
        List<String> cands=new ArrayList<>();
        for(String raw:pool.split(",")){
            String s=raw.trim();
            if(s.isEmpty()||!AFFIXES.contains(s))continue;
            if(s.equals("no_undo"))continue; // 退一步/重刻免费不限次（docs/74），「无回刀」词缀没有意义，旧配置里残留也跳过
            if(s.equals("tight_steps"))continue; // 「步数零容忍」已退役（docs/75），旧配置里残留也跳过
            if(s.equals("mist")&&at(rules.runeFogRadius,diff,0)>0)continue; // 迷雾已是固定规则时跳过 mist 词缀
            if(s.equals("free_order")&&flag(rules.runeFreeEyeOrder,diff))continue;
            if(s.equals("portal_lock")&&(flag(rules.runePortalLock,diff)||flag(rules.runePortalOptional,diff)||at(rules.runePortalPairs,diff,0)<=0))continue;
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

    /** 自由顺序（仅配置/词缀开启时）：用状态 BFS 求真正最短的访问次序替换见证路线（docs/74）；不更短则保持原样。 */
    private static Carved refineFreeOrder(int n,int[] walls,Carved cand,int minLen){
        int[] better=bestFreeOrderPath(n,walls,cand.start,cand.goal,cand.eyeCells,cand.portals,cand.oneWay,cand.portalNeed>0);
        if(better!=null&&better.length-1>=minLen&&better.length<cand.path.length)
            return new Carved(cand.walls,cand.start,cand.goal,better,better.length-1,cand.portals,cand.oneWay,cand.portalNeed,cand.eyeCells);
        return cand;
    }

    /** 无传送阵（配置关闭）：见证路径即普通最短路。 */
    private static Carved tryPlain(int n,int eyes,int[] walls,int s,int g,int[] path,int minLen,int maxLen){
        int L=path.length-1;
        if(L<minLen||L>maxLen)return null;
        int[] idx=pickIndices(1,L-1,eyes);
        if(idx==null)return null;
        return new Carved(walls,s,g,path,L,new int[0],new boolean[0],0,eyeCellsOf(path,idx));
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
                return new Carved(walls,s,g,path,L,new int[]{pa,pb},new boolean[]{false},0,eyeCellsOf(path,eyeIdx));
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
                return new Carved(walls,s,g,path,par,portals,oneWay,lock?eyes:0,eyeCellsOf(path,eyeIdx));
            }
        }
        return null;
    }
    private static int[] eyeCellsOf(int[] path,int[] idx){
        int[] out=new int[idx.length];
        for(int k=0;k<idx.length;k++)out[k]=path[idx[k]];
        return out;
    }
    // ---------- 生成算法 v4：挑最长的出入口最短路 + 全盘铺符眼（docs/77） ----------
    /** 棋盘利用度门槛：沿见证路线走一圈（迷雾半径 1）至少照亮多少百分比棋盘（docs/77）。 */
    static final int SPREAD_COVER_PCT=58;
    /** 每张迷宫最多试几条「最绕最长出入口最短路」候选（docs/77）。 */
    private static final int SPREAD_PAIR_TRIES=16;
    /** 铺点模式最多换几张迷宫（找不到满格候选就取已试候选里评分最高的，控制耗时；docs/77）。 */
    private static final int SPREAD_MAZE_TRIES=24;
    /**
     * 生成算法 v4（docs/77 + docs/78）：符眼/传送阵不再挤在最短路的某一小段上，而是铺满整张棋盘——
     * ① 每张迷宫枚举左右边界的所有出入口组合，只保留路线长在 [minLen+minSkip, maxLen+maxSkip] 的组合，按穿四象限/照亮格数/长度排序；
     * ② 每局随机决定传送阵解锁门槛 wantK（0~eyes；portal_lock 词缀强制为 eyes），把 A 摆在路线第 wantK 个符眼之后；
     * ③ 符眼按 wantK 分布在两段：A 之前 [1..A−1] 等距摆 wantK 个、B 之后 [B+1..L−1] 等距摆另外 eyes−wantK 个；
     * ④ 传送阵 A→B 跳过 skip∈[minSkip,maxSkip] 步，par = 路线长 − skip；A 到达时正好点亮 wantK 个符眼，锁定门槛自然满足；
     * ⑤ 候选还要过「棋盘利用度」筛选（四象限都有符眼、眼间距 ≥3、沿线照亮 ≥58% 棋盘）。
     */
    private static Carved placeSpread(int n,int eyes,int[] walls,int s,int g,int[] path,int minLen,int maxLen,int minSkip,int maxSkip,boolean lockRule,int forcedNeed,Random rnd){
        int L0=path.length-1;
        List<int[]> tries=new ArrayList<>(); // {i(A 下标), skip}
        for(int skip=minSkip;skip<=maxSkip;skip++){
            int par=L0-skip;
            if(par<minLen||par>maxLen)continue;
            int iMax=L0-2-skip; // j=i+skip+1 ≤ L0-1（B 必须在出口之前）
            for(int i=iMax;i>=1;i--) tries.add(new int[]{i,skip}); // A 可在路线上任意位置（docs/78：不再固定排在最后）
        }
        if(tries.isEmpty())return null;
        shuffle(tries,rnd);
        // docs/78：每局随机决定传送阵解锁门槛 wantK（0=开局即可用，1..eyes=点亮这么多个符眼后激活）；
        // portal_lock 词缀强制保持「全部符眼」。wantK 也决定 A 前面摆几个符眼、B 后面摆几个，符眼随传送阵自然铺到路线两段。
        int wantK=forcedNeed>=0?Math.min(forcedNeed,eyes):rnd.nextInt(eyes+1);
        for(int pass=0;pass<2;pass++){
            int lim=Math.min(tries.size(),pass==0?24:24);
            Carved best=null; int bestScore=-1;
            for(int t=0;t<lim;t++){
                int i=tries.get(t)[0], skip=tries.get(t)[1];
                int j=i+skip+1;
                int A=path[i], B=path[j];
                if(manhattan(A,B,n)<3)continue;
                int kLo=Math.max(0,eyes-(L0-j-1)), kHi=Math.min(eyes,i-1);
                if(kLo>kHi)continue;
                int k=pass==0?wantK:kLo+rnd.nextInt(kHi-kLo+1);
                if(k<kLo||k>kHi)continue;
                int bc=k, ac=eyes-k;
                int[] b0=bc>0?pickIndices(1,i-1,bc):new int[0];
                int[] a0=ac>0?pickIndices(j+1,L0-1,ac):new int[0];
                if(b0==null||a0==null)continue;
                int[] baseIdx=concat(b0,a0);
                int[] wit=new int[i+1+(L0-j+1)];
                System.arraycopy(path,0,wit,0,i+1);
                System.arraycopy(path,j,wit,i+1,L0-j+1);
                int need=lockRule&&k>0?k:0;
                // 同一 (i,skip,k) 下微调符眼下标（±1，保持递增），取铺得最开的那个
                for(int v=0;v<4;v++){
                    int[] bIdx=bc>0?varyEyeIdx(b0,1,i-1,rnd):b0;
                    int[] aIdx=ac>0?varyEyeIdx(a0,j+1,L0-1,rnd):a0;
                    int[] idx=v==0?baseIdx:concat(bIdx,aIdx);
                    Carved cand=new Carved(walls,s,g,wit,L0-skip,new int[]{A,B},new boolean[]{false},need,eyeCellsOf(path,idx));
                    int sc=spreadScore(n,cand);
                    if(sc>bestScore){bestScore=sc;best=cand;}
                }
            }
            if(best!=null)return best;
        }
        return null;
    }
    private static int[] concat(int[] a,int[] b){
        if(a.length==0)return b.clone();
        if(b.length==0)return a.clone();
        int[] out=new int[a.length+b.length];
        System.arraycopy(a,0,out,0,a.length);
        System.arraycopy(b,0,out,a.length,b.length);
        return out;
    }
    /** 符眼下标微调（±1，保持严格递增且在 [lo,hi] 内），用来在路线同一段上把符眼挪到更分散的格子。 */
    private static int[] varyEyeIdx(int[] base,int lo,int hi,Random rnd){
        int[] a=base.clone();
        for(int k=0;k<a.length;k++){
            int v=Math.clamp(a[k]+rnd.nextInt(3)-1,lo,hi);
            if(k>0)v=Math.max(v,a[k-1]+1);
            if(k<a.length-1)v=Math.min(v,hi-(a.length-1-k));
            a[k]=v;
        }
        return a;
    }
    /** 格子集合落在哪些 2×2 象限（bit0 左上、bit1 右上、bit2 左下、bit3 右下）。 */
    private static int quadMask(int n,int[] cells){
        int m=0;
        for(int e:cells)if(e>=0&&e<n*n)m|=1<<((e/n>=n/2?2:0)+(e%n>=n/2?1:0));
        return m;
    }
    /** 棋盘利用度评分（docs/77）：象限覆盖数 >> 符眼最小间距 ≥ 沿线照亮比例 ≥ 符眼外接框跨度。 */
    private static int spreadScore(int n,Carved cand){
        int total=n*n;
        int qc=Integer.bitCount(quadMask(n,cand.eyeCells));
        int minD=n*2;
        int rmin=n, rmax=-1, cmin=n, cmax=-1;
        for(int i=0;i<cand.eyeCells.length;i++){
            int e=cand.eyeCells[i];
            rmin=Math.min(rmin,e/n); rmax=Math.max(rmax,e/n);
            cmin=Math.min(cmin,e%n); cmax=Math.max(cmax,e%n);
            for(int j=i+1;j<cand.eyeCells.length;j++)minD=Math.min(minD,manhattan(e,cand.eyeCells[j],n));
        }
        if(cand.eyeCells.length<2)minD=5;
        int reveal=revealCount(n,cand.path)*100/Math.max(1,total);
        return qc*1000+Math.min(minD,6)*80+reveal*12+(rmax-rmin+cmax-cmin)*10;
    }
    /** 单源 BFS 距离（只看墙；-1=不可达）。 */
    private static int[] bfsDist(int[] walls,int n,int start){
        int total=n*n;
        int[] dist=new int[total]; Arrays.fill(dist,-1);
        int[] q=new int[total]; int qh=0,qt=0; q[qt++]=start; dist[start]=0;
        while(qh<qt){
            int cur=q[qh++]; int c=cur%n, r=cur/n;
            for(int d=0;d<4;d++){
                if((walls[cur]&(1<<d))!=0)continue;
                int nc=c+DX[d], nr=r+DY[d];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                int nb=nr*n+nc;
                if(dist[nb]!=-1)continue;
                dist[nb]=dist[cur]+1; q[qt++]=nb;
            }
        }
        return dist;
    }
    /** 沿路线的「照亮格数」（以路线每格为中心、曼哈顿距离 ≤1 的并集，等于迷雾规则下沿这条线走一圈能看到的格子数）。 */
    static int revealCount(int n,int[] path){
        int total=n*n; boolean[] vis=new boolean[total];
        for(int cell:path){
            int cx=cell%n, cy=cell/n;
            for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                if(Math.abs(dx)+Math.abs(dy)>1)continue;
                int nx=cx+dx, ny=cy+dy;
                if(nx>=0&&ny>=0&&nx<n&&ny<n)vis[ny*n+nx]=true;
            }
        }
        int c=0; for(boolean b:vis)if(b)c++;
        return c;
    }
    /** 棋盘利用度筛选（docs/77）：四象限都有符眼、任意两符眼曼哈顿距离 ≥3、沿线照亮 ≥SPREAD_COVER_PCT% 棋盘。 */
    private static boolean spreadCoverageOK(int n,Carved cand,boolean spread){
        if(!spread)return true;
        int total=n*n;
        boolean[] q=new boolean[4];
        for(int e:cand.eyeCells){
            if(e<0||e>=total)return false;
            q[(e/n>=n/2?2:0)+(e%n>=n/2?1:0)]=true;
        }
        for(boolean b:q)if(!b)return false;
        for(int i=0;i<cand.eyeCells.length;i++)for(int j=i+1;j<cand.eyeCells.length;j++)
            if(manhattan(cand.eyeCells[i],cand.eyeCells[j],n)<3)return false;
        return revealCount(n,cand.path)*100>=total*SPREAD_COVER_PCT;
    }

    /** 兜底盘面（极端情况）：横穿走廊，无传送阵。 */
    private void carveFallback(int n,int eyes,Rules rules,int diff,boolean freeOrder){
        int total=n*n; int[] walls=new int[total]; Arrays.fill(walls,0b1111);
        for(int c=0;c<n-1;c++){walls[c]&=~WALL_E;walls[c+1]&=~WALL_W;}
        walls[0]&=~WALL_W; walls[n-1]&=~WALL_E;
        int[] path=new int[n]; for(int i=0;i<n;i++)path[i]=i;
        int[] eyeCells=new int[Math.min(eyes,n-2)];
        for(int k=0;k<eyeCells.length;k++)eyeCells[k]=1+k;
        buildBoard(n,0,n-1,eyeCells,walls,path,new int[0],new boolean[0],0,freeOrder);
        reveal(fogAt(rules,diff),0);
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

    /**
     * 自由顺序最优路线（docs/74 生成算法 v3）：在「格 × 已点亮符眼位 × 已用传送位」状态图上 BFS，
     * 求从入口点亮全部符眼再到出口的最短路线（锁定传送阵时只有点齐符眼才允许走传送边；每对传送阵只能用一次）。
     * 只有重建出的路线是「不重复格子的简单路线」且通过合法性校验时才采用，否则返回 null（保留生成器原见证路线）。
     */
    static int[] bestFreeOrderPath(int n,int[] walls,int start,int goal,int[] eyeCells,int[] portals,boolean[] oneWay,boolean lock){
        int total=n*n, E=eyeCells==null?0:eyeCells.length, P=portals==null?0:portals.length/2;
        if(E<=0||E>20||total<=0)return null;
        int[] eyeBit=new int[total];
        for(int k=0;k<E;k++){
            int c=eyeCells[k];
            if(c<0||c>=total||eyeBit[c]!=0)return null;
            eyeBit[c]=1<<k;
        }
        int full=(1<<E)-1, masks=1<<E, psN=1<<Math.max(0,P);
        long states=(long)total*masks*psN;
        if(states>240000)return null;
        int stCount=(int)states;
        int[] prev=new int[stCount]; Arrays.fill(prev,-2);
        int startState=eyeBit[start]*total+start; // ps=0
        prev[startState]=-1;
        int[] queue=new int[stCount]; int qh=0, qt=0; queue[qt++]=startState;
        int goalState=-1;
        while(qh<qt){
            int st=queue[qh++];
            int cell=st%total, rest=st/total, mask=rest%masks, ps=rest/masks;
            if(cell==goal&&mask==full){goalState=st;break;}
            int c=cell%n, r=cell/n;
            for(int d=0;d<4;d++){
                if((walls[cell]&(1<<d))!=0)continue;
                int nc=c+DX[d], nr=r+DY[d];
                if(nc<0||nr<0||nc>=n||nr>=n)continue;
                int nb=nr*n+nc, nm=mask|eyeBit[nb];
                if(nb==goal&&nm!=full)continue; // 符眼未点全不能进出口
                int ns=(ps*masks+nm)*total+nb;
                if(prev[ns]!=-2)continue;
                prev[ns]=st; queue[qt++]=ns;
            }
            for(int p=0;p<P;p++){
                if((ps&(1<<p))!=0)continue; // 每对传送阵一局只能走一次（两端都会刻入路径）
                if(lock&&mask!=full)continue;
                int a=portals[p*2], b=portals[p*2+1];
                if(a<0||b<0||a>=total||b>=total)continue;
                boolean ow=oneWay!=null&&p<oneWay.length&&oneWay[p];
                int dest=cell==a?b:(cell==b&&!ow?a:-1);
                if(dest<0)continue;
                int nm=mask|eyeBit[dest];
                if(dest==goal&&nm!=full)continue;
                int ns=((ps|(1<<p))*masks+nm)*total+dest;
                if(prev[ns]!=-2)continue;
                prev[ns]=st; queue[qt++]=ns;
            }
        }
        if(goalState<0)return null;
        int[] rev=new int[total+4]; int len=0; int st=goalState;
        while(st!=-1){
            if(len>=rev.length)return null; // 重建出的路线比格子数还长 → 必然重复，放弃
            rev[len++]=st%total; st=prev[st];
        }
        int[] path=new int[len];
        for(int i=0;i<len;i++)path[i]=rev[len-1-i];
        if(!simplePath(path))return null;
        // 合法性校验：相邻两项要么是相邻无墙格，要么是合法传送跳跃；锁定传送阵只能在符眼全亮后使用
        boolean[] usedPair=new boolean[Math.max(1,P)];
        int eyesSeen=0;
        for(int i=0;i<len;i++){
            int cell=path[i];
            boolean isEye=eyeBit[cell]!=0;
            if(isEye)eyesSeen++;
            if(cell==goal&&i!=len-1)return null;
            if(i==0)continue;
            int a=path[i-1], b=cell;
            int dir=dirBetween(a,b,n);
            if(dir>=0){
                if((walls[a]&(1<<dir))!=0)return null;
                continue;
            }
            int jumpPair=-1;
            for(int p=0;p<P;p++){
                int pa=portals[p*2], pb=portals[p*2+1];
                boolean ow=oneWay!=null&&p<oneWay.length&&oneWay[p];
                if((a==pa&&b==pb)||(!ow&&a==pb&&b==pa)){jumpPair=p;break;}
            }
            if(jumpPair<0||usedPair[jumpPair])return null;
            if(lock&&eyesSeen-(isEye?1:0)<E)return null;
            usedPair[jumpPair]=true;
        }
        if(path[0]!=start||path[len-1]!=goal||eyesSeen!=E)return null;
        return path;
    }
    private static boolean simplePath(int[] path){
        int max=-1; for(int c:path)if(c>max)max=c;
        if(max<0)return false;
        boolean[] used=new boolean[max+1];
        for(int c:path){ if(used[c])return false; used[c]=true; }
        return true;
    }

    /** 决策段允许的备选路线长度差（步）：备选只比本段最短路长这么多以内，才算「值得比一比」。 */
    static final int NEAR_TIE_GAP=3;
    /**
     * 决策段指标（docs/74 生成算法 v3）：沿见证路线按必过节点（入口、各符眼、出口）切段，
     * 统计「存在一条离开本段见证边、且只比本段长 ≤ NEAR_TIE_GAP 步的备选路线」的段数。
     * 状态 BFS：格子 × 是否已偏离（偏离 = 至少走过一条不属于本段见证路径的边）；传送跳跃按同一对传送阵的边处理。
     */
    static int nearTieSegments(int n,int[] walls,int[] path,int[] eyeCells,int[] portals,boolean[] oneWay){
        return nearTieSegments(n,walls,path,eyeCells,portals,oneWay,NEAR_TIE_GAP);
    }
    /**
     * gap=允许的备选路线长度差上限。备选路线不许经过见证路线上本段以外的任何格子（一笔刻符不能踩旧痕），
     * 所以算的是「真的可以绕开这一段」的备选，而不是「先退回上一段再绕」。
     */
    static int nearTieSegments(int n,int[] walls,int[] path,int[] eyeCells,int[] portals,boolean[] oneWay,int gap){
        if(path==null||path.length<3)return 0;
        int total=n*n;
        boolean[] isEye=new boolean[total];
        if(eyeCells!=null)for(int c:eyeCells)if(c>=0&&c<total)isEye[c]=true;
        int[] trailPos=new int[total]; Arrays.fill(trailPos,-1);
        for(int i=0;i<path.length;i++)if(path[i]>=0&&path[i]<total)trailPos[path[i]]=i;
        int P=portals==null?0:portals.length/2;
        int[] cut=new int[path.length]; int cc=0; cut[cc++]=0;
        for(int i=1;i<path.length-1;i++)if(isEye[path[i]])cut[cc++]=i;
        cut[cc]=path.length-1;
        boolean[] segEdge=new boolean[total*4];
        boolean[] segJump=new boolean[Math.max(1,P)];
        int[] dist=new int[total*2];
        int[] queue=new int[total*2];
        int near=0;
        for(int s=0;s<cc;s++){
            int a=cut[s], b=cut[s+1];
            int d1=b-a;
            if(d1<1)continue;
            Arrays.fill(segEdge,false); Arrays.fill(segJump,false);
            for(int i=a;i<b;i++){
                int u=path[i], v=path[i+1];
                int dir=dirBetween(u,v,n);
                if(dir>=0){segEdge[u*4+dir]=true;segEdge[v*4+((dir+2)&3)]=true;}
                else{
                    for(int p=0;p<P;p++){
                        int pa=portals[p*2], pb=portals[p*2+1];
                        boolean ow=oneWay!=null&&p<oneWay.length&&oneWay[p];
                        if((u==pa&&v==pb)||(!ow&&u==pb&&v==pa)){segJump[p]=true;break;}
                    }
                }
            }
            Arrays.fill(dist,-1);
            int start=path[a], goal=path[b];
            dist[start]=0;
            int qh=0,qt=0; queue[qt++]=start;
            while(qh<qt){
                int st=queue[qh++];
                int cell=st%total, layer=st/total, dcur=dist[st];
                int c=cell%n, r=cell/n;
                for(int d=0;d<4;d++){
                    if((walls[cell]&(1<<d))!=0)continue;
                    int nc=c+DX[d], nr=r+DY[d];
                    if(nc<0||nr<0||nc>=n||nr>=n)continue;
                    int nb=nr*n+nc;
                    int tp=trailPos[nb];
                    if(tp>=0&&(tp<a||tp>b))continue; // 备选路线不许踩见证路线其他段的格子（旧痕不可再走）
                    int nl=layer|(segEdge[cell*4+d]?0:1);
                    int ns=nl*total+nb;
                    if(dist[ns]!=-1)continue;
                    dist[ns]=dcur+1; queue[qt++]=ns;
                }
                for(int p=0;p<P;p++){
                    int pa=portals[p*2], pb=portals[p*2+1];
                    boolean ow=oneWay!=null&&p<oneWay.length&&oneWay[p];
                    int dest=cell==pa?pb:(cell==pb&&!ow?pa:-1);
                    if(dest<0||dest>=total)continue;
                    int tp=trailPos[dest];
                    if(tp>=0&&(tp<a||tp>b))continue;
                    int nl=layer|(segJump[p]?0:1);
                    int ns=nl*total+dest;
                    if(dist[ns]!=-1)continue;
                    dist[ns]=dcur+1; queue[qt++]=ns;
                }
            }
            int d2=dist[total+goal]; // layer 1 = 已偏离本段见证路线
            if(d2>=0 && d2-d1<=gap)near++;
        }
        return near;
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

    private void buildBoard(int n,int start,int goalCell,int[] eyeCells,int[] walls,int[] path,int[] portals,boolean[] oneWay,int lockNeed,boolean freeOrder){
        int total=n*n;
        grid=new int[total]; Arrays.fill(grid,OPEN);
        for(int k=0;k<eyeCells.length;k++)grid[eyeCells[k]]=EYE+k;
        grid[start]=START; grid[goalCell]=GOAL;
        this.walls=walls;
        this.portals=portals==null?new int[0]:portals.clone();
        this.portalOneWay=oneWay==null?new boolean[0]:oneWay.clone();
        this.portalLock=lockNeed>0;
        this.portalNeed=lockNeed>0?lockNeed:0;
        this.freeEyeOrder=freeOrder;
        this.gateNeed=new int[total];
        this.explored=new long[(total+63)/64];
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
    /** 兼容旧调用（docs/70 的回刀限次）：v4（docs/74）起退一步免费不限次，恒返回 -1。 */
    public int undoLimit(Rules r){return -1;}
    /** 兼容旧调用：v4 起退一步不限次（恒为 -1）。 */
    public int undosLeft(Rules r){return -1;}
    /** 当前铭纹长度（已刻步数 = trailLen-1）：v4 结算（docs/74）与界面显示都只看它。 */
    public int carvedLength(){return trail==null?0:Math.max(0,Math.min(Math.max(0,trailLen),trail.length)-1);}
    // ---------- 永久迷雾（docs/75） ----------
    /** 该难度配置的迷雾视野半径（0=关闭迷雾、全图可见）。 */
    private static int fogAt(Rules r,int diff){return Math.clamp(at(r==null?null:r.runeFogRadius,Math.clamp(diff,0,2),0),0,4);}
    /** 本试炼的迷雾视野半径（按 Rules 当前难度）。 */
    public int fogRadius(Rules r){return fogAt(r,difficulty);}
    /**
     * 返回「已探明」位图（docs/75）：旧存档/长度不符时按当前已刻路径与半径重建；半径≤0 返回全未探明。
     * 只增不减：退一步、重刻、撤回传送都不会清除已探明的格子。
     */
    public long[] exploredBits(int radius){
        int total=cols>0?cols*cols:0;
        int words=(total+63)/64;
        if(radius<=0||words<=0)return new long[Math.max(0,words)];
        if(explored==null||explored.length!=words){
            explored=new long[words];
            int len=trail==null?0:Math.min(Math.max(0,trailLen),trail.length);
            for(int i=0;i<len;i++)revealAt(radius,trail[i]);
        }
        return explored;
    }
    /** 照亮 cell 周围曼哈顿距离 ≤ radius 的格子（写入 explored 位图）。 */
    private void revealAt(int radius,int cell){
        if(radius<=0||explored==null||cols<=0||cell<0||cell>=cols*cols)return;
        int cx=cell%cols, cy=cell/cols;
        for(int dy=-radius;dy<=radius;dy++)for(int dx=-radius;dx<=radius;dx++){
            if(Math.abs(dx)+Math.abs(dy)>radius)continue;
            int nx=cx+dx, ny=cy+dy;
            if(nx<0||ny<0||nx>=cols||ny>=cols)continue;
            int idx=ny*cols+nx;
            explored[idx>>6]|=1L<<(idx&63);
        }
    }
    /** 照亮 cell 周围（旧存档先按当前路径补齐位图）。 */
    private void reveal(int radius,int cell){
        if(radius<=0)return;
        exploredBits(radius);
        revealAt(radius,cell);
    }
    /** 该格是否已被照亮（radius≤0 恒为 true）。 */
    public boolean isExplored(int radius,int cell){
        if(radius<=0)return true;
        long[] b=exploredBits(radius);
        int total=cols>0?cols*cols:0;
        return cell>=0&&cell<total&&(b[cell>>6]&(1L<<(cell&63)))!=0;
    }
    /** 按当前剩余路径重算符眼点亮状态（docs/74）：擦掉经过符眼的格子后该符眼随之熄灭，避免「摸一下就永久记住」的漏洞。 */
    private void recomputeEyes(){
        boolean[] lit=new boolean[Math.max(0,rows)];
        if(grid!=null)for(int i=0;i<trailLen;i++){
            int cell=trail[i];
            if(cell>=0&&cell<grid.length){int k=grid[cell]-EYE; if(k>=0&&k<lit.length)lit[k]=true;}
        }
        if(freeEyeOrder){
            int mask=0; for(int k=0;k<lit.length;k++)if(lit[k])mask|=1<<k;
            eyeMask=mask; next=Integer.bitCount(mask);
        }else{
            int n0=0; while(n0<lit.length&&lit[n0])n0++;
            next=n0; eyeMask=0;
        }
    }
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
    /** 传送阵激活所需已点亮符眼数（旧存档 portalLock=true 但缺 portalNeed 字段时按全部符眼兼容）。 */
    public int portalUnlockNeed(){return portalNeed>0?Math.min(portalNeed,Math.max(1,rows)):Math.max(1,rows);}
    /** 传送阵当前是否仍锁定（需点亮足够符眼才激活）。 */
    public boolean portalLockedNow(){return portalLock && next<portalUnlockNeed();}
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
            case "gem" -> {return acceptCipher(key,ms);}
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
                if(key<0||key>KEY_RESTART)return false;
                if(cols<=0||grid==null||grid.length!=cols*cols||walls==null||walls.length!=cols*cols||trail==null||trail.length<cols*cols)return false;
                if(steps>0 && ms-time<r.minStepMs)return false;
                int fr=fogRadius(r);
                if(fr>0)exploredBits(fr); // 旧存档先按当前已刻路径补齐「已探明」位图（docs/75）
                if(key==KEY_RESTART){ // 重刻（docs/74 v4）：清空整条灵纹回到入口，免费不限次、不计入铭纹长度
                    trailLen=1; position=trail[0];
                    recomputeEyes();
                    feedback="重刻 · 回到入口";
                    steps++; time=ms; return true;
                }
                if(key==KEY_UNDO){ // 退一步（docs/74）：擦掉最后一格，免费不限次；最后一步是传送则连 A、B 两端一起撤回（传送阵恢复可用）
                    if(trailLen<=1){feedback="没有可撤回的步骤";return true;} // 起点按 Z 只给反馈，不让服务端判为非法输入
                    boolean tele=trailLen>=2 && portalJump(trail[trailLen-2],trail[trailLen-1]);
                    trailLen-=tele?2:1;
                    position=trail[trailLen-1];
                    recomputeEyes();
                    feedback=tele?"退一步 · 撤回传送":"退一步";
                    steps++; time=ms; return true;
                }
                if((walls[position]&(1<<key))!=0){feedback="此路不通 · 前方是墙";steps++;time=ms;return true;}
                int c=position%cols+DX[key], rw=position/cols+DY[key];
                if(c<0||rw<0||c>=cols||rw>=cols){feedback="此路不通 · 边界";steps++;time=ms;return true;}
                int p=rw*cols+c, cell=grid[p];
                if(cell==GOAL && !eyesDone()){feedback="符眼未点全 "+next+"/"+rows;steps++;time=ms;return true;}
                if(gateClosed(p)){feedback="封印未解 · 需点亮 "+gateNeedAt(p)+" 个符眼";steps++;time=ms;return true;}
                int prev=trailLen>=2?trail[trailLen-2]:-1;
                if(p==prev){ // 走向上一格 = 退一步（擦掉最后一格，免费不限次）
                    trailLen--; position=p; recomputeEyes();
                    feedback="退一步";
                    steps++; time=ms; return true;
                }
                if(seen(p)){feedback="灵纹不能碰到自己";steps++;time=ms;return true;}
                if(cell>=EYE && cell<ICE){
                    int k=cell-EYE;
                    if(k<0||k>=rows){feedback="符眼数据异常";steps++;time=ms;return true;}
                    if(freeEyeOrder){ // 符眼顺序不限（docs/70）：任意未点亮符眼都能点
                        boolean fresh=(eyeMask&(1<<k))==0;
                        if(fresh){eyeMask|=1<<k; next=Integer.bitCount(eyeMask);}
                        trail[trailLen++]=p; position=p;
                        feedback=fresh?"符眼 "+next+"/"+rows+" 点亮":"符眼 "+(k+1)+" 已点亮";
                    } else {
                        if(k>next){feedback="应先刻符眼 "+(next+1);steps++;time=ms;return true;}
                        boolean fresh=k==next;
                        if(fresh)next++;
                        trail[trailLen++]=p; position=p;
                        feedback=fresh?"符眼 "+next+"/"+rows+" 点亮":"符眼 "+(k+1)+" 已点亮";
                    }
                    reveal(fr,p);
                    steps++; time=ms; return true;
                }
                // 传送阵（docs/67）：踩上 A/B 即跨墙落到另一端，跨墙步与传送各记 1 步，两端都刻入路径
                int pair=portalPairOf(p);
                if(pair>=0){
                    int pa=portals[pair*2], pb=portals[pair*2+1];
                    boolean oneWay=portalOneWay!=null && pair<portalOneWay.length && portalOneWay[pair];
                    int dest=-1, endAt=0, endTo=1;
                    if(portalLockedNow()){
                        feedback="传送阵未激活 · 需先点亮 "+portalUnlockNeed()+" 个符眼";
                    }else{
                        if(p==pa){dest=pb;endAt=0;endTo=1;}
                        else if(!oneWay){dest=pa;endAt=1;endTo=0;}
                        if(dest>=0 && ((grid[dest]>=EYE && grid[dest]<ICE) || grid[dest]==GOAL || seen(dest))){
                            feedback="传送失效 · 落点已被刻过"; dest=-1;
                        }
                    }
                    if(dest>=0){
                        trail[trailLen++]=p; trail[trailLen++]=dest; position=dest;
                        reveal(fr,p); reveal(fr,dest);
                        portalFxFrom=p; portalFxTo=dest; portalFxAt=System.nanoTime()/1000000L;
                        feedback="传送 "+portalLetter(pair,endAt)+" → "+portalLetter(pair,endTo);
                        steps+=2; time=ms; return true; // 走进阵 1 步 + 传送 1 步
                    }
                    trail[trailLen++]=p; position=p; reveal(fr,p); steps++; time=ms; return true; // 未发动：按普通地板刻下
                }
                trail[trailLen++]=p; position=p; reveal(fr,p);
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
                        trail[trailLen++]=q; position=q; steps++; slid=true; reveal(fr,q);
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
        // 嵌灵解纹（docs/79）：解出所用次数越少契合越高（1 次=1.00，每多 1 次 -0.05，下限 0.70）
        if(kind.equals("gem")) return cipherQuality();
        float raw=switch(kind){
            case "rune" -> {
                // 灵纹迷宫（docs/74 v4）：只看最终铭纹长度（已刻步数 = trailLen-1）与标准 par 的差；
                // 退一步 / 重刻 / 撞墙 / 碰线都不扣分（试错免费），只有超出「par + runeSlack 容差」的部分按 slowPenalty 折算；
                // 词缀 tight_steps 把容差清零。errors 字段保留兼容旧存档，不再参与结算。
                int len=carvedLength();
                float slackFactor="tight_steps".equals(affix)?0f:Math.max(0f,r.runeSlack);
                int slack=Math.round(par*slackFactor);
                int extra=Math.max(0,len-par-slack);
                yield 1-(par<=0?0f:(extra/(float)par)*r.slowPenalty);
            }
            default -> 1-errors*r.trapCost+(bonus?r.reward:0)-Math.max(0,(last-first)/(8f*r.polishMs)-1)*r.slowPenalty;
        };
        return Math.min(r.caps[difficulty],Math.max(r.floor,Math.min(1,raw)));
    }
}
