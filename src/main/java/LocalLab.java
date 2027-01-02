import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class LocalLab {
 static final int MAX=8192;
 static byte[] encode(String value,boolean hex){
  byte[] b=hex?HexFormat.of().parseHex(value.replaceAll("\\s+","")):value.getBytes(StandardCharsets.UTF_8);
  if(b.length==0||b.length>MAX)throw new IllegalArgumentException("请输入 1 至 8192 字节");
  return b;
 }
 record Result(byte[] reply,long millis,int port){}
 static Result send(boolean udp,int port,byte[] data)throws Exception{
  if(port<0||port>65535||data.length==0||data.length>MAX)throw new IllegalArgumentException("端口或长度无效");
  InetAddress loop=InetAddress.getByAddress(new byte[]{127,0,0,1});
  long t=System.nanoTime();
  if(udp){
   try(var server=port==0?new DatagramSocket(0,loop):null;var client=new DatagramSocket(0,loop)){
    if(server!=null)port=server.getLocalPort();
    client.connect(loop,port);client.setSoTimeout(2000);
    client.send(new DatagramPacket(data,data.length));
    if(server!=null){
     server.setSoTimeout(2000);var req=new DatagramPacket(new byte[MAX],MAX);server.receive(req);
     if(req.getPort()!=client.getLocalPort())throw new IOException("回显来源不符");
     server.send(req);
    }
    var resp=new DatagramPacket(new byte[MAX],MAX);client.receive(resp);
    return new Result(Arrays.copyOf(resp.getData(),resp.getLength()),(System.nanoTime()-t)/1000000,port);
   }
  }
  try(var server=port==0?new ServerSocket(0,1,loop):null;var client=new Socket(Proxy.NO_PROXY)){
   if(server!=null)port=server.getLocalPort();
   client.connect(new InetSocketAddress(loop,port),1500);client.setSoTimeout(2000);
   client.getOutputStream().write(data);client.shutdownOutput();
   if(server!=null){
    server.setSoTimeout(2000);
    try(var peer=server.accept()){
     peer.setSoTimeout(2000);
     if(peer.getPort()!=client.getLocalPort())throw new IOException("回显来源不符");
     peer.getOutputStream().write(peer.getInputStream().readNBytes(MAX));
    }
   }
   byte[] bytes=new byte[MAX];int n=client.getInputStream().read(bytes);
   return new Result(Arrays.copyOf(bytes,Math.max(0,n)),(System.nanoTime()-t)/1000000,port);
  }
 }
}
