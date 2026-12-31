import com.sun.jna.*;
import java.util.*;
import java.net.*;

class OwnersTest{
 static void port(Pointer p,int at,int n){p.setByte(at,(byte)(n>>8));p.setByte(at+1,(byte)n);}
 public static void main(String[] args)throws Exception{
  for(boolean six:new boolean[]{false,true})for(boolean tcp:new boolean[]{false,true}){
   String ip=six?"2001:db8::1":"192.0.2.10",peer=six?"2001:db8::2":"192.0.2.11";
   int width=six?16:4;
   try(Memory m=new Memory(128)){
    m.clear();m.setInt(0,1);
    int a=six||!tcp?4:8;
    if(tcp)m.setInt(six?52:4,5);
    m.write(a,InetAddress.getByName(ip).getAddress(),0,width);
    port(m,six?24:tcp?12:8,51235);
    if(tcp){m.write(six?28:16,InetAddress.getByName(peer).getAddress(),0,width);port(m,six?48:20,443);}
    m.setInt(tcp?(six?56:24):(six?28:12),7265);
    var rows=Owners.decode(m,128,tcp,six);
    Packet p=new Packet(1,0,99,0,new byte[0]);p.version=six?6:4;p.src=ip;p.dst=peer;p.transport=tcp?"TCP":"UDP";p.a=51235;p.b=443;
    var addrs=Set.of(ip);
    var out=Owners.match(p,rows,addrs);assert out.pid()==7265&&out.direction().endsWith("发出");
    p.src=peer;p.dst=ip;p.a=443;p.b=51235;
    var in=Owners.match(p,rows,addrs);assert in.pid()==7265&&in.direction().endsWith("接收");
    if(tcp){p.a++;assert Owners.match(p,rows,addrs).pid()==0;}
    else{
     rows.put(new Owners.Key(six?"::":"0.0.0.0",51235,"",0),9764L);
     assert Owners.match(p,rows,addrs).pid()==-1;
    }
    assert p.owner.pid()==0;
    p.owner=new Owner(7265,"Test App.exe","","本机接收","模拟");
    assert Insights.filter("app:Test%20App.exe pid:7265 接收",Set.of()).test(p);
    assert !Insights.filter("发出",Set.of()).test(p);
    assert !Insights.report(List.of(p),true).contains("Test App");
    assert Insights.report(List.of(p),false).contains("Test App");
   }
  }
  var icon=new javax.swing.ImageIcon(new java.awt.image.BufferedImage(16,16,2));
  assert AppIcons.draw(icon).getWidth()==20;
  assert Owner.resolve(ProcessHandle.current().pid(),System.currentTimeMillis(),"","").pid()>0;
  System.out.println("Process attribution and icon conversion OK");
 }
}
