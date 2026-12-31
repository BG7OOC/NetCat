import java.io.*;
import java.util.*;

class WriterNG {
 static void write(OutputStream stream,List<Packet> rows)throws IOException{
  var out=new DataOutputStream(stream);
  out.writeInt(0x0a0d0d0a);out.writeInt(28);out.writeInt(0x1a2b3c4d);out.writeInt(65536);out.writeLong(-1);out.writeInt(28);
  Map<Integer,Integer> links=new LinkedHashMap<>();
  for(Packet p:rows)if(!links.containsKey(p.link)){
   links.put(p.link,links.size());out.writeInt(1);out.writeInt(20);out.writeShort(p.link);out.writeShort(0);out.writeInt(0);out.writeInt(20);
  }
  for(Packet p:rows){
   int n=p.data.length,pad=(-n)&3,size=32+n+pad;
   out.writeInt(6);out.writeInt(size);out.writeInt(links.get(p.link));out.writeLong(p.ms*1000);
   out.writeInt(n);out.writeInt(p.len);out.write(p.data);out.write(new byte[pad]);out.writeInt(size);
  }
  out.flush();
 }
}
