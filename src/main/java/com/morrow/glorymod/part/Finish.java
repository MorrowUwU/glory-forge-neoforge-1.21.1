package com.morrow.glorymod.part;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * 部件工艺状态。
 *
 * <p>铭文：普通部件 1 个铭文槽（字段 {@code rune/effect/level/...}）；金部件 2 个铭文槽，
 * 第二个槽位使用带 {@code 2} 后缀的字段（{@code rune2/effect2/...}）。旧存档缺少第二槽字段时默认为空。</p>
 *
 * @param point     宝石贴纸位置（face*100 + 5×5 格）；旧版铭文也用它记录位置
 * @param runeArt   自定义铭文纹饰（16×16 调色盘索引，Base64；空=无/旧版贴图）
 * @param runeFace  自定义铭文所在面下标；-1 表示旧版按 point 的贴图贴纸
 * @param runeU     自定义铭文中心在面内的横向归一化位置 0..1
 * @param runeV     自定义铭文中心在面内的纵向归一化位置 0..1
 * @param runeSize  自定义铭文大小倍率（0.4~1.8，1.0=默认；玩家可在铭文编辑页调整）
 * @param rune2     第二铭文槽（仅金部件使用）：铭文名
 * @param effect2   第二铭文槽：附魔效果 id
 * @param level2    第二铭文槽：基础等级
 * @param lightness2 第二铭文槽：风羽减重比例
 * @param quality2  第二铭文槽：绘制品质
 * @param runeArt2  第二铭文槽：自定义纹饰
 * @param runeFace2 第二铭文槽：所在面下标（-1=空）
 * @param runeU2    第二铭文槽：面内 U
 * @param runeV2    第二铭文槽：面内 V
 * @param runeSize2 第二铭文槽：大小倍率
 */
