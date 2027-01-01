import java.io.*;
import java.nio.*;
import java.net.*;
import java.util.*;
import java.util.function.Consumer;
import java.time.*;
import java.time.format.*;

class Packet {
 Owner owner=Owner.OFFLINE;
 static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault());
 final int id,link,len;
 final long ms;
 final byte[] data;
 String src="—",dst="—",proto="其他",info="",transport="",time;
 int version,upper; boolean ext;
 int offset=-1,end,seq,tcpFlags;
 int a=-1,b=-1;
 boolean warn;
 List<String> layers=new ArrayList<>();
 Packet(int n,long t,int l,int size,byte[] bytes){
  id=n;ms=t;link=l;len=size;data=bytes;time=CLOCK.format(Instant.ofEpochMilli(t));
  try{decode();}catch(Exception e){info="报文截断或格式异常";warn=true;}
  if(data.length<len){warn=true;info+=" [截断]";}
 }
 int u(int i){return data[i]&255;}
 int w(int i){return u(i)*256+u(i+1);}
 String ip(int i,int n){Objects.checkFromIndexSize(i,n,data.length);return IPv6.format(Arrays.copyOfRange(data,i,i+n));}
 void decode()throws Exception{
  int i=0,type;
  if(link==1){
   var h=HexFormat.ofDelimiter(":");type=w(12);i=14;
   layers.add("Ethernet   "+h.formatHex(data,6,12)+" → "+h.formatHex(data,0,6));
   while(type==33024||type==34984){type=w(i+2);i+=4;}
  }else if(link==101||link==228||link==229)type=u(0)>>4==6?34525:2048;
  else if(link==0||link==108){i=4;type=u(i)>>4==6?34525:2048;}
  else if(link==113){type=w(14);i=16;}
  else if(link==276){type=w(0);i=20;}
  else{info="链路类型 "+link;return;}
  int p;end=data.length;
  if(type==2048){version=4;
   end=Math.min(end,i+w(i+2));proto="IPv4";src=ip(i+12,4);dst=ip(i+16,4);p=u(i+9);
   layers.add("IPv4   TTL "+u(i+8)+"   长度 "+w(i+2));
   if((w(i+6)&8191)!=0){info="分片";return;}
   int size=(u(i)&15)*4;if(size<20)throw new IOException();i+=size;
  }else if(type==34525){version=6;if((u(i)>>4)!=6)throw new IOException();
   end=Math.min(end,i+40+w(i+4));proto="IPv6";src=ip(i+8,16);dst=ip(i+24,16);p=u(i+6);layers.add("IPv6   跳数限制 "+u(i+7));i+=40;
   if(i>end)throw new IOException();
   p=IPv6.extensions(this,i,p);if(p<0)return;i=upper;
   if(p==58){IPv6.icmp(this,i);return;}
   if((p==6&&i+20>end)||(p==17&&i+8>end))throw new IOException();
  }else{proto=type==2054?"ARP":"L2";info="EtherType 0x"+Integer.toHexString(type);return;}
  if(p!=6&&p!=17){if(p==1||p==58){proto=p==1?"ICMP":"ICMPv6";info="类型 "+u(i)+"  代码 "+u(i+1);}else info="上层协议 "+p;return;}
  transport=proto=p==6?"TCP":"UDP";a=w(i);b=w(i+2);
  layers.add(proto+"   "+a+" → "+b);
  if(p==6){
   int flags=tcpFlags=u(i+13);seq=ByteBuffer.wrap(data).getInt(i+4)+((flags&2)>>1);warn=(flags&4)!=0;
   String[] names={"FIN","SYN","RST","PSH","ACK","URG","ECE","CWR"};
   for(int k=0;k<8;k++)if((flags&(1<<k))!=0)info+=names[k]+" ";
   layers.add("标志 "+info+"  窗口 "+w(i+14));
   int h=(u(i+12)>>4)*4;if(h<20||i+h>data.length)throw new IOException();i+=h;
   if(i>end)throw new IOException();offset=i;int count=Math.min(120,end-i);
   String s=new String(data,i,count,java.nio.charset.StandardCharsets.US_ASCII).split("[\\r\\n]",2)[0];
   if(s.matches("^(GET|POST|HEAD|PUT|DELETE|OPTIONS|PATCH) .*")){proto="HTTP";info=s.split(" ")[0]+" 请求";}
   else if(s.matches("HTTP/1\\.[01] [0-9]{3}.*")){proto="HTTP";info=s.substring(0,12);warn|=s.charAt(9)>='4';}
  }else{
   info="UDP 长度 "+w(i+4);i+=8;
   if(a==53||b==53){
    proto="DNS";int rc=u(i+3)&15;
    boolean reply=(u(i+2)&128)!=0;warn=reply&&rc!=0;
    info=reply?"响应 RCODE="+rc:"查询";
    layers.add("事务 ID "+w(i)+"   回答数 "+w(i+6));
    if(w(i+4)>0){
     i+=12;StringJoiner q=new StringJoiner(".");int start=i;
     while(u(i)>0&&i-start<255){int n=u(i++);if(n>63)break;q.add(new String(data,i,n,java.nio.charset.StandardCharsets.US_ASCII).replaceAll("[^A-Za-z0-9_-]","?"));i+=n;}
     info+=" "+q;
    }
   }
  }
 }
 String endpoint(boolean from){String s=from?src:dst;int port=from?a:b;return port<0?s:(s.contains(":")?"["+s+"]":s)+":"+port;}
 boolean matches(String query){
  for(String key:query.toLowerCase(Locale.ROOT).trim().split("\\s+")){
   if(key.isEmpty())continue;
   if(key.equals("异常")){if(!warn)return false;}
   else if(key.startsWith("port:")){if(!key.equals("port:"+a)&&!key.equals("port:"+b))return false;}
   else if(!(" "+proto+" "+transport+" "+src+" "+dst+" "+info).toLowerCase(Locale.ROOT).contains(key))return false;
  }return true;
 }
 static long uint(int x){return Integer.toUnsignedLong(x);}
 static void check(boolean ok)throws IOException{if(!ok)throw new IOException("抓包文件格式错误或超出支持范围");}
 static byte[] read(DataInputStream in,int n)throws IOException{check(n>=0&&n<=4194304);byte[] x=new byte[n];in.readFully(x);return x;}
 static void parse(InputStream stream,Consumer<Packet> send)throws IOException{
  var in=new DataInputStream(new BufferedInputStream(stream));int magic=in.readInt(),num=0;long total=0;
  ByteOrder order=ByteOrder.BIG_ENDIAN;
  boolean ng=magic==0x0a0d0d0a,nano=magic==0xa1b23c4d||magic==0x4d3cb2a1;
  int link=0;List<Integer> links=new ArrayList<>();List<Double> scale=new ArrayList<>();
  if(!ng){
   check(nano||magic==0xa1b2c3d4||magic==0xd4c3b2a1);
   if(magic==0xd4c3b2a1||magic==0x4d3cb2a1)order=ByteOrder.LITTLE_ENDIAN;
   link=ByteBuffer.wrap(read(in,20)).order(order).getInt(16)&65535;
  }
  boolean first=ng;
  while(true){
   int cap,len;long t;byte[] bytes;
   if(!first){in.mark(1);if(in.read()<0)return;in.reset();}
   if(!ng){
    var h=ByteBuffer.wrap(read(in,16)).order(order);
    t=uint(h.getInt())*1000+uint(h.getInt())/(nano?1000000:1000);cap=h.getInt();len=h.getInt();bytes=read(in,cap);
   }else{
    int kind=first?magic:in.readInt();first=false;int raw=in.readInt();
    boolean section=kind==magic;
    if(section){int bom=in.readInt();check(bom==0x1a2b3c4d||bom==0x4d3c2b1a);order=bom==0x1a2b3c4d?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN;links.clear();scale.clear();}
    if(order==ByteOrder.LITTLE_ENDIAN){kind=Integer.reverseBytes(kind);raw=Integer.reverseBytes(raw);}
    check(raw>=12&&raw%4==0&&raw<=4194304);
    var h=ByteBuffer.wrap(read(in,raw-(section?12:8))).order(order);
    check(h.remaining()>=4&&h.getInt(h.limit()-4)==raw);h.limit(h.limit()-4);
    if(kind==1){
     check(h.limit()>=8&&links.size()<65536);links.add(h.getShort(0)&65535);double unit=.001;
     for(int k=8;k+4<=h.limit();){int tag=h.getShort(k)&65535,n=h.getShort(k+2)&65535;if(tag==0)break;
      if(tag==9&&n==1){int v=h.get(k+4)&255;unit=1000/Math.pow(v>=128?2:10,v&127);}k+=4+((n+3)&~3);}
     scale.add(unit);continue;
    }
    if(kind!=6){check(kind!=2&&kind!=3);continue;}
    int idx=h.getInt();check(idx>=0&&idx<links.size());link=links.get(idx);
    t=Math.round((uint(h.getInt())*4294967296d+uint(h.getInt()))*scale.get(idx));
    cap=h.getInt();len=h.getInt();check(cap>=0&&cap<=h.remaining());bytes=new byte[cap];h.get(bytes);
   }
   check(len>=cap);total+=cap;
   if(num>=30000||total>64L*1024*1024)throw new IOException("已达到 3 万包或 64 MiB 上限，保留已读数据");
   send.accept(new Packet(++num,t,link,len,bytes));
  }
 }
}
