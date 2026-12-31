import java.util.*;
import java.io.*;
class InsightsTest{
 public static void main(String[] args)throws Exception{
  var rows=new ArrayList<Packet>();
  try(var in=new FileInputStream("demo.pcapng")){Packet.parse(in,rows::add);}
  assert rows.stream().filter(Insights.filter("异常",Set.of())).count()==3;
  assert rows.stream().filter(Insights.filter("标记 DNS port:53",Set.of(1))).count()==1;
  assert rows.stream().filter(Insights.filter("TCP ip:192.0.2.1",Set.of())).count()==3;
  assert rows.stream().filter(Insights.filter("请求",Set.of())).count()==1;
  assert Insights.flow(rows.get(0)).equals(Insights.flow(rows.get(1)));
  assert Arrays.stream(Insights.series(rows,60)).sum()==rows.stream().mapToLong(p->p.len).sum();
  String report=Insights.report(rows,true);
  assert !report.contains("192.0.2.")&&!report.contains("example.org")&&report.contains("TCP 重置");
  System.out.println("Insights OK");
 }
}
