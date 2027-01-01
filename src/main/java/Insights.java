import java.util.*;
import java.util.function.Predicate;

final class Insights {
 static String flow(Packet p){
  String x=p.endpoint(true),y=p.endpoint(false);
  return (p.transport.isEmpty()?p.proto:p.transport)+"  "+(x.compareTo(y)<=0?x+"  ↔  "+y:y+"  ↔  "+x);
 }
 static String reason(Packet p){
  if(p.data.length<p.len||p.info.contains("截断"))return "截断或格式异常";
  if((p.tcpFlags&4)!=0)return "TCP 重置";
  if(p.proto.equals("ICMPv6")&&p.warn)return "IPv6 控制错误";
  if(p.proto.equals("DNS")&&p.warn)return "DNS 错误响应";
  if(p.proto.equals("HTTP")&&p.warn)return "HTTP 错误响应";
  return p.warn?"其他提示":"";
 }
 static String explain(Packet p){
  String issue=reason(p);
  String help=switch(issue){
   case "IPv6 控制错误" -> "查看类型和代码。类型 1 为目的不可达，2 为数据包过大，3 为超时，4 为参数错误。";
   case "TCP 重置" -> "连接被一端立即关闭。查看同一会话里重置前的请求，确认是否主动取消。";
   case "DNS 错误响应" -> "域名解析返回错误。RCODE=3 通常表示域名不存在，请检查拼写。";
   case "HTTP 错误响应" -> "4xx 请先核对请求路径和权限，5xx 请结合服务端日志排查。";
   case "截断或格式异常" -> "缺少数据或报文格式异常，后续字段可能不完整。";
   default -> switch(p.proto){
    case "DNS" -> "DNS 将域名解析为地址。对照查询与响应的事务 ID 查看结果。";
    case "TCP" -> (p.tcpFlags&2)!=0?"SYN 是建立连接的信号。查看同一会话是否有对方的 SYN ACK。":"TCP 按序传送字节。ACK 表示确认，FIN 表示结束发送。";
    case "UDP" -> "UDP 独立发送数据报。单个包无法说明对方是否收到。";
    case "HTTP" -> "明文 HTTP。选中请求起始包，用「查看请求」查看路径、请求头和正文。";
    case "ICMP","ICMPv6" -> "网络控制消息，常用于连通性检查与错误报告。";
    default -> "查看分层字段和原始字节，地址左侧为发送方。";
   };
  };
  return issue.isEmpty()?help:issue+"\n"+help;
 }
 static Predicate<Packet> filter(String query,Set<Integer> marks){
  List<Predicate<Packet>> rules=new ArrayList<>();
  for(String k:query.toLowerCase(Locale.ROOT).strip().split("\\s+")){
   if(k.isEmpty())continue;
   String v=IPv6.normalize(k.substring(k.indexOf(':')+1));
   if(k.startsWith("pid:"))rules.add(p->p.owner.pid()>0&&Long.toString(p.owner.pid()).equals(v));
   else if(k.startsWith("app:"))rules.add(p->p.owner.pid()>0&&p.owner.name().toLowerCase(Locale.ROOT).contains(v.replace("%20"," ")));
   else if(k.equals("发出")||k.equals("接收"))rules.add(p->p.owner.direction().endsWith(k));
   else if(k.equals("已识别"))rules.add(p->p.owner.pid()>0);
   else if(k.equals("未识别"))rules.add(p->p.owner.pid()==0);
   else if(k.equals("ipv6"))rules.add(p->p.version==6);
   else if(k.equals("ipv4"))rules.add(p->p.version==4);
   else if(k.equals("扩展头"))rules.add(p->p.ext);
   else if(k.equals("icmpv6"))rules.add(p->p.proto.equals("ICMPv6"));
   else if(k.equals("标记"))rules.add(p->marks.contains(p.id));
   else if(k.startsWith("src:"))rules.add(p->p.src.equalsIgnoreCase(v));
   else if(k.startsWith("dst:"))rules.add(p->p.dst.equalsIgnoreCase(v));
   else if(k.startsWith("ip:"))rules.add(p->p.src.equalsIgnoreCase(v)||p.dst.equalsIgnoreCase(v));
   else if(k.startsWith("id:"))rules.add(p->String.valueOf(p.id).equals(v));
   else if(k.startsWith("port:"))rules.add(p->p.a>=0&&(String.valueOf(p.a).equals(v)||String.valueOf(p.b).equals(v)));
   else if(k.equals("异常"))rules.add(p->p.warn);
   else if(k.equals("请求"))rules.add(p->p.proto.equals("HTTP")&&p.info.contains("请求"));
   else if(k.equals("重置"))rules.add(p->(p.tcpFlags&4)!=0);
   else if(Set.of("tcp","udp","http","dns","icmp","arp").contains(k))rules.add(p->p.proto.equalsIgnoreCase(k)||p.transport.equalsIgnoreCase(k));
   else rules.add(p->(p.src+" "+p.dst+" "+p.proto+" "+p.info+" "+p.owner.name()).toLowerCase(Locale.ROOT).contains(k));
  }
  return p->{for(var rule:rules)if(!rule.test(p))return false;return true;};
 }
 static long[] series(List<Packet> rows,int n){
  long[] bins=new long[n];
  if(rows.isEmpty())return bins;
  long low=Long.MAX_VALUE,high=Long.MIN_VALUE;
  for(Packet p:rows){low=Math.min(low,p.ms);high=Math.max(high,p.ms);}
  for(Packet p:rows){
   int index=high==low?0:Math.min(n-1,(int)((p.ms-low)/(double)(high-low)*n));
   bins[index]+=p.len;
  }
  return bins;
 }
 static String csvOwner(Owner o){
  String name=o.name();
  if(name.matches("^[=+@-].*"))name="'"+name;
  return "\""+name.replace("\"","\"\"")+"\","+(o.pid()==0?"":o.pid())+","+o.direction()+","+o.method();
 }
 static String report(List<Packet> rows,boolean privateMode){
  var protocols=new TreeMap<String,Integer>();var issues=new TreeMap<String,Integer>();
  var flows=new HashMap<String,Long>();long total=0,low=Long.MAX_VALUE,high=Long.MIN_VALUE;
  int errors=0;
  for(var p:rows){
   low=Math.min(low,p.ms);high=Math.max(high,p.ms);total+=p.len;
   protocols.merge(p.proto,1,Integer::sum);
   if(p.warn){errors++;issues.merge(reason(p),1,Integer::sum);}
   if(!privateMode&&!p.transport.isEmpty())flows.merge(flow(p),(long)p.len,Long::sum);
  }
  StringBuilder b=new StringBuilder("NetCat 2.3   /   当前筛选结果\n\n");
  if(rows.isEmpty())return b.append("没有匹配的数据。请清除筛选或加载示例。").toString();
  b.append(String.format(Locale.ROOT,"%d 包     %,d 字节     时间跨度 %.3f 秒     %d 条提示\n",rows.size(),total,(high-low)/1000d,errors));
  b.append(IPv6.totals(rows)+"\n");b.append("\n协议分布  ·  按识别出的最高层统计\n");
  protocols.forEach((k,v)->b.append(String.format(Locale.ROOT,"%s    %d 包    %.1f%%\n",k,v,100d*v/rows.size())));
  b.append("\n需要查看\n");
  if(errors==0)b.append("未命中已有规则，仍可能存在其他问题。\n");
  issues.forEach((k,v)->b.append(k+"   "+v+" 包\n"+explain(rows.stream().filter(p->reason(p).equals(k)).findFirst().orElseThrow())+"\n\n"));
  if(!privateMode){
   Map<String,Long> apps=new HashMap<>();
   for(Packet p:rows)if(p.owner.pid()>0)apps.merge(p.owner.name()+"   PID "+p.owner.pid(),(long)p.len,Long::sum);
   if(!apps.isEmpty()){
    b.append("\n本机程序流量前 10 组  ·  含 UDP 推测，未识别包不计入\n");
    apps.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(10).forEach(e->b.append(e.getKey()+"    "+e.getValue()+" B\n"));
   }
   b.append("\n通信量前 10 组  ·  双向地址与端口合并\n");
   flows.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(10).forEach(e->b.append(e.getKey()+"    "+e.getValue()+" B\n"));
  }else b.append("\n仅含统计与规则解释，已省略通信地址、域名和报文。");
  return b.toString();
 }
}
