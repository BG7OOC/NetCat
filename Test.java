import java.io.*;
import java.util.*;
class Test{
 public static void main(String[] args)throws Exception{
  for(String path:List.of("demo.pcap","demo.pcapng")){
   var list=new ArrayList<Packet>();
   try(var in=new FileInputStream(path)){Packet.parse(in,list::add);}
   assert list.size()==5;
   assert list.get(0).matches("dns port:53 example.org");
   assert list.get(1).matches("异常 DNS");
   assert list.get(3).matches("http 404 异常");
   assert list.get(4).matches("TCP RST 异常");
   var buf=new ByteArrayOutputStream();WriterNG.write(buf,list);
   var copy=new ArrayList<Packet>();Packet.parse(new ByteArrayInputStream(buf.toByteArray()),copy::add);
   for(int i=0;i<5;i++){assert Arrays.equals(list.get(i).data,copy.get(i).data);assert list.get(i).ms==copy.get(i).ms;}
   copy.clear();
   try{Packet.parse(new ByteArrayInputStream(buf.toByteArray(),0,buf.size()-1),copy::add);throw new AssertionError();}catch(EOFException ok){assert copy.size()==4;}
   System.out.println(path+" OK");
  }
 }
}
