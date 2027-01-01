import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

final class IPv6Check {
 static String inventory()throws IOException{
  StringBuilder b=new StringBuilder("本机 IPv6 地址\n");int count=0,other=0;
  for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
   if(!nic.isUp()||nic.isLoopback())continue;
   for(var a:Collections.list(nic.getInetAddresses()))if(a instanceof Inet6Address){
    count++;if(!a.isLinkLocalAddress())other++;
    b.append(nic.getDisplayName()).append("    ").append(IPv6.format(a.getAddress()))
      .append(a.isLinkLocalAddress()?"%"+nic.getIndex()+"   仅本地链路":"").append('\n');
   }
  }
  if(count==0)b.append("未发现活动网卡的 IPv6 地址。请检查网卡 IPv6 设置。\n");
  else if(other==0)b.append("仅发现链路本地地址，尚不能说明外网可用。\n");
  b.append(PlatformOS.unix()?"Unix 使用 libpcap，实时能力以启动结果为准。":Files.isRegularFile(Monitor.dll())?"检测到 Packet Monitor 库，实时能力以启动结果为准。":"未发现 Packet Monitor 实时库，可使用离线解析。");
  return b.toString();
 }
 static String ping(String target)throws Exception{
  if(target.length()>253||!target.matches("[a-zA-Z0-9:][a-zA-Z0-9.:-]*(%[0-9]+)?"))throw new IOException("请输入一个域名或 IPv6 地址，不含协议、路径或端口。");
  InetAddress address=null;
  for(var a:InetAddress.getAllByName(target))if(a instanceof Inet6Address&&!a.isMulticastAddress()&&!a.isAnyLocalAddress()){address=a;break;}
  if(address==null)throw new IOException("目标未解析出可用的 IPv6 单播地址。");
  String ip=address.getHostAddress();
  List<String> command;
  if(PlatformOS.windows())command=List.of(Path.of(System.getenv("SystemRoot"),"System32","ping.exe").toString(),"-6","-n","2","-w","2000",ip);
  else if(PlatformOS.mac())command=List.of("/sbin/ping6","-n","-c","2",ip);
  else command=List.of("/usr/bin/ping","-6","-n","-c","2","-W","2",ip);
  Process p=new ProcessBuilder(command).redirectErrorStream(true).start();
  try{
   if(!p.waitFor(8,TimeUnit.SECONDS))throw new IOException("测试超时，请检查路由和防火墙。");
   String output=new String(p.getInputStream().readAllBytes(),java.nio.charset.Charset.forName(System.getProperty("native.encoding","UTF-8")));
   return "目标   "+IPv6.format(address.getAddress())+"\n"+output+"\n"+(p.exitValue()==0?"命令已完成，请以回显应答和丢包统计为准。":"未确认收到应答。目标可能限制 ICMPv6，不能据此判断网站不可用。");
  }finally{if(p.isAlive())p.destroyForcibly();}
 }
}