public record Finish(float integrity,int uses,String rune,String effect,int level,float lightness,float quality,int point,boolean glow,boolean sparkle,
                     String runeArt,int runeFace,float runeU,float runeV,float runeSize,
                     String rune2,String effect2,int level2,float lightness2,float quality2,
                     String runeArt2,int runeFace2,float runeU2,float runeV2,float runeSize2) {

    public static final float MIN_RUNE_SIZE=0.4f;
    public static final float MAX_RUNE_SIZE=1.8f;
    public static final float MAX_TOTAL_LIGHTNESS=0.9f;
    public static final Finish NEW=new Finish(1,0,"","",0,0,0,22,true,true,"",-1,0.5f,0.5f,1f);

    /** 旧签名的兼容构造：无自定义纹饰（旧版贴图贴纸）。 */
    public Finish(float integrity,int uses,String rune,String effect,int level,float lightness,float quality,int point,boolean glow,boolean sparkle){
        this(integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,"",-1,0.5f,0.5f,1f);
    }

    /** 兼容旧版 14 字段构造（runeSize 默认 1.0；第二铭文槽为空）。 */
    public Finish(float integrity,int uses,String rune,String effect,int level,float lightness,float quality,int point,boolean glow,boolean sparkle,
                  String runeArt,int runeFace,float runeU,float runeV){
        this(integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,runeArt,runeFace,runeU,runeV,1f);
    }

    /** 兼容旧版 16 字段构造（第二铭文槽为空）。 */
    public Finish(float integrity,int uses,String rune,String effect,int level,float lightness,float quality,int point,boolean glow,boolean sparkle,
                  String runeArt,int runeFace,float runeU,float runeV,float runeSize){
        this(integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,runeArt,runeFace,runeU,runeV,runeSize,
                "","",0,0f,0f,"",-1,0.5f,0.5f,1f);
    }

    public Finish {
        rune = rune == null ? "" : rune;
        effect = effect == null ? "" : effect;
        runeArt = runeArt == null ? "" : runeArt;
        runeFace = Math.max(-1, runeFace);
        runeU = Float.isFinite(runeU) ? Math.max(0f, Math.min(1f, runeU)) : 0.5f;
        runeV = Float.isFinite(runeV) ? Math.max(0f, Math.min(1f, runeV)) : 0.5f;
        runeSize = clampRuneSize(runeSize);
        rune2 = rune2 == null ? "" : rune2;
        effect2 = effect2 == null ? "" : effect2;
        runeArt2 = runeArt2 == null ? "" : runeArt2;
        runeFace2 = Math.max(-1, runeFace2);
        runeU2 = Float.isFinite(runeU2) ? Math.max(0f, Math.min(1f, runeU2)) : 0.5f;
        runeV2 = Float.isFinite(runeV2) ? Math.max(0f, Math.min(1f, runeV2)) : 0.5f;
        runeSize2 = clampRuneSize(runeSize2);
    }

    public static float clampRuneSize(float s) {
        if (!Float.isFinite(s) || s <= 0f) return 1f;
        return Math.max(MIN_RUNE_SIZE, Math.min(MAX_RUNE_SIZE, s));
    }

    /** 第二铭文槽（金部件专用）的序列化载体；旧存档缺省为空槽。 */
    public record SecondRune(String rune,String effect,int level,float lightness,float quality,
                             String runeArt,int runeFace,float runeU,float runeV,float runeSize){
        public static final SecondRune EMPTY=new SecondRune("","",0,0f,0f,"",-1,0.5f,0.5f,1f);
        public SecondRune{
            rune=rune==null?"":rune;effect=effect==null?"":effect;runeArt=runeArt==null?"":runeArt;
            runeFace=Math.max(-1,runeFace);
            runeU=Float.isFinite(runeU)?Math.max(0f,Math.min(1f,runeU)):0.5f;
            runeV=Float.isFinite(runeV)?Math.max(0f,Math.min(1f,runeV)):0.5f;
            runeSize=clampRuneSize(runeSize);
        }
        public static final Codec<SecondRune> CODEC=RecordCodecBuilder.create(i->i.group(
            Codec.STRING.optionalFieldOf("rune","").forGetter(SecondRune::rune),
            Codec.STRING.optionalFieldOf("effect","").forGetter(SecondRune::effect),
            Codec.INT.optionalFieldOf("level",0).forGetter(SecondRune::level),
            Codec.FLOAT.optionalFieldOf("lightness",0f).forGetter(SecondRune::lightness),
            Codec.FLOAT.optionalFieldOf("quality",0f).forGetter(SecondRune::quality),
            Codec.STRING.optionalFieldOf("runeArt","").forGetter(SecondRune::runeArt),
            Codec.INT.optionalFieldOf("runeFace",-1).forGetter(SecondRune::runeFace),
            Codec.FLOAT.optionalFieldOf("runeU",0.5f).forGetter(SecondRune::runeU),
            Codec.FLOAT.optionalFieldOf("runeV",0.5f).forGetter(SecondRune::runeV),
            Codec.FLOAT.optionalFieldOf("runeSize",1f).forGetter(SecondRune::runeSize)
        ).apply(i,SecondRune::new));
    }

    public static final Codec<Finish> CODEC=RecordCodecBuilder.create(i->i.group(
        Codec.floatRange(0,1).fieldOf("integrity").forGetter(Finish::integrity),Codec.INT.fieldOf("uses").forGetter(Finish::uses),
        Codec.STRING.fieldOf("rune").forGetter(Finish::rune),Codec.STRING.fieldOf("effect").forGetter(Finish::effect),
        Codec.INT.fieldOf("level").forGetter(Finish::level),Codec.FLOAT.fieldOf("lightness").forGetter(Finish::lightness),
        Codec.FLOAT.fieldOf("quality").forGetter(Finish::quality),Codec.INT.fieldOf("point").forGetter(Finish::point),
        Codec.BOOL.fieldOf("glow").forGetter(Finish::glow),Codec.BOOL.fieldOf("sparkle").forGetter(Finish::sparkle),
        Codec.STRING.optionalFieldOf("runeArt","").forGetter(Finish::runeArt),
        Codec.INT.optionalFieldOf("runeFace",-1).forGetter(Finish::runeFace),
        Codec.FLOAT.optionalFieldOf("runeU",0.5f).forGetter(Finish::runeU),
        Codec.FLOAT.optionalFieldOf("runeV",0.5f).forGetter(Finish::runeV),
        Codec.FLOAT.optionalFieldOf("runeSize",1f).forGetter(Finish::runeSize),
        SecondRune.CODEC.optionalFieldOf("secondRune",SecondRune.EMPTY).forGetter(f->new SecondRune(f.rune2,f.effect2,f.level2,f.lightness2,f.quality2,f.runeArt2,f.runeFace2,f.runeU2,f.runeV2,f.runeSize2))
    ).apply(i,(integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,runeArt,runeFace,runeU,runeV,runeSize,second)->new Finish(
        integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,runeArt,runeFace,runeU,runeV,runeSize,
        second.rune(),second.effect(),second.level(),second.lightness(),second.quality(),second.runeArt(),second.runeFace(),second.runeU(),second.runeV(),second.runeSize())));
    public Finish update(float health,int used,boolean shine,boolean gems){
        return new Finish(health,used,rune,effect,level,lightness,quality,point,shine,gems,runeArt,runeFace,runeU,runeV,runeSize,
                rune2,effect2,level2,lightness2,quality2,runeArt2,runeFace2,runeU2,runeV2,runeSize2);
    }

    // ------------------------------------------------------------------ 铭文槽读写（slot=0/1）

    public String runeAt(int slot){return slot==1?rune2:rune;}
    public String effectAt(int slot){return slot==1?effect2:effect;}
    public int levelAt(int slot){return slot==1?level2:level;}
    public float lightnessAt(int slot){return slot==1?lightness2:lightness;}
    public float qualityAt(int slot){return slot==1?quality2:quality;}
    public String artAt(int slot){return slot==1?runeArt2:runeArt;}
    public int faceAt(int slot){return slot==1?runeFace2:runeFace;}
    public float uAt(int slot){return slot==1?runeU2:runeU;}
    public float vAt(int slot){return slot==1?runeV2:runeV;}
    public float sizeAt(int slot){return slot==1?runeSize2:runeSize;}

    /** 该槽位是否刻有铭文（名称或自定义纹饰存在其一）。 */
    public boolean hasRune(int slot){
        return !runeAt(slot).isEmpty() || !effectAt(slot).isEmpty() || faceAt(slot)>=0 || !artAt(slot).isEmpty();
    }

    /** 两个槽位中实际铭文数（0~2）。 */
    public int runeCount(){
        return (hasRune(0)?1:0)+(hasRune(1)?1:0);
    }

    /** 双槽风羽基础减重合计（不含金部件额外等级加成），上限 0.9。 */
    public float totalLightness(){
        return Math.max(0f,Math.min(MAX_TOTAL_LIGHTNESS,Math.max(0f,lightness)+Math.max(0f,lightness2)));
    }

    /** 写入指定铭文槽（0=普通槽，1=金部件第二槽），其余槽位保持不变。 */
    public Finish withRuneAt(int slot,String runeName,String effectId,int lvl,float light,float qual,
                             String art,int face,float u,float v,float size){
        float safeSize=clampRuneSize(size);
        if(slot==1){
            return new Finish(integrity,uses,rune,effect,level,lightness,quality,point,glow,sparkle,runeArt,runeFace,runeU,runeV,runeSize,
                    runeName,effectId,lvl,light,qual,art,face,u,v,safeSize);
        }
        return new Finish(integrity,uses,runeName,effectId,lvl,light,qual,point,glow,sparkle,art,face,u,v,safeSize,
                rune2,effect2,level2,lightness2,quality2,runeArt2,runeFace2,runeU2,runeV2,runeSize2);
    }
}
