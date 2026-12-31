import java.net.*;
import java.io.*;
import java.util.*;
import java.util.stream.*;

final class IPv6 {
 static String format(byte[] a){
  if(a.length==4)return (a[0]&255)+"."+(a[1]&255)+"."+(a[2]&255)+"."+(a[3]&255);
  String[] h=new String[8];int best=-1,length=1,run=0;
  for(int i=0;i<8;i++){
   int n=((a[2*i]&255)<<8)|(a[2*i+1]&255);
   h[i]=Integer.toHexString(n);run=n==0?run+1:0;
   if(run>length){length=run;best=i-run+1;}
  }
  if(best<0)return String.join(":",h);
  return String.join(":",Arrays.copyOfRange(h,0,best))+"::"+String.join(":",Arrays.copyOfRange(h,best+length,8));
 }
 static String normalize(String s){
  if(s.contains(":")&&s.matches("[0-9a-fA-F:.]+"))try{return format(InetAddress.getByName(s).getAddress());}catch(Exception ignored){}
  return s;
 }
 static int extensions(Packet x,int i,int next)throws IOException{
  int hops=0;
  while(next==0||next==43||next==44||next==60||next==51){
   if(++hops>16||i+2>x.end)throw new IOException();
   int n=next==44?8:next==51?(x.u(i+1)+2)*4:(x.u(i+1)+1)*8;
   if(i+n>x.end||next==51&&n<12)throw new IOException();
   String name=switch(next){case 0->"逐跳选项";case 43->"路由";case 44->"分片";case 51->"认证 AH";default->"目的选项";};
   x.layers.add(name+"   "+n+" B   下一头 "+x.u(i));x.ext=true;
   if(next==44&&(x.w(i+2)&0xfff9)!=0){
    x.info="IPv6 分片   偏移 "+(x.w(i+2)&0xfff8)+" B   不重组";return -1;
   }
   next=x.u(i);i+=n;
  }
  if(next==50||next==59){x.info=next==50?"ESP 加密载荷":"无下一头";return -1;}
  x.upper=i;return next;
 }
 static void icmp(Packet x,int i)throws IOException{
  if(i+4>x.end)throw new IOException();
  int t=x.u(i),c=x.u(i+1);x.proto="ICMPv6";x.warn=t>=1&&t<=4;
  String name=switch(t){
   case 1->"目的不可达";case 2->"数据包过大";case 3->"超时";case 4->"参数错误";
   case 128->"回显请求";case 129->"回显应答";case 130->"组播监听查询";case 131,143->"组播监听报告";
   case 132->"组播监听结束";case 133->"路由器请求";case 134->"路由器通告";
   case 135->"邻居请求";case 136->"邻居通告";case 137->"重定向";default->"控制消息";};
  x.info=name+"   类型 "+t+"   代码 "+c;
  x.layers.add("ICMPv6   "+name+"   校验和 0x"+Integer.toHexString(x.w(i+2)));
  if(i+8>x.end)throw new IOException();
  if(t==128||t==129)x.info+="   ID "+x.w(i+4)+"   序号 "+x.w(i+6);
  if(t==135||t==136||t==137){
   if(i+24>x.end)throw new IOException();x.layers.add("目标地址   "+x.ip(i+8,16));
  }
  if(t==2)x.info+="   MTU "+Integer.toUnsignedLong(java.nio.ByteBuffer.wrap(x.data).getInt(i+4));
 }
 static String totals(List<Packet> list){
  long[] bytes=new long[7];int[] count=new int[7];
  for(Packet p:list){int v=p.version;count[v]++;bytes[v]+=p.len;}
  return "IPv4    "+count[4]+" 包 / "+bytes[4]+" B      IPv6    "+count[6]+" 包 / "+bytes[6]+" B";
 }
}
