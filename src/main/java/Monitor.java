import com.sun.jna.*;
import com.sun.jna.ptr.*;
import com.sun.jna.win32.StdCallLibrary;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.lang.ref.Reference;

// Windows Packet Monitor API v1, 64-bit ABI. All handles are private to this session.
final class Monitor {
 interface Api extends StdCallLibrary {
  int PacketMonitorInitialize(int version,Pointer reserved,PointerByReference handle);
  int PacketMonitorCreateLiveSession(Pointer h,WString name,PointerByReference session);
  int PacketMonitorEnumDataSources(Pointer h,int kind,byte hidden,long capacity,LongByReference size,Pointer list);
  int PacketMonitorAddSingleDataSourceToSession(Pointer s,Pointer item);
  int PacketMonitorCreateRealtimeStream(Pointer h,Pointer config,PointerByReference stream);
  int PacketMonitorAttachOutputToSession(Pointer s,Pointer stream);
  int PacketMonitorSetSessionActive(Pointer s,byte active);
  void PacketMonitorCloseSessionHandle(Pointer s);
  void PacketMonitorCloseRealtimeStream(Pointer stream);
  void PacketMonitorUninitialize(Pointer h);
 }
 interface Data extends Callback{void call(Pointer context,Pointer desc);}
 interface Event extends Callback{void call(Pointer context,Pointer info,int event);}
 record Frame(long time,int link,byte[] bytes){}
 static Path dll(){return Path.of(System.getenv().getOrDefault("SystemRoot","C:\\Windows"),"System32","PktMonApi.dll");}
 static void check(int code,String msg)throws IOException{
  if(code!=0)throw new IOException(msg+" 0x"+Integer.toHexString(code)+"，请检查管理员权限和系统 Packet Monitor 支持。");
 }
 static void sources(Api api,Pointer handle,Pointer session)throws IOException{
  var size=new LongByReference();
  int code=api.PacketMonitorEnumDataSources(handle,1,(byte)0,0,size,null);
  long len=size.getValue();
  if(len<16||len>16777216){check(code,"枚举接口");throw new IOException("未找到系统网卡数据源");}
  try(var list=new Memory(len)){
   check(api.PacketMonitorEnumDataSources(handle,1,(byte)0,len,size,list),"读取接口");
   int count=list.getInt(0);
   if(count<1||count>(len-8)/8)throw new IOException("接口列表异常");
   int accepted=0;
   for(int i=0;i<count;i++){
    Pointer item=list.getPointer(8L+8L*i);
    if(item!=null&&api.PacketMonitorAddSingleDataSourceToSession(session,item)==0)accepted++;
   }
   if(accepted==0)throw new IOException("系统不支持网卡实时流");
  }
 }
 static Frame local(Pointer d,Set<String> allowed){
  if(d==null)return null;
  Pointer base=d.getPointer(0);int size=d.getInt(8),meta=d.getInt(12),off=d.getInt(16),n=d.getInt(20);
  if(base==null||size<16||meta<0||meta>size-16||off<0||n<20||n>9000||off>size-n)return null;
  int type=base.getShort(meta+14)&65535;
  if(type!=1&&type!=3)return null;
  int i=0;
  if(type==1){
   int eth=base.getShort(off+12)&65535;eth=Short.toUnsignedInt(Short.reverseBytes((short)eth));i=14;
   while(eth==33024||eth==34984){
    if(i+4>n)return null;eth=Short.toUnsignedInt(Short.reverseBytes(base.getShort(off+i+2)));i+=4;
   }
   if(eth!=2048&&eth!=34525)return null;
  }
  if(i>=n)return null;
  int v=(base.getByte(off+i)&255)>>4;
  if(v!=4&&v!=6||i+(v==4?20:40)>n)return null;
  int at=off+i+(v==4?12:8),len=v==4?4:16;
  if(!allowed.contains(IPv6.format(base.getByteArray(at,len)))&&!allowed.contains(IPv6.format(base.getByteArray(at+len,len))))return null;
  return new Frame(System.currentTimeMillis(),type==1?1:101,base.getByteArray(off,n));
 }
 static void run(String key,BooleanSupplier stopped,Consumer<Packet> emit)throws IOException{
  if(!Files.isRegularFile(dll()))throw new IOException("缺少 PktMonApi.dll，仍可使用 IPv4 或离线分析");
  String[] keys=key.split("/");
  NetworkInterface nic=NetworkInterface.getByIndex(Integer.parseInt(keys[1]));
  if(nic==null||!nic.isUp())throw new IOException("网卡已变化，请重新选择");
  Set<String> allowed=new HashSet<>();
  for(var addr:Collections.list(nic.getInetAddresses()))
   if(!addr.isLoopbackAddress()&&!addr.isAnyLocalAddress()&&(keys[0].equals("dual")||addr instanceof Inet6Address))
    allowed.add(IPv6.format(addr.getAddress()));
  if(allowed.isEmpty())throw new IOException("没有匹配的本机地址");
  Api api=Native.load(dll().toString(),Api.class);
  stream(api,allowed,stopped,emit);
 }
 static void stream(Api api,Set<String> allowed,BooleanSupplier stopped,Consumer<Packet> emit)throws IOException{
  var h=new PointerByReference();var s=new PointerByReference();var stream=new PointerByReference();
  var frames=new ArrayBlockingQueue<Frame>(1024);
  var failure=new java.util.concurrent.atomic.AtomicReference<String>();
  Data data=(ctx,desc)->{
   try{
    Frame f=local(desc,allowed);
    if(f!=null&&!frames.offer(f))failure.set("流量超过缓冲上限，已停止以避免继续丢包");
   }catch(RuntimeException e){failure.set("读取系统帧失败 "+e);}
  };
  Event evt=(ctx,info,kind)->{if(kind==1||kind==2)failure.set("系统已停止实时流");};
  try(var config=new Memory(32)){
   config.clear();config.setPointer(8,CallbackReference.getFunctionPointer(evt));config.setPointer(16,CallbackReference.getFunctionPointer(data));
   config.setShort(24,(short)4);config.setShort(26,(short)9000);
   check(api.PacketMonitorInitialize(65536,null,h),"初始化");
   boolean active=false;
   try{
    check(api.PacketMonitorCreateLiveSession(h.getValue(),new WString("NetCat-"+UUID.randomUUID()),s),"创建会话");
    sources(api,h.getValue(),s.getValue());
    check(api.PacketMonitorCreateRealtimeStream(h.getValue(),config,stream),"创建实时流");
    check(api.PacketMonitorAttachOutputToSession(s.getValue(),stream.getValue()),"连接实时流");
    check(api.PacketMonitorSetSessionActive(s.getValue(),(byte)1),"启动");active=true;
    int count=0;long total=0;
    while(!stopped.getAsBoolean()){
     if(failure.get()!=null)throw new IOException(failure.get());
     Frame f=frames.poll(150,TimeUnit.MILLISECONDS);if(f==null)continue;
     if(count>=30000||(total+=f.bytes.length)>64L*1024*1024)throw new IOException("已达到 3 万包或 64 MiB 上限");
     emit.accept(new Packet(++count,f.time,f.link,f.bytes.length,f.bytes));
    }
   }catch(InterruptedException e){Thread.currentThread().interrupt();}
   finally{
    if(active)api.PacketMonitorSetSessionActive(s.getValue(),(byte)0);
    if(s.getValue()!=null)api.PacketMonitorCloseSessionHandle(s.getValue());
    if(stream.getValue()!=null)api.PacketMonitorCloseRealtimeStream(stream.getValue());
    api.PacketMonitorUninitialize(h.getValue());Reference.reachabilityFence(data);Reference.reachabilityFence(evt);
   }
  }
 }
}
