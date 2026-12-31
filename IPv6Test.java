import java.util.*;
import java.io.*;
import java.nio.*;
import java.net.*;
import com.sun.jna.*;
import com.sun.jna.ptr.*;
class IPv6Test {
 static byte[] icmp(int type,int ... extensions)throws Exception{
  byte[] src=InetAddress.getByName("2001:db8::1").getAddress(),dst=InetAddress.getByName("2001:db8::2").getAddress();
  if(type==129){byte[] t=src;src=dst;dst=t;}
  int n=type==135||type==136?24:8;
  var b=ByteBuffer.allocate(40+8*extensions.length+n);
  b.putInt(0x60000000).putShort((short)(b.capacity()-40)).put((byte)(extensions.length==0?58:extensions[0])).put((byte)255).put(src).put(dst);
  for(int i=0;i<extensions.length;i++){b.put((byte)(i+1<extensions.length?extensions[i+1]:58));b.position(b.position()+7);}
  int start=b.position();b.put((byte)type).put((byte)0).putShort((short)0).putInt(type==2?1280:type==128||type==129?65537:0);
  if(n==24)b.put(dst);
  int sum=58+n;
  for(int i=8;i<40;i+=2)sum+=b.getShort(i)&65535;
  for(int i=start;i<b.capacity();i+=2)sum+=b.getShort(i)&65535;
  while(sum>65535)sum=(sum&65535)+(sum>>>16);
  b.putShort(start+2,(short)~sum);return b.array();
 }
 static Packet packet(byte[] frame){return new Packet(1,1700000000000L,101,frame.length,frame);}
 static void streamTest()throws Exception{
  var calls=new ArrayList<String>();var result=new ArrayList<Packet>();
  byte[] frame=icmp(129);
  try(Memory base=new Memory(256);Memory desc=new Memory(32)){
   base.clear();desc.clear();base.setShort(14,(short)3);base.write(64,frame,0,frame.length);
   desc.setPointer(0,base);desc.setInt(8,256);desc.setInt(16,64);desc.setInt(20,frame.length);
   Monitor.Api api=(Monitor.Api)java.lang.reflect.Proxy.newProxyInstance(IPv6Test.class.getClassLoader(),new Class[]{Monitor.Api.class},(proxy,m,a)->{
    String name=m.getName();calls.add(name);
    if(a[a.length-1] instanceof PointerByReference handle)handle.setValue(base);
    if(name.equals("PacketMonitorEnumDataSources")){
     ((LongByReference)a[4]).setValue(16);
     if(a[5]==null)return -1;
     Pointer list=(Pointer)a[5];list.setInt(0,1);list.setPointer(8,base);
    }
    if(name.equals("PacketMonitorCreateRealtimeStream")){
     Pointer addr=((Pointer)a[1]).getPointer(16);
     ((Monitor.Data)CallbackReference.getCallback(Monitor.Data.class,addr)).call(null,desc);
    }
    return 0;
   });
   long deadline=System.nanoTime()+2000000000L;
   Monitor.stream(api,Set.of("2001:db8::1"),()->!result.isEmpty()||System.nanoTime()>deadline,result::add);
   assert result.size()==1&&result.getFirst().info.contains("应答");
   assert calls.getLast().equals("PacketMonitorUninitialize")&&calls.contains("PacketMonitorCloseSessionHandle")&&calls.contains("PacketMonitorCloseRealtimeStream");
  }
 }
 public static void main(String[] args)throws Exception{
  var rows=new ArrayList<Packet>();
  for(int t:new int[]{128,129,135,136,2,3}){
   byte[] raw=t==128?icmp(t,0,60):icmp(t);
   rows.add(new Packet(rows.size()+1,1700000000000L+rows.size()*120,101,raw.length,raw));
  }
  assert rows.getFirst().info.contains("回显请求")&&rows.getFirst().ext;
  assert rows.get(4).info.contains("1280")&&rows.get(4).warn;
  assert rows.get(2).layers.toString().contains("目标地址");
  assert rows.stream().allMatch(Insights.filter("ipv6 icmpv6 ip:2001:0db8:0:0:0:0:0:1",Set.of()));
  assert rows.stream().noneMatch(Insights.filter("ipv4",Set.of()));
  assert Insights.report(rows,true).contains("IPv6    6 包");
  byte[] f=icmp(128,44);f[43]=1;assert packet(f).info.contains("分片");
  f=icmp(128,0);f[41]=127;assert packet(f).warn;
  assert IPv6.normalize("0:0:0:0:0:0:0:0").equals("::");
  if(args.length>0)try(var out=new FileOutputStream("ipv6-demo.pcapng")){WriterNG.write(out,rows);}
  List<Packet> loaded=new ArrayList<>();try(var in=new FileInputStream("ipv6-demo.pcapng")){Packet.parse(in,loaded::add);}
  assert loaded.size()==6&&loaded.get(0).proto.equals("ICMPv6");
  byte[] payload=icmp(128);
  try(var base=new Memory(128);var desc=new Memory(32)){
   base.clear();desc.clear();base.setShort(14,(short)3);base.write(64,payload,0,payload.length);
   desc.setPointer(0,base);desc.setInt(8,128);desc.setInt(16,64);desc.setInt(20,payload.length);
   assert Monitor.local(desc,Set.of("2001:db8::99"))==null;
   assert Arrays.equals(Monitor.local(desc,Set.of("2001:db8::1")).bytes(),payload);
   base.setShort(14,(short)1);desc.setInt(16,50);desc.setInt(20,payload.length+14);base.setByte(62,(byte)0x86);base.setByte(63,(byte)0xdd);
   var eth=Monitor.local(desc,Set.of("2001:db8::1"));assert eth.link()==1;
   assert new Packet(1,0,1,eth.bytes().length,eth.bytes()).proto.equals("ICMPv6");
   desc.setInt(16,500);assert Monitor.local(desc,Set.of("2001:db8::1"))==null;
  }
  streamTest();System.out.println("IPv6 OK");
 }
}
