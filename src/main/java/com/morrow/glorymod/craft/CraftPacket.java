package com.morrow.glorymod.craft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.List;

public record CraftPacket(String json) implements CustomPacketPayload {
    public static final Type<CraftPacket> TYPE=new Type<>(ResourceLocation.parse("glory_forge:craft"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CraftPacket> CODEC=ByteBufCodecs.stringUtf8(24000).map(CraftPacket::new,CraftPacket::json).cast();
    public Type<CraftPacket> type(){return TYPE;}
    public record Request(String op,String kind,String part,String item,int mode,int difficulty,int point,int slot,int key,int ms,long seed,
                          String art,int face,float u,float v,float size,String model,int extraGroups,int spot,int tool,
                          float sx,float sy,float sz,float taper){
        /** 兼容旧 20 参调用（无改形参数）：缩放默认 1、锥度 0。 */
        public Request(String op,String kind,String part,String item,int mode,int difficulty,int point,int slot,int key,int ms,long seed,
                       String art,int face,float u,float v,float size,String model,int extraGroups,int spot,int tool){
            this(op,kind,part,item,mode,difficulty,point,slot,key,ms,seed,art,face,u,v,size,model,extraGroups,spot,tool,1f,1f,1f,0f);
        }
        /** 兼容旧调用（无宝石形状、无追加锤组数）：由服务端/类型默认样式决定、追加组数为 0。 */
        public Request(String op,String kind,String part,String item,int mode,int difficulty,int point,int slot,int key,int ms,long seed,
                       String art,int face,float u,float v,float size){
            this(op,kind,part,item,mode,difficulty,point,slot,key,ms,seed,art,face,u,v,size,"",0,0,0);
        }
        /** 兼容旧调用：带宝石形状、无追加锤组数。 */
        public Request(String op,String kind,String part,String item,int mode,int difficulty,int point,int slot,int key,int ms,long seed,
                       String art,int face,float u,float v,float size,String model){
            this(op,kind,part,item,mode,difficulty,point,slot,key,ms,seed,art,face,u,v,size,model,0,0,0);
        }
    /** 兼容旧 18 参调用（无 spot/tool）。 */
    public Request(String op,String kind,String part,String item,int mode,int difficulty,int point,int slot,int key,int ms,long seed,
                   String art,int face,float u,float v,float size,String model,int extraGroups){
        this(op,kind,part,item,mode,difficulty,point,slot,key,ms,seed,art,face,u,v,size,model,extraGroups,0,0);
    }
    }
    public record View(String kind,String part,String item,Rules rules,Trial trial,String message,int faces,int slots,List<String> details,
                       String art,int face,float u,float v){}
    public static void send(ServerPlayer p,View data){PacketDistributor.sendToPlayer(p,new CraftPacket(Rules.Format.JSON.toJson(data)));}
    public static void request(Request data){PacketDistributor.sendToServer(new CraftPacket(Rules.Format.JSON.toJson(data)));}
    public static void handle(CraftPacket data,IPayloadContext context){context.enqueueWork(()->{
        if(context.player() instanceof ServerPlayer p){
            if(data.json.length()>1024)return;
            Request req;
            try{req=Rules.Format.JSON.fromJson(data.json,Request.class);}catch(RuntimeException invalid){return;}
            if(req!=null && req.op!=null && req.kind!=null && req.part!=null && req.item!=null && req.part.length()<=80 && req.item.length()<=128)CraftServer.handle(p,req);
        }else com.morrow.glorymod.client.ui.CraftScreen.receive(Rules.Format.JSON.fromJson(data.json,View.class));
    });}
}
