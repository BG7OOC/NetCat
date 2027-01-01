import java.util.*;
import java.net.*;
import java.io.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

// lsof is a best-effort snapshot of sockets visible to the current user.
final class UnixOwners extends Owners implements AutoCloseable {
 record Socket(long pid,boolean tcp,String local,int port,String remote,int peer){}
 volatile List<Socket> sockets=List.of();
 final Set<String> addresses;
 final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{
  Thread t=new Thread(r,"netcat-socket-table");t.setDaemon(true);return t;
 });
 UnixOwners(Set<String> addresses){
  super(null,addresses);this.addresses=addresses;
  worker.scheduleWithFixedDelay(()->{try{sockets=readTable();}catch(Exception e){sockets=List.of();}},0,500,TimeUnit.MILLISECONDS);
 }
 static Owners open(String nic){
  try{
   var iface=NetworkInterface.getByName(nic.substring("unix/".length()));
   Set<String> addrs=new HashSet<>();
   for(var a:Collections.list(iface.getInetAddresses()))addrs.add(IPv6.format(a.getAddress()));
   return new UnixOwners(addrs);
  }catch(Exception e){return new Owners(null,Set.of());}
 }
 static String executable(){
  for(String p:List.of("/usr/sbin/lsof","/usr/bin/lsof","/sbin/lsof"))if(new File(p).canExecute())return p;
  return "";
 }
 static String norm(String s){return IPv6.normalize(s.split("%",2)[0]);}
 record Endpoint(String ip,int port){}
 static Endpoint endpoint(String s){
  int pos=s.lastIndexOf(':');if(pos<0)return null;
  String ip=s.substring(0,pos);
  if(ip.startsWith("[")&&ip.endsWith("]"))ip=ip.substring(1,ip.length()-1);
  try{int n=Integer.parseInt(s.substring(pos+1));if(n<0||n>65535)return null;return new Endpoint(norm(ip),n);}
  catch(NumberFormatException e){return null;}
 }
 static List<Socket> parse(String text){
  List<Socket> result=new ArrayList<>();long pid=0;boolean tcp=false,known=false;
  for(String line:text.split("\n")){
   if(line.length()<2)continue;
   String v=line.substring(1);
   switch(line.charAt(0)){
    case 'p' -> {try{pid=Long.parseLong(v);}catch(NumberFormatException e){pid=0;}known=false;}
    case 'P' -> {tcp=v.equals("TCP");known=tcp||v.equals("UDP");}
    case 'n' -> {
     if(pid<=0||!known)continue;
     String[] pair=v.split("->",2);
     Endpoint a=endpoint(pair[0]),b=pair.length==2?endpoint(pair[1]):null;
     if(a!=null&&(!tcp||b!=null))result.add(new Socket(pid,tcp,a.ip,a.port,b==null?"":b.ip,b==null?0:b.port));
    }
   }
  }
  return List.copyOf(result);
 }
 static List<Socket> readTable()throws Exception{
  String exe=executable();if(exe.isEmpty())return List.of();
  Process p=new ProcessBuilder(exe,"-nP","-i","-FpPn").redirectError(ProcessBuilder.Redirect.DISCARD).start();
  var buffer=new ByteArrayOutputStream();
  // Drain concurrently so a large table cannot block the child before waitFor.
  Thread reader=Thread.ofVirtual().start(()->{try(var in=p.getInputStream()){
   byte[] b=new byte[8192];int n;
   while((n=in.read(b))>=0){if(buffer.size()+n>8*1024*1024){p.destroyForcibly();return;}buffer.write(b,0,n);}
  }catch(IOException ignored){}});
  try{
   if(!p.waitFor(3,TimeUnit.SECONDS)){p.destroyForcibly();return List.of();}
   reader.join(500);
   return parse(buffer.toString(StandardCharsets.UTF_8));
  }finally{if(p.isAlive())p.destroyForcibly();}
 }
 @Override Owner lookup(Packet p){
  if(p.a<0||p.transport.isEmpty())return Owner.missing("无 TCP / UDP 端口");
  boolean out=addresses.contains(p.src),in=addresses.contains(p.dst);
  if(out==in)return Owner.missing("方向不明确");
  String local=out?p.src:p.dst,remote=out?p.dst:p.src;
  int port=out?p.a:p.b,peer=out?p.b:p.a;boolean tcp=p.transport.equals("TCP");
  Set<Long> matches=new HashSet<>();
  for(var s:sockets)if(s.tcp==tcp&&s.port==port&&(s.local.equals(local)||!tcp&&(s.local.equals("*")||s.local.equals("0.0.0.0")||s.local.equals("::")))
   &&(!tcp||s.remote.equals(remote)&&s.peer==peer))matches.add(s.pid);
  if(matches.size()!=1)return Owner.missing(matches.isEmpty()?"未匹配或 lsof 权限不足":"共享端口，无法确定");
  long pid=matches.iterator().next();
  Owner o=Owner.resolve(pid,p.ms,out?"本机发出":"本机接收",tcp?"lsof 连接快照":"lsof 端口推测");
  return o;
 }
 public void close(){worker.shutdownNow();}
}
