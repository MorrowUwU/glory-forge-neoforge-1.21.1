package com.morrow.glorymod.craft;

import java.util.Arrays;

/** 无需启动游戏即可用安装包运行的确定性玩法回归检查。 */
public final class TrialChecks {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    private static void move(Trial t,int dir,Rules r){check(t.accept(dir,t.time+150,r));}
    private static void walk(Trial t,Rules r,boolean shortcut){
        for(int row=0;row<t.rows;row++){
            int dir=row%2==0?1:3,sign=row%2==0?1:-1;
            for(int col=0;col<12;col++){
                if(!shortcut && t.grid[t.position+sign]==2){
                    move(t,2,r);move(t,2,r);move(t,dir,r);move(t,dir,r);move(t,0,r);move(t,0,r);col++;
                }else move(t,dir,r);
            }
            check(t.next==row+1);
            if(row+1<t.rows)for(int i=0;i<4;i++)move(t,2,r);
        }
        check(t.done&&t.errors==0&&t.quality(r)==r.caps[t.difficulty]);
    }
    private static Trial trial(String game,int d,long seed,Rules r){return new Trial(game,"blade","",d,12,0,seed,10,(int)(seed%17),false,r);}
    public static void main(String[] args){
        Rules r=new Rules();
        for(int d=0;d<3;d++)for(int seed=0;seed<256;seed++){
            Trial a=trial("rune",d,seed,r),b=trial("rune",d,seed,r);
            check(Arrays.equals(a.grid,b.grid));walk(a,r,false);walk(b,r,true);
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
        Trial wrong=trial("rune",2,12,r);move(wrong,0,r);check(wrong.errors==1&&wrong.position==0);
        System.out.println("通过：三档各 256 个种子，主路与捷径、十锤、打磨工序/上油/擦亮顺序、封顶、重复提交和奖惩。");
    }
}
