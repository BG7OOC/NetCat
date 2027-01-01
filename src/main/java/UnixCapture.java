import com.sun.jna.*;
import com.sun.jna.ptr.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.*;

final class UnixCapture {
 interface Api extends Library {
  Pointer pcap_open_live(String device,int snaplen,int promisc,int timeout,byte[] err);
  int pcap_datalink(Pointer p);
  int pcap_setnonblock(Pointer p,int enabled,byte[] err);
  int pcap_next_ex(Pointer p,PointerByReference header,PointerByReference data);
  String pcap_geterr(Pointer p);
  void pcap_close(Pointer p);
 }
 final Api api;
 UnixCapture(Api api){this.api=api;}
 static UnixCapture connect()throws IOException{
  if(!PlatformOS.unix())throw new IOException("当前系统不支持实时采集");
  try{return new UnixCapture(Native.load(PlatformOS.mac()?"pcap":"libpcap.so.0.8",Api.class));}
  catch(LinkageError|RuntimeException e){throw new IOException("无法加载 libpcap，请安装系统 libpcap 运行库。"+e.getMessage(),e);}
 }
 static List<Capture.Device> devices()throws IOException{
  var list=new ArrayList<Capture.Device>();
  var interfaces=NetworkInterface.getNetworkInterfaces();
  if(interfaces==null)return list;
  for(var nic:Collections.list(interfaces)){
   if(!nic.isUp())continue;
   var addrs=Collections.list(nic.getInetAddresses()).stream().map(InetAddress::getHostAddress).toList();
   list.add(new Capture.Device("unix/"+nic.getName(),nic.getName()+"   "+String.join(", ",addrs)));
  }
  return list;
 }
 static int linkType(int nativeType){
  // DLT_RAW differs between BSD and Linux. The savefile LINKTYPE is 101.
  return switch(nativeType){case 0,1,113,276,108->nativeType;case 12,228,229->101;default->-1;};
 }
 static boolean local(Packet p,Set<String> addresses){
  return p.version!=0&&(addresses.contains(p.src)||addresses.contains(p.dst));
 }
 void read(String device,BooleanSupplier stop,Consumer<Packet> emit)throws IOException{
  String name=device.substring("unix/".length());
  var nic=NetworkInterface.getByName(name);
  if(nic==null||!nic.isUp())throw new IOException("网卡已变化，请重新选择");
  Set<String> addresses=new HashSet<>();
  for(var a:Collections.list(nic.getInetAddresses()))addresses.add(IPv6.format(a.getAddress()));
  if(addresses.isEmpty())throw new IOException("所选网卡没有 IP 地址");
  byte[] err=new byte[256];
  Pointer h=api.pcap_open_live(name,262144,0,100,err);
  if(h==null)throw new IOException("打开网卡失败，请检查抓包权限："+Native.toString(err));
  try{
   int link=linkType(api.pcap_datalink(h));
   if(link<0)throw new IOException("暂不支持该链路类型 "+api.pcap_datalink(h));
   if(api.pcap_setnonblock(h,1,err)!=0)throw new IOException(Native.toString(err));
   var header=new PointerByReference();var data=new PointerByReference();
   int count=0;long total=0;
   while(!stop.getAsBoolean()){
    int rc=api.pcap_next_ex(h,header,data);
    if(rc==0){try{Thread.sleep(10);}catch(InterruptedException e){Thread.currentThread().interrupt();return;}continue;}
    if(rc==-2)return;
    if(rc<0)throw new IOException(api.pcap_geterr(h));
    Pointer ph=header.getValue();int offset=Native.LONG_SIZE*2;
    long sec=Native.LONG_SIZE==8?ph.getLong(0):Integer.toUnsignedLong(ph.getInt(0));
    long usec=Native.LONG_SIZE==8&&!Platform.isMac()?ph.getLong(Native.LONG_SIZE):Integer.toUnsignedLong(ph.getInt(Native.LONG_SIZE));
    int cap=ph.getInt(offset),len=ph.getInt(offset+4);
    if(cap<0||cap>262144||len<cap)throw new IOException("无效的报文长度");
    Packet p=new Packet(count+1,sec*1000+usec/1000,link,len,data.getValue().getByteArray(0,cap));
    if(!local(p,addresses))continue;
    if(count>=30000||(total+=cap)>64L*1024*1024)throw new IOException("已达到 3 万包或 64 MiB 上限");
    count++;emit.accept(p);
   }
  }finally{api.pcap_close(h);}
 }
}
