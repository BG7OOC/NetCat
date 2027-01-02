import java.util.*;
import java.io.*;
import java.nio.file.*;
public final class NetCatCLI {
 public static void main(String[] args)throws Exception{
  if(args.length==0){System.out.println("NetCat 3.0 | NetCatCLI file.pcap [filter] [output.pcapng] | --echo");return;}
  if(args[0].equals("--echo")){
   byte[] b=LocalLab.encode("NetCat",false);
   for(boolean udp:new boolean[]{false,true}){
    if(!Arrays.equals(LocalLab.send(udp,0,b).reply(),b))throw new IOException("echo failed");
    System.out.println((udp?"UDP":"TCP")+" loopback OK");
   }
   return;
  }
  List<Packet> rows=new ArrayList<>();
  try(var in=Files.newInputStream(Path.of(args[0]))){Packet.parse(in,rows::add);}
  var selected=rows.stream().filter(Insights.filter(args.length>1?args[1]:"",Set.of())).toList();
  System.out.print(Insights.report(selected,false));
  for(var pair:Transactions.match(selected))System.out.println("\n"+Transactions.describe(pair));
  if(args.length>2)try(var out=Files.newOutputStream(Path.of(args[2]),StandardOpenOption.CREATE_NEW)){WriterNG.write(out,selected);}
 }
}
