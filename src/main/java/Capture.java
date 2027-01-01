import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.net.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.*;

// Windows x64. SOCKET is pointer-sized. A single platform thread owns each socket.
final class Capture {
 interface Winsock extends StdCallLibrary {
  int WSAStartup(short version,Pointer info);
  int WSACleanup();
  long socket(int family,int type,int protocol);
  int bind(long socket,byte[] address,int size);
  int setsockopt(long socket,int level,int option,int[] value,int size);
  int WSAIoctl(long socket,int op,int[] input,int size,Pointer output,int outSize,int[] used,Pointer async,Pointer callback);
  int recv(long socket,Pointer data,int size,int flags);
  int closesocket(long socket);
 }
 record Device(String name,String description){
  public String toString(){return description+"   "+name;}
 }
 final Winsock api;
 Capture(Winsock api){this.api=api;}
 static Capture connect()throws IOException{
  if(PlatformOS.unix())return new Capture(null);
  if(!PlatformOS.windows()||Native.POINTER_SIZE!=8)throw new IOException("实时采集需要 Windows x64");
  var path=Path.of(System.getenv("SystemRoot"),"System32","ws2_32.dll");
  return new Capture(Native.load(path.toString(),Winsock.class));
 }
 List<Device> devices()throws IOException{
  if(PlatformOS.unix())return UnixCapture.devices();
  List<Device> result=new ArrayList<>();
  for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
   if(!nic.isUp()||nic.isLoopback())continue;
   var addresses=Collections.list(nic.getInetAddresses());
   var v6=addresses.stream().filter(a->a instanceof Inet6Address&&!a.isLoopbackAddress()).toList();
   if(!v6.isEmpty()&&java.nio.file.Files.isRegularFile(Monitor.dll())){
    String label=nic.getDisplayName()+"   "+IPv6.format(v6.getFirst().getAddress())+"  ("+v6.size()+" 个 IPv6 地址)";
    if(addresses.stream().anyMatch(a->a instanceof Inet4Address))result.add(new Device("dual/"+nic.getIndex(),"双栈   "+label));
    result.add(new Device("v6/"+nic.getIndex(),"IPv6   "+label));
   }
   for(var a:addresses)
    if(a instanceof Inet4Address&&!a.isLoopbackAddress()&&!a.isAnyLocalAddress())
     result.add(new Device(a.getHostAddress(),"IPv4   "+nic.getDisplayName()));
  }
  return result;
 }
 static IOException failure(String step,int code){
  String msg=switch(code){
   case 10013 -> "权限不足，请关闭程序后右键以管理员身份运行 NetCat";
   case 10049 -> "地址已变化，请重新选择网卡";
   case 10045,10022 -> "此接口不支持当前采集方式，请尝试其他本机网卡";
   default -> "请检查所选网卡与系统权限";
  };
  return new IOException(step+" ("+code+") "+msg);
 }
 static boolean local(Pointer packet,int length,byte[] addr){
  if(length<20||(packet.getByte(0)&240)!=64)return false;
  for(int offset:new int[]{12,16}){
   boolean same=true;
   for(int j=0;j<4;j++)if(packet.getByte(offset+j)!=addr[j]){same=false;break;}
   if(same)return true;
  }
  return false;
 }
 void read(String device,BooleanSupplier stopped,Consumer<Packet> emit)throws IOException{
  if(device.startsWith("dual/")||device.startsWith("v6/")){Monitor.run(device,stopped,emit);return;}
  if(device.startsWith("unix/")){UnixCapture.connect().read(device,stopped,emit);return;}
  byte[] addr=InetAddress.getByName(device).getAddress();
  if(addr.length!=4)throw new IOException("仅支持本机 IPv4");
  byte[] sa=new byte[16];sa[0]=2;System.arraycopy(addr,0,sa,4,4);
  try(Memory info=new Memory(512);Memory data=new Memory(65535)){
   int code=api.WSAStartup((short)0x0202,info);
   if(code!=0)throw failure("初始化",code);
   long sock=-1;
   try{
    sock=api.socket(2,3,0); // AF_INET, SOCK_RAW, IPPROTO_IP
    if(sock==-1)throw failure("创建套接字",Native.getLastError());
    if(api.bind(sock,sa,16)!=0)throw failure("绑定地址",Native.getLastError());
    if(api.setsockopt(sock,0xffff,0x1006,new int[]{200},4)!=0)throw failure("设置超时",Native.getLastError());
    // SIO_RCVALL, RCVALL_IPLEVEL. Never request promiscuous mode.
    if(api.WSAIoctl(sock,0x98000001,new int[]{3},4,null,0,new int[1],null,null)!=0)
     throw failure("启用 IPv4 采集",Native.getLastError());
    int count=0;long total=0;
    while(!stopped.getAsBoolean()){
     int n=api.recv(sock,data,65535,0);
     if(n<0){
      int error=Native.getLastError();
      if(error==10060||error==10035)continue;
      throw failure("接收",error);
     }
     if(n==0)break;
     if(!local(data,n,addr))continue;
     if(count>=30000||(total+=n)>64L*1024*1024)throw new IOException("已达到 3 万包或 64 MiB 上限");
     emit.accept(new Packet(++count,System.currentTimeMillis(),101,n,data.getByteArray(0,n)));
    }
   }finally{
    if(sock!=-1)api.closesocket(sock);
    api.WSACleanup();
   }
  }
 }
}
