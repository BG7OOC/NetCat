import java.util.*;
import java.net.*;
import java.nio.file.*;
import com.sun.jna.*;
import com.sun.jna.ptr.*;
import com.sun.jna.win32.StdCallLibrary;

// Per-session, single producer. Cache each address family / transport separately.
class Owners {
 interface Tables extends StdCallLibrary {
  int GetExtendedTcpTable(Pointer rows,IntByReference size,int sorted,int family,int kind,int reserved);
  int GetExtendedUdpTable(Pointer rows,IntByReference size,int sorted,int family,int kind,int reserved);
 }
 record Key(String local,int port,String remote,int peer){}
 record Match(long pid,String direction){}
 record Snapshot(long time,Map<Key,Long> entries){}
 final Tables api;
 final Set<String> local;
 final Map<Integer,Snapshot> snapshots=new HashMap<>();
 final Map<Long,Owner> names=new HashMap<>();
 long expires;
 Owners(Tables api,Set<String> addrs){this.api=api;local=addrs;}
 static Owners open(String nic){
  if(PlatformOS.unix())return UnixOwners.open(nic);
  try{
   var addresses=new HashSet<String>();
   if(nic.contains("/")){
    var iface=NetworkInterface.getByIndex(Integer.parseInt(nic.split("/")[1]));
    for(var a:Collections.list(iface.getInetAddresses()))addresses.add(IPv6.format(a.getAddress()));
   }else addresses.add(nic);
   String path=Path.of(System.getenv("SystemRoot"),"System32","iphlpapi.dll").toString();
   return new Owners(Native.load(path,Tables.class),addresses);
  }catch(Exception|LinkageError e){return new Owners(null,Set.of());}
 }
 static int port(Pointer p,long i){return (p.getByte(i)&255)*256+(p.getByte(i+1)&255);}
 static Map<Key,Long> decode(Pointer ptr,int len,boolean tcp,boolean v6){
  // Windows MIB_*ROW_OWNER_PID structures: addresses/ports in network order, PID in host order.
  int step=tcp?(v6?56:24):(v6?28:12),width=v6?16:4;
  int count=ptr.getInt(0);
  if(count<0||count>(len-4)/step)throw new IllegalArgumentException("Invalid row count");
  Map<Key,Long> result=new HashMap<>();
  for(int r=0;r<count;r++){
   int base=4+step*r,la=base+(tcp&&!v6?4:0),lp=la+(v6?20:4),ra=lp+4;
   if(tcp){
    int state=ptr.getInt(base+(v6?48:0));if(state<=2||state>=11)continue;
   }
   long pid=Integer.toUnsignedLong(ptr.getInt(base+step-4));
   String ip=IPv6.format(ptr.getByteArray(la,width));
   String remote=tcp?IPv6.format(ptr.getByteArray(ra,width)):"";
   var k=new Key(ip,port(ptr,lp),remote,tcp?port(ptr,ra+(v6?20:4)):0);
   result.merge(k,pid==0?-1L:pid,(a,b)->a.equals(b)?a:-1L);
  }
  return result;
 }
 Map<Key,Long> query(boolean tcp,boolean six){
  int n=16384,af=six?23:2;
  for(int tries=0;tries<4&&n>0&&n<=16777216;tries++){
   try(var buffer=new Memory(n)){
    var size=new IntByReference(n);
    int err=tcp?api.GetExtendedTcpTable(buffer,size,0,af,5,0):api.GetExtendedUdpTable(buffer,size,0,af,1,0);
    if(err==0)return decode(buffer,n,tcp,six);
    if(err!=122)break;
    n=size.getValue()+4096;
   }
  }
  throw new IllegalStateException("endpoint table unavailable");
 }
 static Match match(Packet p,Map<Key,Long> rows,Set<String> addrs){
  boolean tcp=p.transport.equals("TCP");
  boolean outbound=addrs.contains(p.src),inbound=addrs.contains(p.dst);
  if(outbound==inbound)return new Match(-1,"");
  String ip=outbound?p.src:p.dst,remote=outbound?p.dst:p.src;
  int port=outbound?p.a:p.b,peer=outbound?p.b:p.a;
  long id=rows.getOrDefault(new Key(ip,port,tcp?remote:"",tcp?peer:0),0L);
  if(!tcp){
   long any=rows.getOrDefault(new Key(p.version==6?"::":"0.0.0.0",port,"",0),0L);
   if(id==0)id=any;else if(any!=0&&any!=id)id=-1;
  }
  return new Match(id,outbound?"本机发出":"本机接收");
 }
 Owner lookup(Packet p){
  if(p.a<0||p.b<0||p.transport.isEmpty())return Owner.missing("该协议没有可匹配的 TCP / UDP 端口");
  if(api==null)return Owner.missing("无法访问系统连接表");
  if(Math.abs(System.currentTimeMillis()-p.ms)>1500)return Owner.missing("数据积压，已跳过过期连接匹配");
  try{
   boolean tcp=p.transport.equals("TCP"),six=p.version==6;
   int slot=p.version+(tcp?10:0);long now=System.nanoTime();
   Snapshot snapshot=snapshots.get(slot);
   if(snapshot==null||now-snapshot.time>200000000L){
    snapshot=new Snapshot(now,query(tcp,six));snapshots.put(slot,snapshot);
   }
   var m=match(p,snapshot.entries,local);
   if(m.pid==0&&now-snapshot.time>40000000L){
    snapshot=new Snapshot(now,query(tcp,six));snapshots.put(slot,snapshot);m=match(p,snapshot.entries,local);
   }
   if(m.pid<0)return Owner.missing("端口共享或方向不明确");
   if(m.pid==0)return Owner.missing("未匹配到连接，可能已关闭");
   if(now>=expires){names.clear();expires=now+400000000L;}
   Owner identity=names.computeIfAbsent(m.pid,id->Owner.resolve(id,p.ms,"",""));
   if(identity.pid()==0)return identity;
   return new Owner(m.pid,identity.name(),identity.file(),m.direction,tcp?"TCP 连接匹配":"UDP 端口推测");
  }catch(RuntimeException|LinkageError e){return Owner.missing("无法读取进程或连接信息");}
 }
}
