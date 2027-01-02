import java.io.*;
import java.util.*;
class WorkbenchTest{
 public static void main(String[] args)throws Exception{
  byte[] msg=LocalLab.encode("网络测试",false);
  for(boolean udp:new boolean[]{true,false})assert Arrays.equals(msg,LocalLab.send(udp,0,msg).reply());
  assert Arrays.equals(LocalLab.encode("00 ff A0",true),new byte[]{0,-1,-96});
  try{LocalLab.encode("xxx",true);throw new AssertionError();}catch(IllegalArgumentException ok){}
  List<Packet> data=new ArrayList<>();
  try(var in=new FileInputStream("demo.pcapng")){Packet.parse(in,data::add);}
  var pairs=Transactions.match(data);assert pairs.size()==2;
  assert pairs.getFirst().reply().id==2&&pairs.getLast().reply().id==4;
  assert Transactions.match(data.subList(0,1)).getFirst().reply()==null;
  System.out.println("Loopback and pair tests OK");
 }
}
