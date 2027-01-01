package com.morrow.glorymod.craft;

import java.util.Arrays;

/** 无需启动游戏即可用安装包运行的确定性玩法回归检查。 */
public final class TrialChecks {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    private static void move(Trial t,int dir,Rules r){check(t.accept(dir,t.time+150,r));}
    private static void solve(Trial t,Rules r){
        int[] path=t.solution;
        check(path!=null&&path.length>=2&&t.par==path.length-1);
        int i=1;
        while(i<path.length){
            int b=path[i];
            if(t.position==b){i++;continue;} // 传送或冰面滑行已到达
            int a=path[i-1];
            check(t.position==a);
            int dc=b%t.cols-a%t.cols,dr=b/t.cols-a/t.cols;
            check(Math.abs(dc)+Math.abs(dr)==1);
            move(t,dr<0?0:dc>0?1:dr>0?2:3,r);
            int landed=-1;
            for(int j=i;j<path.length;j++)if(path[j]==t.position){landed=j;break;}
            check(landed>=0);
            i=landed+1; // 滑行/传送可能一次前进多格
        }
        check(t.done&&t.errors==0&&t.steps==t.par&&t.next==t.rows&&t.quality(r)==r.caps[t.difficulty]);
    }
    private static Trial trial(String game,int d,long seed,Rules r){return new Trial(game,"blade","",d,12,0,seed,10,(int)(seed%17),false,r);}
    public static void main(String[] args){
        Rules r=new Rules();
        for(int d=0;d<3;d++)for(int seed=0;seed<256;seed++){
            Trial a=trial("rune",d,seed,r),b=trial("rune",d,seed,r);
            check(Arrays.equals(a.grid,b.grid)&&Arrays.equals(a.walls,b.walls)&&Arrays.equals(a.portals,b.portals)&&a.cols==11&&a.rows==5&&a.portalCount()==r.runePortalPairs[d]&&a.par>=Math.round(r.runePathMin*a.cols)&&a.par<=Math.round(r.runePathMax*a.cols)&&a.isExplored(1,a.position));solve(a,r);solve(b,r);
            Trial hammer=trial("forge",d,seed,r);
            for(int i=0;i<10;i++){
                int ms=hammer.time+200;
                while(Math.abs(hammer.swing(ms,r))>.01)ms++;
                check(hammer.accept(0,ms,r));
            }
            check(hammer.done && hammer.quality(r)==r.caps[d] && !hammer.accept(0,hammer.time+400,r));
            Trial p=trial("polish",d,seed,r);
            int[] kinds={com.morrow.glorymod.polish.Blemishes.OXIDE,com.morrow.glorymod.polish.Blemishes.DENT,com.morrow.glorymod.polish.Blemishes.SCRATCH};
            p.initPolish(0,kinds);
            int pms=200;
            for(int i=0;i<kinds.length;i++)for(int tool:com.morrow.glorymod.polish.PolishTools.requiredSteps(kinds[i])){pms+=120;check(p.acceptPolish(tool,i,pms,r));}
            pms+=120;check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL,-1,pms,r));
            pms+=120;check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL,-2,pms,r));
            pms+=120;check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH,-1,pms,r));
            pms+=120;check(p.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH,-3,pms,r));
            check(p.done && p.quality(r)>=r.polishQualityMin && p.quality(r)<=1f && !p.acceptPolish(com.morrow.glorymod.polish.PolishTools.COARSE,0,pms+200,r));
        }
        Trial slow=trial("polish",2,3,r);
        slow.initPolish(0,new int[]{com.morrow.glorymod.polish.Blemishes.OXIDE});
        check(slow.acceptPolish(com.morrow.glorymod.polish.PolishTools.PLANISH,0,200,r));
        check(slow.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL,-1,400,r) && slow.errors==0 && slow.polishPhase==0);
        int sms=600;
        for(int tool:com.morrow.glorymod.polish.PolishTools.requiredSteps(com.morrow.glorymod.polish.Blemishes.OXIDE)){check(slow.acceptPolish(tool,0,sms,r));sms+=120;}
        check(slow.acceptPolish(com.morrow.glorymod.polish.PolishTools.OIL,-2,sms,r));sms+=120;
        check(slow.acceptPolish(com.morrow.glorymod.polish.PolishTools.CLOTH,-3,sms,r));sms+=120;
        check(slow.done && slow.quality(r)>=r.polishQualityMin && slow.quality(r)<=1f);
        // 刻符（docs/74 v4）：撞墙只弹提示、不记刻歪；R 重刻回到入口且不计分
        Trial wrong=trial("rune",2,12,r);
        int before=wrong.position,wallDir=-1;
        for(int d=0;d<4&&wallDir<0;d++){
            int dc=d==1?1:d==3?-1:0,dr=d==0?-1:d==2?1:0;
            int c=before%wrong.cols+dc,rw=before/wrong.cols+dr;
            if(c<0||rw<0||c>=wrong.cols||rw>=wrong.cols||wrong.grid[rw*wrong.cols+c]==0)wallDir=d;
        }
        check(wallDir>=0);
        int stepsBefore=wrong.steps;
        check(wrong.accept(wallDir,wrong.time+150,r));
        check(wrong.errors==0&&wrong.position==before&&wrong.steps==stepsBefore+1&&wrong.feedback.contains("此路不通"));
        check(wrong.trailLen==1&&wrong.accept(Trial.KEY_RESTART,wrong.time+150,r)&&wrong.position==before&&wrong.trailLen==1&&wrong.errors==0);
        check(wrong.quality(r)==r.caps[2]);
        System.out.println("通过：三档各 256 个种子，刻符见证路线全解、十锤、打磨工序/上油/擦亮顺序、封顶、重复提交和奖惩（v4：撞墙不罚、R 重刻）。");
    }
}
